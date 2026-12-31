package com.scarletia.feiyuefanlu.usagelog

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** SAF 保存与 FileProvider 分享。不需要存储权限。 */
object UsageLogExporter {
    const val MIME_TYPE = "text/plain"

    private val exportWorker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "UsageLogger-Export").apply { isDaemon = true }
    }

    fun authority(context: Context): String =
        context.packageName + ".usagelog.fileprovider"

    fun defaultFileName(asText: Boolean = false): String =
        UsageLogger.defaultFileName(asText)

    /**
     * 将日志写入 SAF 返回的 URI。uri 为 null 表示用户取消，返回 false。
     * 写入开始后会完成或报告错误，避免协程取消留下半个文件。
     */
    suspend fun saveToUri(context: Context, uri: Uri?): Boolean {
        if (uri == null) return false
        val app = context.applicationContext ?: context
        return suspendCancellableCoroutine { continuation ->
            UsageLogger.createExportSnapshot(shared = false) { file, error ->
                if (file == null) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(error ?: IOException("无法生成导出文件"))
                    }
                } else if (!continuation.isActive) {
                    UsageLogger.releaseExportSnapshot(file)
                } else {
                    try {
                        exportWorker.execute {
                            try {
                                val result = try {
                                    copyToUri(app, uri, file)
                                    Result.success(true)
                                } catch (e: Exception) {
                                    Result.failure(e)
                                } finally {
                                    UsageLogger.releaseExportSnapshot(file)
                                }
                                if (continuation.isActive) {
                                    result.fold(
                                        onSuccess = { continuation.resume(it) },
                                        onFailure = { continuation.resumeWithException(it) }
                                    )
                                }
                            } catch (e: Exception) {
                                if (continuation.isActive) continuation.resumeWithException(e)
                            }
                        }
                    } catch (e: Exception) {
                        UsageLogger.releaseExportSnapshot(file)
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }
                }
            }
        }
    }

    /** 在独立导出线程中写入用户选择的文档。 */
    private fun copyToUri(context: Context, uri: Uri, file: File) {
        val resolver = context.contentResolver
        val output = try {
            resolver.openOutputStream(uri, "wt")
        } catch (e: UnsupportedOperationException) {
            resolver.openOutputStream(uri, "w")
        } catch (e: IllegalArgumentException) {
            resolver.openOutputStream(uri, "w")
        } ?: throw IOException("无法打开用户选择的文件")

        output.use { stream ->
            FileInputStream(file).use { input -> input.copyTo(stream) }
            stream.flush()
        }
    }

    /**
     * 生成分享文件并打开系统分享面板。
     * 正常返回仅表示分享面板已打开，Android 不会可靠地返回用户是否完成分享。
     */
    suspend fun share(context: Context) {
        val app = context.applicationContext ?: context
        var owned: File? = null
        try {
            val file = suspendCancellableCoroutine<File> { continuation ->
                UsageLogger.createExportSnapshot(shared = true) { created, error ->
                    if (created == null) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(
                                error ?: IOException("无法生成分享文件")
                            )
                        }
                    } else {
                        continuation.resume(created) { _, value, _ ->
                            UsageLogger.discardSharedFile(value)
                        }
                    }
                }
            }
            owned = file
            withContext(Dispatchers.Main.immediate) {
                val uri = FileProvider.getUriForFile(app, authority(app), file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = MIME_TYPE
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "飞阅番录使用日志")
                    clipData = ClipData.newRawUri(file.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val activity = context.findActivity()
                val launchContext: Context = if (
                    activity != null && !activity.isFinishing && !activity.isDestroyed
                ) activity else app
                val chooser = Intent.createChooser(intent, "分享使用日志").apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    clipData = ClipData.newRawUri(file.name, uri)
                    if (launchContext !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                launchContext.startActivity(chooser)
                owned = null
            }
        } finally {
            owned?.let { UsageLogger.discardSharedFile(it) }
        }
    }

    internal suspend fun <T> awaitCallback(
        register: ((Result<T>) -> Unit) -> Unit
    ): T = suspendCancellableCoroutine { continuation ->
        register { result ->
            if (continuation.isActive) {
                result.fold(
                    onSuccess = { continuation.resume(it) },
                    onFailure = { continuation.resumeWithException(it) }
                )
            }
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

/** 独立的 FileProvider 子类，避免与主工程已有的 FileProvider 声明冲突。 */
class UsageLogFileProvider : FileProvider()
