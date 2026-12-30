package com.scarletia.feiyuefanlu.usagelog

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class UsageLoadStatus { START, SUCCESS, FAILURE, CANCELLED }

enum class BilibiliPvPlaybackEvent {
    START, PLAY, PAUSE, RESUME, SEEK, COMPLETE, STOP, ERROR, OPEN_EXTERNAL
}

/** 应用内使用日志。所有日志仅保存在本地，由用户主动导出。 */
object UsageLogger {
    private const val TAG = "UsageLogger"
    private const val MAX_QUEUED_CHARS = 2L * 1024L * 1024L
    private const val SHARE_TTL_MS = 24L * 60L * 60L * 1000L
    private const val MAX_SHARED_FILES = 3

    private class State(val context: Context, val config: UsageLogConfig) {
        // 以下文件操作仅在 writer 线程执行。
        var store: UsageLogStore? = null
        var metadata: List<Pair<String, String>>? = null
        val activeExports = HashSet<String>()
        val exportLock = Any()

        fun requireStore(): UsageLogStore {
            val existing = store
            if (existing != null) return existing
            return UsageLogStore(File(context.filesDir, "logs"), config).also { store = it }
        }

        fun metadata(): List<Pair<String, String>> {
            val fixed = metadata ?: collectMetadata(context).also { metadata = it }
            val now = System.currentTimeMillis()
            val zone = TimeZone.getDefault()
            return fixed + listOf(
                "timezone" to zone.id,
                "utcOffset" to UsageLogFormat.offset(now, zone)
            )
        }

        fun exportDir(): File {
            val dir = File(context.cacheDir, "usage_log_exports")
            if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) {
                throw IOException("无法创建导出缓存目录")
            }
            return dir
        }

        fun authority(): String = context.packageName + ".usagelog.fileprovider"
    }

    private val lock = Any()

    @Volatile
    private var state: State? = null

    @Volatile
    private var writerThread: Thread? = null

    private val writer = ScheduledThreadPoolExecutor(1) { runnable ->
        Thread(runnable, "UsageLogger-Writer").apply {
            isDaemon = true
            writerThread = this
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    // lock 保护队列计数。
    private var queuedEvents = 0
    private var queuedChars = 0L
    private var droppedEvents = 0L
    private var unreportedDrops = 0L

    @Volatile
    private var lastWriteError: String? = null

    private var crashHandlerInstalled = false

    val isInitialized: Boolean
        get() = state != null

    /**
     * 并发安全、幂等初始化。首次调用的配置生效；重复调用返回 false。
     * 调用线程只保存 Application Context，磁盘和设备信息读取均在后台执行。
     */
    fun init(context: Context, config: UsageLogConfig = UsageLogConfig()): Boolean {
        synchronized(lock) {
            if (state != null) return false
            val appContext = context.applicationContext ?: context
            val created = State(appContext, config)
            val time = System.currentTimeMillis()
            val thread = Thread.currentThread().name
            state = created
            writer.execute {
                try {
                    val metadata = created.metadata()
                    created.requireStore().append(
                        UsageLogEntry(
                            time, thread, UsageLogLevel.INFO, UsageLogCategory.APP,
                            "logger_initialized", metadata.toMap()
                        )
                    )
                } catch (e: Exception) {
                    reportWriteError(e)
                }
                try {
                    cleanupExports(created, reservingShare = false)
                } catch (e: Exception) {
                    Log.w(TAG, "清理导出缓存失败", e)
                }
            }
            writer.scheduleWithFixedDelay({
                try {
                    created.requireStore().maintain()
                    cleanupExports(created, reservingShare = false)
                } catch (e: Exception) {
                    reportWriteError(e)
                }
            }, 1L, 1L, TimeUnit.HOURS)
            return true
        }
    }

    fun logAppStart(coldStart: Boolean = true): Boolean =
        log(UsageLogCategory.APP, "app_start", mapOf("coldStart" to coldStart))

    fun logLifecycle(screen: String, event: String): Boolean =
        log(UsageLogCategory.APP, "lifecycle", mapOf("screen" to screen, "event" to event))

    fun logPageChange(from: String?, to: String): Boolean =
        log(UsageLogCategory.NAVIGATION, "page_change", linkedMapOf("from" to from, "to" to to))

    fun logAnimeClick(
        animeId: String,
        title: String,
        source: String? = null
    ): Boolean = log(
        UsageLogCategory.ANIME, "anime_click",
        linkedMapOf("animeId" to animeId, "title" to title, "source" to source)
    )

    fun logAnimeSearch(query: String, resultCount: Int? = null): Boolean =
        log(UsageLogCategory.ANIME, "anime_search", searchFields(query, resultCount))

    fun logAnimeFilter(filters: Map<String, Any?>, resultCount: Int? = null): Boolean {
        val fields = LinkedHashMap<String, Any?>()
        for ((key, value) in filters) fields["filter.$key"] = value
        fields["resultCount"] = resultCount
        return log(UsageLogCategory.ANIME, "anime_filter", fields)
    }

    fun logBilibiliPvSearch(
        query: String,
        resultCount: Int? = null,
        durationMs: Long? = null,
        status: UsageLoadStatus = UsageLoadStatus.SUCCESS,
        error: Throwable? = null,
        selectedBvid: String? = null,
        selectedTitle: String? = null,
        selectedDurationSec: Int? = null,
        matchedQuery: String? = null,
        candidateCount: Int? = null,
        passedCount: Int? = null,
        rejectSummary: String? = null,
    ): Boolean {
        val fields = searchFields(query, resultCount).toMutableMap()
        fields["durationMs"] = durationMs
        fields["status"] = status.name
        fields["selectedBvid"] = selectedBvid
        fields["selectedTitle"] = selectedTitle
        fields["selectedDurationSec"] = selectedDurationSec
        fields["matchedQuery"] = matchedQuery
        fields["candidateCount"] = candidateCount
        fields["passedCount"] = passedCount
        fields["rejectSummary"] = rejectSummary
        return log(
            UsageLogCategory.BILIBILI_PV, "bilibili_pv_search", fields,
            levelFor(status, error), error
        )
    }

    fun logBilibiliPvPlayback(
        videoId: String,
        event: BilibiliPvPlaybackEvent,
        title: String? = null,
        positionMs: Long? = null,
        error: Throwable? = null
    ): Boolean = log(
        UsageLogCategory.BILIBILI_PV, "bilibili_pv_playback",
        linkedMapOf(
            "videoId" to videoId,
            "playbackEvent" to event.name,
            "title" to title,
            "positionMs" to positionMs
        ),
        if (error != null || event == BilibiliPvPlaybackEvent.ERROR) {
            UsageLogLevel.ERROR
        } else UsageLogLevel.INFO,
        error
    )

    fun logCoverLoad(
        url: String,
        durationMs: Long,
        status: UsageLoadStatus,
        animeId: String? = null,
        error: Throwable? = null
    ): Boolean = log(
        UsageLogCategory.COVER, "cover_load",
        linkedMapOf(
            "url" to url,
            "durationMs" to durationMs,
            "status" to status.name,
            "animeId" to animeId
        ),
        levelFor(status, error), error
    )

    fun logNetworkRequest(
        method: String,
        url: String,
        durationMs: Long,
        statusCode: Int? = null,
        status: UsageLoadStatus? = null,
        error: Throwable? = null
    ): Boolean {
        val resolved = status ?: when {
            error != null -> UsageLoadStatus.FAILURE
            statusCode == null -> UsageLoadStatus.START
            statusCode in 200..399 -> UsageLoadStatus.SUCCESS
            else -> UsageLoadStatus.FAILURE
        }
        return log(
            UsageLogCategory.NETWORK, "network_request",
            linkedMapOf(
                "method" to method,
                "url" to url,
                "durationMs" to durationMs,
                "statusCode" to statusCode,
                "status" to resolved.name
            ),
            levelFor(resolved, error), error
        )
    }

    fun logException(
        error: Throwable,
        message: String? = null,
        category: UsageLogCategory = UsageLogCategory.ERROR
    ): Boolean = log(
        category, "exception", mapOf("message" to message), UsageLogLevel.ERROR, error
    )

    /** 自定义事件。返回 false 表示尚未初始化或因队列已满而丢弃。 */
    fun log(
        category: UsageLogCategory,
        event: String,
        fields: Map<String, Any?> = emptyMap(),
        level: UsageLogLevel = UsageLogLevel.INFO,
        error: Throwable? = null
    ): Boolean {
        return try {
            val captured = LinkedHashMap<String, String?>()
            var chars = event.length.toLong()
            for ((key, value) in fields) {
                val text = when {
                    value == null -> null
                    UsageLogFormat.isSensitiveKey(key) -> "[REDACTED]"
                    else -> value.toString()
                }
                captured[key] = text
                chars += key.length.toLong() + (text?.length ?: 0).toLong()
                if (chars > MAX_QUEUED_CHARS) break
            }
            enqueue(category, event, captured, level, error, chars)
        } catch (e: Exception) {
            reportWriteError(e)
            false
        }
    }

    private fun enqueue(
        category: UsageLogCategory,
        event: String,
        fields: Map<String, String?>,
        level: UsageLogLevel,
        error: Throwable?,
        chars: Long
    ): Boolean {
        synchronized(lock) {
            val current = state ?: return false
            val cost = chars + if (error != null) 8192L else 0L
            if (queuedEvents >= current.config.maxQueuedEvents ||
                queuedChars + cost > MAX_QUEUED_CHARS
            ) {
                droppedEvents++
                unreportedDrops++
                return false
            }
            val entry = UsageLogEntry(
                System.currentTimeMillis(), Thread.currentThread().name,
                level, category, event, fields, error
            )
            queuedEvents++
            queuedChars += cost
            writer.execute {
                try {
                    val missing = synchronized(lock) {
                        val value = unreportedDrops
                        unreportedDrops = 0L
                        value
                    }
                    if (missing > 0L) {
                        current.requireStore().append(
                            UsageLogEntry(
                                entry.timeMillis, "UsageLogger-Writer", UsageLogLevel.WARN,
                                UsageLogCategory.APP, "logs_dropped",
                                mapOf("count" to missing.toString())
                            )
                        )
                    }
                    current.requireStore().append(entry)
                    lastWriteError = null
                } catch (e: Exception) {
                    reportWriteError(e)
                } finally {
                    synchronized(lock) {
                        queuedEvents--
                        queuedChars -= cost
                    }
                }
            }
            return true
        }
    }

    private fun searchFields(query: String, resultCount: Int?): Map<String, Any?> {
        val fields = LinkedHashMap<String, Any?>()
        if (state?.config?.recordSearchQueries != false) fields["query"] = query
        fields["queryLength"] = query.length
        fields["resultCount"] = resultCount
        return fields
    }

    private fun levelFor(status: UsageLoadStatus, error: Throwable?): UsageLogLevel =
        when {
            error != null -> UsageLogLevel.ERROR
            status == UsageLoadStatus.FAILURE -> UsageLogLevel.WARN
            else -> UsageLogLevel.INFO
        }

    /** 可选：记录未捕获异常，并将崩溃继续交给原来的处理器。 */
    fun installCrashHandler() {
        synchronized(lock) {
            if (crashHandlerInstalled) return
            crashHandlerInstalled = true
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                try {
                    val current = state
                    if (current != null) {
                        val entry = UsageLogEntry(
                            System.currentTimeMillis(), thread.name, UsageLogLevel.ERROR,
                            UsageLogCategory.ERROR, "uncaught_exception", emptyMap(), error
                        )
                        if (Thread.currentThread() === writerThread) {
                            current.requireStore().append(entry)
                        } else {
                            val latch = CountDownLatch(1)
                            synchronized(lock) {
                                writer.execute {
                                    try {
                                        current.requireStore().append(entry)
                                    } catch (_ignored: Throwable) {
                                        // 崩溃处理中不再抛出新的异常。
                                    } finally {
                                        latch.countDown()
                                    }
                                }
                            }
                            latch.await(1500L, TimeUnit.MILLISECONDS)
                        }
                    }
                } catch (ignored: Throwable) {
                    // 保留系统原有崩溃处理流程。
                } finally {
                    if (previous != null) {
                        previous.uncaughtException(thread, error)
                    } else {
                        android.os.Process.killProcess(android.os.Process.myPid())
                        kotlin.system.exitProcess(10)
                    }
                }
            }
        }
    }

    /** 以下回调均在主线程执行。 */
    fun getStats(callback: (Result<UsageLogStats>) -> Unit) {
        submit(callback) { current -> currentStats(current) }
    }

    fun clearLogs(callback: (Result<Unit>) -> Unit = {}) {
        submit(callback) { current ->
            var failure: Exception? = null
            try {
                current.requireStore().clear()
            } catch (e: Exception) {
                failure = e
            }
            try {
                val dir = current.exportDir()
                for (file in listExportFiles(dir)) {
                    val active = synchronized(current.exportLock) {
                        current.activeExports.contains(file.absolutePath)
                    }
                    if (!active) deleteExport(current, file)
                }
            } catch (e: Exception) {
                if (failure == null) failure = e else failure.addSuppressed(e)
            }
            synchronized(lock) {
                droppedEvents = 0L
                unreportedDrops = 0L
            }
            if (failure != null) throw failure
            lastWriteError = null
        }
    }

    /** 作为队列屏障，表示此前入队的日志已处理完毕。 */
    fun flush(callback: (Result<Unit>) -> Unit = {}) {
        submit(callback) { current ->
            current.requireStore().maintain()
            val error = lastWriteError
            if (error != null) throw IOException(error)
        }
    }

    fun defaultFileName(asText: Boolean = false): String =
        "feiyuefanlu-usage-" + UsageLogFormat.fileTimestamp(System.currentTimeMillis()) +
            (if (asText) ".txt" else ".log")

    /** 异步合并导出到调用方指定的文件，回调在主线程执行。 */
    fun exportLogs(destination: File, callback: (Result<File>) -> Unit) {
        submit(callback) { current ->
            writeDestination(current, destination)
        }
    }

    /** 阻塞接口，仅限后台线程。成功或失败后均不关闭调用方的 output。 */
    fun writeMergedLogs(output: OutputStream) {
        val current = requireState()
        val snapshot = blocking { it -> createSnapshot(it, shared = false) }
        try {
            FileInputStream(snapshot).use { input -> input.copyTo(output) }
            output.flush()
        } finally {
            releaseSnapshot(current, snapshot)
        }
    }

    /** 阻塞接口，仅限后台线程。返回原子替换后的导出文件。 */
    fun exportToFile(destination: File): File = blocking { current ->
        writeDestination(current, destination)
    }

    /** 阻塞接口，仅限后台线程。调用方必须关闭返回的流，关闭时删除临时快照。 */
    fun openMergedStream(): InputStream {
        val current = requireState()
        val snapshot = blocking { createSnapshot(it, shared = false) }
        try {
            return SnapshotInputStream(snapshot) { releaseSnapshot(current, snapshot) }
        } catch (e: Exception) {
            releaseSnapshot(current, snapshot)
            throw e
        }
    }

    private class SnapshotInputStream(
        file: File,
        private val onClose: () -> Unit
    ) : FilterInputStream(FileInputStream(file)) {
        private val closed = AtomicBoolean(false)

        override fun close() {
            if (closed.compareAndSet(false, true)) {
                try {
                    super.close()
                } finally {
                    onClose()
                }
            }
        }
    }

    private fun writeDestination(current: State, destination: File): File {
        val target = destination.canonicalFile
        val logDir = File(current.context.filesDir, "logs").canonicalFile
        if (target.parentFile == logDir) {
            throw IOException("不能将导出文件写入原始日志目录")
        }
        val parent = target.parentFile ?: throw IOException("导出路径无效")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("无法创建导出目录")
        }
        val temp = File.createTempFile("usage-export-", ".tmp", parent)
        try {
            FileOutputStream(temp).use { output ->
                current.requireStore().exportTo(output, exportMetadata(current))
            }
            if (!temp.renameTo(target)) throw IOException("无法保存导出文件")
            return target
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun exportMetadata(current: State): List<Pair<String, String>> {
        val drops = synchronized(lock) { droppedEvents }
        return current.metadata() + listOf(
            "droppedEvents" to drops.toString(),
            "lastWriteError" to (lastWriteError ?: "none")
        )
    }

    private fun currentStats(current: State): UsageLogStats {
        val stats = current.requireStore().stats()
        return stats.copy(
            droppedEvents = synchronized(lock) { droppedEvents },
            lastWriteError = lastWriteError
        )
    }

    internal fun createExportSnapshot(shared: Boolean, callback: (File?, Exception?) -> Unit) {
        val current = state
        if (current == null) {
            mainHandler.post { callback(null, IllegalStateException("UsageLogger 尚未初始化")) }
            return
        }
        synchronized(lock) {
            writer.execute {
                try {
                    val file = createSnapshot(current, shared)
                    callback(file, null)
                } catch (e: Exception) {
                    callback(null, e)
                }
            }
        }
    }

    internal fun releaseExportSnapshot(file: File) {
        val current = state ?: return
        releaseSnapshot(current, file)
    }

    private fun createSnapshot(current: State, shared: Boolean): File {
        cleanupExports(current, reservingShare = shared)
        val dir = current.exportDir()
        val file = if (shared) {
            // 每个分享文件使用独立子目录，保留清晰的默认文件名。
            val folder = File(dir, "share-" + UUID.randomUUID().toString())
            if (!folder.mkdir()) throw IOException("无法创建分享目录")
            File(folder, defaultFileName())
        } else {
            File(dir, "snapshot-" + UUID.randomUUID().toString() + ".tmp")
        }
        try {
            FileOutputStream(file).use { output ->
                current.requireStore().exportTo(output, exportMetadata(current))
            }
            file.setLastModified(System.currentTimeMillis())
            if (!shared) {
                synchronized(current.exportLock) {
                    current.activeExports.add(file.absolutePath)
                }
            }
            return file
        } catch (e: Exception) {
            file.delete()
            if (shared) file.parentFile?.delete()
            throw e
        }
    }

    private fun releaseSnapshot(current: State, file: File) {
        synchronized(current.exportLock) {
            if (file.exists() && !file.delete()) {
                Log.w(TAG, "无法删除临时导出文件")
            }
            current.activeExports.remove(file.absolutePath)
        }
    }

    private fun listExportFiles(dir: File): List<File> {
        val result = ArrayList<File>()
        val children = dir.listFiles() ?: throw IOException("无法读取导出缓存目录")
        for (child in children) {
            when {
                child.isFile && child.name.startsWith("snapshot-") &&
                    child.name.endsWith(".tmp") -> result.add(child)
                child.isDirectory && child.name.startsWith("share-") -> {
                    val files = child.listFiles() ?: throw IOException("无法读取分享目录")
                    result.addAll(files.filter { it.isFile })
                    if (files.isEmpty()) child.delete()
                }
            }
        }
        return result
    }

    private fun cleanupExports(current: State, reservingShare: Boolean) {
        val dir = current.exportDir()
        val now = System.currentTimeMillis()
        val shared = ArrayList<File>()
        for (file in listExportFiles(dir)) {
            if (file.name.startsWith("snapshot-") && file.parentFile == dir) {
                val active = synchronized(current.exportLock) {
                    current.activeExports.contains(file.absolutePath)
                }
                if (!active) deleteExport(current, file)
            } else if (now - file.lastModified() > SHARE_TTL_MS) {
                deleteExport(current, file)
            } else {
                shared.add(file)
            }
        }
        shared.sortByDescending { it.lastModified() }
        val keep = if (reservingShare) MAX_SHARED_FILES - 1 else MAX_SHARED_FILES
        for (file in shared.drop(keep)) deleteExport(current, file)
    }

    private fun deleteExport(current: State, file: File) {
        val parent = file.parentFile
        val shared = parent != null && parent.name.startsWith("share-")
        if (shared) {
            try {
                val uri: Uri = FileProvider.getUriForFile(current.context, current.authority(), file)
                current.context.revokeUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
                // FileProvider 尚未配置时，仍允许清空本地日志。
                Log.d(TAG, "无法撤销分享授权：" + e.javaClass.simpleName)
            }
        }
        if (file.exists() && !file.delete()) {
            throw IOException("无法删除导出缓存：" + file.name)
        }
        if (shared) parent?.delete()
    }

    internal fun discardSharedFile(file: File) {
        val current = state ?: return
        synchronized(lock) {
            writer.execute {
                try {
                    deleteExport(current, file)
                } catch (e: Exception) {
                    Log.w(TAG, "清理分享文件失败", e)
                }
            }
        }
    }

    private fun <T> submit(callback: (Result<T>) -> Unit, block: (State) -> T) {
        synchronized(lock) {
            val current = state
            if (current == null) {
                mainHandler.post {
                    callback(Result.failure(IllegalStateException("UsageLogger 尚未初始化")))
                }
                return
            }
            writer.execute {
                val result = try {
                    Result.success(block(current))
                } catch (e: Exception) {
                    Result.failure(e)
                }
                mainHandler.post { callback(result) }
            }
        }
    }

    private fun <T> blocking(block: (State) -> T): T {
        check(Looper.myLooper() != Looper.getMainLooper()) {
            "请勿在主线程同步读写日志，请使用异步接口"
        }
        val current = requireState()
        if (Thread.currentThread() === writerThread) return block(current)

        val gate = Any()
        var completed = false
        val latch = CountDownLatch(1)
        var result: Result<T>? = null
        synchronized(lock) {
            writer.execute {
                val produced = try {
                    Result.success(block(current))
                } catch (e: Exception) {
                    Result.failure(e)
                }
                synchronized(gate) {
                    if (completed) {
                        // 调用方已中断；回收无人接收的临时快照。
                        val value = produced.getOrNull()
                        if (value is File && value.parentFile?.name == "usage_log_exports" &&
                            value.name.startsWith("snapshot-")
                        ) {
                            releaseSnapshot(current, value)
                        }
                    } else {
                        result = produced
                        completed = true
                    }
                }
                latch.countDown()
            }
        }
        try {
            latch.await()
        } catch (e: InterruptedException) {
            synchronized(gate) {
                if (completed) {
                    val value = result?.getOrNull()
                    if (value is File && value.parentFile?.name == "usage_log_exports" &&
                        value.name.startsWith("snapshot-")
                    ) {
                        releaseSnapshot(current, value)
                    }
                }
                completed = true
            }
            Thread.currentThread().interrupt()
            throw IOException("日志操作被中断", e)
        }
        return result!!.getOrThrow()
    }

    private fun requireState(): State =
        state ?: throw IllegalStateException("UsageLogger 尚未初始化")

    private fun reportWriteError(e: Exception) {
        val message = try {
            UsageLogFormat.redact(e.javaClass.simpleName + ": " + (e.message ?: ""))
        } catch (ignored: Exception) {
            e.javaClass.simpleName
        }
        lastWriteError = message
        // 不将原始日志内容输出到 Logcat。
        Log.w(TAG, "日志操作失败：" + e.javaClass.simpleName)
    }

    @Suppress("DEPRECATION")
    private fun collectMetadata(context: Context): List<Pair<String, String>> {
        var name = "unknown"
        var code = "unknown"
        try {
            val pm = context.packageManager
            val info: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                pm.getPackageInfo(context.packageName, 0)
            }
            name = info.versionName ?: "unknown"
            code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toString()
            } else {
                info.versionCode.toString()
            }
        } catch (e: Exception) {
            Log.w(TAG, "无法读取应用版本信息")
        }
        val abi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Build.SUPPORTED_ABIS.joinToString(",")
        } else {
            Build.CPU_ABI ?: "unknown"
        }
        return listOf(
            "packageName" to context.packageName,
            "versionName" to name,
            "versionCode" to code,
            "brand" to (Build.BRAND ?: "unknown"),
            "model" to (Build.MODEL ?: "unknown"),
            "androidVersion" to (Build.VERSION.RELEASE ?: "unknown"),
            "sdkInt" to Build.VERSION.SDK_INT.toString(),
            "abi" to abi
        )
    }
}
