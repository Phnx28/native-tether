package app.tether.client.sync

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.provider.Telephony
import app.tether.client.shizuku.ShizukuBridge
import app.tether.core.Sms
import app.tether.core.numberKey
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Projects synced SMS from Tether's `ClientState` directly into the device's native SMS provider
 * (`content://sms`) using Shizuku-granted `WRITE_SMS`.
 *
 * One-way projection only: read-state mirroring back from `content://sms` was removed because
 * querying `READ=1` on synced/sent rows could mark newer unread messages in the same thread read.
 */
class SmsProviderSync(
    private val ctx: Context,
    private val shizuku: ShizukuBridge,
    private val log: (String) -> Unit,
) {
    private val db = MapDb(ctx)
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "tether-sms-sync").apply { isDaemon = true } }
    private val queuedIds = ConcurrentHashMap.newKeySet<Long>()
    @Volatile private var writeReady = false

    fun ensureWritePermission(): Boolean {
        if (!shizuku.hasPermission()) return false
        if (shizuku.isWriteSmsAllowed()) {
            writeReady = true
            return true
        }
        val ok = shizuku.ensureWriteSmsAllowed()
        writeReady = ok
        log("WRITE_SMS allow: $ok")
        return ok
    }

    fun projectAll(items: List<Sms>) {
        if (items.isEmpty()) return
        val fresh = items.filter { it.id > 0 && queuedIds.add(it.id) }
        if (fresh.isEmpty()) return
        io.execute {
            if (!writeReady && !ensureWritePermission()) {
                // Allow retry once Shizuku is granted later.
                fresh.forEach { queuedIds.remove(it.id) }
                return@execute
            }
            var inserted = 0
            for (m in fresh) {
                if (db.localIdFor(m.id) != null) continue
                if (insertRow(m)) inserted++ else queuedIds.remove(m.id)
            }
            if (inserted > 0) log("sms projected into native SMS provider: $inserted rows")
        }
    }

    private fun findExistingLocalId(m: Sms): Long? {
        val targetKey = numberKey(m.addr)
        val lo = (m.date - 5_000L).toString()
        val hi = (m.date + 5_000L).toString()
        return runCatching {
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
                "${Telephony.Sms.DATE} BETWEEN ? AND ? AND ${Telephony.Sms.TYPE}=?",
                arrayOf(lo, hi, m.box.toString()),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val addr = c.getString(1).orEmpty()
                    val body = c.getString(2).orEmpty()
                    if (body == m.body && (numberKey(addr) == targetKey || addr == m.addr)) {
                        return@use c.getLong(0)
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun insertRow(m: Sms): Boolean {
        // Deduplicate against rows that already exist locally (e.g., from an earlier sync/backup).
        findExistingLocalId(m)?.let { existing ->
            db.put(m.id, existing, m.thread)
            return false
        }
        val uri = if (m.box == 2) Telephony.Sms.Sent.CONTENT_URI else Telephony.Sms.Inbox.CONTENT_URI
        val read = if (m.read || m.box == 2) 1 else 0
        val cv = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, m.addr)
            put(Telephony.Sms.BODY, m.body)
            put(Telephony.Sms.DATE, m.date)
            put(Telephony.Sms.TYPE, m.box)
            put(Telephony.Sms.READ, read)
            put(Telephony.Sms.SEEN, read)
            m.sub?.takeIf { it >= 0 }?.let { put(Telephony.Sms.SUBSCRIPTION_ID, it) }
        }
        val inserted = runCatching { ctx.contentResolver.insert(uri, cv) }.getOrNull()
            ?: if (ensureWritePermission()) runCatching { ctx.contentResolver.insert(uri, cv) }.getOrNull() else null
        val localId = inserted?.lastPathSegment?.toLongOrNull() ?: return false
        db.put(m.id, localId, m.thread)
        return true
    }

    fun deleteRemoteIds(remoteIds: List<Long>) {
        if (remoteIds.isEmpty()) return
        io.execute {
            for (rid in remoteIds) {
                queuedIds.remove(rid)
                val localId = db.localIdFor(rid) ?: continue
                runCatching {
                    ctx.contentResolver.delete(
                        Telephony.Sms.CONTENT_URI,
                        "${Telephony.Sms._ID}=?",
                        arrayOf(localId.toString()),
                    )
                }
                runCatching { db.deleteRemote(rid) }
            }
        }
    }

    fun clear() {
        queuedIds.clear()
        io.execute { runCatching { db.clear() } }
    }

    private class MapDb(ctx: Context) : SQLiteOpenHelper(ctx, "sms_provider_map.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE sms_map (remote_id INTEGER PRIMARY KEY, local_id INTEGER NOT NULL, remote_thread INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX idx_sms_local ON sms_map(local_id)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

        fun localIdFor(remoteId: Long): Long? =
            readableDatabase.rawQuery("SELECT local_id FROM sms_map WHERE remote_id=?", arrayOf(remoteId.toString()))
                .use { if (it.moveToFirst()) it.getLong(0) else null }

        fun put(remoteId: Long, localId: Long, thread: Long) {
            val cv = ContentValues().apply {
                put("remote_id", remoteId)
                put("local_id", localId)
                put("remote_thread", thread)
            }
            writableDatabase.insertWithOnConflict("sms_map", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }

        fun deleteRemote(remoteId: Long) {
            writableDatabase.delete("sms_map", "remote_id=?", arrayOf(remoteId.toString()))
        }

        fun clear() {
            writableDatabase.delete("sms_map", null, null)
        }
    }
}
