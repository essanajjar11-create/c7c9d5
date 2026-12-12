package com.c7c9d5.engine

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class TurboBackend(val label: String) {
    STANDARD("Standard"),
    SHIZUKU("Shizuku"),
    ROOT_MAGISK("Root (Magisk)"),
    ROOT_KERNELSU("Root (KernelSU)"),
    ROOT_APATCH("Root (APatch)"),
    ROOT_GENERIC("Root (su)")
}

data class TurboModeState(
    val backend: TurboBackend = TurboBackend.STANDARD,
    val shizukuInstalled: Boolean = false,
    val rootAvailable: Boolean = false,
    val detail: String = "Standard SAF / All Files Access"
) {
    val isTurboActive: Boolean
        get() = backend != TurboBackend.STANDARD
}

/**
 * Detects Shizuku and Root (Magisk / KernelSU / APatch) availability and enforces a
 * STRICTLY READ-ONLY POSIX command allowlist:
 *  - `find` (scan only; `-delete`, `-exec`, `-execdir`, `-ok` are forbidden)
 *  - `stat` (metadata inspection only)
 *  - `touch -d <iso>` (destination timestamp restoration only)
 * Any destructive verb or shell metacharacter throws SecurityException at the command-builder boundary.
 */
class TurboModeProvider(
    private val context: Context? = null,
    private val commandRunner: (List<String>) -> Pair<Int, String> = defaultCommandRunner
) {
    private val _state = MutableStateFlow(TurboModeState())
    val state: StateFlow<TurboModeState> = _state.asStateFlow()

    fun currentState(): TurboModeState = _state.value

    fun probe(): TurboModeState {
        val shizukuInstalled = isPackageInstalled("moe.shizuku.privileged.api")
        val rootBackend = detectRootBackend()

        val resolved = when {
            shizukuInstalled -> TurboModeState(
                backend = TurboBackend.SHIZUKU,
                shizukuInstalled = true,
                rootAvailable = rootBackend != null,
                detail = "Shizuku privileged binder available (read-only allowlist active)"
            )
            rootBackend != null -> TurboModeState(
                backend = rootBackend,
                shizukuInstalled = false,
                rootAvailable = true,
                detail = "${rootBackend.label} detected (read-only allowlist active)"
            )
            else -> TurboModeState(
                backend = TurboBackend.STANDARD,
                shizukuInstalled = false,
                rootAvailable = false,
                detail = "Standard Android storage APIs"
            )
        }
        _state.value = resolved
        return resolved
    }

    /**
     * Validates a command argument vector against the strict read-only allowlist.
     * Throws SecurityException if any disallowed verb, flag, or shell metacharacter is present.
     */
    fun validateCommand(args: List<String>) {
        if (args.isEmpty()) {
            throw SecurityException("Empty command is not allowed")
        }

        val verb = args.first().trim()
        if (verb !in ALLOWED_VERBS) {
            throw SecurityException("Command '$verb' is forbidden by c7c9d5 non-destructive allowlist")
        }

        for (arg in args) {
            if (FORBIDDEN_METACHARS.any { arg.contains(it) }) {
                throw SecurityException("Shell metacharacter rejected in argument: $arg")
            }
            val lower = arg.lowercase(Locale.US)
            if (lower in FORBIDDEN_DESTRUCTIVE_TOKENS) {
                throw SecurityException("Destructive token '$arg' rejected by c7c9d5 allowlist")
            }
        }

        when (verb) {
            "find" -> {
                for (arg in args.drop(1)) {
                    if (arg in FORBIDDEN_FIND_FLAGS) {
                        throw SecurityException("Forbidden find flag '$arg' rejected")
                    }
                }
            }
            "touch" -> {
                if (args.size != 4 || args[1] != "-d") {
                    throw SecurityException("Only 'touch -d <ISO-8601> <destinationPath>' is allowed")
                }
            }
            "stat" -> {
                // Read-only metadata inspection
            }
        }
    }

    fun executeAllowedCommand(args: List<String>): Result<String> {
        validateCommand(args)
        return try {
            val wrapped = if (_state.value.rootAvailable) {
                listOf("su", "-c", args.joinToString(" ") { shellQuote(it) })
            } else {
                args
            }
            val (exitCode, output) = commandRunner(wrapped)
            if (exitCode == 0) {
                Result.success(output)
            } else {
                Result.failure(IllegalStateException("Command exited with code $exitCode: $output"))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun scanFilesWithFind(rootDir: File): Result<List<String>> {
        val args = listOf("find", rootDir.absolutePath, "-type", "f")
        return executeAllowedCommand(args).map { out ->
            out.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        }
    }

    fun statFileMtimeSeconds(file: File): Result<Long> {
        val args = listOf("stat", "-c", "%Y", file.absolutePath)
        return executeAllowedCommand(args).mapCatching { out ->
            out.trim().toLong()
        }
    }

    fun touchDestinationTimestamp(destinationFile: File, epochMs: Long): Boolean {
        val iso = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.UTC))
        val args = listOf("touch", "-d", iso, destinationFile.absolutePath)
        return executeAllowedCommand(args).isSuccess
    }

    private fun detectRootBackend(): TurboBackend? {
        if (File("/data/adb/ksu").exists() || isPackageInstalled("me.weishu.kernelsu")) {
            return TurboBackend.ROOT_KERNELSU
        }
        if (File("/data/adb/ap").exists() || isPackageInstalled("me.bmax.apatch")) {
            return TurboBackend.ROOT_APATCH
        }
        if (File("/data/adb/magisk").exists() || File("/sbin/.magisk").exists()) {
            return TurboBackend.ROOT_MAGISK
        }
        val suPaths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su")
        if (suPaths.any { File(it).exists() }) {
            return TurboBackend.ROOT_GENERIC
        }
        return null
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        val pm = context?.packageManager ?: return false
        return try {
            pm.getPackageInfo(pkg, PackageManager.GET_META_DATA)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun shellQuote(arg: String): String = "'${arg.replace("'", "'\\''")}'"

    companion object {
        val ALLOWED_VERBS = setOf("find", "stat", "touch")

        private val FORBIDDEN_METACHARS = listOf(";", "|", "&", "`", "$(", ">", "<", "\n", "\r")

        private val FORBIDDEN_DESTRUCTIVE_TOKENS = setOf(
            "rm", "unlink", "mv", "rmdir", "dd", "mkfs", "shred", "truncate", "chmod", "chown"
        )

        private val FORBIDDEN_FIND_FLAGS = setOf(
            "-delete", "-exec", "-execdir", "-ok", "-okdir", "-fprint", "-fprintf"
        )

        private val defaultCommandRunner: (List<String>) -> Pair<Int, String> = { cmd ->
            val proc = ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().readText()
            val code = proc.waitFor()
            code to out
        }
    }
}
