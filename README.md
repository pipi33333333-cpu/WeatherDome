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
- 网络和 API 错误目前以文本显示；没有重试按钮或细分错误页面。
- API Key 会进入客户端构建产物。公开发布前应使用具备服务端限制的 Key，或由受保护的后端代理请求。
- App 每次通过搜索流程打开天气页面时会发起新的查询；底部导航重新创建天气 Fragment 时也可能触发新的查询。
- ViewModel 仅对“当前仍在进行中的同一城市查询”去重；查询结束后再次调用相同城市会发起刷新。
- 当前单元测试不覆盖真实 Retrofit HTTP、和风天气业务码、API 限额、模拟器联网或完整 UI 旋转流程。
- 天气图标映射是有限规则，未覆盖所有和风天气图标代码。

