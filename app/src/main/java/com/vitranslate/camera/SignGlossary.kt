package com.vitranslate.camera

import com.vitranslate.core.Language

/**
 * What offline translation gets wrong on signs: place names read as their meaning (八堵 "Eight
 * fight", 猴硐 "Monkey") and short labels with no context (區間 "Interval"). Exact pieces and
 * common patterns are looked up here first; anything else goes to the translator.
 */
object SignGlossary {
    /** Mandarin (Taiwan) into English: stations and the words on rail, metro and bus boards. */
    private val zhToEn: Map<String, String> = mapOf(
        // Railway board words
        "區間" to "Local", "區間車" to "Local train", "區間快" to "Fast Local", "區間快車" to "Fast Local",
        "自強" to "Tze-Chiang Ltd. Exp.", "自強號" to "Tze-Chiang Ltd. Exp.", "莒光" to "Chu-Kuang Exp.", "莒光號" to "Chu-Kuang Exp.",
        "普悠瑪" to "Puyuma Exp.", "太魯閣" to "Taroko Exp.", "復興" to "Fu-Hsing", "高鐵" to "High Speed Rail",
        "月台" to "Platform", "第一月台" to "Platform 1", "第二月台" to "Platform 2", "車次" to "Train No.", "車種" to "Train type",
        "開車時間" to "Departure", "發車時間" to "Departure", "開車時刻" to "Departure", "到站時間" to "Arrival", "抵達時間" to "Arrival",
        "最近發車時間" to "Next departure", "下一班" to "Next train", "時刻表" to "Timetable", "列車時刻表" to "Train timetable",
        "備註" to "Remarks", "經由" to "Via", "經" to "via", "終點站" to "Terminus", "往" to "To", "開往" to "Bound for",
        "北上" to "Northbound", "南下" to "Southbound", "順行" to "Clockwise", "逆行" to "Counterclockwise",
        "誤點" to "Delayed", "準點" to "On time", "停駛" to "Cancelled", "售票處" to "Ticket office", "售票口" to "Ticket window",
        "自動售票機" to "Ticket machine", "剪票口" to "Ticket gate", "出口" to "Exit", "入口" to "Entrance", "轉乘" to "Transfer",
        "候車室" to "Waiting room", "候車區" to "Waiting area", "廁所" to "Toilets", "洗手間" to "Restrooms", "電梯" to "Elevator",
        "電扶梯" to "Escalator", "服務台" to "Information", "詢問處" to "Information", "失物招領" to "Lost and found",
        "禁止吸菸" to "No smoking", "禁止飲食" to "No eating or drinking", "博愛座" to "Priority seat", "車站" to "Station", "站" to "Station",
        "捷運" to "MRT", "公車" to "Bus", "客運" to "Coach", "計程車" to "Taxi", "火車" to "Train", "台鐵" to "Taiwan Railway",
        // Stations, Pingxi and Shen'ao lines and around Keelung and Ruifang
        "八堵" to "Badu", "瑞芳" to "Ruifang", "猴硐" to "Houtong", "三貂嶺" to "Sandiaoling", "大華" to "Dahua", "十分" to "Shifen",
        "望古" to "Wanggu", "嶺腳" to "Lingjiao", "平溪" to "Pingxi", "菁桐" to "Jingtong", "海科館" to "Haikeguan", "深澳" to "Shen'ao",
        "八斗子" to "Badouzi", "基隆" to "Keelung", "暖暖" to "Nuannuan", "四腳亭" to "Sijiaoting", "侯硐" to "Houtong",
        "平溪線" to "Pingxi Line", "深澳線" to "Shen'ao Line", "宜蘭線" to "Yilan Line", "縱貫線" to "Western Trunk Line",
        // Big stations and cities
        "臺北" to "Taipei", "台北" to "Taipei", "新北" to "New Taipei", "板橋" to "Banqiao", "松山" to "Songshan", "南港" to "Nangang",
        "汐止" to "Xizhi", "七堵" to "Qidu", "桃園" to "Taoyuan", "中壢" to "Zhongli", "新竹" to "Hsinchu", "臺中" to "Taichung",
        "台中" to "Taichung", "彰化" to "Changhua", "嘉義" to "Chiayi", "臺南" to "Tainan", "台南" to "Tainan", "高雄" to "Kaohsiung",
        "屏東" to "Pingtung", "宜蘭" to "Yilan", "羅東" to "Luodong", "蘇澳" to "Su'ao", "花蓮" to "Hualien", "臺東" to "Taitung",
        "台東" to "Taitung", "九份" to "Jiufen", "淡水" to "Tamsui", "北投" to "Beitou", "士林" to "Shilin", "西門" to "Ximen",
        "貢寮" to "Gongliao", "福隆" to "Fulong", "雙溪" to "Shuangxi", "頭城" to "Toucheng", "礁溪" to "Jiaoxi",
    )

    private val zhPatterns: List<Pair<Regex, (MatchResult) -> String?>> = listOf(
        Regex("^開往(.+)$") to { m -> name(m.groupValues[1])?.let { "Bound for $it" } },
        Regex("^往(.+)$") to { m -> name(m.groupValues[1])?.let { "To $it" } },
        Regex("^經(.+)$") to { m -> name(m.groupValues[1])?.let { "Via $it" } },
        Regex("^(\\d+|[A-Z0-9]+)\\s*月台$") to { m -> "Platform ${m.groupValues[1]}" },
        Regex("^第\\s*(\\d+)\\s*月台$") to { m -> "Platform ${m.groupValues[1]}" },
        Regex("^(.+)站$") to { m -> name(m.groupValues[1])?.let { "$it Station" } },
        // Lists and routes of names: 猴硐、八斗子 / 八斗子一菁桐 (the reader takes a dash for 一) / 平溪/深澳線.
        Regex("^.+$") to { m -> names(m.value) },
    )

    /**
     * Characters the reader confuses in station names, each with what it usually should be:
     * 八 read as 入 or 人, 桐 as 相 or 枸, 硐 as 洞 or 峒, and so on.
     */
    private val misread: Map<Char, List<Char>> = mapOf(
        '入' to listOf('八'), '人' to listOf('八'), '相' to listOf('桐'), '枸' to listOf('桐'), '柯' to listOf('桐'),
        '銅' to listOf('桐'), '同' to listOf('桐'), '洞' to listOf('硐'), '峒' to listOf('硐'), '恫' to listOf('硐'),
        '侯' to listOf('猴'), '青' to listOf('菁'), '晴' to listOf('菁'),
        '睹' to listOf('堵'), '賭' to listOf('堵'), '頭' to listOf('斗'),
        '方' to listOf('芳'), '奚' to listOf('溪'), '紹' to listOf('貂'),
    )

    /** A known name, allowing one misread character in names of three or more characters, or a listed confusion. */
    private fun name(text: String): String? {
        val t = text.trim()
        zhToEn[t]?.let { return it }
        if (t.length < 2 || t.length > 5) return null
        // A listed confusion, anywhere in the name.
        for (i in t.indices) {
            for (c in misread[t[i]].orEmpty()) {
                if (c == t[i]) continue
                zhToEn[t.substring(0, i) + c + t.substring(i + 1)]?.let { return it }
            }
        }
        // Longer names: any one character off, if only one name matches.
        if (t.length >= 3) {
            val near = zhToEn.keys.filter { k -> k.length == t.length && k.indices.count { k[it] != t[it] } == 1 }
            if (near.size == 1) return zhToEn[near.single()]
        }
        return null
    }

    private val listSeparators = Regex("[、，,/／]")
    private val routeSeparators = Regex("[一—–\\-~～→]")

    /** "A、B" as "A, B", "A一B" as "A–B", when every part is a known name. */
    private fun names(text: String): String? {
        val list = text.split(listSeparators).map { it.trim() }.filter { it.isNotEmpty() }
        if (list.size >= 2) {
            val parts = list.map { routeName(it) ?: lineName(it) ?: return null }
            return parts.joinToString(if (text.contains('/') || text.contains('／')) " / " else ", ")
        }
        return routeName(text)?.takeIf { routeSeparators.containsMatchIn(text) }
    }

    private fun routeName(text: String): String? {
        val parts = text.split(routeSeparators).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return name(text)
        return parts.map { name(it) ?: return null }.joinToString("–")
    }

    /** "深澳線" is in the list; "深澳" with a 線 taken off a shared ending ("平溪/深澳線") also reads as a line. */
    private fun lineName(text: String): String? = name(text) ?: name(text.removeSuffix("線"))?.let { "$it Line" }

    private val listSeparators = Regex("[、，,/／]")
    private val routeSeparators = Regex("[一—–\\-~～→]")

    /** "A、B" as "A, B", "A一B" as "A–B", when every part is a known name. */
    private fun names(text: String): String? {
        val list = text.split(listSeparators).map { it.trim() }.filter { it.isNotEmpty() }
        if (list.size >= 2) {
            val parts = list.map { routeName(it) ?: lineName(it) ?: return null }
            return parts.joinToString(if (text.contains('/') || text.contains('／')) " / " else ", ")
        }
        return routeName(text)?.takeIf { routeSeparators.containsMatchIn(text) }
    }

    private fun routeName(text: String): String? {
        val parts = text.split(routeSeparators).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return name(text)
        return parts.map { name(it) ?: return null }.joinToString("–")
    }

    /** "深澳線" is in the list; "深澳" with a 線 taken off a shared ending ("平溪/深澳線") also reads as a line. */
    private fun lineName(text: String): String? = name(text) ?: name(text.removeSuffix("線"))?.let { "$it Line" }

    /** A ready answer for [text], or null to use the translator. */
    fun lookup(text: String, source: Language, target: Language): String? {
        if (target != Language.ENGLISH) return null
        val t = text.trim()
        bilingual(t)?.let { return it }
        if (source != Language.MANDARIN_TAIWAN) return null
        // Timetable marks (▲ weekdays only, △ holidays only) stay in front of the translation.
        val mark = Regex("^[▲△▼▽●○◎◆◇■□★☆※*]+").find(t)?.value.orEmpty()
        if (mark.isNotEmpty()) return lookupPlain(t.removePrefix(mark))?.let { "$mark $it" }
        return lookupPlain(t)
    }

    private fun lookupPlain(text: String): String? {
        // A time or number after a label ("八堵一菁桐 11:41") is kept as it is.
        val tail = Regex("[\\s|｜]*[\\d:：.]+$").find(text)?.value.orEmpty()
        if (tail.isNotEmpty() && tail.length < text.length) {
            return lookupPlain(text.removeSuffix(tail))?.let { "$it ${tail.trim(' ', '|', '｜')}" }
        }
        val compact = text.replace(Regex("\\s+"), "")
        name(compact)?.let { return it }
        for ((re, make) in zhPatterns) {
            val m = re.matchEntire(compact) ?: continue
            make(m)?.let { return it }
        }
        return null
    }

    /**
     * A bilingual sign already says it in English ("最近發車時間 The Next Train"): show that part
     * rather than translating the whole line, which ML Kit garbles.
     */
    fun bilingual(text: String): String? {
        val cjk = text.count { Character.UnicodeScript.of(it.code).let { s -> s == Character.UnicodeScript.HAN || s == Character.UnicodeScript.HIRAGANA || s == Character.UnicodeScript.KATAKANA || s == Character.UnicodeScript.HANGUL } }
        if (cjk == 0) return null
        val latin = Regex("[A-Za-z][A-Za-z.'’\\-]*(?:\\s+[A-Za-z0-9][A-Za-z0-9.'’\\-]*)*").findAll(text).map { it.value.trim() }.toList()
        val best = latin.maxByOrNull { it.length } ?: return null
        val letters = best.count { it.isLetter() }
        return if (letters >= 6 && best.contains(' ') || letters >= 8) best else null
    }
}
