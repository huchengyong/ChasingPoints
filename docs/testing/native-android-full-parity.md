# 原生 Android 追平小程序：全量回归与验收记录

范围：原生 Kotlin + Jetpack Compose 用户端（[android/](../../android/)）与微信小程序（[uniapp/](../../uniapp/)）、原生 SwiftUI 用户端（[iOS/](../../iOS/)）页面一一对应，允许平台差异。开发约定与构建入口见 [android/AGENTS.md](../../android/AGENTS.md)，视觉与对比度规范见 [DESIGN.md](../../DESIGN.md)，同口径 iOS 回归基线见 [native-ios-full-parity.md](native-ios-full-parity.md)。

本文严格区分**本次自动化执行（构建 / Lint / JVM 单测 / Robolectric 离线快照）**、**本机 Android 36 模拟器访客冒烟**与**未执行 / 待人工验收项（真实后端只读验收、真机实测与 App Links 线上校验）**，不以模拟响应或离线快照冒充真实后端与真机验收。

## 1. 当前结论

| 层级 | 状态 | 说明 |
| --- | --- | --- |
| 构建与 R8 压缩 | 通过（自动化） | Debug / Release 均编译通过（`assembleDebug` / `assembleRelease`），`minSdk 26` / `compileSdk & targetSdk 36`；Release 启用 R8，**254 个 `$$serializer`** 100% 原名保留，零 GMS / 零 MLKit；已调优 [gradle.properties](../../android/gradle.properties) 默认 4G 堆，支持按需 Release 签名（缺省时正常产出 `app-release-unsigned.apk`） |
| 完整 Lint 审计 | 通过（自动化） | `lintDebug`（`devlop` 同步波次最新复验）与 `lintRelease`（Phase 6 同口径）均通过：**0 Fatal / 0 Error / 151 Warning / 3 Hint**（零安全、权限、API 级别或构建阻断项） |
| JVM 单元测试与守卫 | 通过（自动化） | `devlop` 缺陷修复同步后全量 **150 个测试类 / 1,422 个用例**（**1,410 通过 / 12 环境变量门控跳过 / 0 失败 / 0 错误**，较 Phase 6 净增 10 条回归用例）；其中 `LiveBackendAcceptanceGuardTest` **3 / 3 通过**，`LiveBackendAcceptanceTest` **12 / 12 默认跳过**（零网络请求） |
| Robolectric 亮/暗快照走查 | 通过（有限） | 8 个快照测试类覆盖 **67 组页面状态 × 亮/暗双主题 = 134 张 PNG** 全部刷新，并在 `devlop` 同步后重点复查 5 组变动页共 **10 张亮/暗 PNG**（零重叠/截断/回归）；仅断言离线可渲染且非全透明，不做像素比对，不替代模拟器/真机人工验收 |
| 本机 Android 36 模拟器访客冒烟 | 通过（有限） | AVD `Medium_Phone_API_36.1_Google_APIs`（Android 16 / API 36）安装 `app-debug.apk`，走通首次冷启动欢迎页、访客态 4 常规 Tab 切换、首页/赛讯连通测试环境拉取公开数据与 App Links `singleTop` 热启动，logcat 零崩溃 / 零 ANR；全程访客态，未输入账号/验证码 |
| 真实后端只读验收 | 未执行 | 已落地环境变量门控只读用例 [LiveBackendAcceptanceTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/LiveBackendAcceptanceTest.kt)（12 条用例，硬锁测试环境 `https://api-zhuifen.kekemate.cn`），待授权并提供专用测试账号 token 运行，见第 5 节 |
| 真机验收 | 未执行 | 需真机安装并人工走查相机实拍扫码、手电筒、真实 GPS 定位、相册写入、系统分享面板与双机 WebSocket 实时对局，见第 7 节 |
| App Links | 清单已配置，待线上与真机验证 | [AndroidManifest.xml](../../android/app/src/main/AndroidManifest.xml) 已声明 `MainActivity` `singleTop` 与 `autoVerify="true"` 的 `https://www.zhuifen.cn/go/`；待正式 Release 证书 SHA-256 指纹写入官网 `website/public/.well-known/assetlinks.json` 并上线后真机验证，见第 7 节 |

## 2. 页面与 56 路由对应

### 2.1 全量路由与 5 主 Tab 状态

- **5 个主 Tab（[MainTabScaffold.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/app/MainTabScaffold.kt)）**：首页（`HOME`）、赛讯（`NEWS`）、中间扫码入口（`SCAN`，拉起 CameraX + ZXing 离线扫码与 12 位匹配码手动输入 `QrScannerScreen`）、消息（`MESSAGES`）、我的（`ME`），全部为真实业务入口，无占位层。
- **56 / 56 页面路由（[AppRoute.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/app/AppRoute.kt)）**：`AppRoute` 全部 56 个路由均已在 `AppRouteDestination` 登记真实 Compose 页面，迁移占位代码（`RoutePlaceholderScreen`）已彻底移除，`when (route)` 保持编译期穷举且无 `else` 分支。

里程碑提交演进（分支 `feat/native-android`）：

| 阶段 | 提交 | 主要内容 |
| --- | --- | --- |
| Phase 0 | `6863cb5` | 原生 Android 骨架、Keystore + DataStore 认证会话、网络层、主题与 5-Tab 导航壳 |
| Phase 1 | `7361c80` | 欢迎页、登录引导、我的主页、编辑资料/七牛头像上传、设置、通知、反馈与协议（8 路由） |
| Phase 2 | `9691678` | 段位说明、竞技/表现分析、战绩与交锋、VIP/信誉、活力追分、荣誉墙、赛季与装备（21 路由） |
| Phase 3 | `67efb6f` | 首页 Tab、赛讯 Tab 与详情、排行榜、观赛大厅、零 GMS 定位球馆列表/详情/上传、规则百科与术语（9 路由 + 2 Tab） |
| Phase 4 | `dbce5fc` | OkHttp WebSocket 实时引擎与 `AppRealtime`、消息中心 Tab、好友 5 页、约球 3 页、PK 报表与 `PosterExporter`/`FileProvider`（9 路由 + 1 Tab） |
| Phase 5 | `a9fa3d6` | 22 份纯 Kotlin 计分与赛制规则、CameraX + ZXing 零 GMS 扫码开局、App Links 邀请承接、实时计分三视角、赛果/详情/复盘/用杆/战绩海报双模板，清零最后 9 路由达成 56/56 全量真机页 |
| Phase 6 | `83a7637` | Release 按需签名配置与模板、环境变量门控只读真实后端验收套件与守卫单测、Android 36 模拟器访客冒烟与全量验收报告 |
| `devlop` 缺陷修复同步 | 本轮同步 | 同步 `76b2cec` 5 项修复、`b075125` 二维码开赛自动跳转、`11492ba` 斯诺克连续 3 次 Miss 判负文案透传核对、`android/.gitignore` 忽略 `.kotlin/` 与 `gradle.properties` 4G 默认堆调优 |

### 2.2 合规模式下暂不迁移的 6 个小程序页面

与原生 iOS（[native-ios-full-parity.md](native-ios-full-parity.md) 第 2 节）保持一致，小程序 `pages.json` 中以下 6 个无业务入口页面暂不迁移：

| 小程序页面 | 原因 |
| --- | --- |
| `subPages/social/feed`、`subPages/social/postCreate`、`subPages/social/myPosts` | 合规模式下隐藏，小程序端内无任何入口 |
| `subPages/tournament/create`、`subPages/tournament/bracket` | 小程序端内没有入口，仅有接口封装 |
| `pages/social/index` | 不在 tabBar，且无任何页面跳转入口 |

待合规开关（[AppFlags.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/core/config/AppFlags.kt)）恢复对应入口时再行规划迁移。

## 3. 构建与运行环境

| 项目 | 值 |
| --- | --- |
| JDK | OpenJDK `21.0.8`（Android Studio JBR，`build 21.0.8+-14196175-b1038.72`），JVM 字节码目标 `17` |
| 构建工具链 | Gradle `8.13`、AGP `8.13.2`、Kotlin `2.2.21`、Compose BOM `2025.08.01` |
| 构建内存与忽略项 | [gradle.properties](../../android/gradle.properties) 默认 `org.gradle.jvmargs=-Xmx4g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8`、`kotlin.daemon.jvmargs=-Xmx4g`（避免全量 `--rerun-tasks` 触发 Kotlin daemon OOM）；[android/.gitignore](../../android/.gitignore) 已忽略 `.kotlin/` |
| Android SDK | `minSdk 26`（Android 8.0）、`compileSdk 36`、`targetSdk 36` |
| 应用标识 | `applicationId = cn.dianzaozao.zhuifen`，`versionName = 1.0.0`（`versionCode = 1`）；2026-12-27 起为与备案一致改为 `android.dianzaozao.zhuifen`（`versionCode = 200`），下文实测记录为改名前 |
| 核心运行库 | OkHttp `4.12.0`、`kotlinx-serialization-json 1.9.0`、`kotlinx-coroutines 1.10.2`、DataStore `1.1.7`、Coil `3.3.0`、CameraX `1.4.2`、ZXing `3.5.3`（零 GMS、零 MLKit、零第三方地图 SDK） |
| 测试框架 | JUnit `4.13.2`、`kotlinx-coroutines-test 1.10.2`、OkHttp `MockWebServer 4.12.0`、Robolectric `4.16.1`（`GraphicsMode.Mode.NATIVE`，SDK 35） |
| 本机模拟器 | AVD `Medium_Phone_API_36.1_Google_APIs`（Android 16 / API 36，`sdk_gphone64_arm64`，1080×2400 @ 420dpi） |
| 网络隔离 | JVM 单测与 Robolectric 快照全部经本地 `StubHttpServer`（`MockWebServer`）与内存替身运行，不访问真实后端；模拟器访客冒烟使用 Debug 包（`https://api-zhuifen.kekemate.cn`）读取公开接口，未提交写操作或账号凭据 |

## 4. 自动化验证与本机模拟器冒烟实录（2026-12-20）

### 4.1 构建、R8 压缩与 Release 按需签名

在 `android/` 目录执行（配置本机 `JAVA_HOME` 与 `ANDROID_HOME`）：

```bash
# Phase 6 完整 Debug / Release 构建与双端 Lint
./gradlew assembleDebug assembleRelease lintDebug lintRelease --console=plain

# devlop 缺陷修复同步后全量重跑（首轮默认 2G 堆命中 Kotlin daemon OOM，以 4G 堆 + in-process 全量实测；
# 现已将默认 4G 堆配置写入 android/gradle.properties）
./gradlew --no-daemon \
  -Dorg.gradle.jvmargs="-Xmx4g -XX:MaxMetaspaceSize=1g" \
  -Pkotlin.compiler.execution.strategy=in-process \
  assembleDebug assembleRelease lintDebug testDebugUnitTest --rerun-tasks
```

实测结果：

- **最新全量状态（`devlop` 缺陷修复同步波次）**：`BUILD SUCCESSFUL in 6m 53s`（106 actionable tasks: 106 executed，退出码 `0`）；历史基线 Phase 5B/Phase 6 `assembleDebug assembleRelease lintDebug lintRelease` 为 `BUILD SUCCESSFUL in 3m 1s`（退出码 `0`）。
- **最新产物校验**：`app-debug.apk`（`28,571,475` bytes）与 `app-release-unsigned.apk`（`5,735,489` bytes）；按需签名逻辑在缺省本地签名文件与环境变量时仍正常产出 `app-release-unsigned.apk` 且零报错。
- **R8 混淆与零 GMS 核查**：Release `mapping.txt` 共 **254 个 `$$serializer`**（较 Phase 5B `a9fa3d6` 的 252 个新增 `LiveCancelMatchResponse$$serializer` 与 `LiveMatchApi$CancelMatchRequest$$serializer` 2 个），100% 原名保留、0 混淆；`com.google.android.gms.*` 与 `com.google.mlkit.*` 类计数均为 **0**。
- **堆配置与忽略项维护**：针对首轮默认 `-Xmx2048m` 全量 `--rerun-tasks` 触发 Kotlin daemon OOM 的问题，已将 [gradle.properties](../../android/gradle.properties) 调整为 `org.gradle.jvmargs=-Xmx4g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8` 与 `kotlin.daemon.jvmargs=-Xmx4g`，并在 [android/.gitignore](../../android/.gitignore) 补充 `.kotlin/` 忽略。
- **按需签名配置**：[app/build.gradle.kts](../../android/app/build.gradle.kts) 支持按优先级从环境变量（`ANDROID_SIGNING_STORE_FILE`、`ANDROID_SIGNING_STORE_PASSWORD`、`ANDROID_SIGNING_KEY_ALIAS`、`ANDROID_SIGNING_KEY_PASSWORD`）或本地被忽略的 `android/signing.properties`（模板见 [signing.properties.example](../../android/signing.properties.example)）读取 4 项签名参数；全部非空且 keystore 文件存在时自动挂载 `signingConfigs.release`。

### 4.2 完整 Android Lint 审计

命令（在 `android/` 目录执行）：

```bash
./gradlew lintDebug lintRelease --console=plain
```

`devlop` 缺陷修复同步波次复验 `lintDebug`（`lint-results-debug.xml`），结果与 Phase 6 `lintDebug` / `lintRelease`（`lint-results-release.xml`）完全一致：

| 级别 | 数量 | 主要条目 |
| --- | --- | --- |
| Fatal | `0` | 无 |
| Error | `0` | 无 |
| Warning | `151` | `ModifierParameter`(62)、`IconLocation`(36)、`NewerVersionAvailable`/`GradleDependency`/`AndroidGradlePluginVersion`(25)、`UseKtx`(18)、`ExifInterface`(2)、`UnusedResources`(2)、`MonochromeLauncherIcon`(2)、`DataExtractionRules`(1)、`ObsoleteSdkInt`(1)、`UseOfNonLambdaOffsetOverload`(1)、`IconDuplicates`(1) |
| Hint | `3` | `AutoboxingStateCreation`(3) |

零安全漏洞、零权限缺失、零高危 API 兼容告警、零构建阻断项。

### 4.3 JVM 单元测试与安全守卫

1. **最新全量单测与快照回归（`devlop` 缺陷修复同步波次实测）**：
   - 演进汇总：`a9fa3d6`（148 类 / 1,397 用例全绿）→ `83a7637`（150 类 / 1,412 用例：1,400 通过 / 12 门控跳过）→ 本轮同步（**150 个测试类 / 1,422 个用例：1,410 通过 / 12 环境变量门控跳过 / 0 失败 / 0 错误**，净增 10 条回归用例）。
   - 本轮回归重点套件（均 **0 失败 / 0 跳过**）：
     - `LiveMatchModelTest`：**75** 用例（覆盖快照零值/错场守卫、0:0 无裁判九球追分取消对局与二次确认、斯诺克连续 3 次 Miss 判负文案透传）；
     - `MatchResultPageRulesTest`：**13** 用例（覆盖战报 RFC3339 结束时间按本地时区格式化）；
     - `MatchReportModelTest`：**11** 用例；
     - `H2HRulesTest`：**11** 用例（含新增 3 条单场样本动量徽章回归）；
     - `MatchQRCodeModelTest`：**9** 用例（含新增 3 条 `MatchQRCodeAutoJoinTracker` 单次触发与防误跳回归）；
     - `OngoingMatchGuardTest`：**8** 用例（覆盖 `resolveQrMatchStartMatchId` 匹配守卫）；
     - `MatchRoleViewTest`：**5** 用例（覆盖 `canCancelUnscoredMatch` 角色与球种边界）。
   - 架构与安全边界核查：
     - `features/match/rules/` 全部 22 份计分与赛制规则纯 Kotlin JVM 零 `android.*` 依赖；
     - 异步/倒计时模型全部接受可注入挂起 `sleep`，无 `Thread.sleep` 阻塞；
     - 扫码/执裁凭据（`ScanHandoff`、`RefereeJoin`、`StartMatchRequest`、`MatchScanResult`、`LinkEntryPreviewRequest`）均覆写 `toString()` 脱敏，不进路由、不落盘、不打日志。
2. **只读真实后端守卫单测**：
   - 全量及单独运行 `./gradlew :app:testDebugUnitTest --tests "cn.dianzaozao.zhuifen.LiveBackendAcceptance*" --rerun-tasks --console=plain` 均确认：`LiveBackendAcceptanceGuardTest` **3 / 3 通过**（验证缺参跳过、强拒绝生产域名 `https://api.zhuifen.cn`、合法测试环境参数放行）；全部 12 个跳过项仅来自环境变量门控的 `LiveBackendAcceptanceTest`（**12 / 12 正常 skipped**，0 失败 / 0 错误，零网络请求）。

### 4.4 Robolectric 亮/暗快照走查

全部快照在 `GraphicsMode.Mode.NATIVE`（SDK 35）下离线渲染，输出至 `android/app/build/outputs/snapshots/`（已 `.gitignore`，不入库），共 **8 个测试类 / 67 组场景 / 134 张亮暗 PNG**，已在 `devlop` 缺陷修复同步波次全部刷新：

| 快照测试类 | 场景数 | 导出 PNG 数 | 覆盖范围 |
| --- | --- | --- | --- |
| [SharedUiSnapshotTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/SharedUiSnapshotTest.kt) | 2 | 4 | 共享按钮、卡片、头像与状态页组件 |
| [Phase1SnapshotTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/Phase1SnapshotTest.kt) | 10 | 20 | 欢迎页、登录页、我的主页（访客/登录）、资料编辑、昵称编辑、设置、通知、反馈、协议 |
| [Phase2ASnapshotTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/Phase2ASnapshotTest.kt) | 11 | 22 | 对局记录、段位说明、过往对手、交锋记录、竞技分析、表现分析、VIP 中心、信誉、活力中心、追分值、活力规则 |
| [Phase2BSnapshotTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/Phase2BSnapshotTest.kt) | 9 | 18 | 荣誉墙、成就详情、赛季主页、历届赛季、赛季报告、我的装备、添加装备、装备详情、TA 的装备 |
| [Phase3SnapshotTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/Phase3SnapshotTest.kt) | 11 | 22 | 首页（登录/访客）、赛讯列表与详情、排行榜、观赛大厅、球馆列表/详情/添加、规则百科与详情、术语词典 |
| [Phase4SnapshotTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/Phase4SnapshotTest.kt) | 10 | 20 | 消息中心、好友列表/申请/添加/主页/黑名单、约球列表/发起/等待、PK 报表与海报 |
| [Phase5ASnapshotTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/Phase5ASnapshotTest.kt) | 7 | 14 | 扫码取景/手动输入、选择球友、确认对局、邀请承接、战绩海报（标准深蓝模板 / 会员金棕模板） |
| [Phase5BSnapshotTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/Phase5BSnapshotTest.kt) | 7 | 14 | 实时计分（选手/斯诺克 V2/裁判）、赛果战报、对局详情（普通/观战）、单场复盘（含原生 Canvas 趋势折线图） |

走查重点：品牌金主按钮配深色文字 `AppTheme.onPrimary`（满足 [DESIGN.md](../../DESIGN.md) WCAG AA 4.5:1 对比度）、亮/暗色板层次、整数无千分位、斯诺克 7 色球标清晰度、VIP 头像框与徽章零遮挡、PK 海报与战绩海报版式及二维码锐度。

`devlop` 缺陷修复同步后变动页人工视觉复查（5 组页面 × 亮/暗双主题 = **10 张 PNG**）：

- `ScanConfirm_{light,dark}`：默认对局类型复选框位于「对局类型」选择区下方，排版紧凑、切换球种无垂直位移；
- `MatchReport_{light,dark}`：战报汇总栏按本地时区展示结束时间，对齐清晰无截断；
- `LiveMatch_Player_{light,dark}` 与 `LiveMatch_Snooker_{light,dark}`：底部并排紧凑操作栏（左「撤销」+ 右金底深字主按钮）使斯诺克首屏可多展示第二排彩球，对比度达标，零重叠；
- `H2HRecord_{light,dark}`：交锋页动量徽章与数据区层次清晰，无视觉回归。

### 4.5 本机 Android 36 模拟器访客冒烟实录

- **设备与启动方式**：AVD `Medium_Phone_API_36.1_Google_APIs`（Android 16 / API 36，`sdk_gphone64_arm64`，1080×2400 @ 420dpi），无窗口软件渲染启动，验证结束后经 `adb emu kill` 干净关闭。
- **安装与冷启动**：
  - `adb install -r android/app/build/outputs/apk/debug/app-debug.apk` → `Performing Streamed Install / Success`。
  - `adb shell am start -W -n cn.dianzaozao.zhuifen/.MainActivity` → `Status: ok`，`LaunchState: COLD`，`TotalTime: 5146 ms`（`WaitTime: 5180 ms`）。
- **已走通路径（全程访客态，未输入手机号、验证码或任何凭据）**：
  1. **欢迎页（`WelcomeScreen`）**：Edge-to-Edge 状态栏与手势条适配正常，品牌 Logo、示例卡片、金渐变主按钮与协议勾选框清晰无截断。
  2. **首页 Tab（点击「先逛逛」）**：连通测试环境 `https://api-zhuifen.kekemate.cn` 拉取实时公开数据（渲染赛事卡片与中式八球排行榜积分 `1306分` / `1194分`，无千分位），5 Tab 底部栏图标与文字对齐无重叠。
  3. **赛讯 Tab**：成功拉取并展示测试环境公开赛事分组卡片（「共 52 项赛事」）。
  4. **消息 Tab 与我的 Tab**：访客登录引导及排行榜、规则百科、帮助投诉举报、设置等入口排版工整，切换流畅。
  5. **App Links 热启动（`singleTop` + `onNewIntent`）**：
     - `adb shell am start -W -a android.intent.action.VIEW -d "https://www.zhuifen.cn/go/test-invite" cn.dianzaozao.zhuifen`（`WaitTime: 48 ms`）：复用栈顶 `MainActivity`，`EntryLink.parse` 安全忽略非标准子路径，零崩溃；
     - `adb shell am start -W -a android.intent.action.VIEW -d "https://www.zhuifen.cn/go/?j=TEST1234ABCD" cn.dianzaozao.zhuifen`（`WaitTime: 7 ms`）：经 `onNewIntent` 成功拉起 `LinkEntryScreen` 并完成后端短码校验，优雅呈现「邀请已失效 · 匹配二维码已失效，请让对方刷新二维码」与「返回首页」主按钮。
- **Logcat 核查**：全程进程存活，`adb logcat -d` 确认零 `FATAL EXCEPTION`、零 `ANR`、零应用层 `AndroidRuntime` 异常；冒烟截图仅暂存本地会话目录，未落入 Git 工作区。

### 4.6 `devlop` 缺陷修复同步核对明细

针对 `devlop` 分支近期线上与体验缺陷修复，原生 Android 已逐项同步并完成单测与视觉复查：

| 来源提交 | 同步项 | Android 落地与验证位置 |
| --- | --- | --- |
| `76b2cec` | 实时对局零值/错场快照守卫（防九球空撤销锁死） | [MatchRuleInputs.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/match/rules/MatchRuleInputs.kt) 新增 `LiveMatchSnapshot.isUsable(matchId)`，接入 [LiveMatchModel.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/match/live/LiveMatchModel.kt) 7 处快照入口 |
| `76b2cec` | 0:0 无裁判九球追分取消对局与底部并排紧凑操作栏 | [MatchRoleView.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/match/rules/MatchRoleView.kt) `canCancelUnscoredMatch`、[LiveMatchApi.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/match/live/LiveMatchApi.kt) `POST /api/match/cancel`（R8 保留 2 个新增序列化器）、[LiveMatchModel.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/match/live/LiveMatchModel.kt) 二次确认与 [LiveMatchScreen.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/match/live/LiveMatchScreen.kt) 紧凑底栏 |
| `76b2cec` | 战报结束时间按设备本地时区格式化 | [MatchResultPage.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/match/rules/MatchResultPage.kt) `formatSummaryStatValue` 解析 RFC3339 并按本地时区展示，接入 [MatchReportScreen.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/match/report/MatchReportScreen.kt) |
| `76b2cec` | 扫码确认页默认球种复选框移至球种选择区下方 | [ScanConfirmScreen.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/match/start/ScanConfirmScreen.kt) 消除切换球种时的垂直位移 |
| `76b2cec` | 交锋记录单场样本动量徽章 | [H2HRules.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/h2h/H2HRules.kt) 覆盖「先下一城 / 首战惜败 / 五五开」，[H2HRulesTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/features/h2h/H2HRulesTest.kt) 补齐 3 条回归单测 |
| `b075125` | 匹配二维码开赛自动跳转（单次防重、同场不误跳） | [OngoingMatchGuard.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/match/rules/OngoingMatchGuard.kt) `resolveQrMatchStartMatchId` 接入 [MatchQRCodeSheet.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/profile/MatchQRCodeSheet.kt)（`MatchQRCodeAutoJoinTracker`）、[HomeScreen.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/home/HomeScreen.kt) 与 [MyPageScreen.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/features/profile/MyPageScreen.kt) |
| `11492ba` | 斯诺克连续 3 次 Miss 判负文案核对 | 确认经服务端 `last_action.description` 原样透传无硬编码截断，由 [LiveMatchModelTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/features/match/live/LiveMatchModelTest.kt) 回归用例锁定 |
| 工程维护 | `.kotlin/` 忽略与默认 4G 堆配置 | [android/.gitignore](../../android/.gitignore) 补充 `.kotlin/`；[gradle.properties](../../android/gradle.properties) 默认启用 `org.gradle.jvmargs=-Xmx4g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8` 与 `kotlin.daemon.jvmargs=-Xmx4g` |

## 5. 真实后端只读验收运行方式（当前未执行）

已落盘环境变量门控只读验收套件 [LiveBackendAcceptanceTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/LiveBackendAcceptanceTest.kt)（12 条用例，1:1 对齐 iOS [LiveBackendAcceptanceTests.swift](../../iOS/iOSAuthTests/LiveBackendAcceptanceTests.swift) 并补充活力与追分模块），配套守卫单测见 [LiveBackendAcceptanceGuardTest.kt](../../android/app/src/test/java/cn/dianzaozao/zhuifen/LiveBackendAcceptanceGuardTest.kt)。

### 5.1 安全红线

1. **只发 GET 读取**：绝不调用任何写接口，消息中心校验 `readIds`/`deletedIds` 为空且逐条已读态未被修改；不连接 WebSocket（对局详情仅调 `load()` 不调 `start()`）；不申请真实相机/定位/相册权限（定位采用固定上海坐标 `31.2304, 121.4737` 替身）。
2. **环境硬锁**：白名单仅允许 `LIVE_API_BASE_URL=https://api-zhuifen.kekemate.cn`，传入生产地址（如 `https://api.zhuifen.cn`）或其他任意非白名单域名直接失败拒绝。
3. **默认全量跳过**：缺省任一环境变量时通过 `Assume.assumeTrue` 自动跳过，日常 `testDebugUnitTest` 零网络请求。
4. **凭据隔离与脱敏**：通过 `InMemoryCredentialStore` 注入 token，不触碰本机持久化存储；`LiveAcceptanceConfig.toString()` 全量脱敏为 `<REDACTED>`，不在日志、异常或文件中输出 token 或手机号。

### 5.2 用例覆盖与执行命令

12 条只读用例覆盖：账号 A 的我的与子页（VIP/信誉/过往对手/竞技分析/表现分析/段位说明/通知与隐私设置）、对局记录与衍生页（详情/战报/复盘/分享海报/本场用杆）、首页与赛讯、规则与术语、赛季与荣誉墙/成就、好友/黑名单/PK 报表/交锋/TA 的装备、约球三分栏、消息中心只读、我的装备、球馆列表与详情、活力中心与追分值，以及账号 B 核心页面只读验证。

经用户授权并获取测试环境两个专用账号临时 token 后，在 `android/` 目录执行（切勿将真实 token 写入仓库文件或脚本）：

```bash
LIVE_API_BASE_URL="https://api-zhuifen.kekemate.cn" \
LIVE_ACCESS_TOKEN_A="<token-a>" \
LIVE_REFRESH_TOKEN_A="<refresh-a>" \
LIVE_ACCESS_TOKEN_B="<token-b>" \
LIVE_REFRESH_TOKEN_B="<refresh-b>" \
JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}" \
ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}" \
./gradlew :app:testDebugUnitTest \
  --tests "cn.dianzaozao.zhuifen.LiveBackendAcceptanceTest" \
  --rerun-tasks
```

## 6. 平台差异（有意为之）

- **账号认证与推送**：仅支持手机号短信验证码登录；不接微信登录、华为登录、系统推送与内购。凭据通过 Android Keystore AES-GCM + DataStore Preferences 按 `CREDENTIAL_SLOT` 分环境隔离，且清单关闭 `android:allowBackup="false"`。
- **零 GMS 离线扫码**：使用 CameraX `1.4.2` + ZXing `3.5.3` 实现离线二维码识别、手电筒开关与 12 位匹配码手动输入回退，不引入 Google Play Services / MLKit；扫码与执裁凭据仅在 `QuickScanFlow` 内存单次交接并绑定 `SessionIdentity`，切号/登出即清。
- **零第三方地图 SDK 定位与选点**：基于系统 `LocationManager` 获取坐标后由纯 Kotlin `Gcj02` 换算为 GCJ-02 坐标系，再通过后端 `/api/venue/reverse-region` 解析省市区与球馆坐标，不依赖高德/百度/Google 地图 SDK。
- **相册保存与系统分享**：经 `MediaStore.Images.Media` 分区存储保存海报 PNG（Android 10+ 零存储权限，Android 8–9 优雅容错提示），经 `FileProvider`（仅开放 `cacheDir/posters/`）唤起系统 `ACTION_SEND` 分享面板；不展示依赖微信 SDK 的分享入口，海报内二维码为 `https://www.zhuifen.cn/go/...` 入口链接而非小程序码；保存失败时展示明确「保存失败」提示。
- **协议与合规开关**：用户协议、隐私政策为应用内原生页面；合规开关 [AppFlags.kt](../../android/app/src/main/java/cn/dianzaozao/zhuifen/core/config/AppFlags.kt) 与小程序 `compliance-mode.js`、原生 iOS 保持同值。
- **最小权限清单**：[AndroidManifest.xml](../../android/app/src/main/AndroidManifest.xml) 仅声明 `INTERNET`、`ACCESS_NETWORK_STATE`、`ACCESS_COARSE_LOCATION`、`ACCESS_FINE_LOCATION`、`CAMERA` 共 5 项必要权限，并将相机硬件标记为 `android:required="false"`。

## 7. App Links 发布与待人工验收清单

### 7.1 官网 `assetlinks.json` 配置模板

正式 Release 签名密钥就绪后，在官网仓库创建 `website/public/.well-known/assetlinks.json`（与现有 [apple-app-site-association](../../website/public/.well-known/apple-app-site-association) 同目录），将 `<RELEASE_SHA256_FINGERPRINT>` 替换为正式证书大写冒号分隔的 SHA-256 指纹：

```json
[
  {
    "relation": ["delegate_permission/common.handle_all_urls"],
    "target": {
      "namespace": "android_app",
      "package_name": "android.dianzaozao.zhuifen",
      "sha256_cert_fingerprints": [
        "<RELEASE_SHA256_FINGERPRINT>"
      ]
    }
  }
]
```

### 7.2 SHA-256 提取与宝塔 nginx 部署提醒

在拥有正式 Release Keystore 的安全环境提取 SHA-256 指纹：

```bash
keytool -list -v -keystore <path-to-release.jks> -alias <key-alias>
```

官网发布上线时需在宝塔 nginx 为 `/.well-known/assetlinks.json` 单独配置精确匹配：

- 必须返回 HTTP `200` 且显式响应头 `Content-Type: application/json`；
- 禁止触发 Nuxt / SPA 路由重写或 301/302 重定向到 `index.html`；
- 建议上线后通过 `curl -i https://www.zhuifen.cn/.well-known/assetlinks.json` 与真机 `adb shell pm get-app-links android.dianzaozao.zhuifen` 确认域名验证状态为 `verified`。

### 7.3 七牛 CDN User-Agent 白名单核对

原生 Android 图片请求经 `ChasingPointsApp` 全局 Coil 3 `ImageLoader` 统一附带 `User-Agent: ChasingPoints-Android/<versionName>`（如 `ChasingPoints-Android/1.0.0`，见 `AppConfiguration.imageUserAgent`）。正式发版前请确认七牛 CDN 防盗链 / UA 白名单已放行 `ChasingPoints-Android/` 前缀，确保头像、段位头像框、成就图标、装备图与海报远程素材正常加载。

### 7.4 待人工验收清单

| 验收项 | 当前状态 | 验收要点与前提 |
| --- | --- | --- |
| 真实后端只读验收 | 未执行 | 授权后使用测试环境专用账号 A/B 临时 token 运行第 5 节 `LiveBackendAcceptanceTest` 命令 |
| 相机实拍扫码与手电筒 | 未在真机验证 | 真机测试 CameraX 实时对焦识别匹配二维码/裁判二维码/对局链接、暗光手电筒开关、拒绝相机权限回退 12 位手动输入 |
| 真机 GPS 定位与球馆上传 | 未在真机验证 | 真机测试粗/精确定位授权与拒绝兜底、GCJ-02 距离排序、球馆上传反地理编码与选点 |
| 相册保存与系统分享面板 | 未在真机验证 | 真机在 Android 10+（零存储权限）及 Android 8–9 分别验证 PK 报表海报与战绩海报（标准 + 会员模板）保存相册与系统分享面板唤起 |
| 双机 WebSocket 实时对局 | 未在真机验证 | 双机联调中八/九球追分/美九/斯诺克 V2 记分、断网重连快照校正、裁判扫码入场、30 秒结束倒计时 `SlideToConfirm` 与屏幕常亮 |
| App Links 冷/热启动 | 待正式签名与官网上线 | 上线 `assetlinks.json` 并安装正式签名 Release APK 后，从系统短信/备忘录/浏览器点击 `https://www.zhuifen.cn/go/?j=...` 与 `?m=...` 验证冷启动与热启动（微信内置浏览器可能自行拦截） |
| Release 正式签名包回归 | 未执行 | 注入正式 keystore 执行 `./gradlew assembleRelease`，确认签名包在真机正常安装、R8 下所有页面反序列化与网络请求无崩溃 |
