# AGENTS.md

给在本仓库工作的 AI 代理与协作者的约定。违反下面的规则可能损坏用户的真实数据或破坏项目一致性。

## 回复语言

一律使用中文（zh-CN）回复用户，包括说明、汇报和提交说明正文。

## 临时文件

**临时文件一律放在项目内的 `TMP/` 目录**（已 gitignore，不存在则创建），不要用 `/tmp`、`os.TempDir()` 或家目录下的临时路径。macOS 上访问系统临时目录会触发工具软件的权限警告，很烦；项目内就没有这个问题。手工调试的日志、截图、抓包都放这里。

- 任务完全结束前，尽量不要删除文件或做清理动作（如 `rm -rf TMP/`、`git clean`）；macOS 上这类操作常触发工具软件权限警告，打断流程。
- 等任务完全结束、验证都通过之后，再主动提示用户、请求同意后统一清理；用户没同意就不要删。

## 每个命令前打印时间

每个命令或动作执行前，先用 `date` 打印当前时间（`date "+%Y-%m-%d %H:%M:%S" && <命令>`），便于日后回溯操作时间线。

## 构建产物与平台约定

- **桌面仓库 sun-ray** 的发布构建是 3 个桌面操作系统 × 2 种 CPU 架构，共 6 个二进制产物（darwin/linux/windows × amd64/arm64）；macOS 软件通常打包为 `.app`，而不是控制台二进制。
- 本仓库是 **Android 项目**，产物为 APK / AAB，不套用上述桌面规则；不构建 6 个桌面二进制。

## 提交与发布

- 如果项目远程是 GitHub，每个小变更尽快 commit 并 push，避免丢失和大量变更堆积。
- 提交信息参考当前仓库最近 10 条提交的风格（`feat:` / `fix:` / `chore:` / `docs:`）；**绝不添加 `Co-authored-by` trailer**。
- 如果项目有 GitHub Actions workflow，完成一个功能后发布 Release 以触发 CI 构建。

## 配置与数据安全

- 绝不读写用户的真实配置；Android 配置只保存在 app-private 的 `filesDir` 下，测试使用独立临时目录。
- 加载失败时保留原文件，不自动备份、不覆盖；不做 `.bak` 备份机制。
- 分享链接与订阅内容含明文凭据，按密码对待。

## UI 硬规则：严格复刻 iOS 风格

- **UI 视觉与交互以 Apple Human Interface Guidelines（HIG）为准**。禁止使用 Material 3 默认组件外观（MaterialButton、MaterialSwitch、BottomNavigation 等）。
- 使用底部 **Tab Bar**（全局 / 服务器 / 订阅 / 策略 / 日志）、**iOS Switch**（51×31 轨道、27 滑块、绿色开启、300ms 弹簧动画）、**分组列表（inset grouped）**、**Large Title 滚动折叠**、语义色与深色模式。
- 所有可交互元素最小触控目标 44×44pt；字体用 `sp` 随系统缩放（等价 Dynamic Type）；适配 WindowInsets 安全区与横竖屏。
- Tab Bar / Navigation Bar 的 Liquid Glass 效果允许用背景模糊 + 半透明近似（Android 12+ 用 RenderEffect Blur，低版本降级实色），内容层不使用玻璃效果。
- SF Pro / SF Symbols 不可直接分发：用系统无衬线字体与自绘矢量图标近似，保持单色与 filled 选中态。
- 遵循 HIG 交互：弹簧动效、按压反馈与 HapticFeedback、页面右滑返回、Sheet 下滑关闭、Alert 的 Cancel 在左/默认按钮在右、destructive 用红色。
- 信息架构以 sun-ray GUI 的五个 tab 为准，不另起一套布局。

## 内核与配置兼容

- xray-core 以库形式嵌入（gomobile AAR），与 Kotlin 同进程；配置 JSON 字段与 sun-ray 的 `~/sunray.json` 保持兼容。
- gobridge 复制 sun-ray 的纯逻辑时保留 JSON 字段名与 `buildJSON` 流程原样，避免 Kotlin 模型与 Go 漂移。
- 本地 `replace` 指向 sun-ray 的 xray-core 子模块仅用于重新生成 AAR；**AAR 是预构建产物，随仓库提交**，GitHub Actions 只负责编译 APK，不在 CI 里跑 gomobile。
- 重新生成 AAR 时使用 arm64 单架构：`gomobile bind -target=android/arm64 -androidapi 24 -ldflags=-checklinkname=0 -o app/libs/xray.aar ./gobridge`。
- APK 目前**只支持 arm64-v8a**；x86 / armv7 短期不做，有需求再评估。
