# NATIVE ANDROID GUIDE

适用于 `android/` 原生 Kotlin + Jetpack Compose 用户端，同时遵循[仓库指南](../AGENTS.md)。最低支持版本保持 **minSdk 26（Android 8.0）**，`compileSdk = 36` / `targetSdk = 36`，JVM 字节码目标 17；不要把 UniApp 的 JS、rpx、WXSS 或页面生命周期规则套到原生端。

## 关键入口
| 任务 | 位置 |
| --- | --- |
| 构建脚本、版本目录、签名模板与 R8 混淆 | [app/build.gradle.kts](app/build.gradle.kts)、[gradle/libs.versions.toml](gradle/libs.versions.toml)、[signing.properties.example](signing.properties.example)、[app/proguard-rules.pro](app/proguard-rules.pro) |
| 应用清单与资源（主题、文案、图标、Drawable） | [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml)、[app/src/main/res/](app/src/main/res/) |
| 应用入口、依赖容器、App Links 与 Edge-to-Edge 宿主 | [ChasingPointsApp.kt](app/src/main/java/cn/dianzaozao/zhuifen/ChasingPointsApp.kt)、[MainActivity.kt](app/src/main/java/cn/dianzaozao/zhuifen/MainActivity.kt) |
| 构建环境与合规开关 | [core/config/](app/src/main/java/cn/dianzaozao/zhuifen/core/config/)（`AppConfiguration`、`AppFlags`） |
| HTTP 客户端、七牛上传、错误映射与查询串编码 | [core/network/](app/src/main/java/cn/dianzaozao/zhuifen/core/network/)（`ApiClient`、`ApiError`、`ApiQuery`、`QiniuUploader`） |
| 平台工具（二维码、零 GMS 定位/GCJ-02、网络监听与海报导出） | [core/platform/](app/src/main/java/cn/dianzaozao/zhuifen/core/platform/)（`QrCodeGenerator`、`LocationProvider.kt`、`NetworkMonitor.kt`、`PosterExporter.kt`） |
| 通用 WebSocket 实时通道引擎 | [core/realtime/](app/src/main/java/cn/dianzaozao/zhuifen/core/realtime/)（`RealtimeConnection`、`UserRealtime`、`MatchRealtime`、`RealtimeReconnect`） |
| 会话、Keystore + DataStore 凭据与认证请求 | [core/session/](app/src/main/java/cn/dianzaozao/zhuifen/core/session/)（`SessionStore`、`KeystoreDataStoreCredentialStore`） |
| 状态加载、分页历史与失败反馈 | [core/state/](app/src/main/java/cn/dianzaozao/zhuifen/core/state/)（`ResourceLoader`、`PagedHistoryList`、`LoadFailure`） |
| 领域规则、常用球种、时间、CDN 与会员身份 | [core/domain/](app/src/main/java/cn/dianzaozao/zhuifen/core/domain/)（`AppFormat`、`ServerClock`、`CdnAsset`、`GameTypeCatalog`、`GameTypePreference`、`DefaultAvatar`、`MemberIdentity`） |
| 全量路由、5-Tab 导航壳、活动角标与全局实时同步 | [app/](app/src/main/java/cn/dianzaozao/zhuifen/app/)（`AppRoute.kt`、`AppNavigator.kt`、`MainTabScaffold.kt`、`ActivityStore.kt`、`AppRealtime.kt`） |
| 业务功能模块与用户级缓存 | [features/](app/src/main/java/cn/dianzaozao/zhuifen/features/)（首页/赛讯/消息/个人页、登录设置、战绩/排行/观赛/球馆/规则百科、好友/约球/PK 报表、荣誉/赛季/装备及 [GearStore.kt](app/src/main/java/cn/dianzaozao/zhuifen/features/gear/GearStore.kt)、外链承接 [linkentry/](app/src/main/java/cn/dianzaozao/zhuifen/features/linkentry/)、对局闭环 [match/](app/src/main/java/cn/dianzaozao/zhuifen/features/match/)：`rules`/`start`/`live`/`report`/`detail`/`replay`/`share`/`gear`/`history`） |
| 主题色板、外观偏好与共享 Compose 组件 | [ui/theme/](app/src/main/java/cn/dianzaozao/zhuifen/ui/theme/)、[ui/components/](app/src/main/java/cn/dianzaozao/zhuifen/ui/components/) |
| 可控 JVM 单元测试与亮/暗快照支架 | [app/src/test/java/cn/dianzaozao/zhuifen/](app/src/test/java/cn/dianzaozao/zhuifen/)（含 [SnapshotTestSupport.kt](app/src/test/java/cn/dianzaozao/zhuifen/SnapshotTestSupport.kt)、[SharedUiSnapshotTest.kt](app/src/test/java/cn/dianzaozao/zhuifen/SharedUiSnapshotTest.kt)、[Phase1SnapshotTest.kt](app/src/test/java/cn/dianzaozao/zhuifen/Phase1SnapshotTest.kt)、[Phase2ASnapshotTest.kt](app/src/test/java/cn/dianzaozao/zhuifen/Phase2ASnapshotTest.kt)、[Phase2BSnapshotTest.kt](app/src/test/java/cn/dianzaozao/zhuifen/Phase2BSnapshotTest.kt)、[Phase3SnapshotTest.kt](app/src/test/java/cn/dianzaozao/zhuifen/Phase3SnapshotTest.kt)、[Phase4SnapshotTest.kt](app/src/test/java/cn/dianzaozao/zhuifen/Phase4SnapshotTest.kt)、[Phase5ASnapshotTest.kt](app/src/test/java/cn/dianzaozao/zhuifen/Phase5ASnapshotTest.kt)、[Phase5BSnapshotTest.kt](app/src/test/java/cn/dianzaozao/zhuifen/Phase5BSnapshotTest.kt)） |

## 会话与资料边界
- 认证请求统一复用 `SessionStore.authorizedRequest` / `authorizedPost`，访客可读接口用 `optionalAuthRequest`，查询串走 `ApiQuery.path`；页面不自建 OkHttp 请求路径、手动拼接 token 或重复实现刷新/全局失效导航。
- 保留普通 401 的单飞刷新与一次重放、明确 `SESSION_INVALID` 的清理规则，以及暂时性网络/5xx 失败不误清会话的行为。
- 凭据使用 Android Keystore AES-GCM + DataStore Preferences（`KeystoreDataStoreCredentialStore`）并按 `CREDENTIAL_SLOT` 隔离；不引入已弃用的 `EncryptedSharedPreferences`，清单保持 `android:allowBackup="false"` 避免加密会话被异常备份恢复。
- `SessionStore.user` 是共享资料来源；写入响应经会话层校验并持久化成功后发布。草稿、异步结果、扫码/执裁一次性交接（`QuickScanFlow`）与用户级缓存（如 `ActivityStore`、`GearStore`）绑定 `SessionIdentity`（`userId` + `generation`），退出或切号时由宿主同步清理，旧结果不得更改新用户资料、提示与导航；扫码/执裁凭据绝不进入路由参数、本地持久化或日志。
- 昵称长度按 Unicode code point 数（`codePointCount(0, length)`）校验 2–12 字符，与 iOS / 后端保持一致。
- 普通 Tab 切换、设置/编辑页进出复用会话资料，不在组合副作用中新增无条件资料 GET。接口字段以 [backend/chasing_points.api](../backend/chasing_points.api) 为准，认证与资料行为语义参见 [认证规格](../openspec/specs/native-ios-auth-integration/spec.md) 与 [资料规格](../openspec/specs/native-ios-profile-basics/spec.md)。

- 安装包名 `applicationId = android.dianzaozao.zhuifen` 与 App 备案一致，不可改动；代码包名 `namespace` 仍为 `cn.dianzaozao.zhuifen`，两者不同。adb 启动组件写作 `android.dianzaozao.zhuifen/cn.dianzaozao.zhuifen.MainActivity`。

## 页面迁移约定
- 页面与小程序、原生 iOS 一一对应，业务规则与 `iOS/` 及 `uniapp/utils` 保持 1:1 对齐；合规开关（`AppFlags`）与小程序 `utils/compliance-mode.js` 同值。
- 页面跳转走 `AppRoute` 与 `AppNavigator`；5 个主 Tab（首页/赛讯/CameraX 扫码/消息/我的）与全部 58 个路由均已接入真实页面，`AppRouteDestination` 的 `when (route)` 保持穷举且禁止 `else` 分支兜底，确保路由增删受编译期约束。
- 远程图片统一复用 `ChasingPointsApp` 提供的 Coil 3 `ImageLoader` 与 `RemoteImage`（自动携带 `ChasingPoints-Android/<versionName>` User-Agent），默认头像按 `DefaultAvatar` 映射到 `R.drawable.default_avatar_01..15`。
- 权限与外链按业务最小声明：定位（零 GMS，`Gcj02` 换算）与相机（CameraX + ZXing 零 GMS，用于扫码开局/执裁），[AndroidManifest.xml](app/src/main/AndroidManifest.xml) 配置 `MainActivity` `singleTop` 及 `https://www.zhuifen.cn/go/` App Links。
- 申请系统权限统一走 [PermissionRequester.kt](app/src/main/java/cn/dianzaozao/zhuifen/ui/components/PermissionRequester.kt) 的 `rememberPermissionRequester`：先说明用途再弹系统授权框，系统不再弹框时才打开应用设置；页面不直接调用 `RequestPermission`。新增权限时同步核对用途文案与隐私政策。
- 欢迎页首次打开即弹协议确认（国内应用商店要求），同意后停在欢迎页；安卓与鸿蒙如此，小程序与 iOS 仍在点登录或浏览时弹，不按对齐规则改回。同意框里的收集与权限摘要也只有安卓与鸿蒙显示，改隐私政策时同步改 [AgreementConsentSheet.kt](app/src/main/java/cn/dianzaozao/zhuifen/features/entry/AgreementConsentSheet.kt) 和鸿蒙的 [agreementConsentSheet.vue](../uniapp/components/agreementConsentSheet.vue)。
- 设置页的「已收集个人信息清单」「与第三方共享个人信息清单」是国内安卓商店要求的安卓独有页面（[AgreementDocument.kt](app/src/main/java/cn/dianzaozao/zhuifen/features/agreement/AgreementDocument.kt)）；新增收集项、第三方服务或改隐私政策时一起改。
- App 的 ICP 备案号展示在设置页底部并链接到工信部备案系统，取自 `AppConfiguration.ICP_RECORD_NUMBER`；它与官网备案号不同，不能混用。
- JSON 模型统一使用 `kotlinx.serialization`（`JsonNamingStrategy.SnakeCase`、`ignoreUnknownKeys = true`）；Release 构建启用 R8（`isMinifyEnabled = true`），新增反射或动态序列化入口时同步核对 [proguard-rules.pro](app/proguard-rules.pro)。

## 主题、环境与测试隔离
- 品牌与状态语义遵循 [DESIGN.md](../DESIGN.md)；颜色走 `LocalAppPalette` / `ChasingPointsTheme`，外观偏好沿用 `theme_mode` / `ThemeMode`，布局、导航与系统栏适配采用 Compose 与 `enableEdgeToEdge()` 原生能力。
- Debug / Release 的 `API_BASE_URL`、`WS_BASE_URL`、`CDN_BASE_URL` 与 `CREDENTIAL_SLOT` 在 [app/build.gradle.kts](app/build.gradle.kts) 中按 `buildTypes` 区分，不共用凭据存储，不为联调把 Release 配置改为测试地址；签名密钥（`*.keystore` / `*.jks` / `signing.properties`）严禁入库。
- **Release 按需签名与 App Links 部署**：
  - 参照 [signing.properties.example](signing.properties.example) 复制为本地 `android/signing.properties`（已在根 `.gitignore` 忽略），或通过 CI 环境变量 `ANDROID_SIGNING_STORE_FILE`、`ANDROID_SIGNING_STORE_PASSWORD`、`ANDROID_SIGNING_KEY_ALIAS`、`ANDROID_SIGNING_KEY_PASSWORD` 注入（环境变量优先）。全部 4 项非空且 keystore 文件存在时，`assembleRelease` 自动挂载 `signingConfigs.release`；缺省时保持 unsigned release 构建正常通过并产出 `app-release-unsigned.apk`。
  - 使用 `keytool -list -v -keystore <path-to-release.jks> -alias <key-alias>` 提取 Release 证书 `SHA-256` 指纹，写入官网 `website/public/.well-known/assetlinks.json`（包名 `android.dianzaozao.zhuifen`）随站点上线；宝塔 nginx 需为 `/.well-known/assetlinks.json` 显式返回 `Content-Type: application/json` 且不触发 SPA 重定向，以通过系统 `autoVerify` 校验。
- 单元测试使用 JUnit 4 + `kotlinx-coroutines-test` + OkHttp `MockWebServer` 与内存替身（如 `InMemoryCredentialStore`、`InMemoryGameTypePreferenceStore`），纯 JVM 执行且不访问真实后端、短信或真实凭据；MockWebServer 统一由 [startLoopbackMockWebServer](app/src/test/java/cn/dianzaozao/zhuifen/core/LoopbackMockWebServer.kt) 创建、用 `loopbackUrl` 取地址，避免反向 DNS 卡顿造成随机超时；Compose 亮/暗快照通过 Robolectric（`GraphicsMode.Mode.NATIVE`）+ `captureLightAndDarkSnapshots` 渲染落盘，只断言能成功渲染且非全透明，不替代模拟器/真机人工验收。
- 只读真实后端验收（`LiveBackendAcceptanceTest`）默认在日常 `testDebugUnitTest` 中因缺环境变量而自动跳过且零网络请求；开启时仅允许连接测试环境 `https://api-zhuifen.kekemate.cn`（硬锁拒绝生产地址）、只发 GET 读取且不建 WebSocket。真实后端或真机/模拟器人工验收须另行授权，并与模拟响应/单测结果分开记录。

## 验证命令
在 `android/` 目录执行，需准备 JDK 17–21 与已安装 `platforms/android-36` 及对应 Build-Tools 的 Android SDK：

```bash
# 在 android/ 目录执行；按本机路径配置 JAVA_HOME 与 ANDROID_HOME
export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"

# 检查 Gradle Wrapper 与运行环境
./gradlew --version

# 运行全部 JVM 单元测试（含亮/暗快照测试）
./gradlew :app:testDebugUnitTest

# 仅运行亮/暗快照测试（默认输出 PNG 至 app/build/outputs/snapshots/，可用 -Dchasingpoints.snapshot.dir 覆盖）
./gradlew :app:testDebugUnitTest --tests "*SnapshotTest"

# 编译 Debug 与 Release（含 R8 混淆；未配置签名时正常产出 unsigned release APK）
./gradlew assembleDebug assembleRelease

# 运行完整 Android Lint 审计（输出报告至 app/build/reports/lint-results-*.html）
./gradlew lintDebug lintRelease

# 提取 Release 证书 SHA-256 指纹（用于配置官网 website/public/.well-known/assetlinks.json）
keytool -list -v -keystore <path-to-release.jks> -alias <key-alias>

# 可选：授权后针对测试环境运行只读真实后端验收（硬锁 https://api-zhuifen.kekemate.cn，绝不写库）
LIVE_API_BASE_URL="https://api-zhuifen.kekemate.cn" \
LIVE_ACCESS_TOKEN_A="<token-a>" LIVE_REFRESH_TOKEN_A="<refresh-a>" \
LIVE_ACCESS_TOKEN_B="<token-b>" LIVE_REFRESH_TOKEN_B="<refresh-b>" \
./gradlew :app:testDebugUnitTest --tests "cn.dianzaozao.zhuifen.LiveBackendAcceptanceTest" --rerun-tasks
```

业务与基础层改动先运行最小单测，再执行上述全量单测、Lint 与 Debug/Release 编译；UI 表现、系统返回、深浅色切换及真实后端联调另做模拟器或真机人工验收。全量追平验收记录与待人工验收清单见 [native-android-full-parity.md](../docs/testing/native-android-full-parity.md)（更多验收历史见 [docs/testing/](../docs/testing/)），历史通过不代表本次已执行。
