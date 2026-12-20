package com.github.andreyasadchy.xtra.svagaplus

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.util.Log
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

object SvagaCrashReporter {

    private const val TAG = "SvagaCrashReporter"
    private const val CRASH_FILE_NAME = "pending_crash_report.json"

    private val installed = AtomicBoolean(false)
    private val handlingCrash = AtomicBoolean(false)
    private val json = Json { ignoreUnknownKeys = true }

    fun install(app: Application) {
        if (!installed.compareAndSet(false, true)) return

        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                SvagaBreadcrumbs.add("screen ${activity.javaClass.simpleName}")
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (handlingCrash.compareAndSet(false, true)) {
                try {
                    writeCrash(app, thread, throwable)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to persist crash report: ${e.javaClass.simpleName}")
                } finally {
                    handlingCrash.set(false)
                }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun hasPendingCrash(context: Context): Boolean = crashFile(context).let { it.isFile && it.length() > 0L }

    fun readPendingCrash(context: Context): SvagaDiagnosticInfo? {
        val file = crashFile(context)
        if (!file.isFile) return null
        val raw = try {
            file.readText(Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read pending crash report: ${e.javaClass.simpleName}")
            clearPendingCrash(context)
            return null
        }
        val parsed = deserializeCrash(raw)
        if (parsed == null) {
            Log.w(TAG, "Discarding unreadable pending crash report")
            clearPendingCrash(context)
        }
        return parsed
    }

    fun clearPendingCrash(context: Context) {
        val file = crashFile(context)
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Could not delete pending crash report")
        }
    }

    internal fun serializeCrash(
        threadName: String,
        throwable: Throwable,
        network: SvagaNetworkSnapshot?,
        breadcrumbs: List<String>,
        timestampUtc: String = SvagaDiagnostics.utcNow(),
    ): String {
        val msg = SvagaDiagnostics.sanitizeText(throwable.message)
        val detail = SvagaDiagnostics.sanitizeText(
            if (msg != null) "thread=$threadName: $msg" else "thread=$threadName",
        )
        val stack = SvagaDiagnostics.extractStacktrace(throwable)
        val obj = buildJsonObject {
            put("exception_class", throwable.javaClass.simpleName)
            detail?.let { put("detail", it) }
            put("timestamp_utc", timestampUtc)
            network?.let { net ->
                put("network", buildJsonObject {
                    put("type", net.type)
                    put("vpn", net.vpn)
                })
            }
            if (breadcrumbs.isNotEmpty()) {
                put("breadcrumbs", JsonArray(breadcrumbs.map { JsonPrimitive(it) }))
            }
            if (stack.isNotEmpty()) {
                put("stacktrace", JsonArray(stack.map { JsonPrimitive(it) }))
            }
        }
        return obj.toString()
    }

    internal fun deserializeCrash(raw: String): SvagaDiagnosticInfo? {
        val obj = try {
            json.parseToJsonElement(raw) as? JsonObject
        } catch (_: Exception) {
            return null
        } ?: return null

        val exceptionClass = (obj["exception_class"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: "Exception"
        val detail = (obj["detail"] as? JsonPrimitive)?.contentOrNull
        val timestampUtc = (obj["timestamp_utc"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: SvagaDiagnostics.utcNow()
        val netObj = obj["network"] as? JsonObject
        val network = netObj?.let {
            val type = (it["type"] as? JsonPrimitive)?.contentOrNull ?: "unknown"
            val vpn = (it["vpn"] as? JsonPrimitive)?.booleanOrNull ?: false
            SvagaNetworkSnapshot(type = type, vpn = vpn)
        }
        val breadcrumbs = (obj["breadcrumbs"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
            ?: emptyList()
        val stacktrace = (obj["stacktrace"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }
            ?: emptyList()

        return SvagaDiagnosticInfo(
            stage = SvagaErrorStage.APP_CRASH,
            kind = SvagaErrorKind.UNCAUGHT_EXCEPTION,
            userMessage = SvagaDiagnostics.userMessageFor(SvagaErrorKind.UNCAUGHT_EXCEPTION, SvagaErrorStage.APP_CRASH),
            exceptionClass = exceptionClass,
            detail = detail,
            network = network,
            breadcrumbs = breadcrumbs,
            stacktrace = stacktrace,
            timestampUtc = timestampUtc,
        )
    }

    private fun writeCrash(app: Application, thread: Thread, throwable: Throwable) {
        val network = try {
            SvagaDiagnostics.captureNetwork(app)
        } catch (_: Exception) {
            null
        }
        val payload = serializeCrash(
            threadName = thread.name.ifBlank { "unknown" },
            throwable = throwable,
            network = network,
            breadcrumbs = SvagaBreadcrumbs.snapshot(),
        )
        val file = crashFile(app)
        val tmp = File(app.filesDir, "$CRASH_FILE_NAME.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(payload.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!tmp.renameTo(file)) {
            FileOutputStream(file).use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            tmp.delete()
        }
    }

    private fun crashFile(context: Context): File = File(context.filesDir, CRASH_FILE_NAME)
}
