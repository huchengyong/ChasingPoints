# 追分公开用户界面设计规范（DESIGN.md）

> 本文件是 `uniapp/`、原生 `iOS/`、原生 `android/` 与官网 `website/` 公开用户界面的统一视觉规范入口。
> 管理后台 `admin/` 不在此规范范围内；除非有独立变更扩展范围，否则后台沿用自身 Element Plus 风格。

## 1. 适用范围

**适用：**

- `uniapp/`：同时输出 App、微信小程序等平台的 UniApp Vue3 客户端。
- `iOS/`：SwiftUI 原生客户端，复用品牌、颜色、状态与可访问性语义，使用原生布局和导航。
- `android/`：Kotlin + Jetpack Compose 原生客户端，复用范围与 `iOS/` 相同，使用 Compose 布局和导航。
- `website/`：Nuxt 3 官网与公开页面。

**不适用：**

- `admin/` 管理后台。
- 后端接口、数据模型、业务流程、页面信息架构与页面间的交互流程；控件自身的手势与反馈适用，见 9.9。

本规范统一品牌语义与组件层级，不要求各端像素级一致或共享组件代码。下文 App／小程序的 rpx、CSS/WXSS、UniApp 组件与 API 细则仅适用于 `uniapp/`；原生 iOS 与 Android 不套用这些实现细节，具体开发边界见 [iOS/AGENTS.md](iOS/AGENTS.md) 与 [android/AGENTS.md](android/AGENTS.md)。

## 2. 品牌原则

1. **金主绿辅**：金色承担品牌识别、主操作、选中态与荣誉表达；绿色只承担「成功 / 在线 / 进行中 / 正向变化」等明确语义。
2. **暖中性表面**：页面、卡片、输入框与文字使用暖米白 / 暖黑金色系，不使用冷蓝灰作为基础表面。
3. **品牌一致性优先**：用户从官网进入欢迎 / 登录，再进入主流程，应感知为同一个品牌。
4. **状态可读性优先**：品牌金不承担警告 / 错误语义，绿色不承担普通品牌 CTA。

### 使用禁区

- 不要把绿色用于普通品牌 CTA 或非状态性主操作。
- 不要把金色用于警告或错误语义。
- 不要在卡片内大面积并列高饱和金与高饱和绿。
- 不要把冷 Slate / 冷蓝黑色作为页面、卡片、输入框、弹层或主要文字的基础色（数据图表、媒体遮罩、明确的信息语义除外）。

### 文字与标签

- 先用分组、间距、字号层级、单位与语义色表达信息，不用文字复述界面已表达的内容：复述区块内容的副标题、格式已自明的「xx：」前缀、解释布局本身的提示语、与图标同义的重复文字都不加。
- 以下文字必须保留：表单字段名（不以 placeholder 代替）、纯图标控件的可访问性标签（如 `aria-label`、SwiftUI `accessibilityLabel`）、不能只靠颜色表达的状态文字（见第 10 节）、错误文案（见 9.3）、扣费与不可撤销操作的后果提示，以及活力值、追分值等自定义业务概念在首次出现处或规则入口的释义。
- 官网的产品介绍与营销文案属于内容本身，不按本条删减，但不在其外叠加复述性的标签或副标题。

## 3. 颜色 Token

### 3.1 语义 Token 总表

| 角色 | 亮色 | 客户端暗色 | 用途 |
|---|---|---|---|
| `brand-primary` | `#E0AE12` | `#E0AE12` | 功能主操作、选中态 |
| `brand-on-primary` | `#231C0B` | `#231C0B` | 品牌金底（含渐变）上的文字 |
| `brand-strong` | `#8A6200` | `#F0C542` | 品牌文字、重点数字、次要按钮文字 |
| `brand-gradient-start` | `#D9A617` | `#E0AE12` | 营销 / 重点 CTA 渐变起点 |
| `brand-gradient-end` | `#BB8400` | `#BB8400` | 营销 / 重点 CTA 渐变终点 |
| `brand-tint` | `rgba(224,174,18,0.14)` | `rgba(224,174,18,0.20)` | 轻强调背景 |
| `surface-page` | `#F7F4EC` | `#141109` | 页面底色 |
| `surface-card` | `#FFFFFF` | `#1E180D` | 卡片、弹层 |
| `surface-subtle` | `#FAF8F2` | `#241D10` | 次级区域、输入框 |
| `text-primary` | `#231C0B` | `#FFF7E1` | 主文字 |
| `text-secondary` | `#6E6242` | `#D7C89B` | 辅助文字 |
| `text-muted` | `#9A8C67` | `#9F926E` | 弱提示 |
| `border-default` | `#E9E2CF` | `#3A2E16` | 卡片、输入框边界 |
| `success` | `#18B05B` | `#22C55E` | 成功、在线、正向状态 |
| `warning` | `#F97316` | `#F97316` | 警告 |
| `danger` | `#B91C1C` | `#F87171` | 错误文字、破坏性操作的文字与描边（含浅红提示条上的文字） |
| `danger-solid` | `#DC2626` | `#DC2626` | 实心破坏性按钮底色（白字） |
| `info` | `#3B82F6` | `#60A5FA` | 信息提示 |

按钮文字与按钮背景的对比度在亮、暗两种主题下都不低于 **4.5:1**（WCAG AA 正文标准），规则见 9.1。品牌金 `#E0AE12` 配白字只有 2.05:1，所以品牌金底上的文字统一使用 `brand-on-primary`。

### 3.2 高价值 / 重点表面

身份卡片、会员、荣誉墙、赛季高光、战报等「高价值」信息可使用暖黑金表面，例如：

- 亮色：`linear-gradient(135deg, #3C2B08, #8F6507, #C69200)` 一类暖棕金渐变，文字使用白色。
- 客户端暗色：`#1E180D` / `#241D10` 表面叠加品牌金 `brand-tint` 高光，文字使用 `#FFF7E1`。

媒体遮罩、封面压暗、图表配色允许使用冷色，但不得把冷色扩展为页面 / 卡片 / 输入框 / 弹层的基础表面体系。

榜单前三名次徽章使用金 / 银 / 铜：金 `#E0AE12`（白字）、银 `#E3E7EC → #A9B2BD` 斜向渐变（文字 `#2F3640`）、铜 `#C2834B`（白字）。银牌的冷色仅限这类小尺寸荣誉标识，不扩展到其他表面；铜牌不得改用 `warning` 橙色。

### 3.3 实现映射

- UniApp：在 `uniapp/App.vue` 的 `page` 与 `.dark-mode` 中提供 `--ui-*` CSS 变量；`uniapp/theme.json` 负责原生主题替换；`uniapp/utils/theme-application.js` 负责运行时导航栏与鸿蒙原生 TabBar，小程序自定义 TabBar 的主题由 `uniapp/utils/use-main-tab-bar.js` 在各 Tab 页下发；`uniapp/uni.scss` 保留 UniApp 默认变量。
- 原生 iOS：通过 `iOS/iOS/AppTheme.swift` 的 `AppTheme` / `AppPalette` 消费颜色语义；资源目录的 `AccentColor` 设为 `brand-primary`，系统弹窗、操作菜单等系统控件随之使用品牌色；`theme_mode` / `ThemeMode` 管理外观偏好，不引入 CSS 变量或 rpx 映射。
- 原生 Android：通过 `android/app/src/main/java/cn/dianzaozao/zhuifen/ui/theme/AppTheme.kt` 的 `AppTheme` / `LocalAppPalette` 消费颜色语义，`theme_mode` / `ThemeMode` 管理外观偏好。
- 官网：在 `website/assets/styles/main.css` 的 `:root` 中提供同名 `--ui-*` 变量，组件通过变量消费视觉角色。

## 4. 亮暗主题

- **亮色**：暖米白页面 `#F7F4EC`、白卡片 `#FFFFFF`、暖黑主文字 `#231C0B`。
- **客户端暗色**：暖黑页面 `#141109`、暖黑卡片 `#1E180D`、暖白主文字 `#FFF7E1`。
- 官网首期仅亮色；若后续新增暗色，应复用同一套暗色语义。
- UniApp / 小程序暗色必须通过共享主题机制（`usePageTheme`）驱动，禁止用系统媒体查询绕过用户手动选择。
- 原生 iOS 复用 `theme_mode` 的跟随系统 / 浅色 / 深色偏好，由 `ContentView` 应用 `preferredColorScheme`，各页面消费当前外观对应的 `AppPalette`。
- 原生 Android 复用同一偏好，由 `ChasingPointsTheme` 应用，各页面消费 `LocalAppPalette`。

## 5. 排版

### 5.1 字号层级（App / 小程序，rpx）

| 层级 | 字号 | 用途 |
|---|---|---|
| Display | 54rpx | 欢迎 / 登录主标题 |
| Page title | 42rpx | 页面主标题、Hero 标题 |
| Section title | 30–34rpx | 区块标题、卡片标题 |
| Body | 24–28rpx | 正文、列表内容 |
| Caption | 20–22rpx | 辅助说明、元信息、标签 |

### 5.2 字号层级（官网）

| 层级 | 字号 | 用途 |
|---|---|---|
| Hero | `clamp(2.8rem, 6vw, 4.8rem)` | 首页主标题 |
| Section | `clamp(2rem, 4vw, 3rem)` | 区块标题 |
| Body | `1rem` / `1.08rem` | 正文 |
| Caption | `0.92rem` | 辅助说明 |

### 5.3 字体

- 中文：`PingFang SC`、`Hiragino Sans GB`、`Microsoft YaHei`、无衬线系统字体。
- 数字与比分类突出项可使用更大字重（700–900）与紧凑字距。

## 6. 间距

### 6.1 App / 小程序（rpx）

| Token | 值 | 用途 |
|---|---|---|
| `space-1` | 8rpx | 紧凑间距 |
| `space-2` | 12rpx | 标签间距 |
| `space-3` | 16rpx | 元素间距 |
| `space-4` | 20rpx | 卡片内间距 |
| `space-5` | 24rpx | 卡片 padding |
| `space-6` | 32rpx | 区块间距 |
| `space-7` | 40rpx | 大区块间距 |
| `space-8` | 48rpx | 页面大留白 |

页面容器统一使用 `box-sizing: border-box`；最外层容器注意首屏 margin collapse 与顶部漏白。

### 6.2 官网（px）

| Token | 值 | 用途 |
|---|---|---|
| `space-1` | 8px | 紧凑间距 |
| `space-2` | 12px | 标签间距 |
| `space-3` | 16px | 元素间距 |
| `space-4` | 20px | 卡片内间距 |
| `space-5` | 24px | 卡片 padding |
| `space-6` | 32px | 区块 padding |
| `space-7` | 48px | 大区块 padding |
| `space-8` | 72px | Hero 大留白 |

官网内容宽度统一为 `min(1120px, calc(100vw - 32px))`，`margin: 0 auto`。

## 7. 圆角

| 层级 | App / 小程序 | 官网 | 用途 |
|---|---|---|---|
| `radius-sm` | 12rpx | 8px | 小标签、输入框内元素 |
| `radius-md` | 18rpx | 12px | 按钮、输入框 |
| `radius-lg` | 24rpx | 20px | 卡片 |
| `radius-xl` | 32rpx | 24–28px | 重点卡片、弹层 |
| `radius-pill` | 999rpx | 999px | 胶囊按钮、Chip、标签 |

同类组件在两端应选择同一圆角层级。

## 8. 阴影

- 普通卡片：轻阴影或不加阴影，优先用 `border-default` 区分层级。
- 主操作按钮：品牌金柔和阴影（如 App `0 8rpx 32rpx rgba(224,174,18,0.22)`，官网 `0 18px 34px rgba(187,132,0,0.24)`）。
- 高价值卡片 / 弹层：较深投影表达层级，暗色主题改用深色投影（如 `rgba(0,0,0,0.2)`）。
- 阴影只辅助层级，不替代边框与对比度。
- 滑动确认控件例外：轨道与滑块可用暖中性色渐变、高光与内阴影表达可拖动的质感，亮暗主题都要有取值；不扩展到普通按钮与卡片。

## 9. 组件规范

### 9.1 按钮

- 普通主操作：实色 `brand-primary`，`brand-on-primary` 文字。
- 营销 / 重点 CTA（官网、欢迎页、高价值入口）：可用 `brand-gradient-start → brand-gradient-end` 渐变，`brand-on-primary` 文字。
- 次要操作：透明或 `surface-subtle` 背景 + `border-default` + `text-secondary` / `brand-strong` 文字。
- 破坏性操作：实心用 `danger-solid` 底 + 白字，描边型用 `danger` 文字；不与普通主操作同形。
- 对比度：
  - 可用状态的按钮文字与背景在亮、暗主题下都不低于 4.5:1；背景是渐变时按最浅的一端计算，半透明背景按叠在所在表面上的实际颜色计算。
  - 按钮颜色一律走语义 Token，暗色主题必须有对应取值，不允许亮色写死、暗色缺失。
  - `text-muted` 对比度不足 4.5:1，不用作可点击按钮的文字，只用于禁用态与弱提示。
  - 禁用态不受 4.5:1 约束，但要保持可读，且不能与可用态混淆。
  - 小程序的登录页、授权弹层不出现「微信」字样、微信 logo 或微信官方绿 `#07C160`（审核按「混淆腾讯官方」驳回）；手机号授权入口写「手机号快捷登录」，用普通主操作样式。
- 圆角按形态选择，不按页面或重要程度：
  - 撑满容器宽度的块级按钮（底部操作栏、表单提交、登录 / 欢迎页、弹层与抽屉内的确认按钮、计分面板）用 `radius-md`。
  - 宽度随文字的紧凑按钮（状态页重试 / 空态引导 / 去登录、卡片内行内操作）用 `radius-pill`。
  - 纯图标按钮用圆形。
- UniApp 自定义 `button`：
  - `margin: 0`（覆盖原生 margin）。
  - 隐藏 `button::after`。
  - `line-height` 与 `height` 一致，保证文字垂直居中。
  - 禁用态使用 `[disabled]` 属性选择器，禁止 `&:disabled` 伪类。
  - 品牌金按钮文字使用 `var(--ui-brand-on-primary)`，不写死颜色值。

### 9.2 卡片

- 普通卡片：`surface-card` + `border-default` + `radius-lg/xl`。
- 高价值卡片：暖黑金表面 + 白字，仅用于身份、会员、荣誉、赛季高光、战报等强调场景。
- 卡片内不要混用多种高饱和强调色。

### 9.3 表单

- 输入框：`surface-card` 或 `surface-subtle` + `border-default` + `radius-md`。
- 聚焦 / 选中：`brand-primary` 边框或轻高光。
- 错误：`danger` 边框 + 明确的错误文案，不能仅靠颜色表达。
- 禁用：降低不透明度并保留可读性，不能与激活态混淆。

### 9.4 Chip / 标签

- 胶囊 `radius-pill`，选中态 `brand-primary` + `brand-on-primary` 文字，或 `brand-tint` + `brand-strong` 文字。
- 状态标签使用语义色（success / warning / danger / info），不与品牌金混用。

### 9.5 导航与 TabBar

- 小程序 / 鸿蒙选中态 `brand-primary`，未选中 `text-muted` / 平台未选中色。
- 导航栏、TabBar 颜色由主题机制统一驱动，页面不得硬编码绕过。
- UniApp 主导航为「首页 / 赛讯 / 扫码 / 消息 / 我的」：中间扫码按钮不对应页面，与栏同高、不外凸，使用品牌金圆形图标，亮暗主题共用同一张图，不随主题切换。小程序用原生自定义 TabBar（`custom-tab-bar/`），鸿蒙用原生 `midButton`；两端文字、图标、选中色与角标位置保持一致。
- 消息角标只表达一种计数：有未读通知显示数字（超过 99 显示「99+」），没有未读但有待处理的好友申请或约球邀请时显示红点；状态不能只靠颜色表达，数字和红点之外仍以消息列表为准。
- 官网 Header 使用毛玻璃 + `border-default`，当前导航项与 CTA 保持清晰对比。

### 9.6 弹层 / 底部抽屉

- 弹层：`surface-card` + `radius-xl` + 深色遮罩。
- UniApp 底部抽屉覆盖 TabBar 区域时，必须处理 `env(safe-area-inset-bottom)`，或在打开时隐藏 TabBar、关闭 / 卸载时恢复，避免操作与 TabBar 重叠。隐藏与恢复统一使用 `setMainTabBarVisible`（`utils/use-main-tab-bar.js`），不直接调用 `uni.hideTabBar` / `uni.showTabBar`：小程序自定义 TabBar 下这两个接口不生效。
- 小程序自定义 TabBar 覆盖在页面底部，Tab 页用 `--ui-tab-bar-space`（50px 加安全区；其他端为 0）预留底部空间，页面内固定在底部的元素也要让开它。

### 9.7 空态 / 加载态 / 骨架屏

- 统一文字层级：标题（section title）→ 说明（text-secondary）→ 主操作（brand-primary）。说明只交代原因或下一步，不复述标题，标题已足够时省略；没有可执行操作时不放主操作。
- 加载态与骨架屏使用与页面一致的表面色，不得引入页面专属中性色。
- 空态图标与按钮风格与品牌一致。

### 9.8 装备图

- 球杆、冲杆、跳杆、皮头、巧克的图片统一使用游戏道具插画风格：透明背景，球杆与竖直方向成 25° 斜放，暖深棕描边，硬边分层上色。
- 风格、构图、比例与生成提示词见 [docs/previews/gear-default-images/README.md](docs/previews/gear-default-images/README.md)；新增型号图按该说明生成，不混入照片质感的图。
- 装备图放在 `uniapp/cdn-assets/static/images/gear/`，页面通过 CDN 加载，不打进小程序主包。
- 图片不承担信息：卡片上品牌与型号文字始终可见，图片区域亮暗两套主题下都要托得住深色杆身。

### 9.9 手势与操作反馈（UniApp 与原生客户端）

- **拖动即响应**：可拖动、可滑选的控件在手指移动时立即展开或跟随，不要求先长按。轻点时的轻微抖动不算拖动。滑选只看方向，拖远了也算选中；滑回起点或未到终点松手等于取消，不提交。
- **触感**：按住滑块、滑到新选项、操作完成时各轻震一次，展开选项或到达终点可稍重。触感只辅助反馈，结果仍须在页面上可见。
- **Toast**：页面已经显示结果时，不再弹成功 Toast；失败、被拦截，以及页面上看不出的结果仍须提示。
- **撤销优先于确认弹窗**：可恢复的操作直接执行，并限时提供撤销，到时收起入口。扣费与不可撤销的操作仍须先确认并说明后果。
- **等价入口**：每个手势操作都要有读屏可用的等价入口。iOS 用 `accessibilityAction(s)`，Android 用 `onClick` / `customActions` 语义，小程序提供可点按的入口。

## 10. 响应式与可访问性

- 官网在移动端与桌面端均可正常浏览，无横向溢出；导航、栅格、卡片与 CTA 组按断点重排。
- 官网交互元素提供可见 `:focus-visible` 状态。
- 状态信息不能仅靠颜色传达，必要时补充文字。
- 正文与背景保持足够对比度；按钮文字与背景不低于 4.5:1（见 9.1）；禁用态保持可读。
- App / 小程序触控目标与安全区遵循平台规范，自定义导航栏与系统高度 / 返回行为保持一致。
- 动效短促、克制（150–400ms），用于反馈而非装饰。

## 11. 平台单位映射

| 语义 | UniApp / 小程序 | 官网 | 原生 iOS | 原生 Android |
|---|---|---|---|---|
| 尺寸单位 | rpx | px / rem | 原生 point 与系统字体样式 | dp / sp |
| 间距 | 8rpx 基础刻度 | 4px 基础刻度 | 原生布局与 safe area | Compose 布局与系统栏 inset |
| 圆角 | 12/18/24/32rpx + 999rpx | 8/12/20/28px + 999px | 沿用现有 SwiftUI 组件层级，不换算 rpx | 沿用现有 Compose 组件层级，不换算 rpx |
| 主题 | 亮 + 暗（共享主题机制） | 首期仅亮色 | 跟随系统 / 浅色 / 深色（AppTheme） | 跟随系统 / 浅色 / 深色（ChasingPointsTheme） |
| 组件 | `view` / `text` / `button` / `image` / `scroll-view` | HTML + scoped CSS | SwiftUI 与系统导航/控件 | Jetpack Compose 与系统导航/控件 |

微信小程序 WXSS 不支持 `*` 通配选择器，会编译到 MP-WEIXIN 的 `.vue` / `.scss` 禁止使用 `*`、`*::before`、`*::after`，包括 scoped 样式中的 `.container *`；改用明确的类或组件选择器。仅供其他端使用的规则通过 `#ifndef MP-WEIXIN` 排除。

## 12. 页面验收清单

新增或改动公开页面时，按目标平台与本次改动逐项确认：

1. 主操作使用品牌金 + `brand-on-primary` 深色字，按钮文字对比度亮暗主题均 ≥ 4.5:1，禁用态清晰。
2. 绿色仅用于成功 / 在线 / 进行中 / 正向语义。
3. 页面、卡片、输入框、弹层使用暖中性表面 Token。
4. 亮暗主题均由共享主题机制驱动，暗色使用暖黑金。
5. 圆角、间距、阴影与同层级组件一致。
6. UniApp 自定义 button 满足 `margin: 0`、隐藏 `::after`、`line-height` 与 `height` 一致、`[disabled]` 覆盖。
7. 底部弹层处理安全区与 TabBar（隐藏 / 恢复走统一方法，Tab 页为自定义 TabBar 预留底部空间）。
8. 空态 / 加载态 / 骨架屏层级统一。
9. 官网移动端无横向溢出，交互元素有可见焦点态。
10. 没有复述界面已表达内容的标签或说明；字段名、图标可访问性标签、后果提示与业务概念释义仍然保留。
11. 仅做视觉调整时，不顺带改变路由、接口、生命周期、校验或业务数据。
12. 手势控件一拖即响应、可取消、有触感，并有读屏可用的等价入口；页面已显示结果时不弹成功 Toast（见 9.9）。

## 13. 视觉 QA 矩阵

| 场景 | UniApp 亮色 | UniApp 暗色 | 微信小程序 | 官网移动端 | 官网桌面端 |
|---|---|---|---|---|---|
| 欢迎 → 登录 → 首页链路 | ✅ | ✅ | ✅ | — | — |
| 四个主 Tab 与中间扫码按钮 | ✅ | ✅ | ✅ | — | — |
| 列表 / 详情 / 表单 / 弹层 | ✅ | ✅ | ✅ | — | — |
| 原生按钮 / 导航栏 / 安全区 | ✅ | ✅ | ✅ | — | — |
| 首页 Hero / 下载 CTA | — | — | — | ✅ | ✅ |
| 下载页 / 联系页 / 协议页 | — | — | — | ✅ | ✅ |
| 键盘焦点 / 卡片重排 / 横向溢出 | — | — | — | ✅ | ✅ |

> 表中 ✅ 表示需要检查，不代表本次已验收通过。原生 iOS 与 Android 对当前已迁移页面另行验证三种主题、系统导航、触控目标、安全区与可访问性，不把未迁移页面视为已覆盖。
>
> 自动化契约测试只覆盖可客观判定的颜色、Token、主题入口与禁用值；「是否好看」仍需按对应平台人工验收。
