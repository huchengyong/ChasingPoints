package cn.dianzaozao.zhuifen.core.config

/** 合规收口：与小程序 `utils/compliance-mode.js` 及 iOS `AppFlags` 保持一致。 */
object AppFlags {
    const val complianceMode: Boolean = true

    val canShowSocialPublishing: Boolean
        get() = !complianceMode

    val canShowPaidMembershipEntry: Boolean
        get() = !complianceMode

    val canShowUserTournamentActions: Boolean
        get() = !complianceMode
}
