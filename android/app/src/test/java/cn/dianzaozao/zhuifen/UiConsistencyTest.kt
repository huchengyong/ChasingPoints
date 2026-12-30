package cn.dianzaozao.zhuifen

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 扫描源码的界面写法回归，规则与 iOS `DesignSystemContractTests` 一致。 */
class UiConsistencyTest {
    private val sourceDir = File("src/main/java")
    private val emoji = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{2B00}-\\x{2BFF}\\x{FE0F}]")
    private val dashScore = Regex("[Ss]core[^\"\\n]*\\}\\s*-\\s*\\$[^\"\\n]*[Ss]core")
    private val oldWording = Regex("段位分|发起(一场)?\\s?PK|开始新的\\s?PK")

    /** 表情在不同系统上长得不一样，用图标；比分写成「7 : 4」；「发起对局」「排位分」各只有一种叫法。 */
    @Test
    fun sourcesUseOneWordingScoreStyleAndIconsInsteadOfEmoji() {
        assertTrue(listOf("🏆", "⚫", "9️⃣").all(emoji::containsMatchIn))
        assertFalse(emoji.containsMatchIn("设置 → 帮助"))
        assertTrue(dashScore.containsMatchIn("\"\${item.myScore} - \${item.opponentScore}\""))

        val files = sourceDir.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("应扫描到安卓源码", files.isNotEmpty())

        val violations = files.flatMap { file ->
            file.readLines().flatMapIndexed { index, line ->
                val place = "${file.name}:${index + 1}"
                buildList {
                    if (emoji.containsMatchIn(line)) add("$place: 界面图标不使用表情")
                    if (dashScore.containsMatchIn(line)) add("$place: 比分使用「a : b」")
                    if (oldWording.containsMatchIn(line)) add("$place: 统一使用「发起对局」「排位分」")
                }
            }
        }
        assertEquals(emptyList<String>(), violations)
    }

    /** 图片加载中或失败时，占位内容会被撑到整格大小；图标要先包一层居中的 Box，否则会被放大。 */
    @Test
    fun remoteImagePlaceholderIconsKeepTheirOwnSize() {
        val directIcon = Regex("placeholder = \\{\\s*\\w*Icon\\(")
        assertTrue(directIcon.containsMatchIn("placeholder = {\n    Icon("))

        val violations = sourceDir.walkTopDown()
            .filter { it.extension == "kt" && directIcon.containsMatchIn(it.readText()) }
            .map { it.name }
            .toList()
        assertEquals(emptyList<String>(), violations)
    }

    /** 对局记录里「胜利」是结果状态，用成功色，不用品牌金。 */
    @Test
    fun matchHistoryWinBadgeUsesSuccessColor() {
        val source = File(sourceDir, "cn/dianzaozao/zhuifen/features/match/history/MatchHistoryScreen.kt").readText()
        val badge = source.substringAfter("private fun OutcomeBadge(").substringBefore("\n}\n")
        assertTrue(badge.contains("color = if (isWin) palette.success else"))
        assertFalse(badge.contains("AppTheme.primary"))
    }
}
