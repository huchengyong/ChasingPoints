package cn.dianzaozao.zhuifen.features.rank

import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.serialization.Serializable

/** 段位配置里的规则版本；`rulesEffectiveAt` 为空表示未排期。 */
data class RankRulesMeta(
    val rulesVersion: Int,
    val rulesEffectiveAt: String,
) {
    companion object {
        val LEGACY = RankRulesMeta(rulesVersion = 0, rulesEffectiveAt = "")
    }
}

/** `GET /api/public/rank/configs`：段位列表与规则版本来自同一份公开配置。 */
data class RankConfigs(
    val rankList: List<RankItem>,
    val rules: RankRulesMeta,
)

/** 段位说明的读取入口：段位配置公开可读，用户段位仍需登录。 */
class RankExplainApi(
    private val session: SessionStore,
) {
    suspend fun configs(): RankConfigs {
        val response: RankConfigsResponse = session.optionalAuthRequest("/api/public/rank/configs")
        return RankConfigs(
            rankList = response.list.orEmpty(),
            rules = RankRulesMeta(
                rulesVersion = response.rulesVersion,
                rulesEffectiveAt = response.rulesEffectiveAt,
            ),
        )
    }

    @Serializable
    private data class RankConfigsResponse(
        val list: List<RankItem>? = null,
        val rulesVersion: Int = 0,
        val rulesEffectiveAt: String = "",
    )
}
