package cn.dianzaozao.zhuifen.core.domain

/** 球种目录，顺序与小程序 `utils/game-types.js` 及 iOS `GameTypeCatalog` 一致。 */
data class GameTypeOption(
    val value: Int,
    /** chinese_eight / nine_ball / snooker / american_nine。 */
    val key: String,
    val label: String,
) {
    val id: Int
        get() = value
}

object GameTypeCatalog {
    val ordered: List<GameTypeOption> = listOf(
        GameTypeOption(value = 3, key = "chinese_eight", label = "中式八球"),
        GameTypeOption(value = 2, key = "nine_ball", label = "九球追分"),
        GameTypeOption(value = 1, key = "snooker", label = "斯诺克"),
        GameTypeOption(value = 4, key = "american_nine", label = "美式九球"),
    )

    fun label(gameType: Int, fallback: String = "台球"): String =
        ordered.firstOrNull { it.value == gameType }?.label ?: fallback

    fun key(gameType: Int): String? =
        ordered.firstOrNull { it.value == gameType }?.key

    fun valueForKey(key: String): Int? =
        ordered.firstOrNull { it.key == key }?.value

    fun isSupported(gameType: Int): Boolean =
        ordered.any { it.value == gameType }
}
