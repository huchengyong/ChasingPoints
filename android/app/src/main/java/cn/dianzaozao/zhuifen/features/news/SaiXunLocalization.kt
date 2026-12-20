package cn.dianzaozao.zhuifen.features.news

/**
 * 赛讯文案对照表与本地化规则，逐条对应小程序 `utils/saixun.js` 与 iOS `SaiXunLocalization.swift`。
 * 表内条目、顺序与文案保持完全一致，测试会断言每张表的条目数。
 */
object SaiXunText {
    fun trimmed(value: String?): String = value?.trim().orEmpty()

    fun containsCJK(text: String): Boolean =
        text.codePoints().anyMatch { it in 0x3400..0x9FFF }

    fun isAllDigits(text: String): Boolean =
        text.isNotEmpty() && text.all { it in '0'..'9' }

    fun pad2(value: Int): String =
        if (value < 10) "0$value" else value.toString()

    /** 返回完整匹配与各捕获组；未参与匹配的组按空串返回。 */
    fun captures(
        pattern: String,
        text: String,
        ignoreCase: Boolean = true,
    ): List<String>? {
        val regex = compileRegex(pattern, ignoreCase) ?: return null
        val match = regex.find(text) ?: return null
        return match.groupValues
    }

    fun hasMatch(
        pattern: String,
        text: String,
        ignoreCase: Boolean = true,
    ): Boolean = captures(pattern, text, ignoreCase) != null

    /** 与 JS `String.replace(/.../g)` 一致：替换全部匹配。 */
    fun replacing(
        pattern: String,
        text: String,
        ignoreCase: Boolean = true,
        transform: (MatchResult) -> CharSequence,
    ): String {
        val regex = compileRegex(pattern, ignoreCase) ?: return text
        return regex.replace(text, transform)
    }

    fun replacingLiteral(
        pattern: String,
        text: String,
        replacement: String,
        ignoreCase: Boolean = true,
    ): String = replacing(pattern, text, ignoreCase) { replacement }

    private fun compileRegex(pattern: String, ignoreCase: Boolean): Regex? = runCatching {
        if (ignoreCase) Regex(pattern, RegexOption.IGNORE_CASE) else Regex(pattern)
    }.getOrNull()
}

data class SaiXunPatternTranslation(
    val pattern: String,
    val zh: String,
)

object SaiXunTables {
    val roundNameAliases: Map<String, String> = mapOf(
        "quarter_final" to "四分之一决赛",
        "quarter_finals" to "四分之一决赛",
        "quarterfinal" to "四分之一决赛",
        "quarterfinals" to "四分之一决赛",
        "semi_final" to "半决赛",
        "semi_finals" to "半决赛",
        "semifinal" to "半决赛",
        "semifinals" to "半决赛",
        "final" to "决赛",
        "finals" to "决赛",
        "league_phase" to "联赛阶段",
        "pre_qualifier" to "预资格赛",
        "pre_qualifier_round" to "预资格赛",
        "wildcard_round" to "外卡赛",
        "wild_card_round" to "外卡赛",
    )

    val ordinalWordNumbers: Map<String, String> = mapOf(
        "one" to "1",
        "two" to "2",
        "three" to "3",
        "four" to "4",
        "five" to "5",
        "six" to "6",
        "seven" to "7",
        "eight" to "8",
        "nine" to "9",
        "ten" to "10",
    )

    val countryNameMap: Map<String, String> = mapOf(
        "england" to "英格兰",
        "scotland" to "苏格兰",
        "wales" to "威尔士",
        "northern ireland" to "北爱尔兰",
        "china" to "中国",
        "germany" to "德国",
        "saudi arabia" to "沙特阿拉伯",
        "thailand" to "泰国",
        "belgium" to "比利时",
        "australia" to "澳大利亚",
        "iran" to "伊朗",
        "india" to "印度",
        "pakistan" to "巴基斯坦",
        "malta" to "马耳他",
        "brazil" to "巴西",
        "canada" to "加拿大",
        "usa" to "美国",
        "united states" to "美国",
        "japan" to "日本",
        "south korea" to "韩国",
        "france" to "法国",
        "italy" to "意大利",
        "spain" to "西班牙",
        "netherlands" to "荷兰",
        "russia" to "俄罗斯",
        "switzerland" to "瑞士",
        "austria" to "奥地利",
        "poland" to "波兰",
        "norway" to "挪威",
        "sweden" to "瑞典",
        "denmark" to "丹麦",
        "finland" to "芬兰",
        "ireland" to "爱尔兰",
        "hong kong" to "中国香港",
        "taiwan" to "中国台湾",
        "macau" to "中国澳门",
    )

    val tournamentSeriesTranslations: List<SaiXunPatternTranslation> = listOf(
        SaiXunPatternTranslation(pattern = """\bRiyadh Season Snooker Championship\b""", zh = "利雅得狂欢季斯诺克锦标赛"),
        SaiXunPatternTranslation(pattern = """\bSaudi Arabia Snooker Masters\b""", zh = "沙特阿拉伯斯诺克大师赛"),
        SaiXunPatternTranslation(pattern = """\bShanghai Masters\b""", zh = "上海大师赛"),
        SaiXunPatternTranslation(pattern = """\bGerman Masters\b""", zh = "德国大师赛"),
        SaiXunPatternTranslation(pattern = """\bTour Championship\b""", zh = "斯诺克巡回锦标赛"),
        SaiXunPatternTranslation(pattern = """\bPlayers Championship\b""", zh = "球员锦标赛"),
        SaiXunPatternTranslation(pattern = """\bChampion of Champions\b""", zh = "冠中冠"),
        SaiXunPatternTranslation(pattern = """\bWorld Championship\b""", zh = "世界锦标赛"),
        SaiXunPatternTranslation(pattern = """\bWorld Grand Prix\b""", zh = "世界大奖赛"),
        SaiXunPatternTranslation(pattern = """\bInternational Championship\b""", zh = "国际锦标赛"),
        SaiXunPatternTranslation(pattern = """\bBritish Open\b""", zh = "英国公开赛"),
        SaiXunPatternTranslation(pattern = """\bUK Championship\b""", zh = "英国锦标赛"),
        SaiXunPatternTranslation(pattern = """\bEnglish Open\b""", zh = "英格兰公开赛"),
        SaiXunPatternTranslation(pattern = """\bNorthern Ireland Open\b""", zh = "北爱尔兰公开赛"),
        SaiXunPatternTranslation(pattern = """\bScottish Open\b""", zh = "苏格兰公开赛"),
        SaiXunPatternTranslation(pattern = """\bWelsh Open\b""", zh = "威尔士公开赛"),
        SaiXunPatternTranslation(pattern = """\bWorld Open\b""", zh = "世界公开赛"),
        SaiXunPatternTranslation(pattern = """\bWuhan Open\b""", zh = "武汉公开赛"),
        SaiXunPatternTranslation(pattern = """\bShenzhen Open\b""", zh = "深圳公开赛"),
        SaiXunPatternTranslation(pattern = """\bChina Open\b""", zh = "中国公开赛"),
        SaiXunPatternTranslation(pattern = """\bXi'an Grand Prix\b""", zh = "西安大奖赛"),
        SaiXunPatternTranslation(pattern = """\bWorld Mixed Doubles\b""", zh = "世界混双赛"),
        SaiXunPatternTranslation(pattern = """\bWorld Masters of Snooker\b""", zh = "世界斯诺克大师赛"),
        SaiXunPatternTranslation(pattern = """\bAsia\s*[&-]\s*Oceania Q School\b""", zh = "亚洲及大洋洲 Q School"),
        SaiXunPatternTranslation(pattern = """\bQ School\b""", zh = "Q School"),
        SaiXunPatternTranslation(pattern = """\bShoot Out\b""", zh = "单局限时赛"),
        SaiXunPatternTranslation(pattern = """\bMasters\b""", zh = "大师赛"),
    )

    /** 资格赛 / 正赛阶段与主赛事同名，翻译时必须保留后缀，避免列表出现两张同名卡片。 */
    val tournamentPhaseSuffixes: List<SaiXunPatternTranslation> = listOf(
        SaiXunPatternTranslation(pattern = """\s+Qualifiers?$""", zh = "资格赛"),
        SaiXunPatternTranslation(pattern = """\s+Final Stages?$""", zh = "决赛阶段"),
    )

    /** 0:即将开始 1:进行中 2:已结束 3:已取消。 */
    val statusTones: Map<Int, String> = mapOf(
        0 to "upcoming",
        1 to "live",
        2 to "ended",
        3 to "canceled",
    )

    /** 0 为周日。 */
    val weekdayLabels: List<String> = listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")

    val subdivisionFlagImages: Map<String, String> = mapOf(
        "eng" to "/static/flags/eng.png",
        "sct" to "/static/flags/sco.png",
        "wls" to "/static/flags/wls.png",
    )

    /** 与国家码一起返回的三字母标识；当前版本未展示，保留以便与小程序表一致。 */
    val subdivisionLabels: Map<String, String> = mapOf(
        "eng" to "ENG",
        "sct" to "SCO",
        "wls" to "WLS",
    )
}

internal object SaiXunLocalization {
    private val YEAR_REGEX = Regex("""\b(19|20)\d{2}\b""")

    fun localizeTournamentTitle(value: String?): String {
        val title = SaiXunText.trimmed(value)
        if (title.isEmpty() || SaiXunText.containsCJK(title)) return title

        SaiXunText.captures(
            """^(?:.+?\s+)?Championship League Snooker(?:\s+Invitational)?\s+(\d{4})\s+\(([^)]+)\)$""",
            title,
        )?.let { groups ->
            return titleWithYearAndSuffix("冠军联赛", year = groups[1], suffix = localizeLeagueStageSuffix(groups[2]))
        }

        SaiXunText.captures("""^(?:.+?\s+)?Championship League Group\s+(.+)$""", title)?.let { groups ->
            val groupNumber = normalizeOrdinalToken(groups[1])
            return if (groupNumber.isEmpty()) "冠军联赛小组赛" else "冠军联赛第${groupNumber}组"
        }

        if (SaiXunText.hasMatch("""^(?:.+?\s+)?Championship League Winners Group$""", title)) {
            return "冠军联赛胜者组"
        }

        SaiXunText.captures("""^Q School\s+(\d{4})\s*-\s*Event\s+(\d+)$""", title)?.let { groups ->
            return "Q School ${groups[1]} - 第${groups[2]}站"
        }

        val phase = SaiXunTables.tournamentPhaseSuffixes.firstOrNull {
            SaiXunText.hasMatch(it.pattern, title)
        }
        val titleWithoutPhase = if (phase != null) {
            SaiXunText.replacingLiteral(phase.pattern, title, "")
        } else {
            title
        }
        val year = extractTournamentYear(titleWithoutPhase)
        val titleWithoutYear = stripYearFromTitle(titleWithoutPhase, year)
        val seriesTitle = localizeTournamentSeries(titleWithoutYear)

        if (seriesTitle.isNotEmpty()) {
            val localized = titleWithYearAndSuffix(seriesTitle, year = year, suffix = "")
            return if (phase != null) "$localized ${phase.zh}" else localized
        }

        return title
    }

    fun standardizeRoundText(value: String?): String {
        val text = SaiXunText.trimmed(value)
        if (text.isEmpty()) return ""

        SaiXunTables.roundNameAliases[normalizeRoundKey(text)]?.let { return it }

        // 冠中冠等赛事的小组内淘汰轮次，如 "Group Semi Finals" / "Group Final"。
        SaiXunText.captures("""^Group\s+(.+)$""", text)?.let { groups ->
            SaiXunTables.roundNameAliases[normalizeRoundKey(groups[1])]?.let { alias ->
                return "小组$alias"
            }
        }

        // 保留赛有 "Round 1 (Held Over)" 与 "Round 1/Heldover" 两种写法。
        SaiXunText.captures("""^Round\s+(\d+)(?:\s*\(([^)]+)\)|\s*/\s*(.+))?$""", text)?.let { groups ->
            val qualifier = groups[2].ifEmpty { groups[3] }
            return if (qualifier.isEmpty()) {
                "第${groups[1]}轮"
            } else {
                "第${groups[1]}轮（${localizeRoundQualifier(qualifier)}）"
            }
        }

        SaiXunText.captures("""^Last\s+(\d+)$""", text)?.let { groups ->
            return "${groups[1]}强"
        }

        SaiXunText.captures("""^League Phase\s*\(([^)]+)\)$""", text)?.let { groups ->
            return "联赛阶段（${localizeLeagueStageSuffix(groups[1])}）"
        }

        if (SaiXunText.containsCJK(text)) return text
        return localizeLeagueStageSuffix(text)
    }

    /** 对阵未定时 WST 用 "Winner of Match 7" / "Winner Semi One" 等占位名，球员真名保持原样。 */
    fun localizeMatchPlayerName(value: String?): String {
        val text = SaiXunText.trimmed(value)
        if (text.isEmpty()) return ""
        if (SaiXunText.hasMatch("""^(?:TBC|TBA|TBD)$""", text)) return "待定"

        SaiXunText.captures("""^(Winner|Loser)\s+of\s+Match\s+(\d+)$""", text)?.let { groups ->
            val side = if (groups[1].equals("winner", ignoreCase = true)) "胜者" else "负者"
            return "第${groups[2]}场$side"
        }

        SaiXunText.captures("""^Winner\s+(?:of\s+)?Semi(?:[\s-]*Finals?)?\s+(\S+)$""", text)?.let { groups ->
            val semiNo = normalizeOrdinalToken(groups[1])
            if (SaiXunText.isAllDigits(semiNo)) return "半决赛${semiNo}胜者"
        }

        return text
    }

    fun localizeCountryName(value: String?): String {
        val text = SaiXunText.trimmed(value)
        if (text.isEmpty()) return ""
        if (SaiXunText.containsCJK(text)) return text
        return SaiXunTables.countryNameMap[text.lowercase()] ?: text
    }

    fun sanitizeFlagEmoji(value: String?): String {
        val text = SaiXunText.trimmed(value)
        if (text.isEmpty()) return ""
        // 黑色旗帜基座（U+1F3F4）：所有细分地区旗帜改走本地图片。
        if (text.codePointAt(0) == 0x1F3F4) return ""
        return text
    }

    fun resolvePlayerFlag(flagEmoji: String?, countryCode: String?): SaiXunFlag {
        val code = SaiXunText.trimmed(countryCode).lowercase()
        return when (code) {
            "gb-eng", "eng" -> SaiXunFlag(
                type = SaiXunFlag.Kind.IMAGE,
                value = SaiXunTables.subdivisionFlagImages["eng"].orEmpty(),
            )
            "gb-sct", "sct" -> SaiXunFlag(
                type = SaiXunFlag.Kind.IMAGE,
                value = SaiXunTables.subdivisionFlagImages["sct"].orEmpty(),
            )
            "gb-wls", "wls" -> SaiXunFlag(
                type = SaiXunFlag.Kind.IMAGE,
                value = SaiXunTables.subdivisionFlagImages["wls"].orEmpty(),
            )
            "gb-nir", "nir" -> SaiXunFlag(
                type = SaiXunFlag.Kind.IMAGE,
                value = "/static/flags/nir.png",
            )
            else -> {
                val emoji = SaiXunText.trimmed(flagEmoji)
                if (emoji.isEmpty()) {
                    SaiXunFlag(type = SaiXunFlag.Kind.NONE, value = "")
                } else {
                    SaiXunFlag(type = SaiXunFlag.Kind.EMOJI, value = emoji)
                }
            }
        }
    }

    private fun titleWithYearAndSuffix(label: String, year: String, suffix: String): String {
        if (label.isEmpty()) return ""
        val sb = StringBuilder(label)
        if (year.isNotEmpty()) sb.append(' ').append(year)
        if (suffix.isNotEmpty()) sb.append('（').append(suffix).append('）')
        return sb.toString()
    }

    private fun extractTournamentYear(text: String): String {
        val matches = YEAR_REGEX.findAll(text).toList()
        return matches.lastOrNull()?.value.orEmpty()
    }

    private fun stripYearFromTitle(text: String, year: String): String {
        if (year.isEmpty()) return SaiXunText.trimmed(text)
        val index = text.lastIndexOf(year)
        if (index < 0) return SaiXunText.trimmed(text)

        var result = text.substring(0, index) + text.substring(index + year.length)
        result = SaiXunText.replacingLiteral("""\s{2,}""", result, " ", ignoreCase = false)
        result = SaiXunText.replacing("""\s+([)\]\-])""", result, ignoreCase = false) { it.groupValues[1] }
        result = SaiXunText.replacing("""([(\[\-])\s+""", result, ignoreCase = false) { it.groupValues[1] }
        return SaiXunText.trimmed(result)
    }

    private fun localizeTournamentSeries(text: String): String {
        if (text.isEmpty()) return ""
        return SaiXunTables.tournamentSeriesTranslations
            .firstOrNull { SaiXunText.hasMatch(it.pattern, text) }
            ?.zh
            .orEmpty()
    }

    private fun normalizeOrdinalToken(value: String?): String {
        val text = SaiXunText.trimmed(value)
        if (text.isEmpty()) return ""
        if (SaiXunText.isAllDigits(text)) return text

        val normalized = SaiXunText.replacingLiteral("""[^a-z0-9]+""", text.lowercase(), "", ignoreCase = false)
        return SaiXunTables.ordinalWordNumbers[normalized] ?: text
    }

    private fun normalizeRoundKey(value: String?): String {
        val lowered = SaiXunText.trimmed(value).lowercase()
        val underscored = SaiXunText.replacingLiteral("""[^a-z]+""", lowered, "_", ignoreCase = false)
        return underscored.trim('_')
    }

    private fun localizeRoundQualifier(value: String?): String {
        val text = SaiXunText.trimmed(value)
        if (SaiXunText.hasMatch("""^held\s*over$""", text)) return "保留赛"
        return localizeLeagueStageSuffix(text)
    }

    private fun localizeLeagueStageSuffix(value: String?): String {
        val text = SaiXunText.trimmed(value)
        if (text.isEmpty()) return ""

        var result = text
        result = SaiXunText.replacingLiteral("""\bStage One\b""", result, "第一阶段")
        result = SaiXunText.replacingLiteral("""\bStage Two\b""", result, "第二阶段")
        result = SaiXunText.replacingLiteral("""\bStage Three\b""", result, "第三阶段")
        result = SaiXunText.replacing("""\bW(?:EE)?K\s*(\d+)\b""", result) { "第${it.groupValues[1]}周" }
        result = SaiXunText.replacingLiteral("""\bWinners Group\b""", result, "胜者组")
        result = SaiXunText.replacing("""\bGroup\s+(\d+)\b""", result) { "第${it.groupValues[1]}组" }
        result = SaiXunText.replacingLiteral("""\s*&\s*Final\b""", result, "及决赛")
        result = SaiXunText.replacingLiteral("""\s*/\s*""", result, " / ", ignoreCase = false)
        result = SaiXunText.replacingLiteral("""\s{2,}""", result, " ", ignoreCase = false)
        return SaiXunText.trimmed(result)
    }
}
