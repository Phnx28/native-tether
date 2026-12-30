package app.tether.client.sync

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import app.tether.core.numberKey
import java.util.concurrent.ConcurrentHashMap

/**
 * Read-only lookup into Android/Google Contacts on this phone (`ContactsContract`), cached in memory
 * so scrolling Recents and Messages never hits ContentResolver on every row.
 */
class DeviceContacts(private val ctx: Context) {
    private data class Entry(val name: String, val photoUri: String?)
    private val cache = ConcurrentHashMap<String, Entry>()
    @Volatile private var loadedAt = 0L

    private fun granted(): Boolean =
        ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    private fun ensureLoaded() {
        val now = System.currentTimeMillis()
        if (now - loadedAt < TTL_MS || !granted()) return
        loadedAt = now
        val next = HashMap<String, Entry>()
        runCatching {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
                ),
                null,
                null,
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val num = c.getString(0) ?: continue
                    val name = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    val key = numberKey(num)
                    if (key.isEmpty()) continue
                    next.putIfAbsent(key, Entry(name, c.getString(2)))
                }
            }
        }
        cache.clear()
        cache.putAll(next)
    }

    fun nameFor(number: String): String? {
        ensureLoaded()
        return cache[numberKey(number)]?.name
    }

    fun photoBitmap(number: String): Bitmap? {
        if (!granted()) return null
        ensureLoaded()
        val uri = cache[numberKey(number)]?.photoUri ?: return null
        return runCatching {
            ctx.contentResolver.openInputStream(Uri.parse(uri))?.use(BitmapFactory::decodeStream)
        }.getOrNull()
    }

    companion object {
        private const val TTL_MS = 30_000L
    }
}
