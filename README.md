# 汇率计算器

一款专注日常换算的 Android 小工具：**30 种货币**、欧洲央行每日参考汇率、30 天到 5 年的走势图，手机、平板、折叠屏都能用得顺手。使用 **Kotlin + Jetpack Compose + Material Design 3** 实现。

[![Release](https://img.shields.io/github/v/release/huangyss/currency-calculator?color=teal&label=release)](https://github.com/huangyss/currency-calculator/releases)
[![CI](https://github.com/huangyss/currency-calculator/actions/workflows/android.yml/badge.svg)](https://github.com/huangyss/currency-calculator/actions/workflows/android.yml)
[![License](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
[![API](https://img.shields.io/badge/API-28%2B-brightgreen.svg)](https://developer.android.com/about/versions)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF.svg)](https://kotlinlang.org/)

## 界面

| 手机 · 换算 | 手机 · 走势 |
|:---:|:---:|
| ![手机换算页](docs/screenshots/phone-convert.png) | ![手机走势页](docs/screenshots/phone-trend.png) |

| 汇率表 | 深色模式 |
|:---:|:---:|
| ![汇率表](docs/screenshots/phone-rates.png) | ![深色模式](docs/screenshots/phone-dark.png) |

| 设置 | 关于 |
|:---:|:---:|
| ![设置](docs/screenshots/phone-settings.png) | ![关于](docs/screenshots/phone-about.png) |

| 平板 · 双栏 | 平板 · 走势 |
|:---:|:---:|
| ![平板双栏](docs/screenshots/tablet-twopane.png) | ![平板走势](docs/screenshots/tablet-trend.png) |

## 下载安装

到 [Releases](https://github.com/huangyss/currency-calculator/releases/latest) 下载最新的 `CurrencyCalculator-v1.4.4.apk`，在手机上打开即可安装。要求 **Android 9 及以上**（API 28+），无需联网权限之外的任何授权。

> [!WARNING]
> **安装包使用 Android 调试签名，仅供体验，不可用于正式分发。**
> 调试密钥由构建机器自动生成，换机器或重装 SDK 后就会变化，届时新包无法覆盖旧包，只能卸载重装（本地数据会丢失）；应用商店与企业 MDM 也会拒收。需要正式分发，请自行生成 release keystore 后构建。

Release 构建开启 R8 混淆与资源压缩，APK 约 2.8 MB，同时产出 `mapping.txt` 用于还原堆栈。

## 功能

### 换算

- **30 种常用货币**，含中文名与货币符号；数据来自欧洲央行（ECB）每日参考汇率，经 [Frankfurter](https://frankfurter.dev/) 开放接口获取，免密钥
- **一键互换**：点中间的 ⇅ 交换源币种与目标币种，走势图同步切换
- **快捷金额**：100 / 500 / 1000 / 5000 一键填入
- **输入容错**：全角数字自动转半角；粘贴 `1,234.56` 或欧洲写法 `1.234,56` 都能正确识别，不会差十倍；输入上限 12 个字符
- **大额不溢出**：结果数字按可用宽度在 40sp–18sp 间逐级缩放，始终单行完整显示

### 汇率表

- 以任意币种为基准，查看其余 29 种货币的汇率
- 点选任意一行即设为换算目标；手机布局下自动回到换算页
- **基准独立**：汇率表的基准与换算页的源币种互不影响，各记各的

### 汇率走势

- 折线图嵌在换算结果下方，币种对跟随上方选择
- **四档区间**：30 天 / 90 天 / 1 年 / 5 年
- 最新价、区间涨跌（红涨绿跌，配色随应用主题而非系统）、区间最高 / 最低，一并给出对应日期
- 切换区间时旧图淡化并盖一层遮罩，新数据到达后整体替换，卡片高度不跳
- 走势按「币种对 + 区间」缓存，断网时可回看上次结果

### 设置与个性化

- **应用主题**：跟随系统 / 浅色 / 深色三档，修改立即生效
- **动态取色**：Android 12+ 跟随壁纸配色
- **默认值**：默认币种对、汇率表默认基准；修改立即应用到当前界面，无需重启；走势区间直接在换算页走势卡切换，不再单设默认值，并记住上次选择，重启后沿用
- **跟随换算页**：位于「默认币种对」页，开启后换算页每次切换或互换币种都会记为默认对，下次启动沿用
- **保存输入金额**：默认开启，离开应用时记下当前金额，冷启动恢复；关闭后不再写入，并清除已保存的值
- 设置与子页面由独立 Activity 承载，进出使用**系统 Activity 转场**，与系统设置一致

### 细节

- **点标题栏回到顶部**：主界面与各二级页都支持；平板双栏布局两栏一起回顶
- **底部导航**：手机竖屏用底部导航栏切换换算与汇率表，支持左右横滑，选中态跟随手指；横屏与平板改用侧边栏，不占垂直空间
- **刷新不闪屏**：汇率与走势都保留旧内容，新数据到位后整体替换；后台刷新静默进行，不弹错误提示
- **加载骨架**：结果与走势首次加载时用骨架占位，避免白屏与布局跳动
- **关于与许可**：应用图标居中，含版本号、项目主页与数据来源；按组件列出 8 条许可（应用自身 + 7 项依赖），可逐条查看 MIT / Apache 2.0 全文

## 自适应布局

按**窗口宽度**而非屏幕宽度分级，因此分屏、悬浮窗、折叠屏展开都能正确响应。

| 窗口宽度 | 典型场景 | 布局 |
|----------|----------|------|
| < 600dp | 手机竖屏 | 底部导航栏 + 单栏 |
| 600–840dp | 手机横屏、平板竖屏 | 侧边 NavigationRail + 单栏，内容居中限宽 640dp |
| ≥ 840dp | 平板横屏、折叠屏展开 | 双栏并排：左「换算 + 走势」，右「汇率表」，各自独立滚动 |

这也满足 Android 17（targetSdk 37）对大屏设备的要求——不锁定屏幕方向与尺寸。

## 数据与缓存

汇率来自 [Frankfurter API](https://frankfurter.dev/)（官方接口为 `api.frankfurter.dev` 单域名），即欧洲央行每个工作日约 16:00 CET 发布的参考汇率。

缓存新旧不用固定 TTL 判定，而是比照 **ECB 的实际发布时刻**（工作日 16:00 CET/CEST，周末回退到最近一个工作日）：只要数据已覆盖最近一次发布，就视为最新。

发布时刻只是「应该有新数据」的时间点，接口本身可能滞后几分钟。因此还会交叉校验**数据自身的日期**：抓取时间在发布之后、但数据日期仍是上一交易日的，说明拿到的是发布前的旧值——这类缓存在 20 分钟宽限期内先沿用，超过后判定过期并重新拉取。仓库会返回数据来源（`NETWORK` / `CACHE` / `FALLBACK`），界面据此标注「离线缓存」，不自行猜测。

走势数据同样按「币种对 + 区间」缓存，沿用同一套新鲜度判定；5 年区间约 1300 个交易日，缓存只保留最近 8 组「币种对 + 区间」。

自动刷新失败（断网、接口异常、节假日数据未更新）后会冷却 15 分钟，期间切回前台不再重复请求；后台刷新是静默的，不会盖住走势图，也不弹错误提示。

## 技术栈

| 项目 | 选型 |
|------|------|
| 语言 | Kotlin 2.4.21（AGP 9 内置 Kotlin 与 Compose 编译器插件） |
| UI | Jetpack Compose + Material 3（compose-bom 2026.11.01） |
| 架构 | ViewModel + StateFlow，单向数据流；数据源经 `RatesStore` / `HistoryStore` / `SettingsSource` 接口注入 |
| AndroidX | core-ktx 1.19.1 / activity-compose 1.13.0 / lifecycle 2.11.1（对齐 compileSdk 37） |
| 网络 | OkHttp 4.12 |
| 混淆 | R8（release 开混淆与资源压缩，保留 mapping） |
| 构建 | Gradle 9.6 / AGP 9.5.2 / JDK 17+ |
| 兼容 | minSdk 28（Android 9）、targetSdk 37（Android 17）、compileSdk 37.2 |

## 项目结构

```
app/src/main/java/com/exchangerate/calculator/
├── MainActivity.kt              # 入口 + 三档自适应布局（底部导航 / NavRail / 双栏）
├── PageActivity.kt              # 二级页宿主（设置 / 默认币种对 / 汇率表基准 / 关于 / 许可）
├── MainViewModel.kt             # 换算输入与汇率加载状态（刷新去重、来源标记）
├── data/
│   ├── Currency.kt              # 币种目录（代码 / 中文名 / 符号 / 小数位）
│   ├── RatesApi.kt              # Frankfurter API 封装 + JSON 解析
│   ├── RateFreshness.kt         # 缓存新鲜度：以 ECB 发布时刻为界，而非挂钟 TTL
│   ├── RateHistory.kt           # 走势序列：时间序列解析、极值与涨跌统计
│   ├── HistoryRepository.kt     # 走势缓存（按币种对 + 区间）
│   ├── RatesRepository.kt       # 网络 + SharedPreferences 缓存，返回数据来源
│   ├── RateError.kt             # 请求失败分类（网络 / 服务端 / 解析 / 未知）
│   ├── Settings.kt              # 设置项模型（主题 / 动态取色 / 默认值 / 行为）
│   ├── SettingsStore.kt         # 设置持久化，StateFlow 推送给界面
│   ├── Licenses.kt              # 开源组件清单与许可全文索引
│   └── Stores.kt                # 数据源接口，便于 ViewModel 单测注入假实现
└── ui/
    ├── theme/                   # Material 3 主题（配色 / 字体）
    ├── components/CurrencyDropdown.kt
    ├── components/RateChart.kt  # 折线图（Canvas 绘制，纵轴自适应）
    ├── components/Skeleton.kt   # 结果与走势的加载骨架占位
    ├── WindowWidthClass.kt      # 窗口宽度分级（compact / medium / expanded）
    ├── ConverterScreen.kt       # 换算页（结果 + 内嵌走势卡）
    ├── RatesTableScreen.kt      # 汇率表页
    ├── SettingsScreen.kt        # 设置主页与二级页（默认币种对 / 汇率表基准 / 关于 / 许可）
    ├── TrendSection.kt          # 走势卡：区间切换、折线图与统计（嵌入换算页）
    ├── AmountInput.kt           # 金额输入过滤（纯函数，可单测）
    ├── ErrorMessages.kt         # 失败类型到界面文案的映射
    └── FormatUtils.kt           # 数字格式化

app/src/test/java/...            # 单元测试（9 个测试类，111 个用例）
```

## 构建

需要 **JDK 17+** 与 **2026 年及以后的 Android Studio**（支持 AGP 9.5.2 / Gradle 9.6 / compileSdk 37.2）。旧版本如 Ladybug、Meerkat 会在 Sync 阶段失败：AGP 9 已内置 Kotlin，且 `compileSdk` 提高了 minor 版本。

用 Android Studio 打开仓库根目录（**根目录即项目根**），等待 Gradle Sync 完成，然后连接设备或启动模拟器运行。

命令行方式：

```bash
# 在仓库根目录执行；确认 local.properties 中 sdk.dir 指向本机 Android SDK
./gradlew assembleDebug        # 产物：app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # 混淆后的 release 包，沿用调试签名
./gradlew testDebugUnitTest    # 运行单元测试
```

## 测试

```bash
./gradlew testDebugUnitTest
# 报告：app/build/reports/tests/testDebugUnitTest/index.html
```

全部为纯 JVM 测试，不依赖设备或模拟器（9 个测试类、111 个用例）：

| 测试类 | 覆盖点 |
|--------|--------|
| `RateFreshnessTest` | 16:00 发布边界、周末回退、整点视为已发布、数据日期交叉校验与 20 分钟宽限期、端点日期统一按欧洲时区 |
| `RateSnapshotTest` | 交叉汇率推导、缺失币种、任一方向汇率为 0 时返回 `null`、数据日期解析 |
| `RatesApiParseTest` | 正常响应、缺省 `base`、缺 `rates`、非法 JSON、单个坏值跳过、全部为坏值时按解析失败处理 |
| `RatesApiRequestTest` | 成功响应只请求一次、HTTP 4xx / 5xx 直接失败不重试、网络错误归类为网络问题、解析失败归为解析错误、未检查异常不挂起 |
| `FormatUtilsTest` | 千分位、零小数币种（JPY / KRW）、非有限值降级为「—」 |
| `AmountInputTest` | 字符过滤、仅保留一个小数点、前导小数点不补 0、前导零规范化、长度上限、全角数字、逗号作小数点 / 千分位 |
| `RateHistoryTest` | 序列解析与排序、缺币种与非法日期跳过、极值并列取舍、变动率边界、30 天 / 1 年 / 5 年区间起始日（含闰年） |
| `MainViewModelTest` | 初始化加载、同币种短路、切币种 / 区间联动、切区间不清空旧图、刷新失败保留旧序列、失败后 15 分钟冷却、无缓存时错误态自愈、后台静默刷新、汇率表基准独立、输入规范化、状态恢复、跟随开关回写、设置修改（币种对 / 基准）立即应用、金额与走势区间保存及恢复 |
| `ThemeColorTest` | 浅色 / 深色配色方案判定（走势涨跌配色跟随应用主题） |

`main` 分支的每次推送与 PR 都会触发 [GitHub Actions](.github/workflows/android.yml)：安装 Android 37.2 SDK → 跑单元测试 → 全量 Android Lint → 构建 debug 与 release（含 R8）→ 上传 APK 与 `mapping.txt`。测试、Lint 或混淆失败则构建失败。

## 开发方式

本项目的代码、测试与文档**主要由 AI 编程助手完成**，作者负责需求定义、方案取舍、代码审查与版本发布。功能是否符合预期、是否值得合并，由作者判断并承担最终责任。

为保证结果可验证，所有提交在合并前都会运行单元测试与 Android Lint；CI 记录、提交历史与每个版本的 [CHANGELOG](CHANGELOG.md) 均公开可查。发现质量问题欢迎直接提 Issue，由作者确认并修复。

## 参与贡献

欢迎在 [Issues](https://github.com/huangyss/currency-calculator/issues) 反馈问题或建议。

1. Fork 仓库并新建分支：`git checkout -b feature/your-feature`
2. 提交改动：`git commit -m "feat: xxx"`
3. 推送分支并发起 Pull Request

## 免责声明

本应用按「现状」提供，作者不对汇率数据的实时性与准确性作任何保证。应用内汇率来自欧洲央行（ECB）每日参考汇率，经 Frankfurter 开放接口获取，可能存在延迟、遗漏或错误，实际交易请以银行或支付机构的报价为准。换算结果与走势图仅供学习与日常参考，不构成任何投资、理财或交易建议；因使用或无法使用本应用而产生的任何直接或间接损失，作者不承担责任。

## 许可

基于 [MIT License](LICENSE) 开源，© 2026 Horizon (huangyss)。版本变更见 [CHANGELOG.md](CHANGELOG.md)。
