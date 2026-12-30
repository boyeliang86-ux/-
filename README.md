# 绯月番录 Scarletia

> 每一季好番，都有处安放。

绯月番录（Scarletia）是一款用于浏览季度新番、观看预告片和记录追番进度的 Android 应用。应用按季度整理番剧，支持应用内播放哔哩哔哩和 YouTube 预告片；追番记录保存在设备本地，可导出为 JSON 备份。

| 项目 | 信息 |
| --- | --- |
| 当前版本 | v1.2.0（versionCode 5） |
| 包名 | `com.scarletia.feiyuefanlu` |
| 系统要求 | Android 8.0（API 26）及以上 |
| 目标系统 | Android 15（API 35） |

[本版更新](#本版更新亮点) · [功能介绍](#功能介绍) · [技术栈](#技术栈) · [项目结构](#项目结构) · [安装与构建](#安装与本地构建) · [数据来源](#数据来源与免责声明)

## 本版更新亮点

> v1.2.0 三项核心新功能（导出使用日志、按动画名查找 B 站 PV 新增可切换源、横版封面智能适配）均已完整合入主工程并完成编译验证。

### 导出使用日志

使用日志模块在设备本地记录应用的使用情况，便于反馈和排查问题。

- **记录内容**：提供应用启动、页面切换、番剧点击、搜索与筛选、B 站 PV 查找与播放、封面加载、网络请求及异常等事件的记录接口；还可选启用崩溃记录。
- **保存与分享**：通过系统文件选择器保存为 UTF-8 文本文件，默认文件名为 `feiyuefanlu-usage-YYYYMMDD-HHmmss.log`；也可以调用系统分享面板发送。导出文件包含应用版本、设备型号、Android 版本和时区等信息。
- **日志管理**：显示日志条数、文件数和占用空间，清空日志前需再次确认。默认保留 7 天，单个日志文件上限为 512 KB，总容量上限为 5 MB，超出后自动清理旧记录。
- **隐私处理**：日志不会自动上传，导出无需存储权限。写入和导出时会自动隐藏常见的密码、Token、Cookie、URL 查询参数、邮箱和手机号；默认会记录搜索关键词，也可配置为仅记录关键词长度。自动处理无法覆盖所有敏感信息，分享前建议先检查文件内容。

使用日志与追番记录备份相互独立：前者用于排查问题，后者用于恢复追番数据。

### 预告片内嵌播放：按动画名查找 B 站 PV（新增多源切换与兜底）

预告片播放器完整保留原有的「哔哩哔哩预告」与「YouTube 预告」两条视频源，并**新增「B 站按名搜 PV」作为第三条可切换视频源**，支持多源一键切换与自动兜底：

- **多源并存与自由切换**：在播放弹窗顶部可直接切换「哔哩哔哩预告」「B 站按名搜 PV」「YouTube 预告」。当原有 B 站直链预告不可用时，会自动兜底切换到「B 站按名搜 PV」。
- **按动画名多轮检索与打分**：结合中文名、日文原名与别名，通过 B 站 WBI 签名搜索接口发起多轮检索，综合官方账号权重、PV/预告关键词、时长与播放量打分排序，自动避开二创、鬼畜与混剪；搜索结果支持本地内存缓存。
- **候选切换与失败兜底**：命中多个高分 PV 时可在播放页直接切换候选视频或重新搜索；未找到或触发风控/网络失败时给出明确提示，并支持重试或一键跳转哔哩哔哩搜索页。
- **内嵌播放器加固**：B 站内嵌 WebView 启动前自动预设 `buvid3` Cookie 以规避 412 失效报错，严格拦截外部 Scheme（如 `bilibili://`、`intent://`）及非播放器站内跳转，支持全屏旋转播放与后台自动暂停，并将检索与播放事件完整接入使用日志。

### 横版封面显示与智能适配

横版封面模块为番剧卡片和详情页头图提供默认 16:9 的显示方式，也可配置为 16:10。

- **优先使用横图**：依次选择可用的指定横图、远程横图、预告片缩略图和番剧海报，并检查图片的实际宽高。某张图片加载失败时会继续尝试下一张。
- **竖版海报适配**：横图居中裁切铺满画面；竖图或方图默认完整显示，并用同一张图片生成模糊背景填充两侧。部分 YouTube 缩略图会自动去除上下黑边。Android 8.0 及以上均支持这种模糊效果。
- **可选远程补图**：配置补图数据源后，可从 AniList、哔哩哔哩或 Bangumi 获取图片，也可在提供 TMDB ID 和访问令牌时使用 TMDB。补图结果支持内存缓存和磁盘缓存。
- **缺图处理**：没有可用图片或全部加载失败时显示纯色占位，加载失败后可点击重试。

## 功能介绍

应用底部导航包含「新番」「追番」「动态」「统计」四个页面，新番页右上角可进入设置。

### 新番

- 切换 **2027 冬番**和 **2026 秋番**。季度列表优先读取本地缓存，没有缓存时读取应用内置的季度数据。
- 按中文名、日文原名、别名、制作公司或标签搜索当前季度的番剧。
- 按周一至周日的播出日期筛选。
- 按热度、评分或首播时间排序。
- 在卡片上查看追番状态，快速将番剧加入「在追」，或打开详情和预告片。

### 番剧详情

显示中文标题、日文原名、播出形式、播出星期、首播日期、制作公司、Bangumi 评分和剧情简介。可在详情页播放预告片、前往哔哩哔哩查看 PV，或更改追番状态。

### 追番

- 将番剧标记为「想看」「在追」「看过」「搁置」或「抛弃」，按状态分类查看并显示各类数量。
- 记录已观看集数，每次可增加或减少一集。「想看」的作品在开始观看后会自动转为「在追」，看完所有集数后自动转为「看过」。
- 移除不再需要的追番记录。

### 动态与预告片播放

- 集中浏览当前季度的预告片，可筛选「全部」「热门」「在追」或「想看」。
- 通过弹出式播放器在应用内播放哔哩哔哩或 YouTube 预告片，也可跳转到对应平台。
- 播放器内可切换上一支或下一支预告片，并将作品标记为「想看」或「在追」。
- 应用退到后台时暂停哔哩哔哩内嵌视频。

### 统计

- 显示追番总数、在追数量、累计观看集数和估算观看时长。未记录单集时长时，默认按每集 24 分钟估算。
- 显示常看题材，以及按星期排列的「在追」和「想看」作品日历。
- 统计默认不包含「想看」作品，可在设置中开启「统计包含『想看』」。

### 设置与备份

- 切换主题：跟随系统、浅色、深色或纯黑 OLED。
- 主题和统计偏好通过 DataStore 保存在本地。
- 在「统计」或设置页导出追番记录，生成 `feiyuefanlu_backup.json`。导入备份时会合并到现有记录；同一部作品保留更新时间较新的记录。

## 技术栈

| 类别 | 技术 |
| --- | --- |
| 开发语言 | Kotlin 2.0.21，Java 17 字节码目标 |
| 界面 | Jetpack Compose 1.7.6、Material 3 1.3.1 |
| 状态与异步 | AndroidX ViewModel、Lifecycle、Kotlin Coroutines、StateFlow |
| 本地存储 | Room 2.6.1（KSP）、Preferences DataStore 1.1.1 |
| 网络与序列化 | OkHttp 4.12.0、kotlinx.serialization JSON 1.7.3 |
| 图片加载 | Coil 2.7.0 |
| 预告片播放 | Android WebView 内嵌播放器 |
| 构建 | Gradle Wrapper 8.10.2、Android Gradle Plugin 8.7.3 |

## 项目结构

项目为单模块 Android 工程，页面切换由 Compose 状态管理。

```text
.
├── app/
│   ├── build.gradle.kts                 # 版本、SDK、构建类型与依赖
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── assets/
│       │   ├── fallback/                # 内置季度番剧数据
│       │   └── idmap/                   # Bangumi、AniList、MyAnimeList 等 ID 映射
│       ├── java/com/scarletia/feiyuefanlu/
│       │   ├── FeiyueApp.kt             # 应用初始化
│       │   ├── bilibilipv/              # 按动画名搜索 B 站 PV 与内嵌播放器
│       │   ├── MainActivity.kt          # 主页面与页面切换
│       │   ├── data/
│       │   │   ├── local/               # Room 数据库与本地缓存
│       │   │   ├── remote/              # 远程接口
│       │   │   ├── repository/          # 季度、追番与动态数据仓库
│       │   │   └── settings/            # 偏好设置
│       │   ├── domain/                  # 数据模型、筛选、追番与统计规则
│       │   ├── ui/
│       │   │   ├── components/          # 封面与预告片播放组件
│       │   │   ├── landscape/           # 横版封面与智能适配
│       │   │   ├── screens/             # 各页面
│       │   │   ├── theme/               # 主题配色
│       │   │   └── viewmodel/           # 页面状态管理
│       │   └── usagelog/                # 使用日志记录与导出
│       └── res/                         # 图标、字符串与样式
├── releases/                            # 预编译安装包（含 feiyuefanlu-v1.2.0.apk）
├── gradle/wrapper/                      # Gradle Wrapper 配置
├── build.gradle.kts
├── settings.gradle.kts
├── gradlew
└── gradlew.bat
```

## 安装与本地构建

### 获取安装包

可直接下载本仓库中的预编译安装包 [`releases/feiyuefanlu-v1.2.0.apk`](releases/feiyuefanlu-v1.2.0.apk)（或前往 [GitHub Releases](https://github.com/boyeliang86-ux/-/releases) 获取），安装需使用 Android 8.0（API 26）及以上版本的设备。如需自行编译，可按以下步骤从源码构建。

### 环境要求

| 环境 | 要求 |
| --- | --- |
| JDK | 17（推荐）；编译目标为 Java 17 |
| Android SDK | Android SDK Platform 35 及对应的 Android SDK Build-Tools |
| Gradle | 使用项目自带的 Gradle Wrapper 8.10.2，无需单独安装 |
| 其他 | 首次构建需要联网下载 Gradle 和依赖；安装到设备需 Android SDK Platform-Tools（adb） |

也可以使用支持 Android Gradle Plugin 8.7.3 的 Android Studio 打开项目。

### 克隆与配置

```bash
git clone https://github.com/boyeliang86-ux/-.git feiyuefanlu
cd feiyuefanlu
```

用 Android Studio 打开项目时，它通常会自动生成本地 SDK 配置。使用命令行构建时，请设置 `ANDROID_HOME` 环境变量，或在项目根目录创建 `local.properties`：

```properties
sdk.dir=/path/to/android-sdk
```

以下命令适用于 Linux 和 macOS。Windows 用户请将 `./gradlew` 替换为 `gradlew.bat`。

### 构建 Debug APK

```bash
./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

### 构建 Release APK

```bash
./gradlew :app:assembleRelease
```

Release 构建会启用代码混淆和资源压缩。当前未配置 Release 签名，因此生成的是未签名安装包：

```text
app/build/outputs/apk/release/app-release-unsigned.apk
```

未签名的 Release APK 需要先签名才能安装。可以在 `app/build.gradle.kts` 中为 `release` 添加自己的签名配置，或使用 Android SDK Build-Tools 对安装包进行对齐和签名：

```bash
zipalign -f -p 4 app/build/outputs/apk/release/app-release-unsigned.apk app-release-aligned.apk
apksigner sign --ks /path/to/your-keystore.jks --out app-release-signed.apk app-release-aligned.apk
```

### 安装到设备

连接已开启 USB 调试的设备，或启动 Android 模拟器，然后运行：

```bash
# Debug 构建
adb install -r app/build/outputs/apk/debug/app-debug.apk

# 已签名的 Release 构建
adb install -r app-release-signed.apk
```

也可以直接从项目构建并安装 Debug 版本：

```bash
./gradlew :app:installDebug
```

若手动安装，可将已签名的 APK 复制到设备上打开，并根据系统提示允许相应来源安装应用。覆盖安装需要新旧安装包使用相同的签名；更换签名前，建议先导出追番记录备份。

## 数据来源与免责声明

| 来源 | 用途 |
| --- | --- |
| [Bangumi 番组计划](https://bgm.tv/) | 内置季度数据中的封面图片，以及详情页标注为 Bangumi 评分的评分数据；横版封面模块可选调用 Bangumi 接口补充海报 |
| [AniList](https://anilist.co/) | 内置预告片信息的来源之一；横版封面模块可选调用其 GraphQL 接口获取横幅图片 |
| Tenrai | 部分内置预告片信息标记来源于此 |
| [哔哩哔哩](https://www.bilibili.com/) | 番剧时间表、番剧详情、视频搜索、内嵌 PV 播放，以及可选的封面补图 |
| [YouTube](https://www.youtube.com/) | 内嵌预告片播放、外部播放和预告片缩略图 |
| [TMDB](https://www.themoviedb.org/) | 横版封面模块预留的可选补图来源，仅在配置 TMDB ID 和访问令牌后使用 |

- 本应用中的番剧资料、图片和视频的相关权利归原权利人所有。
- 内置季度数据为固定快照，评分、首播日期等信息可能与原始平台不一致。
- 内嵌播放和在线图片依赖网络及第三方服务，可能因地区限制、视频下架或接口变动而无法使用。
- 追番记录保存在设备本地。卸载应用或清除应用数据前，请导出备份。
