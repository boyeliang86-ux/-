package com.scarletia.feiyuefanlu.usagelog

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Locale

internal data class UsageLogEntry(
    val timeMillis: Long,
    val threadName: String,
    val level: UsageLogLevel,
    val category: UsageLogCategory,
    val event: String,
    val fields: Map<String, String?>,
    val error: Throwable? = null
)

/** 仅由 UsageLogger 的单一后台线程访问。 */
internal class UsageLogStore(
    private val dir: File,
    private val config: UsageLogConfig,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private data class LogFile(
        val file: File,
        val sequence: Long,
        var bytes: Long,
        var count: Long,
        var oldest: Long,
        var needsNewline: Boolean = false,
        var day: String = ""
    )

    private val files = ArrayList<LogFile>()
    private val parser = UsageLogFormat.TimestampParser()
    private var nextSequence = 1L
    private var loaded = false
    private var lastCleanup = 0L

    private val filePattern = Regex("""usage-([0-9]{12})\.log""")
    private val tempPattern = Regex("""usage-[0-9]{12}\.log\.tmp""")

    private fun ensureLoaded() {
        if (loaded) return
        ensureDirectory()
        files.clear()
        val children = dir.listFiles() ?: throw IOException("无法读取日志目录")
        var maxSequence = 0L
        for (child in children) {
            if (!child.isFile) continue
            if (tempPattern.matches(child.name)) {
                delete(child)
                continue
            }
            val match = filePattern.matchEntire(child.name) ?: continue
            val sequence = match.groupValues[1].toLong()
            maxSequence = maxOf(maxSequence, sequence)
            files.add(inspect(child, sequence))
        }
        files.sortBy { it.sequence }
        nextSequence = maxOf(nextSequence, maxSequence + 1L)
        loaded = true
        try {
            cleanup(force = true)
        } catch (e: Exception) {
            loaded = false
            throw e
        }
    }

    private fun ensureDirectory() {
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) {
            throw IOException("无法创建日志目录")
        }
    }

    private fun inspect(file: File, sequence: Long): LogFile {
        var count = 0L
        var oldest = Long.MAX_VALUE
        var lastDay = ""
        forEachLine(file) { line ->
            count++
            lastDay = line.take(10)
            val time = parser.parse(line) ?: file.lastModified()
            if (time < oldest) oldest = time
        }
        var needsNewline = false
        if (file.length() > 0L) {
            java.io.RandomAccessFile(file, "r").use { raf ->
                raf.seek(raf.length() - 1L)
                needsNewline = raf.read() != '\n'.code
            }
        }
        return LogFile(file, sequence, file.length(), count, oldest, needsNewline, lastDay)
    }

    fun append(entry: UsageLogEntry) {
        try {
            ensureLoaded()
            cleanup(force = false)
            for (line in encode(entry)) appendLine(line, entry.timeMillis)
        } catch (e: Exception) {
            // 下次操作重新扫描，避免部分写入导致统计或文件边界错误。
            loaded = false
            throw e
        }
    }

    private fun encode(entry: UsageLogEntry): List<String> {
        val prefix = UsageLogFormat.timestamp(entry.timeMillis) +
            " | thread=\"" + safeLabel(entry.threadName, 80) + "\"" +
            " | " + entry.level.name +
            " | " + entry.category.name +
            " | event=\"" + safeLabel(entry.event, 100) + "\" | "
        val fields = LinkedHashMap<String, String?>()
        for ((key, value) in entry.fields) {
            val cleanKey = UsageLogFormat.limited(UsageLogFormat.redact(key), 100)
            fields[cleanKey] = when {
                value == null -> null
                UsageLogFormat.isSensitiveKey(key) -> "[REDACTED]"
                else -> UsageLogFormat.redact(value)
            }
        }
        entry.error?.let { error ->
            fields["exception"] = error.javaClass.name
            fields["stackTrace"] = try {
                UsageLogFormat.redact(UsageLogFormat.stackTrace(error))
            } catch (e: Exception) {
                error.javaClass.name
            }
        }
        val body = fields.entries.joinToString(", ", prefix = "{", postfix = "}") { field ->
            val value = field.value
            "\"" + UsageLogFormat.escape(field.key) + "\":" +
                if (value == null) "null" else "\"" + UsageLogFormat.escape(value) + "\""
        }
        val line = prefix + body + "\n"
        if (line.toByteArray(Charsets.UTF_8).size <= config.maxFileBytes) return listOf(line)

        // 超长异常堆栈拆成多条连续记录，保留全部内容。
        val combined = fields.entries.joinToString("\n") { field ->
            UsageLogFormat.escape(field.key) + "=" + (field.value ?: "null")
        }
        val prefixBytes = prefix.toByteArray(Charsets.UTF_8).size
        // 每个字符转义后最多 6 字节；预留分片字段空间。
        val chunkSize = ((config.maxFileBytes - prefixBytes - 256) / 6).coerceAtLeast(1)
        val chunks = ArrayList<String>()
        var start = 0
        while (start < combined.length) {
            var end = minOf(combined.length, start + chunkSize)
            if (end < combined.length && end > start + 1 &&
                Character.isHighSurrogate(combined[end - 1])
            ) {
                end--
            }
            chunks.add(combined.substring(start, end))
            start = end
        }
        return chunks.mapIndexed { index, chunk ->
            prefix + "{\"part\":\"" + (index + 1) + "/" + chunks.size +
                "\",\"data\":\"" + UsageLogFormat.escape(chunk) + "\"}\n"
        }
    }

    private fun safeLabel(value: String, max: Int): String =
        UsageLogFormat.escape(UsageLogFormat.limited(UsageLogFormat.redact(value), max))

    private fun appendLine(line: String, time: Long) {
        val bytes = line.toByteArray(Charsets.UTF_8)
        if (bytes.size > config.maxFileBytes) throw IOException("单条日志超过文件大小上限")
        val day = line.substring(0, 10)
        var current = files.lastOrNull()
        if (current == null || current.needsNewline || current.day != day ||
            current.bytes + bytes.size > config.maxFileBytes
        ) {
            current = createFile(day)
        }
        var total = files.sumOf { it.bytes }
        while (total + bytes.size > config.maxTotalBytes) {
            val oldest = files.firstOrNull() ?: throw IOException("日志容量不足")
            total -= oldest.bytes
            deleteLog(oldest)
            if (oldest === current) current = createFile(day)
        }
        val target = current ?: throw IOException("无法创建日志文件")
        FileOutputStream(target.file, true).use { output -> output.write(bytes) }
        target.bytes += bytes.size
        target.count++
        target.oldest = minOf(target.oldest, time)
        target.day = day
    }

    private fun createFile(day: String): LogFile {
        ensureDirectory()
        var file: File
        var sequence: Long
        do {
            sequence = nextSequence++
            if (sequence > 999_999_999_999L) throw IOException("日志文件序号已耗尽")
            file = File(dir, String.format(Locale.US, "usage-%012d.log", sequence))
        } while (file.exists())
        if (!file.createNewFile()) throw IOException("无法创建日志文件")
        val item = LogFile(file, sequence, 0L, 0L, Long.MAX_VALUE, day = day)
        files.add(item)
        return item
    }

    fun maintain() {
        try {
            ensureLoaded()
            cleanup(force = false)
        } catch (e: Exception) {
            loaded = false
            throw e
        }
    }

    private fun cleanup(force: Boolean) {
        val now = clock()
        if (!force && now >= lastCleanup && now - lastCleanup < 60_000L) return
        val cutoff = now - config.retentionDays.toLong() * 24L * 60L * 60L * 1000L
        for (item in files.toList()) {
            if (item.count == 0L && item.bytes == 0L) {
                deleteLog(item)
                continue
            }
            if (item.oldest < cutoff || item.bytes > config.maxFileBytes) {
                pruneFile(item, cutoff)
            }
        }
        enforceTotalLimit()
        lastCleanup = now
    }

    private fun pruneFile(item: LogFile, cutoff: Long) {
        val modified = item.file.lastModified()
        // 配置变更使旧文件超过新的单文件上限时，删除该旧文件，保证硬性上限。
        if (item.bytes > config.maxFileBytes) {
            deleteLog(item)
            return
        }
        val retained = ArrayList<String>()
        var oldest = Long.MAX_VALUE
        var removed = false
        forEachLine(item.file) { line ->
            val time = parser.parse(line) ?: modified
            if (time < cutoff) {
                removed = true
            } else {
                retained.add(line)
                oldest = minOf(oldest, time)
            }
        }
        if (!removed) {
            item.oldest = oldest
            return
        }
        if (retained.isEmpty()) {
            deleteLog(item)
            return
        }
        val temp = File(dir, item.file.name + ".tmp")
        try {
            FileOutputStream(temp).use { raw ->
                val output = BufferedOutputStream(raw)
                for (line in retained) {
                    output.write((line + "\n").toByteArray(Charsets.UTF_8))
                }
                output.flush()
            }
            replace(temp, item.file)
            item.file.setLastModified(modified)
            item.bytes = item.file.length()
            item.count = retained.size.toLong()
            item.oldest = oldest
            item.needsNewline = false
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun replace(temp: File, target: File) {
        // Android/Linux 上 rename 会原子替换同一文件系统中的目标文件。
        if (!temp.renameTo(target)) throw IOException("无法替换日志文件")
    }

    private fun enforceTotalLimit() {
        var total = files.sumOf { it.bytes }
        while (total > config.maxTotalBytes && files.isNotEmpty()) {
            val oldest = files.first()
            total -= oldest.bytes
            deleteLog(oldest)
        }
    }

    fun stats(): UsageLogStats {
        ensureLoaded()
        cleanup(force = true)
        return UsageLogStats(
            fileCount = files.size,
            logCount = files.sumOf { it.count },
            totalBytes = files.sumOf { it.bytes }
        )
    }

    fun clear() {
        ensureLoaded()
        var failure: IOException? = null
        for (item in files.toList()) {
            try {
                deleteLog(item)
            } catch (e: IOException) {
                if (failure == null) failure = e else failure.addSuppressed(e)
            }
        }
        // 清理本模块的临时文件，不触碰其他文件。
        dir.listFiles()?.forEach { file ->
            if (file.isFile && tempPattern.matches(file.name)) {
                try {
                    delete(file)
                } catch (e: IOException) {
                    if (failure == null) failure = e else failure.addSuppressed(e)
                }
            }
        }
        failure?.let { throw it }
    }

    fun exportTo(output: OutputStream, metadata: List<Pair<String, String>>) {
        ensureLoaded()
        cleanup(force = true)
        val writer = output.bufferedWriter(Charsets.UTF_8)
        val count = files.sumOf { it.count }
        writer.write("# ===== feiyuefanlu usage log =====\n")
        writer.write("# exportedAt: " + UsageLogFormat.timestamp(clock()) + "\n")
        for ((key, value) in metadata) {
            val safe = if (UsageLogFormat.isSensitiveKey(key)) "[REDACTED]" else UsageLogFormat.redact(value)
            writer.write("# " + UsageLogFormat.escape(key) + ": " + UsageLogFormat.escape(safe) + "\n")
        }
        writer.write("# logCount: " + count + "\n")
        writer.write("# ===== begin =====\n")
        // 文件序号和行序号代表实际记录顺序，跨时区或设备改时也不会丢失顺序。
        for (item in files) {
            forEachLine(item.file) { line ->
                writer.write(UsageLogFormat.sanitizeStoredLine(line))
                writer.write("\n")
            }
        }
        writer.flush()
        // 不关闭调用方传入的输出流。
    }

    private fun deleteLog(item: LogFile) {
        delete(item.file)
        files.remove(item)
    }

    private fun delete(file: File) {
        if (file.exists() && !file.delete()) {
            throw IOException("无法删除文件：" + file.name)
        }
    }

    private inline fun forEachLine(file: File, action: (String) -> Unit) {
        file.bufferedReader(Charsets.UTF_8).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                action(line)
            }
        }
    }
}
