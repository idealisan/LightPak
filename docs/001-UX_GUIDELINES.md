# LightPeak UI/UX 研究报告

依据：Apple HIG（Navigation / Toolbars / Menus / Materials / Motion / Lists and tables / Scroll views）与 compose-cupertino 3.3.1 官方 example（`example/composeApp/src/commonMain/kotlin`）及库源码。

## 一、HIG 原则

### 1. 导航转场
- HIG 不规定具体方向/毫秒数，要求是运动与手势、心理模型一致，进入与退出互为镜像且可中断、可反向。
- LTR 下新页从右缘滑入覆盖旧页，pop 反向；旧页位移小于新页，读出“更深一层”。RTL 镜像。
- 返回按钮用标准 chevron，标签为上一级标题而非“返回/Back”；左缘右滑手势不可劫持。
- 选择列表分两类：导航型（chevron）持续高亮、不自动返回；选项型（✓）打勾。系统 Picker 惯例是选完自动返回。二者视觉语言不可混用。
- 系统 push/pop 约 0.35s；Reduce Motion 开启时改为淡入淡出。

### 2. 工具栏半透明与模糊（Liquid Glass）
- Liquid Glass 是控件与导航层的动态材质，浮在内容之上；不要用在内容层，也不要自己再叠一层模糊/背景。
- scroll edge effect 会进一步模糊并降低不透明度；工具栏背景越少越好。
- 生效条件：bar 颜色已注册、非透明、alpha > 0；模糊作用于 scaffold 的内容 Box。

### 3. 右上角动作菜单
- `…` 是次要动作的兜底容器，不是默认方案；能放工具栏就放工具栏，放不下才进 More 菜单。
- 菜单项用动词短语；同组图标全有或全无；重要项在前；破坏性动作标红，并用 Action Sheet 二次确认。

### 4. 分组列表与滚动
- grouped 列表用 headers/footers/间距表达分组，不用卡片描边。
- chevron = 进入下一层；info button 只显示详情；只读行不要 chevron。
- 滚动回弹（elastic）是系统默认预期。44pt 是触控目标下限，不是固定行高。

## 二、compose-cupertino demo 具体写法

### 1. 导航转场
官方用 decompose `Children` + `cupertinoPredictiveBackAnimation`，底层 `cupertinoStackAnimator` 默认 `cupertinoTween(500ms)`，`SlideFactor = 0.25f`：前层整屏位移，后层仅位移 25% 的 factor（视差覆盖感）。返回支持手势与黑色蒙层。

轻量级实现可用 `AnimatedContent`：
```kotlin
slideInHorizontally { it } togetherWith slideOutHorizontally { -(it / 4) }
```
返回按钮用官方 `CupertinoNavigateBackButton`。

### 2. 半透明/模糊
`CupertinoScaffold` 默认 `appBarsBlurAlpha = 0.5f`、`appBarsBlurRadius = 40.dp`；demo 用滚动状态驱动：
```kotlin
val isTransparent = !scrollState.canScrollBackward  // 顶部
val isTransparent = scrollState.isNavigationBarTransparent // 底部，= !canScrollForward
CupertinoTopAppBar(isTranslucent = isTransparent || IsIos, isTransparent = isTransparent, ...)
CupertinoNavigationBar(isTranslucent = isTransparent || IsIos, isTransparent = isTransparent)
```
当前看起来不透明的原因：`isTransparent` 恒 false 导致 divider 常驻；50% 白色 tint 洗掉模糊差异；`hasNavigationTitle=false`；内容与 bar 同色。

### 3. 动作菜单
```kotlin
Box {
    CupertinoIconButton(onClick = { dropdownVisible = true }) {
        CupertinoIcon(CupertinoIcons.Outlined.Ellipsis, contentDescription = null)
    }
    CupertinoDropdownMenu(expanded = dropdownVisible, onDismissRequest = { dropdownVisible = false }) {
        MenuSection(title = { CupertinoText("操作") }) {
            MenuAction(onClick = { ... }, title = { CupertinoText("编辑") })
        }
        MenuAction(onClick = { ... }, contentColor = CupertinoColors.systemRed,
                   title = { CupertinoText("删除") })
    }
}
```
破坏性确认用 `CupertinoActionSheet { default{} / destructive{} / cancel{} }`。

### 4. 分组列表与滚动
使用 `section { link / switch }` DSL；`link` 默认带 chevron，只读动作行需 `trailingIcon = {}`。项目中的 `CupertinoOverscrollEffect.kt` 与官方 demo 一致（rubber band 0.55、低阻尼弹簧）。

## 三、对 LightPeak 的落地建议（按优先级）

**P0**
1. 导航转场：前层整屏滑入、后层 1/4 视差，时长 350ms；返回仍由 navigationIcon 触发；Reduce Motion 时淡入淡出。
2. 半透明栏：用共享滚动状态驱动 `isTransparent`；`appBarsBlurAlpha` 降到约 0.3；不要在内容/Bar 上叠背景。

**P1**
3. 服务器/订阅/策略/日志页顶部的文字按钮收进右上角 ellipsis 菜单（已完成）。
4. 破坏性操作（删除节点/订阅/规则、清空日志）加 `CupertinoActionSheet` 二次确认。

**P2**
5. 导航型 link 保留 chevron；选项型页面用 checkmark；用户明确要求选项页选完不自动返回，按此实现。
6. 全站统一用 `section(title=...)`，不插额外 Spacer。
7. 所有 LazyColumn 统一 `fillMaxSize()` 与共享滚动状态。

## 参考来源
- Apple HIG：navigation / toolbars / menus / materials / motion / lists-and-tables / scroll-views
- RobinPcrd/compose-cupertino 3.3.1 example：App.kt、CupertinoWidgetsScreen.kt、SectionsScreen.kt
- 库源码：CupertinoScaffold.kt、CupertinoTopBars.kt、CupertinoNavigationBar.kt、CupertinoDropdownMenu.kt、CupertinoPredictiveBack.kt
