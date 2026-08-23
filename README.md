# JavaAgent

JavaAgent 是一个本地运行的通用 Agent 桌面客户端。它使用 Swing/JavaFX 提供对话界面，可连接 OpenAI 兼容 API、Anthropic API 和 MCP 工具服务。

## 主要能力

- OpenAI Chat Completions 和 Anthropic Messages 协议
- 流式输出、思考内容、图像输入和多会话历史
- MCP stdio、SSE 和 Streamable HTTP 传输
- 内置文件系统与 Playwright 工具，高风险工具执行前需人工确认
- 多模型配置、自定义系统提示词和本地会话存储
- 支持 Ollama、LM Studio 等免 API Key 的 OpenAI 兼容服务

## 运行

需要 JDK 17。

```powershell
.\gradlew.bat run
```

构建可运行 fat JAR：

```powershell
.\gradlew.bat clean test jar
java -jar build\libs\JavaAgent-1.0-SNAPSHOT.jar
```

## 模型配置

Base URL 可以填服务根地址、`/v1` 地址，或完整请求端点。例如：

- `https://api.openai.com`
- `https://api.anthropic.com/v1`
- `http://localhost:11434`
- `https://gateway.example.com/openai/deployments/demo/chat/completions?api-version=...`

API Key 可留空，也可填字面值。推荐使用 `env:OPENAI_API_KEY` 或 `${OPENAI_API_KEY}` 引用环境变量，避免将密钥写入配置文件。

配置和会话保存在当前运行目录的 `.javaagent/` 中，该目录已被 Git 忽略。“Agent 工作区”决定内置文件工具可访问的根目录和命令执行目录；文件工具不能越出该目录。

## MCP

在“MCP 配置”中可添加 stdio、SSE 或 Streamable HTTP 服务。内置文件写入、编辑和命令执行工具默认需要用户审批。

## 开发

```powershell
.\gradlew.bat test
```

项目主入口为 `com.dakin.java_agent.Main`。
