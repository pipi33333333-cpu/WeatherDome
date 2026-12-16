# 天气穿搭建议流式功能交付说明

本功能在 Java、LiveData 与现有天气页面中提供两种数据源：默认的本地规则模拟流，以及用户主动选择的 DeepSeek 文本 SSE。两种数据源共用界面状态、停止和旧回调隔离逻辑。

## 运行和配置

1. 使用 Android Studio 打开项目根目录，选择自带 JDK 作为 Gradle JDK。
2. 检查根目录 `local.properties` 中的 Android SDK 路径及 `QWEATHER_API_KEY`，保留现有有效配置。
3. 如需真实模型，在该文件另加 `DEEPSEEK_API_KEY=你的密钥`，不加引号。示例见 `local.properties.example`。
4. 构建并运行 Debug 应用，输入城市，等待天气查询成功。
5. 默认点击“生成穿搭建议（本地模拟）”即可体验，无需 DeepSeek 密钥。
6. 勾选“使用 DeepSeek”，点击“生成 AI 穿搭建议”。应用会发送当前城市、温度和天气描述，不发送个人资料。切换模式本身不发请求。

修改密钥后必须重新构建安装。现有 APK 不会自动读取电脑上的配置文件。服务余额、模型可用性与网络由实际账户和服务决定，不保证免费。

命令行构建（PowerShell）：

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest --no-daemon
```

APK：`app/build/outputs/apk/debug/app-debug.apk`。生成物可能包含本地天气密钥；个人调试使用，不作为可公开分发的安全发布包。

## 实现结构

| 文件 | 职责 |
| --- | --- |
| `AdviceRepository` | 本地规则模拟，每 80ms 输出最多 4 个字符，支持取消与调度器注入 |
| `DeepSeekAdviceRepository` | OkHttp POST、鉴权、后台读取、响应关闭、取消与刷新合并 |
| `DeepSeekSseReader` | 以空行分隔 SSE 事件，合并多行 data，解析内容与结束标记 |
| `AdviceUiState` | 空闲、生成中、完成、停止、错误，以及完整文本和错误提示 |
| `WeatherViewModel` | 选择数据源、触发生成、隔离旧回调、保持状态 |
| `WeatherFragment` 与天气布局 | 模式选择、生成/停止按钮、显示结果与生命周期取消 |

DeepSeek 固定使用 HTTPS `https://api.deepseek.com/chat/completions`、`deepseek-chat`、`stream: true`，上限 512 输出 token。不包含工具调用、推理过程或多轮聊天。

网络线程持续读取，片段累积后通过主线程约每 80ms 合并发布；完成或出错时立即交付剩余片段。因此不会人为把网络读取放慢成打字机。实际刷新时间受主线程调度影响，不保证精确 80ms。

SSE 处理注释/心跳、CRLF、多行 data、角色空片段、`[DONE]` 与 `finish_reason=stop`。非正常结束、坏 JSON、缺少结束标记的 EOF、错误 HTTP 状态和错误 Content-Type 均进入错误状态。长度上限结束不冒充完整成功。响应正文和密钥不展示在错误提示里。

## 生命周期和交互规则

- 天气成功后允许生成；再次生成从头开始，取消并隔离旧流。
- 停止保留已交付的文字，尚在刷新缓冲区的内容可以丢弃。
- 新天气查询、切换数据源清空旧建议。
- 离开天气标签、页面或应用进入后台时取消。后台返回后需要主动重新生成。
- 普通配置变更保留 Fragment ViewModel 内的任务和文字，不自动重发。
- 错误保留已收到文本；重新点击生成即重试，没有自动重试，避免重复费用。
- Repository 不保存 Activity、Fragment、View 或 LifecycleOwner。

## 验证方法

单元测试通过手动调度器、可控回调与 MockWebServer 验证模拟输出、HTTP 请求体、中文碎片、刷新合并、流完成尾段、迟到回调隔离、停止、模式切换及出错保留文本。MockWebServer 的 HTTP 仅用于 JVM 测试，生产端点仍使用 HTTPS。

设备测试 `AdviceFlowInstrumentedTest` 注入天气成功状态，验证完整显示、停止/后台取消、切换标签、Activity 重建和模式选择恢复，不依赖真实天气或模型网络。可在安装应用 APK 和测试 APK 后运行：

```powershell
adb shell am instrument -w -r -e class com.example.weatherdome.AdviceFlowInstrumentedTest com.example.weatherdome.test/androidx.test.runner.AndroidJUnitRunner
```

## 已知限制

- 本地未配置 DeepSeek 密钥时，真实联网成功与真实账户费用未验证；本地测试服务器通过不等于官方服务实测通过。
- Activity 重建测试代表配置变更重建路径，不代表所有设备物理旋转，也不覆盖进程死亡后的恢复。
- 状态仅在内存保存；不提供历史对话、断点续流、Markdown 渲染或后台生成。
- 连接超时 15 秒、读取空闲超时 45 秒、调用总超时 120 秒。事件行/事件限制约 64KiB，文本限制 16000 UTF-16 单元，防止异常响应无限累积。
- 密钥从未提交的本地配置进入 BuildConfig，仍可从 APK 提取。此交付用于个人开发；正式发布应由受保护的后端代理保管服务端密钥。
- 默认本地模拟建议是温度和雨雪规则，不是真实 AI，不把模拟结果记作模型调用成果。

## 本次验收结果（2026-11-10）

- Debug APK 编译成功，并已安装到 Pixel_7 模拟器。
- 34 项 JVM 单元测试全部通过：模拟流 3 项、DeepSeek 网络/解析 9 项、ViewModel 16 项、天气 Repository 5 项、基础测试 1 项。
- AndroidJUnitRunner 直接执行 5 项设备测试，返回 `OK (5 tests)`。
- HTTP 测试包含分片响应、流结束前交付首段、刷新合并、尾段补齐、断流、401、取消、请求替换、未配置密钥、多行 SSE 与格式错误。
- 设备测试包含完整显示、停止/后台取消、标签切换取消、Activity 重建继续生成、切换模式清空与选择恢复。
- 官方 DeepSeek 联网生成未执行：本机没有配置密钥。未以模拟数据或测试服务器结果替代官方实测结论。

本地单元测试报告：`app/build/reports/tests/testDebugUnitTest/index.html`。新增实现和说明均保留在工作区，未执行 git 提交。
