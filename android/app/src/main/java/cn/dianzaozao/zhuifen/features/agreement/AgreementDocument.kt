package cn.dianzaozao.zhuifen.features.agreement

/** 应用内静态协议正文，与官网 `website/data/legal.ts` 及 iOS `AgreementDocument.swift` 保持一致。 */
data class AgreementSection(
    val title: String,
    val paragraphs: List<String>,
)

data class AgreementDocument(
    val navigationTitle: String,
    val title: String,
    val updatedAt: String,
    val sections: List<AgreementSection>,
)

object AgreementContent {
    val userAgreement = AgreementDocument(
        navigationTitle = "用户协议",
        title = "追分用户服务协议",
        updatedAt = "更新日期：2026年12月22日",
        sections = listOf(
            AgreementSection(
                title = "一、总则",
                paragraphs = listOf(
                    "欢迎您使用追分！本协议是您与上海点早早互联网络科技有限公司（以下简称“我们”）之间关于使用追分服务所订立的协议。请您仔细阅读本协议，您访问或使用追分，即表示您已阅读并同意受本协议的约束。",
                ),
            ),
            AgreementSection(
                title = "二、服务内容",
                paragraphs = listOf(
                    "1. 追分为用户提供台球比赛记录、数据分析、对手匹配与球馆信息查询等服务。",
                    "2. 用户可以通过本应用记录个人比赛数据，查看排行榜，与其他用户进行好友互动和约球。",
                    "3. 我们会不断完善和优化服务内容，为用户提供更好的体验。",
                ),
            ),
            AgreementSection(
                title = "三、用户账号",
                paragraphs = listOf(
                    "1. 用户在使用部分服务前需要注册账号。注册时，用户应当提供真实、准确、完整的信息。",
                    "2. 用户应当妥善保管自己的账号和验证码，对账号下的所有活动负责。",
                    "3. 如发现账号被盗用或其他安全问题，用户应立即联系我们处理。",
                ),
            ),
            AgreementSection(
                title = "四、用户行为规范",
                paragraphs = listOf(
                    "1. 用户在使用本服务时，应遵守国家法律法规和社会公德。",
                    "2. 用户不得利用本服务从事任何违法违规活动。",
                    "3. 用户不得在昵称、头像、球馆信息、反馈或其他内容中发布违法、色情、侮辱、骚扰、侵权或虚假信息，也不得干扰服务正常运行。",
                    "4. 如发现不良内容或不当行为，您可通过用户主页、球馆详情页或「设置 → 帮助、投诉与举报」提交举报，也可将对方加入黑名单。我们会在收到举报后 24 小时内审核，并对确认违规的内容予以移除、对违规账号采取限制或封禁措施。",
                ),
            ),
            AgreementSection(
                title = "五、知识产权",
                paragraphs = listOf(
                    "1. 追分的所有内容，包括但不限于文字、图片、软件、音频、视频等，均受著作权法保护。",
                    "2. 未经我们书面许可，用户不得复制、修改、传播或以其他方式使用上述内容。",
                ),
            ),
            AgreementSection(
                title = "六、免责声明",
                paragraphs = listOf(
                    "1. 对于因不可抗力或非我们过错导致的服务中断，我们将在合理范围内尽力恢复，不承担因此造成的间接损失。",
                    "2. 用户因自身原因造成的损失，我们不承担责任。",
                ),
            ),
            AgreementSection(
                title = "七、协议修改",
                paragraphs = listOf(
                    "我们保留根据业务发展修改本协议的权利。修改后的协议将在应用内及官网公布，并注明更新日期。重大变更时，我们会通过适当方式提示您。",
                ),
            ),
            AgreementSection(
                title = "八、联系我们",
                paragraphs = listOf(
                    "运营主体：上海点早早互联网络科技有限公司",
                    "如您对本协议有任何疑问、投诉或举报，请通过应用内「设置 → 帮助、投诉与举报」提交，或通过以下方式联系我们：",
                    "邮箱：service@dianzaozao.com\n电话：021-50583611\n官网：https://www.zhuifen.cn/contact",
                ),
            ),
        ),
    )

    val privacyPolicy = AgreementDocument(
        navigationTitle = "隐私政策",
        title = "追分隐私政策",
        updatedAt = "更新日期：2026年12月30日",
        sections = listOf(
            AgreementSection(
                title = "引言",
                paragraphs = listOf(
                    "追分由上海点早早互联网络科技有限公司（以下简称“我们”，个人信息处理者）运营。我们非常重视用户的隐私保护，本隐私政策旨在向您说明我们如何收集、使用、存储、共享和保护您的个人信息，以及您如何行使相关权利。",
                ),
            ),
            AgreementSection(
                title = "一、我们收集的信息与系统权限说明",
                paragraphs = listOf(
                    "1. 账号信息：当您注册或登录账号时，我们会收集您的手机号码（用于注册、登录及注销短信验证），以及您设置的昵称、头像。",
                    "2. 比赛与互动数据：您在使用应用时产生的比分、对手、对局时间、段位排行、好友与黑名单关系、约球记录、装备信息、反馈或举报记录，以及您主动提交的球馆信息或线下球馆开台凭证截图。",
                    "3. 基础应用与网络信息：为保障接口通信、图片加载与实时对局连接稳定，我们使用 IP 地址、应用版本号（User-Agent）和网络连接状态；IP 地址还用于限制短信发送频率和保障账号安全。我们不进行跨应用跟踪，也不开展个性化广告投放。",
                    "4. 系统权限说明（均为可选授权，拒绝不影响核心计分功能）：\n- 位置权限（仅使用期间）：用于查找附近球馆；添加球馆时把您提交时的位置保存为该球馆的坐标，审核通过后随球馆信息展示；签到时用于核对您是否到店，签到记录不保存您的经纬度；我们不申请后台定位权限。\n- 相机权限：用于扫描对手匹配二维码与裁判码；拒绝后仍可手动输入匹配码。\n- 相册权限：通过系统图片选择器读取您选中的图片，用于上传头像、球馆图片或活动凭证；保存战绩海报时仅申请写入相册权限。",
                ),
            ),
            AgreementSection(
                title = "二、信息的使用",
                paragraphs = listOf(
                    "1. 提供核心服务：用于实现比赛记录、战绩统计、段位计算、附近球馆查询、扫码开局与约球互动等功能。",
                    "2. 安全保障与合规审核：用于账号鉴权、防作弊、风控识别、举报核查及违规内容处理。",
                    "3. 服务通知：在您使用相关功能时向您发送对局、好友及审核结果等必要服务消息。",
                    "4. 我们不会将您的个人信息用于跨应用跟踪或广告画像。",
                ),
            ),
            AgreementSection(
                title = "三、信息的存储与保护",
                paragraphs = listOf(
                    "1. 存储地点：我们在中国境内收集和产生的个人信息存储于中国境内服务器。",
                    "2. 安全措施：我们采用 HTTPS/WSS 加密传输，并使用系统安全存储（iOS Keychain / Android Keystore）保护登录凭据，同时通过访问控制保护服务端数据。",
                    "3. 保存期限：我们仅在实现产品功能和履行法定义务所需的期限内保留您的个人信息。",
                ),
            ),
            AgreementSection(
                title = "四、信息的共享与第三方服务说明",
                paragraphs = listOf(
                    "1. 原生 iOS 与 Android 客户端未集成第三方广告、跨应用跟踪或统计分析 SDK。",
                    "2. 为完成必要的基础设施服务，我们可能在最小必要范围内使用以下服务端供应商：\n- 阿里云短信服务：用于发送登录与注销短信验证码，仅处理您的手机号码。\n- 七牛云对象存储/CDN：用于存储与加速分发您主动上传的头像、球馆及凭证图片。",
                    "3. 除上述情形、获得您明确授权、法律法规要求或保护公共利益外，我们不会向无关第三方共享您的个人信息。",
                ),
            ),
            AgreementSection(
                title = "五、您的权利与账号注销",
                paragraphs = listOf(
                    "1. 查阅与更正：您可以在应用内随时查看和修改您的昵称、头像、常用球种及装备信息，并在「设置」中查看已收集个人信息清单和与第三方共享个人信息清单。",
                    "2. 权限管理与隐私设置：您可以在系统设置中随时撤回位置、相机或相册授权，并在「设置」中开启隐藏战绩、仅允许好友约球或管理黑名单。",
                    "3. 账号注销：已绑定手机号的用户可在应用内通过「设置 → 注销账号」，完成短信验证后立即注销。注销完成后，我们将删除您的个人资料、手机号绑定、第三方授权关联、社交关系与当前登录会话；涉及其他玩家的历史对局记录将做匿名化处理，无法再识别到您的个人身份。",
                    "4. 如需协助注销或行使其他个人信息权利，请发送邮件至 service@dianzaozao.com 或访问 https://www.zhuifen.cn/contact。",
                ),
            ),
            AgreementSection(
                title = "六、未成年人保护",
                paragraphs = listOf(
                    "我们非常重视对未成年人个人信息的保护。如果您是未成年人，请在监护人陪同下阅读本政策，并在取得监护人同意后使用我们的服务。",
                ),
            ),
            AgreementSection(
                title = "七、政策更新",
                paragraphs = listOf(
                    "我们可能会根据业务变化更新本隐私政策。更新后的政策将在应用内及官网公布，并注明更新日期。重大变更时，我们会通过适当方式提示您。",
                ),
            ),
            AgreementSection(
                title = "八、联系我们",
                paragraphs = listOf(
                    "个人信息处理者：上海点早早互联网络科技有限公司",
                    "如您对本隐私政策有任何疑问、建议或投诉，请通过应用内「设置 → 帮助、投诉与举报」联系我们，或发送邮件至 service@dianzaozao.com、致电 021-50583611、访问官网 https://www.zhuifen.cn/contact。我们将在 15 个工作日内回复您的请求。",
                ),
            ),
        ),
    )

    /** 应用商店要求的两份清单（安卓独有）；须与隐私政策一致，改政策时一起改。 */
    val collectedInfoList = AgreementDocument(
        navigationTitle = "已收集个人信息清单",
        title = "已收集个人信息清单",
        updatedAt = "更新日期：2026年12月30日",
        sections = listOf(
            collected("手机号码", "注册、登录和注销账号时验证身份", "登录、注销账号"),
            collected("昵称、头像", "展示账号身份", "编辑资料时填写，对手、好友和排行榜可见"),
            collected("对局记录（比分、对手、对局时间、段位）", "记分、战绩统计、段位和排行", "开局和记分时"),
            collected("好友、黑名单和约球记录", "好友管理和约球", "添加好友、拉黑、发起或接受约球时"),
            collected("装备信息", "管理装备并关联到对局", "添加和使用装备时"),
            collected("位置信息（经纬度）", "查找附近球馆，添加球馆时保存球馆坐标，签到时核对是否到店（签到记录不保存经纬度）", "授权定位后使用附近球馆、到店添加球馆和有坐标球馆签到时"),
            collected("球馆信息和打卡记录", "收录球馆、展示到场打卡", "添加球馆、打卡时；打卡的昵称和时间其他用户可见"),
            collected("图片（头像、开台凭证截图）", "设置头像、审核开台凭证", "你从系统图片选择器选中并上传时"),
            collected("反馈内容和联系方式（选填）", "处理反馈、投诉和举报并回复", "提交帮助、投诉与举报时"),
            collected("IP 地址、应用版本号、网络连接状态", "保障接口通信、限制短信发送频率和账号安全", "使用应用联网时"),
        ),
    )

    val thirdPartySharingList = AgreementDocument(
        navigationTitle = "与第三方共享个人信息清单",
        title = "与第三方共享个人信息清单",
        updatedAt = "更新日期：2026年12月30日",
        sections = listOf(
            shared(
                name = "阿里云短信服务（阿里云计算有限公司）",
                info = "手机号码",
                purpose = "发送登录、注销验证码",
                scene = "获取短信验证码时",
                method = "由我们的服务器通过接口传输",
            ),
            shared(
                name = "七牛云对象存储/CDN（上海七牛信息技术有限公司）",
                info = "你上传的头像和凭证图片；上传、加载图片时的 IP 地址和应用版本号",
                purpose = "存储和分发图片",
                scene = "上传头像或开台凭证、浏览图片时",
                method = "应用直接上传和访问",
            ),
            AgreementSection(
                title = "第三方 SDK",
                paragraphs = listOf("应用未嵌入第三方广告、统计、推送、支付或地图 SDK。"),
            ),
        ),
    )

    private fun collected(name: String, purpose: String, scene: String) = AgreementSection(
        title = name,
        paragraphs = listOf("使用目的：$purpose", "使用场景：$scene"),
    )

    private fun shared(name: String, info: String, purpose: String, scene: String, method: String) = AgreementSection(
        title = name,
        paragraphs = listOf("共享信息：$info", "使用目的：$purpose", "使用场景：$scene", "共享方式：$method"),
    )
}
