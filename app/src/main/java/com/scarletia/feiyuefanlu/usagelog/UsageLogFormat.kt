package com.scarletia.feiyuefanlu.usagelog

import java.io.PrintWriter
import java.io.StringWriter
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

enum class UsageLogLevel { DEBUG, INFO, WARN, ERROR }

enum class UsageLogCategory {
    APP, NAVIGATION, ANIME, BILIBILI_PV, COVER, NETWORK, ERROR
}

data class UsageLogConfig(
    val maxFileBytes: Int = 512 * 1024,
    val retentionDays: Int = 7,
    val maxTotalBytes: Long = 5L * 1024 * 1024,
    val maxQueuedEvents: Int = 1024,
    /** 是否记录搜索关键词；设为 false 时仅记录关键词长度。 */
    val recordSearchQueries: Boolean = true
) {
    init {
        require(maxFileBytes >= 8 * 1024) { "单个日志文件上限不能小于 8KB" }
        require(retentionDays in 1..3650) { "保留天数必须在 1 到 3650 之间" }
        require(maxTotalBytes >= maxFileBytes.toLong()) { "总容量上限不能小于单文件上限" }
        require(maxQueuedEvents > 0) { "队列长度必须大于 0" }
    }
}

data class UsageLogStats(
    val fileCount: Int = 0,
    val logCount: Long = 0,
    val totalBytes: Long = 0,
    val droppedEvents: Long = 0,
    val lastWriteError: String? = null
) {
    val formattedSize: String
        get() = UsageLogFormat.formatBytes(totalBytes)
}

object UsageLogFormat {
    private const val MASK = "[REDACTED]"
    private const val HEX = "0123456789abcdef"

    private val sensitiveKey = Regex(
        "password|passwd|pwd|token|authorization|cookie|secret|session|sessdata|bili_jct|" +
            "api[_-]?key|signature|credential|private[_-]?key|access[_-]?key",
        RegexOption.IGNORE_CASE
    )
    private val url = Regex("""https?://[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)
    private val header = Regex(
        """\b(authorization|proxy-authorization|set-cookie|cookie)\b[ \t]*[:=][ \t]*[^\r\n]+""",
        RegexOption.IGNORE_CASE
    )
    private val bearer = Regex(
        """\b(Bearer|Basic)\s+[A-Za-z0-9._~+/=-]+""",
        RegexOption.IGNORE_CASE
    )
    private val pair = Regex(
        """(["']?)(?<![A-Za-z0-9_.-])([A-Za-z0-9_.-]+)\1([ \t]*[:=][ \t]*)("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|\[REDACTED\]|[^\s,;&}\]]+)"""
    )
    private val email = Regex("""(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val phone = Regex("""(?<![0-9])1[3-9][0-9]{9}(?![0-9])""")

    internal fun isSensitiveKey(key: String): Boolean =
        sensitiveKey.containsMatchIn(key) || key.equals("key", ignoreCase = true)

    /** 对常见凭据、URL 参数、邮箱和中国大陆手机号进行脱敏。 */
    fun redact(input: String): String {
        if (input.isEmpty()) return input
        var text = url.replace(input) { redactUrl(it.value) }
        text = header.replace(text) { m -> m.groupValues[1] + "=" + MASK }
        text = bearer.replace(text) { m -> m.groupValues[1] + " " + MASK }
        text = pair.replace(text) { m ->
            val key = m.groupValues[2]
            if (isSensitiveKey(key)) {
                m.groupValues[1] + key + m.groupValues[1] + m.groupValues[3] + MASK
            } else {
                m.value
            }
        }
        text = email.replace(text, "[EMAIL]")
        text = phone.replace(text) { m -> m.value.substring(0, 3) + "****" + m.value.substring(7) }
        return text
    }

    /** 保留协议、主机、路径和公开查询参数；仅隐藏敏感参数值、用户信息和片段。 */
    fun redactUrl(input: String): String {
        val schemeEnd = input.indexOf("://")
        if (schemeEnd < 0) return input
        val start = schemeEnd + 3
        var authorityEnd = input.length
        for (i in start until input.length) {
            val c = input[i]
            if (c == '/' || c == '?' || c == '#') {
                authorityEnd = i
                break
            }
        }
        val authority = input.substring(start, authorityEnd)
        val safeAuthority = authority.substring(authority.lastIndexOf('@') + 1)
        val rest = input.substring(authorityEnd)
        val hash = rest.indexOf('#')
        val withoutFragment = if (hash >= 0) rest.substring(0, hash) else rest
        val question = withoutFragment.indexOf('?')
        val path = if (question >= 0) withoutFragment.substring(0, question) else withoutFragment
        val sb = StringBuilder(input.substring(0, start)).append(safeAuthority).append(path)
        if (question >= 0) {
            sb.append('?')
            val query = withoutFragment.substring(question + 1)
            sb.append(
                query.split('&').joinToString("&") { part ->
                    if (part.isEmpty()) "" else {
                        val key = part.substringBefore('=')
                        when {
                            !part.contains('=') -> MASK
                            isSensitiveKey(key) -> key + "=" + MASK
                            else -> part
                        }
                    }
                }
            )
        }
        if (hash >= 0) sb.append('#').append(MASK)
        return sb.toString()
    }

    /** 将任意文本转换为可逆的单行文本内容（不包含外层引号）。 */
    fun escape(input: String): String {
        val sb = StringBuilder(input.length)
        for (c in input) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (c.code < 0x20 || c.code in 0x7f..0x9f || c == '\u2028' || c == '\u2029') {
                        sb.append("\\u")
                        for (shift in intArrayOf(12, 8, 4, 0)) {
                            sb.append(HEX[(c.code shr shift) and 0xf])
                        }
                    } else {
                        sb.append(c)
                    }
                }
            }
        }
        return sb.toString()
    }

    internal fun unescape(input: String): String {
        if (input.indexOf('\\') < 0) return input
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i++]
            if (c != '\\' || i >= input.length) {
                sb.append(c)
                continue
            }
            when (val next = input[i++]) {
                '\\' -> sb.append('\\')
                '"' -> sb.append('"')
                'n' -> sb.append('\n')
                'r' -> sb.append('\r')
                't' -> sb.append('\t')
                'u' -> {
                    val decoded = if (i + 4 <= input.length) {
                        input.substring(i, i + 4).toIntOrNull(16)
                    } else null
                    if (decoded != null) {
                        sb.append(decoded.toChar())
                        i += 4
                    } else {
                        sb.append("\\u")
                    }
                }
                else -> sb.append('\\').append(next)
            }
        }
        return sb.toString()
    }

    fun timestamp(timeMillis: Long, zone: TimeZone = TimeZone.getDefault()): String {
        val formatter = utcFormatter()
        formatter.timeZone = zone
        return formatter.format(Date(timeMillis)) + offset(timeMillis, zone)
    }

    internal fun fileTimestamp(timeMillis: Long): String {
        val formatter = utcFormatter("yyyyMMdd-HHmmss")
        formatter.timeZone = TimeZone.getDefault()
        return formatter.format(Date(timeMillis))
    }

    internal fun offset(timeMillis: Long, zone: TimeZone = TimeZone.getDefault()): String {
        val totalSeconds = zone.getOffset(timeMillis) / 1000
        val sign = if (totalSeconds < 0) '-' else '+'
        val absolute = if (totalSeconds < 0) -totalSeconds else totalSeconds
        val hours = absolute / 3600
        val minutes = (absolute % 3600) / 60
        return "" + sign + two(hours) + ":" + two(minutes)
    }

    private fun two(n: Int): String = if (n < 10) "0$n" else n.toString()

    private fun utcFormatter(pattern: String = "yyyy-MM-dd'T'HH:mm:ss.SSS"): SimpleDateFormat {
        val utc = TimeZone.getTimeZone("UTC")
        val calendar = GregorianCalendar(utc, Locale.US)
        return SimpleDateFormat(pattern, Locale.US).apply {
            this.calendar = calendar
            timeZone = utc
            isLenient = false
        }
    }

    internal class TimestampParser {
        private val formatter = utcFormatter()

        fun parse(line: String): Long? {
            if (line.length < 29) return null
            val sign = line[23]
            if ((sign != '+' && sign != '-') || line[26] != ':') return null
            val hours = line.substring(24, 26).toIntOrNull() ?: return null
            val minutes = line.substring(27, 29).toIntOrNull() ?: return null
            val position = ParsePosition(0)
            val date = formatter.parse(line.substring(0, 23), position) ?: return null
            if (position.index != 23) return null
            val delta = (hours * 60L + minutes) * 60_000L
            return if (sign == '+') date.time - delta else date.time + delta
        }
    }

    fun formatBytes(bytes: Long): String {
        val value = bytes.coerceAtLeast(0L)
        return when {
            value < 1024L -> "$value B"
            value < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", value / 1024.0)
            value < 1024L * 1024L * 1024L ->
                String.format(Locale.US, "%.2f MB", value / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", value / (1024.0 * 1024.0 * 1024.0))
        }
    }

    internal fun stackTrace(error: Throwable): String {
        val writer = StringWriter()
        PrintWriter(writer).use { printer ->
            error.printStackTrace(printer)
            printer.flush()
        }
        return writer.toString()
    }

    internal fun limited(value: String, max: Int): String {
        if (value.length <= max) return value
        var end = max
        if (end > 0 && Character.isHighSurrogate(value[end - 1])) end--
        return value.substring(0, end)
    }

    /** 导出时再次解码、脱敏并编码，避免重复转义。 */
    internal fun sanitizeStoredLine(line: String): String {
        val sb = StringBuilder(line.length)
        var i = 0
        // 结构化日志的所有可变字段都以双引号包裹；逐个处理引号字段。
        while (i < line.length) {
            val c = line[i]
            if (c != '"') {
                sb.append(escapeOutsideQuotes(c))
                i++
                continue
            }
            val start = i + 1
            var end = start
            while (end < line.length) {
                if (line[end] == '\\' && end + 1 < line.length) {
                    end += 2
                } else if (line[end] == '"') {
                    break
                } else {
                    end++
                }
            }
            if (end >= line.length) {
                sb.append(escape(redact(line.substring(i))))
                break
            }
            val decoded = unescape(line.substring(start, end))
            sb.append('"').append(escape(redact(decoded))).append('"')
            i = end + 1
        }
        return sb.toString()
    }

    private fun escapeOutsideQuotes(c: Char): String =
        if (c.code < 0x20 || c.code in 0x7f..0x9f || c == '\u2028' || c == '\u2029') {
            escape(c.toString())
        } else {
            c.toString()
        }
}
