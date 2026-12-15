# 全球新闻 · Android 原生阅读器

**Android 8.0（API 26）及以上。** [0.1.0 正式签名 APK](https://github.com/AureliusWu/News/releases/tag/android-v0.1.0) 与网页独立发版。正式包为 `com.aureliuswu.news`，不覆盖 `com.aureliuswu.news.debug` 调试包。应用使用 Kotlin 与 Jetpack Compose 渲染，不嵌入网页，不需要启动本地服务器。

## 使用

1. 首次打开需要联网。应用读取 [已发布的完整新闻快照](https://aureliuswu.github.io/News/data/news.json)，并按快照顺序显示各媒体的原文标题、发布时间和摘要。
2. 顶部可刷新、搜索标题或来源；按分类、语言、地区和来源筛选，或选择“只看中文”。点击品牌回到列表顶部。
3. 点报道查看完整摘要，点“阅读原文”交给系统中可处理该链接的应用。原文需联网，可能需要订阅。标题和摘要保留原语言，不自动翻译，版权归各媒体所有。
4. 每次冷启动先读有效的本地快照，再尝试在线更新。上次成功保存的列表和摘要可以离线查看；没有缓存时展示重试入口。缓存仅在应用私有目录，不跨设备同步。清除应用数据或卸载会移除缓存。

页面中的“快照”时间来自 `generated_at`，报道时间来自 `published_at`，均以设备本地时区显示。数据并非实时：超过两小时提示延迟，超过 72 小时不再展示。刷新只读取现有快照，不触发采集。请勿把成功打开应用或 CI 通过视为上游采集正常。

## 本地构建

使用 JDK 17、Android SDK Platform 35、Build Tools 35.0.0。可用 Android Studio 直接打开本目录，或设置 `ANDROID_HOME` 后在本目录运行：

~~~sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
./gradlew :app:lintDebug
# 有已连接的测试设备或模拟器时：
./gradlew :app:installDebug
./gradlew :app:connectedDebugAndroidTest
~~~

Windows 使用 `gradlew.bat` 代替 `./gradlew`。首次构建需访问 Gradle、Google Maven 及 Maven Central。Gradle Wrapper 8.11.1 固定发行包 SHA-256；Android Gradle Plugin 8.9.2，Kotlin 2.1.20。调试包为 `app/build/outputs/apk/debug/app-debug.apk`，包名 `com.aureliuswu.news.debug`。仅供测试，不要以调试证书发布。自行重建会使用自己的本地调试签名，签名不同无法覆盖安装。

默认 JVM 测试不访问网络，使用合成快照验证契约、时间边界、缓存更换、非法链接、搜索筛选和重复刷新。真实快照检查为显式选项；文件必须仍在有效期内，不会作为测试数据或 APK 资源提交。

~~~sh
curl -fL https://aureliuswu.github.io/News/data/news.json -o /tmp/news.json
./gradlew :app:testDebugUnitTest -PnewsSnapshot=/tmp/news.json
~~~

Compose 设备测试使用合成数据；不调用部署，不代表真实手机或真实网络的端到端验收。调整依赖后可运行以下命令更新当前调试版与测试类路径锁，再审阅 `app/gradle.lockfile`：

~~~sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --write-locks
~~~

## 数据边界

- 唯一网络入口是仓库现有 Pages 的 HTTPS 完整快照；不从 Android 端再次读取 RSS、不使用常驻 API、不调用发布或监测工作流。没有后台任务、账号、广告、埋点或第三方图片请求。
- `SnapshotCodec` 以现有 Web 的 `frontend/src/snapshot/transport.ts` 和 `docs/FREE_PAGES_DEPLOYMENT.md` 为参考。检查 schema 1、发布模式、采集门禁、文章数、来源、时间、标题、摘要、ID 与 URL 唯一性。响应按实际读取限 8 MiB；校验内容摘要字段的格式，不把它当作数字签名或独立真实性证明。只允许无账号密码、有合法主机名的 HTTP(S) 原文链接；数据传输本身仅限 HTTPS。
- 开发版：`NewsRepository` 先验证快照。与本地副本逐字节一致时跳过重复落盘，否则仍用临时文件原子替换。请求失败、空结果、损坏、过期或更旧的数据均不会覆盖有效快照。磁盘写入失败时仍可阅读本次在线结果，并提示未保存。
- `ReaderViewModel` 串行刷新，在 IO 调度器执行网络请求、解析与缓存。Compose 按生命周期订阅并复核时间边界；按文章 ID 保持列表项身份。
- 当前范围是资讯流阅读。没有移植 PWA 独有的事件图谱、关注、收藏、备份、跨端同步，也未接管 PWA 的存储、正式版本号或发布权限。

## 依赖及许可

已核对下载的直接依赖 POM 许可。项目本身沿用上游仓库中的 MIT 许可。以下依赖保留各自的原始许可：

| 组件 | 用途 | 许可 |
| --- | --- | --- |
| Android Gradle Plugin、Kotlin、Compose 编译器、Gradle Wrapper | 原生编译、签名调试包、可复现构建 | Apache-2.0 |
| AndroidX Activity、Lifecycle、Compose BOM 2025.04.01、Foundation、UI、Material 3 | 原生屏幕、可访问性控件、生命周期和列表 | Apache-2.0 |
| kotlinx-coroutines-android 1.10.2、kotlinx-serialization-json 1.8.1 | 非阻塞调度、类型化 JSON 解析 | Apache-2.0 |
| Compose UI Test、AndroidX Test、kotlinx-coroutines-test | 设备交互和协程测试；测试/调试使用 | Apache-2.0 |
| JUnit 4.13.2 | JVM 单元测试；仅测试使用 | EPL-1.0 |

网络、日期和文件存储使用系统 API。未新增线上基础设施或第三方服务。
