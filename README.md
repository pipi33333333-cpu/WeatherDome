# WeatherDome

WeatherDome 是一个使用 Java 编写的 Android 天气查询示例。用户输入城市后，应用先查询和风天气城市 ID，再查询该地点的实时天气，并展示天气描述、温度和图标。

## 环境要求

- Android Studio（项目使用 Android Gradle Plugin 9.0.1）
- JDK 17 或 Android Studio 自带的 JBR
- Android SDK Platform 36
- Android 模拟器或 Android 设备，最低支持 Android API 24
- 首次同步 Gradle 依赖时需要网络

项目使用 Gradle Wrapper，通常不需要另外安装 Gradle。

## 本地配置

在项目根目录的 `local.properties` 中设置和风天气 API Key：

```properties
sdk.dir=<本机 Android SDK 路径>
QWEATHER_API_KEY=<你的和风天气 API Key>
```

Windows 示例（SDK 路径按本机安装位置填写）：

```properties
sdk.dir=C\:\\Users\\<用户名>\\AppData\\Local\\Android\\Sdk
QWEATHER_API_KEY=<你的和风天气 API Key>
```

`app/build.gradle.kts` 会读取 `QWEATHER_API_KEY` 并生成 `BuildConfig.QWEATHER_API_KEY`，应用通过它向天气服务传递 Key。不要把真实 Key 提交到 Git 或写进 README。该 Key 最终会被打包进客户端 APK，因此这种方式只避免将 Key 明文提交到代码仓库，不适合需要保密的生产凭据。

## 运行

1. 用 Android Studio 打开项目根目录 `WeatherDome`，等待 Gradle Sync 完成。
2. 确认 `local.properties` 中 SDK 路径和 API Key 已配置。
3. 在 Device Manager 启动一个 API 24 以上的模拟器，或连接 Android 设备并启用 USB 调试。
4. 选择 `app` 运行配置，点击 Run。
5. 在搜索页输入城市名称并查询。模拟器或设备需要有可用网络。

也可以在项目根目录运行：

```powershell
.\gradlew.bat :app:assembleDebug
```

## 架构与请求流程

```text
SearchActivity
    └─ 将城市名放入 Intent，打开 MainActivity
        └─ WeatherFragment
            ├─ 观察 WeatherViewModel 的 LiveData<WeatherUiState>
            └─ 首次创建时调用 loadWeather(city)
                └─ WeatherViewModel
                    ├─ 校验及去除城市名首尾空格
                    ├─ 对同一城市的进行中查询去重
                    └─ WeatherRepository
                        ├─ 查询城市 ID
                        ├─ 查询实时天气
                        ├─ 取消旧请求并忽略过期回调
                        └─ 通过 WeatherCallback 返回结果
```

UI 状态由 `WeatherUiState` 表示：`IDLE`、`LOADING`、`SUCCESS`、`ERROR`。Fragment 观察状态并更新文本、加载指示器和图标。Repository 不持有 Activity、Fragment、View 或 LifecycleOwner。

## 测试与已验证行为

运行本地 JVM 单元测试：

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

测试通过包内测试构造方法注入手动控制回调的假 `WeatherApiService`，不访问真实网络，也不依赖请求速度。Repository 和 ViewModel 测试覆盖：

- A 先发、B 后发时，A 的迟到成功结果不会覆盖 B。
- A 的迟到失败不会覆盖 B 的成功状态。
- 旧城市查询迟到返回时，不会继续启动旧城市的天气查询。
- 新查询会请求取消旧城市或天气 Call；即使旧回调随后到达也会被忽略。
- 当前请求的网络失败会报告错误。
- 空白城市名不发起请求，并取消已有请求。
- 同一城市已有查询进行时，重复调用不会再发起重复请求；失败后可重试，成功后可再次主动刷新。

这些是单元测试对代码逻辑的验证，不代表真实天气 API、API Key、网络环境或特定设备已经通过端到端验证。

旋转方面，Fragment 只在 `savedInstanceState == null` 时首次触发查询，并通过 Fragment-scoped ViewModel 观察状态；按 Android 生命周期设计，普通配置变更时 ViewModel 会保留并向新界面重新发送现有状态。该行为目前是基于源码的预期，尚无专门的设备旋转自动化测试。

## 已知限制

- 仅查询实时天气，不包含预报、定位、历史数据或离线缓存。
- 天气错误以文本显示并提供重试按钮；建议生成错误保留部分文本，可重新生成。
- API Key 会进入客户端构建产物。公开发布前应使用具备服务端限制的 Key，或由受保护的后端代理请求。
- App 每次通过搜索流程打开天气页面时会发起新的查询；同一个主页面内切换底部标签会复用 Fragment，不因标签切换重复查询。
- ViewModel 仅对“当前仍在进行中的同一城市查询”去重；查询结束后再次调用相同城市会发起刷新。
- 当前单元测试不覆盖真实 Retrofit HTTP、和风天气业务码、API 限额、模拟器联网或完整 UI 旋转流程。
- 天气图标映射是有限规则，未覆盖所有和风天气图标代码。


## 本地穿搭建议模拟流

天气查询成功后，点击“生成穿搭建议（本地模拟）”。建议根据城市、温度和天气描述通过本地规则生成，每 80ms 追加最多 4 个字符；不调用模型、不需要新增 Key，也不是真实 SSE。

- 可点击“停止生成”，保留已经生成的文字；再次点击生成会从头开始。
- 连续生成时取消旧任务，请求编号同时阻止迟到的旧回调修改新内容。
- 发起新的天气查询时，取消并清空旧建议。
- 切走天气标签、离开页面或应用进入后台时停止；普通配置变更保留 Fragment ViewModel 内的任务和文字。
- 天气和建议均只保存在内存，进程被系统结束后不保证恢复；模拟建议仅供演示。

实现位置：`AdviceRepository` 提供可注入调度器和增量/完成回调；`WeatherViewModel` 更新独立的 `AdviceUiState`；Fragment 使用视图生命周期观察状态。Repository 不持有 Activity、Fragment 或 View。

验证方式：`gradlew.bat :app:testDebugUnitTest` 运行可控调度器与回调测试；`gradlew.bat :app:connectedDebugAndroidTest` 在设备上验证显示、停止、后台取消和 Activity 重建。设备测试注入天气成功状态，不依赖真实天气 API。

本次验证结果：Debug APK 与设备测试 APK 均编译成功；23 项单元测试通过（新增 8 项模拟流测试），Pixel_7 模拟器上的 4 项设备测试通过，包括完整文本显示、停止/后台取消、Activity 重建保留任务、切换标签停止旧流。ActivityScenario.recreate 验证的是配置变更对应的 Activity 重建路径，不是物理旋转或进程死亡恢复。

本机 Gradle 设备测试调度未及时开始执行，设备验证改用 AndroidJUnitRunner 直接运行，返回 `OK (3 tests)` 和标签切换测试 `OK (1 test)`。可在构建、安装应用及测试 APK 后使用：

```powershell
adb shell am instrument -w -r -e class com.example.weatherdome.AdviceFlowInstrumentedTest com.example.weatherdome.test/androidx.test.runner.AndroidJUnitRunner
```

## DeepSeek 真实 SSE 交付（2026-11-10）

本地模拟模式保持默认；天气成功后可勾选 DeepSeek 并主动点击生成，发送当前天气获取真实模型建议。支持后台读取 SSE、约 80ms 合并刷新、停止、旧流隔离、模式切换和出错保留文本。

运行配置、交互规则、实现文件、验证边界与已知限制见 [流式功能交付说明](docs/AI_STREAMING_DELIVERY.md)。配置模板为 [local.properties.example](local.properties.example)，实际密钥仅放在未提交的 local.properties 中。

当前验证：Debug APK 编译成功；34 项单元测试通过；Pixel_7 上 5 项设备测试通过。真实 DeepSeek 请求链路通过本地 HTTP 测试服务器验证；因本机未配置 DEEPSEEK_API_KEY，尚未验证官方服务的真实生成、余额和网络可达性。

## 导航状态修复（2026-12-08）

底部标签使用固定 tag 查找 Fragment，通过 add/show/hide 复用页面；隐藏页的最大生命周期为 STARTED，当前页为 RESUMED。重复点击当前标签不重建页面，也不主动刷新天气。Activity 保存当前标签编号，配置变更后复用 FragmentManager 恢复的页面并同步导航选中项。

注意 hide 不会自动触发 onStop，所以 WeatherFragment 在 onHiddenChanged 中停止建议流，保留已有文字和天气。返回天气标签后不自动重新生成。页面容器尺寸改为约束尺寸，避免内容延伸到底部导航下方。

Debug 应用及测试 APK 构建通过；Pixel_7 上 6 项设备测试全部通过，新增验证多次切换/重复点击不新增 Fragment、天气成功状态和建议文字保留、在“我的”页重建后标签恢复与返回天气。测试使用固定天气状态，不访问真实天气或模型接口。这里不提供进程死亡后的天气结果持久化恢复。
