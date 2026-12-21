package cn.dianzaozao.zhuifen.features.match.rules

import kotlinx.serialization.Serializable

/** 扫码 / 选对手时的对手摘要；`id` 系列与名称系列各自按小程序顺序兜底。 */
data class StartMatchOpponent(
    val id: Long? = null,
    val userId: Long? = null,
    val nickname: String? = null,
    val name: String? = null,
    val avatar: String? = null,
    val opponentId: Long? = null,
    val opponentName: String? = null,
    val opponentAvatar: String? = null,
)

/** `POST /api/match/start` 的请求体；null 字段不编码（`explicitNulls = false`）。 */
@Serializable
data class StartMatchRequest(
    val gameType: Int? = null,
    val inviteToken: String? = null,
    val opponentId: Long? = null,
    val opponentName: String? = null,
    val opponentAvatar: String? = null,
    val matchMode: String? = null,
    val visibility: String? = null,
    val snookerRulesVersion: Int? = null,
    val snookerFormat: String? = null,
    val snookerTargetWins: Int? = null,
    val bestOfFrames: Int? = null,
    val startingActor: Int? = null,
    val matchFormat: String? = null,
    val targetWins: Int? = null,
) {
    /** 邀请 token 是凭证，任何打印都要遮住。 */
    override fun toString(): String {
        val token = when {
            inviteToken == null -> ""
            inviteToken.isEmpty() -> ""
            else -> "<redacted>"
        }
        return "StartMatchRequest(gameType=${gameType?.toString() ?: "null"}, inviteToken=$token)"
    }
}

data class StartMatchModeOption(
    val label: String,
    val matchMode: String,
    val visibility: String,
)

data class NormalizedStartMatchOptions(
    val matchMode: String,
    val visibility: String,
)

/** 逐条对应小程序 `utils/start-match.js` 与 iOS `StartMatch.swift`。 */
object StartMatch {
    /** 扫码确认页的对局类型选项：练习赛可私密，排位赛必须公开。 */
    val modeOptions: List<StartMatchModeOption> = listOf(
        StartMatchModeOption(
            label = "练习赛（默认私密，不影响竞技权益）",
            matchMode = "practice",
            visibility = "private",
        ),
        StartMatchModeOption(
            label = "练习赛（公开展示，不影响竞技权益）",
            matchMode = "practice",
            visibility = "public",
        ),
        StartMatchModeOption(
            label = "排位赛（公开展示，需结束确认）",
            matchMode = "ranked",
            visibility = "public",
        ),
    )

    fun validate(payload: StartMatchRequest = StartMatchRequest()): String {
        val gameType = payload.gameType ?: 0
        val inviteToken = payload.inviteToken.orEmpty().trim()
        val opponentId = payload.opponentId ?: 0L
        if (inviteToken.isEmpty() && opponentId <= 0L) {
            return "请选择有效的平台对手"
        }
        val mode = payload.matchMode.orEmpty()
        val visibility = payload.visibility.orEmpty()
        if (mode.isNotEmpty() && mode != "practice" && mode != "ranked") {
            return "请选择有效的对局模式"
        }
        if (visibility.isNotEmpty() && visibility != "private" && visibility != "public") {
            return "请选择有效的公开范围"
        }
        if (mode == "ranked" && visibility == "private") {
            return "排位赛必须公开展示"
        }
        if (gameType == 1) {
            // JS 的 `snooker_rules_version || 2` 把 0 也当成未设置。
            val rawRulesVersion = payload.snookerRulesVersion ?: 0
            val rulesVersion = if (rawRulesVersion == 0) 2 else rawRulesVersion
            if (rulesVersion != 1 && rulesVersion != 2) {
                return "不支持的斯诺克规则版本"
            }
            if (rulesVersion == 2) {
                val format = payload.snookerFormat.orEmpty()
                val targetWins = payload.snookerTargetWins ?: 0
                when (format) {
                    "free" -> {
                        if (targetWins != 0) return "自由局数不能设置目标胜局"
                    }
                    "race_to" -> {
                        if (targetWins < 1 || targetWins > 25) return "抢N局目标必须在1至25之间"
                    }
                    else -> {
                        val bestOfFrames = payload.bestOfFrames ?: 0
                        val startingActor = payload.startingActor ?: 0
                        if (bestOfFrames <= 0 || bestOfFrames % 2 == 0) return "斯诺克总局数必须为正奇数"
                        if (startingActor != 1 && startingActor != 2) return "请选择首局开球方"
                    }
                }
            }
        }
        if (gameType == 3 || gameType == 4) {
            val format = payload.matchFormat.orEmpty()
            val targetWins = payload.targetWins ?: 0
            when (format) {
                "" -> {
                    if (targetWins != 0) return "请选择有效的赛制"
                }
                "free" -> {
                    if (targetWins != 0) return "自由局数不能设置目标胜局"
                }
                "race_to" -> {
                    if (targetWins < 1 || targetWins > 65) return "抢N局目标必须在1至65之间"
                }
                "legacy" -> Unit
                else -> return "请选择有效的赛制"
            }
        }
        return ""
    }

    fun normalizeOptions(
        matchMode: String? = null,
        visibility: String? = null,
    ): NormalizedStartMatchOptions {
        val rawMode = matchMode.orEmpty()
        val mode = if (rawMode.isEmpty()) "ranked" else rawMode
        val normalizedMode = if (mode == "practice" || mode == "ranked") mode else "ranked"
        val fallbackVisibility = if (normalizedMode == "practice") "private" else "public"
        val rawVisibility = visibility.orEmpty()
        val resolvedVisibility = if (rawVisibility.isEmpty()) fallbackVisibility else rawVisibility
        return NormalizedStartMatchOptions(
            matchMode = normalizedMode,
            visibility = if (normalizedMode == "ranked") {
                "public"
            } else if (resolvedVisibility == "public") {
                "public"
            } else {
                "private"
            },
        )
    }

    fun buildPayload(
        gameType: Int? = null,
        opponent: StartMatchOpponent = StartMatchOpponent(),
        matchMode: String? = null,
        visibility: String? = null,
        inviteToken: String? = null,
    ): StartMatchRequest {
        val options = normalizeOptions(matchMode = matchMode, visibility = visibility)
        val normalizedToken = inviteToken.orEmpty().trim()
        val resolvedGameType = gameType ?: 0

        val useToken = normalizedToken.isNotEmpty()
        val resolvedOpponentId = if (useToken) {
            null
        } else {
            listOfNotNull(opponent.id, opponent.userId, opponent.opponentId)
                .firstOrNull { it != 0L } ?: 0L
        }
        val resolvedOpponentName = if (useToken) {
            null
        } else {
            listOfNotNull(opponent.nickname, opponent.name, opponent.opponentName)
                .firstOrNull { it.isNotEmpty() } ?: "对手"
        }
        val resolvedOpponentAvatar = if (useToken) {
            null
        } else {
            listOfNotNull(opponent.avatar, opponent.opponentAvatar)
                .firstOrNull { it.isNotEmpty() } ?: ""
        }

        val isSnooker = resolvedGameType == 1
        val isPool = resolvedGameType == 3 || resolvedGameType == 4

        return StartMatchRequest(
            gameType = resolvedGameType,
            inviteToken = if (useToken) normalizedToken else null,
            opponentId = resolvedOpponentId,
            opponentName = resolvedOpponentName,
            opponentAvatar = resolvedOpponentAvatar,
            matchMode = options.matchMode,
            visibility = options.visibility,
            snookerRulesVersion = if (isSnooker) 2 else null,
            snookerFormat = if (isSnooker) "free" else null,
            snookerTargetWins = if (isSnooker) 0 else null,
            matchFormat = if (isPool) "free" else null,
            targetWins = if (isPool) 0 else null,
        )
    }
}
