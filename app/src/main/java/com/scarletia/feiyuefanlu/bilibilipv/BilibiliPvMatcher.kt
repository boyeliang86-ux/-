package com.scarletia.feiyuefanlu.bilibilipv

import java.text.Normalizer
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.round

/**
 * PV 匹配与打分。逻辑与 tools/pv_reference.py 保持一致。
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

    fun stripSeason(text: String): String {
        var t = nfkc(text)
        t = t.replace(Regex("第\\s*(?:[0-9]+|[一二三四五六七八九十])\\s*(?:季|期|部分|クール)"), " ")
        t = t.replace(Regex("(?:season\\s*[0-9]+|[0-9]+\\s*(?:st|nd|rd|th)\\s*season)", RegexOption.IGNORE_CASE), " ")
        t = t.replace(Regex("第\\s*(?:[0-9]+|[一二三四五六七八九十])\\s*部分"), " ")
        t = t.replace(ROMAN_TAIL, " ")
        return t.trim()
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
            if (t.isBlank()) continue
            val s = seasonOf(t)
            if (s != null && season == null) season = s
        }
        val names = mutableListOf<String>()
        for (t in titles) {
            if (t.isBlank()) continue
            var base = stripSeason(t)
            base = base.replace(Regex("[（(][^）)]*[）)]"), " ")
            // 「A // B」是作品名本身的一部分（如 MyGO!!!!! // Ave Mujica），不拆；
            // 只在斜杠两侧有空格时拆分，避免把「乱马1/2」拆成「乱马1」。
            val parts = mutableListOf(base)
            if (!base.contains("//") && !base.contains("／／")) {
                parts += base.split(Regex("\\s+[/／|｜]\\s+|[/／|｜]\\s+|\\s+[/／|｜]")).filter { it.isNotBlank() && it != base }
            }
            for (p in parts) {
                val n = norm(p)
                if (n.length >= 2 && n !in names) {
                    if (n.all { it.code < 128 } && n.length < 5) continue
                    names += n
                }
            }
        }
        return names to season
    }

    fun isMainPv(title: String): Boolean = MAIN_PV.containsMatchIn(nfkc(title).lowercase())

    private fun hasPvWord(title: String): Boolean {
        val tl = nfkc(title).lowercase()
        return PV_WORDS.any { tl.contains(it) }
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
        var best = 0.0
        var hit: String? = null
        for (n in names) {
            val s = similarity(n, nt)
            if (s > best) {
                best = s
                hit = n
            }
        }
        if (best < 0.5) return out(null, "名称不匹配 " + fmt2(best))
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
            score -= 8
            reasons += "未标注季数(续作) -8"
        }

        for (kw in HARD_NEG) if (tl.contains(kw)) return out(null, "负面词「$kw」过滤")
        if (EPISODE_PREVIEW.containsMatchIn(tl)) return out(null, "单集预告过滤")
        if (dur in 1 until 10) return out(null, "时长过短 " + dur + "s")
        if (dur > 480) return out(null, "时长过长 " + dur + "s")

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
            dur in 30..150 -> { score += 12; reasons += "时长黄金区间 " + dur + "s +12" }
            dur in 15..29 || dur in 151..240 -> { score += 6; reasons += "时长合理 " + dur + "s +6" }
            dur in 241..360 -> { score -= 8; reasons += "时长偏长 " + dur + "s -8" }
            dur > 360 -> { score -= 25; reasons += "时长超过 6 分钟 " + dur + "s -25" }
            dur in 10..14 -> { score -= 6; reasons += "时长偏短 " + dur + "s -6" }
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
        val seen = HashSet<String>()
        val ok = mutableListOf<BilibiliPvCandidate>()
        val bad = mutableListOf<BilibiliPvCandidate>()
        for (v in videos) {
            if (v.bvid.isEmpty() || !seen.add(v.bvid)) continue
            val c = scoreCandidate(v, names, season)
            if (c.score == null) bad += c else ok += c
        }
        ok.sortByDescending { it.score }
        return Ranked(ok, bad, names, season)
    }

    /** 最佳匹配：得分达到阈值，且标题含 PV/预告 类关键词。 */
    fun pickBest(ranked: List<BilibiliPvCandidate>): BilibiliPvCandidate? =
        ranked.firstOrNull { (it.score ?: 0.0) >= ACCEPT_SCORE && hasPvWord(it.title) }

    /** 搜索词序列。先清洗连续标点，再按完整标题、缩短标题逐级回退。 */
    fun searchQueries(query: AnimePvQuery): List<String> {
        val qs = mutableListOf<String>()
        fun add(q: String) {
            val s = WS_REGEX.replace(q, " ").trim()
            if (s.isEmpty() || s in qs) return
            val core = com.scarletia.feiyuefanlu.domain.FeedText.cleanSearchTitle(
                s.replace(Regex("\\s*(动画)?\\s*(PV|预告)\\s*$", RegexOption.IGNORE_CASE), ""),
            )
            if (!com.scarletia.feiyuefanlu.domain.FeedText.isSearchableAnimeTitle(core)) return
            qs += s
        }
        val raw = query.titleCn.trim().ifEmpty { query.titleJa.orEmpty().trim() }
        val cn = com.scarletia.feiyuefanlu.domain.FeedText.cleanSearchTitle(raw)
        if (com.scarletia.feiyuefanlu.domain.FeedText.isSearchableAnimeTitle(cn)) {
            add("$cn PV")
            add("$cn 动画 PV")
            val tokens = cn.split(' ').filter { it.isNotBlank() }
            if (tokens.size >= 4) add(tokens.drop(2).joinToString(" ") + " PV")
            if (tokens.size >= 3) add(tokens.drop(1).joinToString(" ") + " PV")
            add("$cn 预告")
        }
        query.aliases.firstOrNull { a -> a.any { isCjk(it) } }?.let { a ->
            val alias = com.scarletia.feiyuefanlu.domain.FeedText.cleanSearchTitle(
                if (seasonOf(a) != null) stripSeason(a) else a,
            )
            add("$alias PV")
        }
        val ja = query.titleJa?.let { com.scarletia.feiyuefanlu.domain.FeedText.cleanSearchTitle(it) }
        if (!ja.isNullOrBlank() && norm(ja) != norm(cn)) add("$ja PV")
        return qs
    }

    /** 某个搜索词是否需要额外按播放量排序再搜一次。 */
    fun ordersFor(index: Int, keyword: String): List<String?> =
        if (index == 0 || keyword.contains("动画 PV")) listOf(null, "click") else listOf(null)
}
