package cn.dianzaozao.zhuifen.features.spectate

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 公开观赛列表项，字段与 `backend/chasing_points.api` 的 `PublicMatchListItem` 对齐。
 */
@Serializable
data class SpectatorMatch(
    val id: Long = 0L,
    val gameType: Int = 0,
    val gameTypeName: String = "",
    val matchMode: String? = null,
    val status: Int = 1,
    @SerialName("player1_id")
    val player1Id: Long = 0L,
    @SerialName("player1_name")
    val player1Name: String = "",
    @SerialName("player1_avatar")
    val player1Avatar: String = "",
    @SerialName("player2_id")
    val player2Id: Long = 0L,
    @SerialName("player2_name")
    val player2Name: String = "",
    @SerialName("player2_avatar")
    val player2Avatar: String = "",
    @SerialName("player1_score")
    val player1Score: Int = 0,
    @SerialName("player2_score")
    val player2Score: Int = 0,
    val durationSeconds: Long = 0L,
    val endTime: String? = null,
)

data class SpectatorMatchPage(
    val items: List<SpectatorMatch>,
    val total: Int,
)

data class SpectatorPlayer(
    val id: Long,
    val name: String,
    val avatar: String,
    val score: Int,
    val isMe: Boolean,
    val outcome: Outcome?,
) {
    enum class Outcome(val rawValue: String) {
        WINNER("winner"),
        LOSER("loser"),
    }
}

/**
 * 列表卡片的展示模型；「我」的标记按当前用户身份组装。
 */
data class SpectatorMatchCard(
    val id: Long,
    val rawStatus: Int,
    val isLive: Boolean,
    val isMine: Boolean,
    val metaText: String,
    val statusText: String,
    val players: List<SpectatorPlayer>,
)
