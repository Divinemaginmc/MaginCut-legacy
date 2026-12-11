# MAGIN X plugin system: local end-to-end checks

The plugin code (`maginx/.../plugins/`) is plain JVM. `PluginSystemTest` covers it offline in CI. These scripts test
the parts that need servers, without Android or Gradle:

- `fake.py`: a fake OpenAI-compatible engine on 127.0.0.1:8130 that streams tool calls in pieces (`native`), with Gemini
  `extra_content` (`gemini`), answers 400 to `tools` (`notools`, forces the `<tool_call>` text protocol), and replies
  with non-streaming JSON (`json`).
- `Drive.kt`: runs the real `ChatEngine` + `PluginAgent` + `PluginHost` against it (through 9Router settings).
- `shim/`: runtime stand-ins for okhttp, okio, android.util.Log and org.json (Android semantics) plus a Main dispatcher.
- `LiveMcp.kt`: the full harness, including live MCP servers. Run it with the `live` argument, after
  `npx -y supergateway --stdio "npx -y @modelcontextprotocol/server-memory" --outputTransport streamableHttp --stateful --port 8101`
  and `npx -y supergateway --stdio "npx -y @modelcontextprotocol/server-everything" --port 8102` (SSE).

```bash
# kotlinc from npm (kotlin-compiler) and a JRE from PyPI (jdk4py)
M=maginx/src/main/java/com/absolute/maginx; CP=$KOTLIN_HOME/lib/kotlinx-coroutines-core-jvm.jar
python3 tools/maginx-plugins-e2e/fake.py &
kotlinc tools/maginx-plugins-e2e/shim/*.kt tools/maginx-plugins-e2e/Drive.kt $M/plugins/*.kt $M/ai/ChatEngine.kt \
  $M/ai/PluginAgent.kt $M/ai/Personas.kt $M/ai/Knowledge.kt $M/ai/Core.kt $M/data/Models.kt -cp $CP -d /tmp/e2e
cp -r tools/maginx-plugins-e2e/shim/META-INF /tmp/e2e/ && kotlin -cp /tmp/e2e:$CP DriveKt   # prints ALL E2E OK
```
