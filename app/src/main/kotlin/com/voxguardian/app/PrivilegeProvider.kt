package com.voxguardian.app

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import android.os.Process
import androidx.annotation.Keep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

enum class PrivilegeMode { STANDARD, SHIZUKU, ROOT }

data class PrivilegeStatus(
    val mode: PrivilegeMode,
    val available: Boolean,
    val uid: Int? = null,
    val description: String
)

data class PrivilegeResult(
    val status: PrivilegeStatus,
    val output: String = "",
    val error: String? = null
)

/** Optional diagnostics; ordinary monitoring never obtains root or Shizuku permission. */
class PrivilegeProvider(context: Context) {
    private val appContext = context.applicationContext

    fun shizukuStatus(): PrivilegeStatus = runCatching {
        when {
            !Shizuku.pingBinder() -> status(false, "Shizuku is not running")
            Shizuku.getVersion() < 13 -> status(false, "Shizuku 13 or newer is required")
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
                status(false, "Shizuku permission has not been granted")
            else -> {
                val uid = Shizuku.getUid()
                status(true, when (uid) {
                    0 -> "Shizuku root provider; command access still depends on SELinux"
                    2000 -> "Shizuku ADB provider; command access still depends on SELinux"
                    else -> "Shizuku provider UID $uid"
                }, uid)
            }
        }
    }.getOrElse { status(false, "Shizuku is unavailable") }

    /** Does not execute su or display a root manager prompt. */
    fun rootStatus(): PrivilegeStatus {
        val binary = rootBinary()
        return PrivilegeStatus(PrivilegeMode.ROOT, binary != null, description =
            if (binary != null) "Root executable found; authorization is not yet established"
            else "No accessible root executable found")
    }

    /** Call from an explicit user action. Permission result is delivered by Shizuku. */
    fun requestShizukuPermission(): Boolean = runCatching {
        if (!Shizuku.pingBinder() || Shizuku.getVersion() < 13) return@runCatching false
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) true
        else {
            Shizuku.requestPermission(0x5647)
            false
        }
    }.getOrDefault(false)

    /** Read-only snapshot. Root mode may show the user's installed root manager prompt. */
    suspend fun readNeighbors(mode: PrivilegeMode): PrivilegeResult = when (mode) {
        PrivilegeMode.STANDARD -> PrivilegeResult(
            PrivilegeStatus(mode, false, description = "Neighbor table access needs an optional privileged provider"),
            error = "Standard Android does not reliably expose the neighbor table")
        PrivilegeMode.SHIZUKU -> readShizuku()
        PrivilegeMode.ROOT -> withContext(Dispatchers.IO) {
            val binary = rootBinary()
            if (binary == null) PrivilegeResult(rootStatus(), error = "Root is unavailable")
            else {
                val result = FixedDiagnosticRunner.run(listOf(binary), ROOT_SCRIPT)
                val lines = result.output.lineSequence().toList()
                val uid = lines.firstOrNull()?.trim()?.toIntOrNull()
                val root = uid == 0
                PrivilegeResult(
                    PrivilegeStatus(mode, root && result.error == null, uid,
                        if (root) "Root neighbor snapshot" else "Root authorization was not established"),
                    output = if (root) lines.drop(1).joinToString("\n") else "",
                    error = result.error ?: if (!root) "Root access denied or unsupported" else null)
            }
        }
    }

    private suspend fun readShizuku(): PrivilegeResult {
        val provider = shizukuStatus()
        if (!provider.available) return PrivilegeResult(provider, error = provider.description)
        val args = Shizuku.UserServiceArgs(ComponentName(appContext, GuardianPrivilegedService::class.java))
            .daemon(false).processNameSuffix("guardian_neighbors").version(1)
        var connection: ServiceConnection? = null
        return try {
            val service = withTimeoutOrNull(8_000L) {
                suspendCancellableCoroutine<IGuardianPrivilegedService?> { continuation ->
                    val listener = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                            if (continuation.isActive) continuation.resume(
                                IGuardianPrivilegedService.Stub.asInterface(binder))
                        }
                        override fun onServiceDisconnected(name: ComponentName) {
                            if (continuation.isActive) continuation.resume(null)
                        }
                        override fun onNullBinding(name: ComponentName) {
                            if (continuation.isActive) continuation.resume(null)
                        }
                        override fun onBindingDied(name: ComponentName) {
                            if (continuation.isActive) continuation.resume(null)
                        }
                    }
                    connection = listener
                    continuation.invokeOnCancellation {
                        runCatching { Shizuku.unbindUserService(args, listener, true) }
                    }
                    try { Shizuku.bindUserService(args, listener) }
                    catch (error: Exception) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                }
            }
            if (service == null) PrivilegeResult(provider.copy(available = false), error = "Shizuku service did not bind")
            else withContext(Dispatchers.IO) {
                val uid = service.uid()
                val output = service.neighbors()
                if (output.startsWith("ERROR:")) PrivilegeResult(provider.copy(uid = uid), error = output.removePrefix("ERROR:"))
                else PrivilegeResult(provider.copy(uid = uid), output.take(FixedDiagnosticRunner.MAX_OUTPUT_BYTES))
            }
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: Exception) {
            PrivilegeResult(provider.copy(available = false), error = "Shizuku neighbor access failed")
        } finally {
            connection?.let { listener -> runCatching { Shizuku.unbindUserService(args, listener, true) } }
        }
    }

    private fun status(available: Boolean, description: String, uid: Int? = null) =
        PrivilegeStatus(PrivilegeMode.SHIZUKU, available, uid, description)

    private fun rootBinary(): String? {
        val candidates = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su") +
            System.getenv("PATH").orEmpty().split(':').filter { it.isNotBlank() }.map { "$it/su" }
        return candidates.distinct().firstOrNull { File(it).isFile && File(it).canExecute() }
    }

    companion object {
        // Entire script is a compile-time constant; no user, network, device or rule text is interpolated.
        private const val ROOT_SCRIPT = "id -u\n/system/bin/ip neigh show\nexit\n"
    }
}

/** Loaded only by Shizuku's official user-service mechanism. */
@Keep
class GuardianPrivilegedService @Keep constructor(context: Context) : IGuardianPrivilegedService.Stub() {
    private val allowedUid = context.applicationInfo.uid

    private fun enforceCaller() {
        check(Binder.getCallingUid() == allowedUid) { "Caller is not Vox Guardian" }
    }

    override fun uid(): Int { enforceCaller(); return Process.myUid() }

    override fun neighbors(): String {
        enforceCaller()
        val result = FixedDiagnosticRunner.run(listOf("/system/bin/ip", "neigh", "show"))
        return result.error?.let { "ERROR:$it" } ?: result.output
    }

    override fun destroy() { kotlin.system.exitProcess(0) }
}

/** No exported method accepts a command, argument, filename or environment variable. */
internal object FixedDiagnosticRunner {
    const val MAX_OUTPUT_BYTES = 65_536
    private const val TIMEOUT_SECONDS = 8L
    data class Result(val output: String = "", val error: String? = null)

    fun run(command: List<String>, input: String? = null): Result {
        var process: java.lang.Process? = null
        val reader = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "guardian-diagnostic-output").apply { isDaemon = true }
        }
        return try {
            val running = ProcessBuilder(command).redirectErrorStream(true).start()
            process = running
            val output = reader.submit<String> {
                val bytes = ByteArrayOutputStream()
                running.inputStream.use { stream ->
                    val buffer = ByteArray(1024)
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        if (bytes.size() + count > MAX_OUTPUT_BYTES) {
                            running.destroyForcibly()
                            throw IllegalStateException("Diagnostic output limit exceeded")
                        }
                        bytes.write(buffer, 0, count)
                    }
                }
                bytes.toString(Charsets.UTF_8.name())
            }
            running.outputStream.use { stream -> input?.let { stream.write(it.toByteArray(Charsets.UTF_8)) } }
            if (!running.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                running.destroyForcibly()
                Result(error = "Diagnostic timed out")
            } else {
                val captured = output.get(1, TimeUnit.SECONDS)
                if (running.exitValue() != 0) Result(error = "Diagnostic was denied or is unsupported")
                else Result(output = captured)
            }
        } catch (error: Exception) {
            Result(error = "Diagnostic failed or exceeded its output limit")
        } finally {
            process?.destroy()
            reader.shutdownNow()
        }
    }
}
