package app.tether.client.shizuku

import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** Runs inside Shizuku's uid 2000 process via bindUserService (no deprecated Shizuku.newProcess). */
class ShellExecutorService : IShellExecutor.Stub() {
    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(cmd: Array<out String>): String {
        return try {
            val pb = ProcessBuilder(*cmd)
            val proc = pb.start()
            val outBuf = StringBuilder()
            val errBuf = StringBuilder()
            val tOut = Thread { proc.inputStream.bufferedReader().use { outBuf.append(it.readText()) } }.apply { start() }
            val tErr = Thread { proc.errorStream.bufferedReader().use { errBuf.append(it.readText()) } }.apply { start() }
            val finished = proc.waitFor(10, TimeUnit.SECONDS)
            if (!finished) proc.destroyForcibly()
            tOut.join(2_000)
            tErr.join(2_000)
            JSONObject()
                .put("exit", if (finished) proc.exitValue() else -2)
                .put("out", outBuf.toString())
                .put("err", errBuf.toString())
                .toString()
        } catch (t: Throwable) {
            JSONObject()
                .put("exit", -1)
                .put("out", "")
                .put("err", "${t.javaClass.simpleName}: ${t.message}")
                .toString()
        }
    }
}
