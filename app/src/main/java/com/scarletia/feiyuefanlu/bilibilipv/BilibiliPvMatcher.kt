package com.scarletia.feiyuefanlu.bilibilipv

import java.text.Normalizer
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.round

/**
 * PV 匹配与打分。季度和分部是独立的硬门槛。
 */
object BilibiliPvMatcher {
    const val ACCEPT_SCORE = 55.0
    const val GOOD_SCORE = 75.0

    private val TAG_REGEX = Regex("<[^>]+>")
    private val WS_REGEX = Regex("\\s+")
    private val CN_NUM = mapOf("一" to 1, "二" to 2, "三" to 3, "四" to 4, "五" to 5, "六" to 6, "七" to 7, "八" to 8, "九" to 9, "十" to 10)
    private val ROMAN = mapOf("Ⅱ" to 2, "Ⅲ" to 3, "Ⅳ" to 4, "II" to 2, "III" to 3, "IV" to 4)

    private val SEASON_PATTERNS = listOf(
        Regex("第\\s*([0-9]+|[一二三四五六七八九十])\\s*[季期]", RegexOption.IGNORE_CASE),
        Regex("season\\s*([0-9]+)", RegexOption.IGNORE_CASE),
        Regex("([0-9]+)\\s*(?:st|nd|rd|th)\\s*season", RegexOption.IGNORE_CASE),
        Regex("\\bs([2-9])\\b", RegexOption.IGNORE_CASE),
    )
    private val ROMAN_TAIL = Regex("(?:^|\\s)(II|III|IV|Ⅱ|Ⅲ|Ⅳ)\\s*$")

    private val HARD_NEG = listOf(
        "解说", "吐槽", "盘点", "导视", "杂谈", "测评", "赏析", "reaction", "鬼畜", "手书", "翻唱", "混剪", "二创",
        "科普", "一口气", "全集", "全12话", "完整版", "未删减", "有声小说", "广播剧", "猫meme", "mad", "amv", "解析",
        "直播", "录播", "影评", "速看", "剧情解析", "细节",
    )
    private val SOFT_NEG = listOf("推荐" to -15, "反应" to -20, "前瞻" to -6, "资讯" to -6, "情报" to -4)
    private val EPISODE_PREVIEW = Regex("第\\s*[0-9]+\\s*[话話集回]|次回予告|最终回预告|最终话预告|先行カット|先行片段")
    private val CHARACTER_PV = Regex("角色pv|角色介绍|キャラクターpv|character pv|角色曲|角色歌")
    private val OPED = Regex("(^|[^a-z])(nc)?(op|ed)[0-9]*([^a-z]|$)|片头曲|片尾曲|主题曲mv|music video|ノンクレジット")
    private val STRONG_PV = listOf(
        "正式pv" to 22, "本pv" to 22, "メインpv" to 22, "主pv" to 20, "正式预告" to 20, "main trailer" to 20,
        "先导pv" to 16, "先导预告" to 16, "ティザーpv" to 16, "超先导" to 12, "teaser" to 12, "pv2" to 14, "pv3" to 12,
        "第2弹pv" to 14, "第3弹pv" to 12, "第二弹" to 12, "第三弹" to 10, "pv第2弹" to 14, "pv第1弹" to 16, "pv1" to 16,
        "主宣传" to 14, "宣传pv" to 12, "预告pv" to 14, "动画pv" to 10, "pv" to 12, "trailer" to 10, "预告" to 8, "特报" to 8,
        "cm" to 5,
    )
    private val ANNOUNCE = listOf("制作决定", "决定制作", "动画化决定", "动画化", "制作決定", "決定制作")
    private val OFFICIAL_AUTHORS = listOf(
        "哔哩哔哩番剧", "哔哩哔哩动画", "bilibili番剧", "木棉花", "羚邦", "ani-one", "anione", "muse asia", "muse木棉花",
        "aniplex", "official", "toho", "mappa", "京都动画", "ufotable", "netflix", "mygo_avemuji", "bangdream",
        "avemuji", "动画官方", "anime_official",
    )
    private val OFFICIAL_AUTHOR_SUFFIX = Regex("(官方|公式|official)$")
    private val TRUSTED_REUPLOAD = listOf("mce", "字幕组", "空灵雨迹", "番库计划", "天使动漫", "tsdm", "悠哈", "诸神", "喵萌")
    private val OFFICIAL_TITLE = Regex("官方(?:中字|字幕|双语)?[】\\]）)]|【官方|公式")
    private val MAIN_PV = Regex("正式pv|本pv|メインpv|主pv|正式预告|main trailer|主宣传")
    private val PV_WORDS = listOf("pv", "预告", "trailer", "特报", "ティザー", "cm")

    // ---------- 文本工具 ----------

    fun nfkc(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKC)

    /** 去掉搜索结果标题里的 <em class="keyword"> 标签并反转义 HTML 实体。 */
    fun cleanTitle(raw: String?): String {
        if (raw == null) return ""
        val noTags = TAG_REGEX.replace(raw, "")
        return WS_REGEX.replace(unescapeHtml(noTags), " ").trim()
    }

    fun unescapeHtml(s: String): String {
        if (!s.contains('&')) return s
        val named = mapOf(
            "amp" to "&", "quot" to "\"", "apos" to "'", "lt" to "<", "gt" to ">", "nbsp" to " ",
        )
        return Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);").replace(s) { m ->
            val body = m.groupValues[1]
            try {
                when {
                    body.startsWith("#x") -> String(Character.toChars(body.substring(2).toInt(16)))
                    body.startsWith("#") -> String(Character.toChars(body.substring(1).toInt()))
                    else -> named[body.lowercase()] ?: m.value
                }
            } catch (e: Exception) {
                m.value
            }
        }
    }

    fun norm(s: String): String = nfkc(s).lowercase().filter { it.isLetterOrDigit() }

    fun seasonOf(text: String): Int? {
        val t = nfkc(text)
        for (p in SEASON_PATTERNS) {
            val m = p.find(t) ?: continue
            val g = m.groupValues[1]
            return g.toIntOrNull() ?: CN_NUM[g]
        }
        val m = ROMAN_TAIL.find(t)
        if (m != null) return ROMAN[m.groupValues[1]]
        return null
    }

    // PV2 / 第2弹 count trailers, not parts of the show.
    private val partPattern = Regex(
        """(?:第\s*([0-9]+|[一二三四五六七八九十])\s*(?:部分|クール|部(?!分))|(?:part|cour)\s*[.:\-]?\s*([0-9]+)|([0-9]+)(?:st|nd|rd|th)\s+cour)""",
        RegexOption.IGNORE_CASE,
    )

    private fun partOf(text: String): Int? {
        val clean = nfkc(text)
        val token = partPattern.find(clean)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
        return token?.toIntOrNull() ?: CN_NUM[token.orEmpty()] ?: when {
            "后半篇" in clean || "後半クール" in clean -> 2
            else -> null
        }
    }

    private fun partOf(query: AnimePvQuery): Int? =
        (listOfNotNull(query.titleCn, query.titleJa) + query.aliases)
            .firstNotNullOfOrNull { partOf(it) }

    fun matchesInstallment(query: AnimePvQuery, rawTitle: String): Boolean {
        val title = cleanTitle(rawTitle)
        val season = (listOfNotNull(query.titleCn, query.titleJa) + query.aliases).firstNotNullOfOrNull { seasonOf(it) }
        return (seasonOf(title) ?: 1) == (season ?: 1) &&
            (partOf(title) ?: 1) == (partOf(query) ?: 1)
    }

    fun stripSeason(text: String): String {
        var t = nfkc(text)
        t = t.replace(Regex("第\\s*(?:[0-9]+|[一二三四五六七八九十])\\s*(?:季|期|部分|クール)"), " ")
        t = t.replace(Regex("(?:season\\s*[0-9]+|[0-9]+\\s*(?:st|nd|rd|th)\\s*season)", RegexOption.IGNORE_CASE), " ")
        t = t.replace(Regex("第\\s*(?:[0-9]+|[一二三四五六七八九十])\\s*部分"), " ")
        t = t.replace(ROMAN_TAIL, " ")
        return partPattern.replace(t, " ").trim()
    }

    /** "1:11" -> 71，"76:41" -> 4601，"1:02:03" -> 3723。 */
    fun parseDuration(d: Any?): Int {
        if (d == null) return 0
        if (d is Number) return d.toInt()
        val parts = d.toString().trim().split(":")
        var sec = 0
        for (p in parts) {
            val n = p.trim().toIntOrNull() ?: return 0
            sec = sec * 60 + n
        }
        return sec
    }

    private fun bigrams(s: String): Set<String> =
        if (s.length >= 2) (0 until s.length - 1).map { s.substring(it, it + 2) }.toSet()
        else if (s.isNotEmpty()) setOf(s) else emptySet()

    fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (b.contains(a)) return 1.0
        val ga = bigrams(a)
        if (ga.isEmpty()) return 0.0
        val gb = bigrams(b)
        return ga.count { it in gb }.toDouble() / ga.size
    }

    private fun isCjk(ch: Char) = ch in '\u4e00'..'\u9fff'

    /** 返回 (名称核心词列表, 季数)。 */
    fun buildNames(query: AnimePvQuery): Pair<List<String>, Int?> {
        val titles = listOfNotNull(query.titleCn, query.titleJa) + query.aliases
        var season: Int? = null
        for (t in titles) {
            if (t.isBlank() || com.scarletia.feiyuefanlu.domain.FeedText.isUrlLike(t)) continue
            val s = seasonOf(t)
            if (s != null && season == null) season = s
        }
        val names = mutableListOf<String>()
        fun addName(raw: String) {
            val n = norm(raw)
            if (n.length < 2 || n in names) return
            if (n.all { it.code < 128 } && n.length < 4) return
            names += n
        }
        for (t in titles) {
            if (t.isBlank() || com.scarletia.feiyuefanlu.domain.FeedText.isUrlLike(t)) continue
            val core = com.scarletia.feiyuefanlu.domain.FeedText.coreAnimeTitle(t)
            addName(core)
            val stripped = stripSeason(t)
            stripped.split(Regex("[，,、～〜~／/|｜]+")).map { it.trim() }.filter { it.isNotBlank() }.forEach { part ->
                addName(com.scarletia.feiyuefanlu.domain.FeedText.cleanSearchTitle(part))
            }
        }
        return names to season
    }

    fun titleHitsCore(videoTitle: String, names: List<String>): Boolean {
        val nt = norm(cleanTitle(videoTitle))
        if (nt.isBlank() || names.isEmpty()) return false
        for (name in names) {
            val ascii = name.all { it.code < 128 }
            val minFull = if (ascii) 4 else 3
            if (name.length >= minFull && nt.contains(name)) return true
            if (name.length < minFull) continue
            val hitChars = name.count { it in nt }
            val coverage = hitChars.toDouble() / name.length
            val longest = longestCommonSubstring(name, nt)
            val needRun = if (ascii) 4 else 3
            if (coverage >= 0.60 && longest >= needRun) return true
        }
        return false
    }

    private fun longestCommonSubstring(a: String, b: String): Int {
        if (a.isEmpty() || b.isEmpty()) return 0
        var best = 0
        val dp = IntArray(b.length + 1)
        for (i in 1..a.length) {
            var prev = 0
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = if (a[i - 1] == b[j - 1]) prev + 1 else 0
                if (dp[j] > best) best = dp[j]
                prev = tmp
            }
        }
        return best
    }

    fun rejectSummary(rejected: List<BilibiliPvCandidate>): String {
        var title = 0
        var duration = 0
        var blacklist = 0
        var signal = 0
        var installment = 0
        var other = 0
        for (c in rejected) {
            val reason = c.matchReasons.joinToString(" ")
            when {
                reason.contains("分部") || reason.contains("季数不符") || reason.contains("缺少季数") -> installment++
                reason.contains("标题未命中") -> title++
                reason.contains("时长") -> duration++
                reason.contains("黑名单") || reason.contains("负面") -> blacklist++
                reason.contains("预告信号") -> signal++
                else -> other++
            }
        }
        return "filtered_by_title=$title,filtered_by_duration=$duration,filtered_by_blacklist=$blacklist,filtered_by_signal=$signal,filtered_other=$other,filtered_by_installment=$installment"
    }

    fun isMainPv(title: String): Boolean = MAIN_PV.containsMatchIn(nfkc(title).lowercase())

    private fun hasPvWord(title: String): Boolean {
        val tl = nfkc(title).lowercase()
        val signals = listOf("pv", "预告", "予告", "trailer", "teaser", "先导", "宣传", "定档", "制作决定", "放送决定", "ティザー", "プロモーション", "特报")
        return signals.any { tl.contains(it) } || Regex("(^|[^a-z])cm([^a-z]|$)").containsMatchIn(tl)
    }

    // ---------- 打分 ----------

    fun scoreCandidate(c: BilibiliSearchVideo, names: List<String>, season: Int?): BilibiliPvCandidate {
        val title = cleanTitle(c.title)
        val tl = nfkc(title).lowercase()
        val author = c.author
        val al = nfkc(author).lowercase()
        val dur = c.durationSeconds
        val play = c.playCount
        val reasons = mutableListOf<String>()

        fun out(score: Double?, extra: String? = null): BilibiliPvCandidate {
            if (extra != null) reasons += extra
            return BilibiliPvCandidate(
                bvid = c.bvid, aid = c.aid, title = title, author = author, durationSeconds = dur,
                playCount = play, picUrl = c.picUrl, score = score,
                embedUrl = BilibiliPvUrls.embed(c.bvid), matchReasons = reasons.toList(),
            )
        }

        val nt = norm(title)
        if (!titleHitsCore(title, names)) return out(null, "标题未命中核心片名")
        var best = 0.0
        var hit: String? = null
        for (n in names) {
            val s = if (nt.contains(n)) 1.0 else similarity(n, nt)
            if (s > best) {
                best = s
                hit = n
            }
        }
        var score = 40 * best
        reasons += "名称匹配 " + fmt2(best) + "(" + hit + ")"

        val cs = seasonOf(title)
        val want = season ?: 1
        if (cs != null && cs != want) return out(null, "季数不符 第" + cs + "季≠第" + want + "季")
        if (cs != null && cs == want && want > 1) {
            score += 10
            reasons += "季数一致 第" + cs + "季 +10"
        }
        if (cs == null && want > 1) {
            return out(null, "缺少季数 第" + want + "季")
        }

        val hardBlacklist = listOf(
            "全集", "合集", "无删减", "未删减", "熟肉", "生肉", "正片", "hi-res", "hires", "歌词", "中日歌词",
            "完整版", "纯享", "翻唱", "cover", "mad", "amv", "混剪", "鬼畜", "解说", "吐槽", "盘点", "导视",
            "新番推荐", "reaction", "片头曲", "片尾曲", "插曲", "ost", "bgm", "广播剧", "手书", "配音", "剧透",
            "有声小说", "一口气",
        )
        val musicOnly = listOf("主题曲", "op", "ed")
        val pvSignal = listOf("pv", "预告", "予告", "trailer", "teaser", "先导", "宣传", "本预告", "正式预告", "定档", "制作决定", "放送决定", "ティザー", "プロモーション")
        val hasPvSignal = pvSignal.any { tl.contains(it) } || Regex("(^|[^a-z])cm([^a-z]|$)").containsMatchIn(tl)
        val musicException = hasPvSignal && listOf("歌词", "纯享", "hi-res", "hires", "翻唱", "完整版").none { tl.contains(it) }
        for (kw in hardBlacklist) if (tl.contains(kw)) return out(null, "黑名单「$kw」过滤")
        if (Regex("全\\s*\\d+\\s*[话話集期]").containsMatchIn(tl)) return out(null, "黑名单「全集」过滤")
        if (Regex("第\\s*\\d+\\s*[话話集]").containsMatchIn(tl) && !hasPvSignal) return out(null, "黑名单「正片分集」过滤")
        if (!musicException) {
            for (kw in musicOnly) {
                if (kw.length <= 2) {
                    if (Regex("(^|[^a-z])$kw([^a-z]|$)").containsMatchIn(tl)) return out(null, "黑名单「$kw」过滤")
                } else if (tl.contains(kw)) {
                    return out(null, "黑名单「$kw」过滤")
                }
            }
        }
        for (kw in HARD_NEG) if (tl.contains(kw)) return out(null, "负面词「$kw」过滤")
        if (EPISODE_PREVIEW.containsMatchIn(tl) && !hasPvSignal) return out(null, "单集预告过滤")
        if (!hasPvSignal) return out(null, "缺少预告信号词")
        if (dur in 1..14) return out(null, "时长过短 " + dur + "s")
        if (dur > 420) return out(null, "时长过长 " + dur + "s")

        var hits = STRONG_PV.filter { tl.contains(it.first) }
        if (tl.contains("先导") || tl.contains("ティザー") || tl.contains("超先导")) {
            val filtered = hits.filter { it.first !in listOf("正式预告", "预告pv", "预告") }
            if (filtered.isNotEmpty()) hits = filtered
        }
        if (hits.isNotEmpty()) {
            val (kw, w) = hits.maxByOrNull { it.second }!!
            score += w
            reasons += "关键词「$kw」 +$w"
            if (isMainPv(tl)) {
                score += 3
                reasons += "正式/本篇 PV 优先 +3"
            }
        } else {
            score -= 10
            reasons += "无 PV/预告 关键词 -10"
        }
        if (ANNOUNCE.any { tl.contains(it) }) {
            score -= 6
            reasons += "制作决定/动画化 PV -6"
        }
        if (CHARACTER_PV.containsMatchIn(tl)) {
            score -= 28
            reasons += "角色 PV -28"
        }
        if (OPED.containsMatchIn(tl) && !Regex("pv|预告|trailer").containsMatchIn(tl)) {
            score -= 25
            reasons += "OP/ED/MV -25"
        }
        if ((tl.contains("×") || tl.contains(" x ") || tl.contains("联动")) && names.none { it.contains("×") }) {
            score -= 20
            reasons += "联动/合作 PV -20"
        }
        if (tl.contains("手游") || tl.contains("游戏")) {
            score -= 15
            reasons += "游戏 PV -15"
        }
        if (tl.contains("剧场版") && names.none { it.contains("剧场版") }) {
            score -= 12
            reasons += "剧场版 -12"
        }
        if (tl.contains("真人")) {
            score -= 30
            reasons += "真人版 -30"
        }
        if (tl.contains("漫画") && !tl.contains("动画") && !tl.contains("tv")) {
            score -= 15
            reasons += "漫画宣传 -15"
        }
        if (tl.contains("中配") || tl.contains("国语")) {
            score -= 8
            reasons += "中配 -8"
        }
        for ((kw, w) in SOFT_NEG) {
            if (tl.contains(kw)) {
                score += w
                reasons += "「$kw」 $w"
            }
        }
        if (OFFICIAL_TITLE.containsMatchIn(tl) || tl.contains("官方中字")) {
            score += 6
            reasons += "标题含官方/公式 +6"
        }

        if (OFFICIAL_AUTHORS.any { al.contains(it) } || OFFICIAL_AUTHOR_SUFFIX.containsMatchIn(al.trim())) {
            score += 12
            reasons += "官方/版权方 UP「$author」 +12"
        } else if (TRUSTED_REUPLOAD.any { al.contains(it) }) {
            score += 5
            reasons += "常见搬运/字幕 UP「$author」 +5"
        }

        when {
            dur in 30..180 -> { score += 12; reasons += "时长黄金区间 " + dur + "s +12" }
            dur in 15..29 || dur in 181..240 -> { score += 6; reasons += "时长合理 " + dur + "s +6" }
            dur in 241..360 -> { score -= 8; reasons += "时长偏长 " + dur + "s -8" }
            dur > 360 -> { score -= 25; reasons += "时长超过 6 分钟 " + dur + "s -25" }
        }
        if (tl.contains("正式pv") || tl.contains("本pv") || tl.contains("先导pv") || tl.contains("第1弹") || tl.contains("第2弹") || tl.contains("官方") || tl.contains("中字") || tl.contains("制作决定")) {
            score += 8
            reasons += "正式/官方预告加分 +8"
        }

        if (play > 0) {
            val b = min(8.0, log10(play + 1.0) * 1.6)
            score += b
            reasons += "播放量 $play +" + fmt1(b)
        }
        return out(round(score * 10) / 10.0)
    }

    private fun fmt2(v: Double) = String.format(java.util.Locale.ROOT, "%.2f", v)
    private fun fmt1(v: Double) = String.format(java.util.Locale.ROOT, "%.1f", v)

    data class Ranked(
        val candidates: List<BilibiliPvCandidate>,
        val rejected: List<BilibiliPvCandidate>,
        val names: List<String>,
        val season: Int?,
    )

    fun rank(videos: List<BilibiliSearchVideo>, query: AnimePvQuery): Ranked {
        val (names, season) = buildNames(query)
        val wantedPart = partOf(query) ?: 1
        val seen = HashSet<String>()
        val ok = mutableListOf<BilibiliPvCandidate>()
        val bad = mutableListOf<BilibiliPvCandidate>()
        for (v in videos) {
            if (v.bvid.isEmpty() || !seen.add(v.bvid)) continue
            val scored = scoreCandidate(v, names, season)
            val c = if (scored.score != null && (partOf(scored.title) ?: 1) != wantedPart) {
                scored.copy(score = null, matchReasons = scored.matchReasons + "分部不符或缺失")
            } else scored
            if (c.score == null) bad += c else ok += c
        }
        ok.sortByDescending { it.score }
        return Ranked(ok, bad, names, season)
    }

    /** 最佳匹配：只从通过硬门槛的候选里取最高分，没有合格结果就返回空。 */
    fun pickBest(ranked: List<BilibiliPvCandidate>): BilibiliPvCandidate? =
        ranked.firstOrNull { it.score != null && hasPvWord(it.title) }

    /** 搜索词序列：清洗后的中文核心名 PV / 预告，必要时再试日文核心名。 */
    fun searchQueries(query: AnimePvQuery): List<String> {
        val qs = mutableListOf<String>()
        val season = buildNames(query).second?.takeIf { it > 1 }
        val part = partOf(query)?.takeIf { it > 1 }
        fun add(q: String) {
            val s = WS_REGEX.replace(q, " ").trim()
            if (s.isEmpty() || s in qs) return
            if (com.scarletia.feiyuefanlu.domain.FeedText.isUrlLike(s)) return
            val core = com.scarletia.feiyuefanlu.domain.FeedText.coreAnimeTitle(
                s.replace(Regex("\\s*(动画)?\\s*(PV|预告|予告)\\s*$", RegexOption.IGNORE_CASE), ""),
            )
            if (!com.scarletia.feiyuefanlu.domain.FeedText.isSearchableAnimeTitle(core)) return
            val title = s.substringBeforeLast(' ')
            val suffix = mutableListOf<String>().apply {
                if (season != null && seasonOf(title) == null) this.add("第" + season + "季")
                if (part != null && partOf(title) == null) this.add(if (qs.isEmpty()) "Part" + part else "第" + part + "部分")
            }
            qs += (listOf(title) + suffix + s.substringAfterLast(' ')).joinToString(" ")
        }
        val cn = com.scarletia.feiyuefanlu.domain.FeedText.coreAnimeTitle(query.titleCn)
        val ja = com.scarletia.feiyuefanlu.domain.FeedText.coreAnimeTitle(query.titleJa)
        if (com.scarletia.feiyuefanlu.domain.FeedText.isSearchableAnimeTitle(cn)) {
            add("$cn PV")
            add("$cn 预告")
        }
        if (ja.isNotBlank() && norm(ja) != norm(cn) && com.scarletia.feiyuefanlu.domain.FeedText.isSearchableAnimeTitle(ja)) {
            add("$ja PV")
        }
        if (qs.isEmpty()) {
            query.aliases.firstOrNull { !com.scarletia.feiyuefanlu.domain.FeedText.isUrlLike(it) }?.let { alias ->
                val core = com.scarletia.feiyuefanlu.domain.FeedText.coreAnimeTitle(alias)
                if (com.scarletia.feiyuefanlu.domain.FeedText.isSearchableAnimeTitle(core)) add("$core PV")
            }
        }
        return qs.take(3)
    }

    /** 每个搜索词只按综合排序搜一次，控制耗时。 */
    fun ordersFor(index: Int, keyword: String): List<String?> = listOf(null)
}
