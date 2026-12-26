package app.pumpkindroid.shizuku

import android.os.ParcelFileDescriptor
import java.io.File

/**
 * 运行在 Shizuku UserService 进程里的实现，整个进程以 shell（或 root）身份运行，
 * 所以这里起的子进程天然拥有 ADB 权限。
 */
class ShellUserService : IShellService.Stub() {

    override fun exec(command: String?): String =
        runCommand(arrayOf("sh", "-c", command ?: ""))

    override fun installApk(apk: ParcelFileDescriptor?): String {
        if (apk == null) return "exit=-1\nmissing apk"
        val tmp = File("/data/local/tmp/pumpkindroid_update.apk")
        return try {
            ParcelFileDescriptor.AutoCloseInputStream(apk).use { input ->
                tmp.outputStream().use { output -> input.copyTo(output, 128 * 1024) }
            }
            val result = runCommand(arrayOf("pm", "install", "-r", tmp.absolutePath))
            tmp.delete()
            result
        } catch (e: Exception) {
            tmp.delete()
            "exit=-1\n${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun runCommand(cmd: Array<String>): String {
        return try {
            val process = ProcessBuilder(*cmd)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val code = process.waitFor()
            "exit=$code\n$output"
        } catch (e: Exception) {
            "exit=-1\n${e.message ?: e.javaClass.simpleName}"
        }
    }
}
