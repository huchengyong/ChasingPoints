# HBuilderX 本地 Harmony 配置

## 图标与启动页资源

Harmony 图标、全屏启动图和启动背景由本目录的原生资源统一管理，并随代码提交：

```text
entry/src/main/resources/base/
├── media/layered_image.json
├── media/icon_background.png
├── media/icon_foreground.png
├── media/start_window_poster.jpg
├── profile/start_window.json
└── element/color.json
```

`entry/src/main/module.json5` 使用 `$media:layered_image`、`$profile:start_window` 和 `$color:start_window_background` 引用这些资源。替换 Harmony 品牌视觉时只替换这些文件，不要为此写入本地签名文件。

启动页分两种，由系统版本决定：

- API 19（HarmonyOS 5.1.1）及以上：`startWindow` 指向 `profile/start_window.json`，全屏显示 `start_window_poster.jpg`。
- 更低版本：显示 `$media:startIcon` 小图标。它来自 `manifest.json` 的 `app-harmony.distribute.splashScreens.startWindowIcon`，打包时会覆盖本目录的同名文件，所以不要在这里放 `startIcon.png`。

Android / iOS 图标继续由 `uniapp/unpackage/res/icons/` 中受版本控制的尺寸资源提供；`manifest.json` 只保留这些稳定的相对路径。

## 本地 Harmony 签名

HBuilderX 在编译 HarmonyOS 前会把本目录复制到临时 Harmony 工程。因此，`build-profile.json5` 可以在不修改受 Git 管理的 `manifest.json` 的前提下提供本机签名材料。

首次配置：

1. 将 `uniapp/scripts/harmony-signing.local.example.json` 复制为 `uniapp/.harmony-signing.local.json`（这里的项目根目录指 `uniapp/`）。
2. 仅在该本地文件中填写证书、profile、p12 路径、别名和密码。它已被 Git 忽略，文件权限由生成脚本收紧为仅当前用户可读写。
3. 在 `uniapp/` 目录执行：`node scripts/prepare-harmony-signing.mjs`。
4. 回到 HBuilderX 执行运行或打包。调试运行使用 `default`，本地发布包使用 `release`。

不要把签名信息填回 `manifest.json`，也不要提交 `.harmony-signing.local.json` 或本目录生成的 `build-profile.json5`。若升级 HBuilderX 后其 Harmony 模板发生变化，请审阅并同步 `scripts/harmony-build-profile.template.json`，再重新生成本地文件。
