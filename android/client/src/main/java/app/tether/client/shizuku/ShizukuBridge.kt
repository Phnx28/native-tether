package app.tether.client.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import app.tether.client.BuildConfig
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class ShellResult(val exit: Int, val out: String, val err: String) {
    val ok: Boolean get() = exit == 0
}

/**
 * Shizuku UserService facade for ColorOS 17:
 *  - grants `OP_WRITE_SMS` so synced/incoming SMS project natively into Oppo Messages (`com.android.mms`)
 *  - enables Tether's `TetherPhoneConnectionService` calling accounts via `cmd telecom`
 */
class ShizukuBridge(private val ctx: Context) {
    private val serviceArgs = Shizuku.UserServiceArgs(ComponentName(ctx, ShellExecutorService::class.java))
        .daemon(false)
        .processNameSuffix("shell")
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    @Volatile private var remote: IShellExecutor? = null
    private val lock = Any()

    fun isRunning(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean = isRunning() &&
        runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

    fun requestPermission(requestCode: Int = REQ_CODE) {
        if (!isRunning()) return
        runCatching {
            if (!Shizuku.shouldShowRequestPermissionRationale()) {
                Shizuku.requestPermission(requestCode)
            }
        }
    }

    private fun ensureService(timeoutMs: Long = 5_000): IShellExecutor? {
        remote?.takeIf { it.asBinder().isBinderAlive }?.let { return it }
        if (!hasPermission()) return null
        synchronized(lock) {
            remote?.takeIf { it.asBinder().isBinderAlive }?.let { return it }
            val latch = CountDownLatch(1)
            val holder = AtomicReference<IShellExecutor?>()
            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                    val svc = IShellExecutor.Stub.asInterface(binder)
                    remote = svc
                    holder.set(svc)
                    latch.countDown()
                }
                override fun onServiceDisconnected(name: ComponentName) {
                    remote = null
                }
            }
            return try {
                Shizuku.bindUserService(serviceArgs, conn)
                latch.await(timeoutMs, TimeUnit.MILLISECONDS)
                holder.get()
            } catch (t: Throwable) {
                Log.w(TAG, "bindUserService failed: ${t.message}")
                null
            }
        }
    }

    fun exec(vararg cmd: String): ShellResult {
        val svc = ensureService() ?: return ShellResult(-1, "", "Shizuku not ready")
        return try {
            val raw = svc.exec(arrayOf(*cmd))
            val o = JSONObject(raw)
            ShellResult(o.optInt("exit", -1), o.optString("out"), o.optString("err"))
        } catch (t: Throwable) {
            remote = null
            ShellResult(-1, "", "${t.javaClass.simpleName}: ${t.message}")
        }
    }

    fun isWriteSmsAllowed(pkg: String = ctx.packageName): Boolean {
        val r = exec("appops", "get", pkg, "WRITE_SMS")
        return r.ok && r.out.contains("WRITE_SMS: allow")
    }

    fun ensureWriteSmsAllowed(pkg: String = ctx.packageName): Boolean =
        exec("appops", "set", pkg, "WRITE_SMS", "allow").ok

    fun enablePhoneAccount(component: ComponentName, id: String): ShellResult =
        exec("cmd", "telecom", "set-phone-account-enabled", component.flattenToString(), id, "0")

    fun enablePhoneAccounts(component: ComponentName, ids: Collection<String>): Map<String, Boolean> =
        ids.associateWith { id -> enablePhoneAccount(component, id).ok }

    fun setDefaultOutgoingPhoneAccount(component: ComponentName, id: String): ShellResult =
        exec("cmd", "telecom", "set-user-selected-outgoing-phone-account", component.flattenToString(), id, "0")

    companion object {
        const val TAG = "TetherClient"
        const val REQ_CODE = 7101
    }
}
