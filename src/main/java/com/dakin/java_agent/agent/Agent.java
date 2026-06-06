package com.dakin.java_agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.sse.EventSource;
import okhttp3.sse.EventSourceListener;
import okhttp3.sse.EventSources;
import com.dakin.java_agent.agent.provider.AnthropicProvider;
import com.dakin.java_agent.agent.provider.LlmProvider;
import com.dakin.java_agent.agent.provider.OpenAiProvider;
import com.dakin.java_agent.chat.ChatMessage;
import com.dakin.java_agent.config.ModelConfig;
import com.dakin.java_agent.config.Protocol;
import com.dakin.java_agent.mcp.McpClientManager;
import com.dakin.java_agent.mcp.McpTool;
import com.dakin.java_agent.util.JsonUtils;

/**
 * AI Agent 核心处理类，负责根据用户输入和所选模型配置以 SSE 流式方式调用 LLM API。
 */
public class Agent {

    private final OkHttpClient okClient = new OkHttpClient.Builder()
            .connectTimeout(Duration.ofSeconds(30))
            .readTimeout(Duration.ofSeconds(120))
            .build();

    private final ObjectMapper mapper = JsonUtils.MAPPER;
    private final LlmProvider openAi = new OpenAiProvider();
    private final LlmProvider anthropic = new AnthropicProvider();

    private CompletableFuture<Void> currentFuture;
    private EventSource currentEventSource;
    private McpClientManager mcpClientManager;

    public void setMcpClientManager(McpClientManager mcpClientManager) {
        this.mcpClientManager = mcpClientManager;
    }

    private List<McpTool> getMcpTools() {
        if (mcpClientManager == null) {
            return List.of();
        }
        return mcpClientManager.listAllTools();
    }

    private LlmProvider providerFor(Protocol protocol) {
        return protocol == Protocol.ANTHROPIC ? anthropic : openAi;
    }

    /**
     * 处理用户输入，异步调用大模型 API。
     */
    public void process(String input, List<String> imagePaths, List<ChatMessage> history,
                        ModelConfig modelConfig, StreamingCallback callback) {
        if (modelConfig == null) {
            callback.onError("错误: 未选择模型配置，请先在菜单【模型】中选择一个配置，或在【配置】中添加模型。");
            return;
        }
        if (!modelConfig.isValid()) {
            callback.onError("错误: 当前模型配置不完整，请检查模型名称、API Key 和 Base URL 是否已填写。");
            return;
        }

        LlmProvider provider = providerFor(modelConfig.getProtocol());
        List<McpTool> tools = getMcpTools();

        if (tools.isEmpty()) {
            currentFuture = doSimpleRequest(provider, input, imagePaths, history, modelConfig, callback);
        } else {
            currentFuture = doToolLoop(provider, input, imagePaths, history, modelConfig, tools, callback);
        }
    }

    public void cancel() {
        if (currentEventSource != null) {
            currentEventSource.cancel();
            currentEventSource = null;
        }
        if (currentFuture != null) {
            currentFuture.cancel(true);
            currentFuture = null;
        }
    }

    // ══════════════════════════════════════════════════════════════════════════。
    // HTTP helpers
    // ══════════════════════════════════════════════════════════════════════════。

    private CompletableFuture<Response> executeAsync(Request request) {
        CompletableFuture<Response> future = new CompletableFuture<>();
        okClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                future.completeExceptionally(e);
            }
            @Override
            public void onResponse(Call call, Response response) {
                future.complete(response);
            }
        });
        return future;
    }

    private String buildEndpoint(String baseUrl, Protocol protocol) {
        String endpoint = baseUrl.trim();
        if (!endpoint.endsWith("/")) {
            endpoint += "/";
        }
        if (!endpoint.contains("/v1/") && !endpoint.endsWith("/v1")) {
            endpoint += "v1/";
        }
        endpoint += (protocol == Protocol.OPENAI) ? "chat/completions" : "messages";
        return endpoint;
    }

    private Request buildRequest(String endpoint, ObjectNode body, LlmProvider provider, ModelConfig modelConfig) {
        Request.Builder builder = new Request.Builder()
                .url(endpoint)
                .header(provider.authHeaderName(), provider.authHeaderValue(modelConfig.getApiKey()))
                .header("Content-Type", "application/json");
        provider.extraHeaders().forEach(builder::header);
        builder.post(RequestBody.create(body.toString(), MediaType.get("application/json; charset=utf-8")));
        return builder.build();
    }

    // ══════════════════════════════════════════════════════════════════════════。
    // Simple (non-tool) request
    // ══════════════════════════════════════════════════════════════════════════。

    private CompletableFuture<Void> doSimpleRequest(LlmProvider provider, String input, List<String> imagePaths,
                                                     List<ChatMessage> history, ModelConfig modelConfig,
                                                     StreamingCallback callback) {
        try {
            ArrayNode messages = mapper.createArrayNode();
            String systemPrompt = provider.extractSystemPrompt(history);
            for (ChatMessage msg : history) {
                if ("system".equals(msg.getRole()) && provider.protocol() == Protocol.ANTHROPIC) {
                    continue; // handled separately
                }
                messages.add(provider.convertMessage(msg, mapper));
            }

            ObjectNode body = mapper.createObjectNode();
            body.put("model", modelConfig.getModel());
            body.put("stream", modelConfig.isStream());
            if (systemPrompt != null) {
                body.put("system", systemPrompt);
            }
            provider.customizeRequestBody(body);
            body.set("messages", messages);

            String endpoint = buildEndpoint(modelConfig.getBaseUrl(), provider.protocol());
            Request okReq = buildRequest(endpoint, body, provider, modelConfig);


            if (modelConfig.isStream()) {
                return doStreamingRequest(provider, okReq, callback);
            } else {
                return doNonStreamingRequest(provider, okReq, callback);
            }
        } catch (Exception e) {
            callback.onError("请求失败: " + e.getMessage());
            return CompletableFuture.completedFuture(null);
        }
    }

    private CompletableFuture<Void> doStreamingRequest(LlmProvider provider, Request okReq, StreamingCallback callback) {
        EventSource.Factory factory = EventSources.createFactory(okClient);
        currentEventSource = factory.newEventSource(okReq, new EventSourceListener() {
            private boolean finished;

            @Override
            public void onEvent(EventSource es, String id, String type, String data) {
                if (finished) return;
                if (provider.isStreamStop(data)) {
                    finished = true;
                    callback.onComplete();
                    return;
                }
                String chunk = provider.extractContentChunk(data, mapper);
                if (chunk != null && !chunk.isEmpty()) {
                    callback.onChunk(chunk);
                }
                String reasoning = provider.extractReasoningChunk(data, mapper);
                if (reasoning != null && !reasoning.isEmpty()) {
                    callback.onReasoningContent(reasoning);
                }
            }

            @Override
            public void onClosed(EventSource es) {
                if (!finished) {
                    callback.onComplete();
                }
            }

            @Override
            public void onFailure(EventSource es, Throwable t, Response response) {
                if (t instanceof CancellationException) return;
                handleSseFailure(response, t, provider.protocol().name(), callback);
            }
        });
        return CompletableFuture.completedFuture(null);
    }

    private CompletableFuture<Void> doNonStreamingRequest(LlmProvider provider, Request okReq, StreamingCallback callback) {
        return executeAsync(okReq)
                .thenAccept(response -> {
                    try {
                        String respBody = response.body().string();
                        if (response.code() != 200) {
                            callback.onError("API 错误 (" + response.code() + "): " + extractError(respBody));
                            return;
                        }

                        String content = provider.extractContent(respBody, mapper);
                        if (!content.isEmpty()) {
                            callback.onChunk(content);
                        }
                        String reasoning = provider.extractReasoning(respBody, mapper);
                        if (!reasoning.isEmpty()) {
                            callback.onReasoningContent(reasoning);
                        }
                        callback.onComplete();
                    } catch (IOException e) {
                        callback.onError("读取响应失败: " + e.getMessage());
                    } catch (Exception e) {

                        callback.onError("解析响应失败: " + e.getMessage());
                    }
                })
                .exceptionally(e -> handleAsyncError(e, provider.protocol().name(), callback));
    }

    // ══════════════════════════════════════════════════════════════════════════。
    // Tool loop (shared)
    // ══════════════════════════════════════════════════════════════════════════。

    private CompletableFuture<Void> doToolLoop(LlmProvider provider, String input, List<String> imagePaths,
                                                List<ChatMessage> history, ModelConfig modelConfig,
                                                List<McpTool> tools, StreamingCallback callback) {
        try {
            ArrayNode messages = mapper.createArrayNode();
            String systemPrompt = provider.extractSystemPrompt(history);
            for (ChatMessage msg : history) {
                if ("system".equals(msg.getRole()) && provider.protocol() == Protocol.ANTHROPIC) {
                    continue;
                }
                messages.add(provider.convertMessage(msg, mapper));
            }

            ArrayNode toolsArray = provider.buildToolsArray(tools, mapper);
            return runToolLoop(provider, messages, toolsArray, systemPrompt, modelConfig, callback, 0);
        } catch (Exception e) {

            callback.onError("请求失败: " + e.getMessage());
            return CompletableFuture.completedFuture(null);
        }
    }

    private CompletableFuture<Void> runToolLoop(LlmProvider provider, ArrayNode messages, ArrayNode toolsArray,
                                                 String systemPrompt, ModelConfig modelConfig,
                                                 StreamingCallback callback, int depth) {
        if (depth > 22) {
            callback.onError("工具调用次数超过上限(22次)");
            return CompletableFuture.completedFuture(null);
        }

        if (depth == 0 && modelConfig.isStream()) {
            if (provider.protocol() == Protocol.OPENAI) {
                return streamingToolLoopOpenAI(provider, messages, toolsArray, modelConfig, callback);
            } else {
                return streamingToolLoopAnthropic(provider, messages, toolsArray, systemPrompt, modelConfig, callback);
            }
        }

        return nonStreamingToolLoop(provider, messages, toolsArray, systemPrompt, modelConfig, callback, depth);
    }

    private CompletableFuture<Void> nonStreamingToolLoop(LlmProvider provider, ArrayNode messages, ArrayNode toolsArray,
                                                          String systemPrompt, ModelConfig modelConfig,
                                                          StreamingCallback callback, int depth) {
        ObjectNode body = mapper.createObjectNode();
        body.put("model", modelConfig.getModel());
        body.put("stream", false);
        if (systemPrompt != null) {
            body.put("system", systemPrompt);
        }
        provider.customizeRequestBody(body);
        body.set("messages", messages);
        body.set("tools", toolsArray);

        String endpoint = buildEndpoint(modelConfig.getBaseUrl(), provider.protocol());
        Request okReq = buildRequest(endpoint, body, provider, modelConfig);



        return executeAsync(okReq)
                .thenCompose(response -> {
                    try {
                        String respBody = response.body().string();
                        if (response.code() != 200) {
                            callback.onError("API 错误 (" + response.code() + "): " + extractError(respBody));
                            return CompletableFuture.<Void>completedFuture(null);
                        }


                        if (provider.hasToolCalls(respBody, mapper)) {
                            List<LlmProvider.ToolCallInfo> calls = provider.addAssistantToolMessage(messages, respBody, mapper);
                            List<LlmProvider.ToolCallResult> results = new ArrayList<>();
                            for (LlmProvider.ToolCallInfo call : calls) {
                                if (mcpClientManager.isApprovalRequired(call.name())
                                        && !callback.onToolApprovalRequired(call.name(), call.args())) {
                                    String cancelMsg = "用户取消了操作: " + call.name() + "，会话已中止。";

                                    callback.onError(cancelMsg);
                                    return CompletableFuture.<Void>completedFuture(null);
                                }
                                String result = mcpClientManager.callTool(call.name(), call.args());

                                callback.onToolCall(call.name(), call.args().toString(), result, isErrorResult(result));
                                results.add(new LlmProvider.ToolCallResult(call.id(), call.name(), result));
                            }
                            provider.addToolResults(messages, results, mapper);
                            return runToolLoop(provider, messages, toolsArray, systemPrompt, modelConfig, callback, depth + 1);
                        }

                        // No tool calls 。extract content and complete
                        String content = provider.extractContent(respBody, mapper);
                        if (!content.isEmpty()) {
                            callback.onChunk(content);
                        }
                        String reasoning = provider.extractReasoning(respBody, mapper);
                        if (!reasoning.isEmpty()) {
                            callback.onReasoningContent(reasoning);
                        }
                        callback.onComplete();
                        return CompletableFuture.<Void>completedFuture(null);
                    } catch (IOException e) {
                        callback.onError("读取响应失败: " + e.getMessage());
                        return CompletableFuture.<Void>completedFuture(null);
                    } catch (Exception e) {

                        callback.onError("解析响应失败: " + e.getMessage());
                        return CompletableFuture.<Void>completedFuture(null);
                    }
                })
                .exceptionally(e -> handleAsyncError(e, provider.protocol().name(), callback));
    }

    // ══════════════════════════════════════════════════════════════════════════。
    // OpenAI streaming tool loop (depth 0, protocol-specific SSE handling)
    // ══════════════════════════════════════════════════════════════════════════。

    private CompletableFuture<Void> streamingToolLoopOpenAI(LlmProvider provider, ArrayNode messages, ArrayNode toolsArray,
                                                             ModelConfig modelConfig, StreamingCallback callback) {
        ObjectNode body = mapper.createObjectNode();
        body.put("model", modelConfig.getModel());
        body.put("stream", true);
        body.set("messages", messages);
        body.set("tools", toolsArray);

        String endpoint = buildEndpoint(modelConfig.getBaseUrl(), Protocol.OPENAI);


        Request okReq = buildRequest(endpoint, body, provider, modelConfig);
        CompletableFuture<Void> future = new CompletableFuture<>();

        EventSource.Factory factory = EventSources.createFactory(okClient);
        currentEventSource = factory.newEventSource(okReq, new EventSourceListener() {
            private boolean finished;
            private final StringBuilder contentBuf = new StringBuilder();
            private final StringBuilder reasoningBuf = new StringBuilder();
            private final Map<Integer, ToolCallAccum> toolCallMap = new LinkedHashMap<>();

            @Override
            public void onEvent(EventSource es, String id, String type, String data) {
                if (finished) return;
                if ("[DONE]".equals(data)) {
                    finished = true;
                    handleStreamEnd();
                    return;
                }
                try {
                    JsonNode root = mapper.readTree(data);
                    JsonNode choices = root.get("choices");
                    if (choices == null || !choices.isArray() || choices.isEmpty()) return;
                    JsonNode delta = choices.get(0).get("delta");
                    if (delta == null) return;

                    if (delta.has("content")) {
                        String c = delta.get("content").asText("");
                        if (!c.isEmpty()) {
                            contentBuf.append(c);
                            callback.onChunk(c);
                        }
                    }
                    if (delta.has("reasoning_content")) {
                        String r = delta.get("reasoning_content").asText("");
                        if (!r.isEmpty()) {
                            reasoningBuf.append(r);
                            callback.onReasoningContent(r);
                        }
                    }
                    if (delta.has("tool_calls")) {
                        for (JsonNode tc : delta.get("tool_calls")) {
                            int idx = tc.get("index").asInt();
                            ToolCallAccum acc = toolCallMap.computeIfAbsent(idx, k -> new ToolCallAccum());
                            if (tc.has("id") && !tc.get("id").isNull()) acc.id = tc.get("id").asText();
                            if (tc.has("type") && !tc.get("type").isNull()) acc.type = tc.get("type").asText();
                            if (tc.has("function")) {
                                JsonNode func = tc.get("function");
                                if (func.has("name") && !func.get("name").isNull())
                                    acc.name = func.get("name").asText();
                                if (func.has("arguments") && !func.get("arguments").isNull())
                                    acc.args.append(func.get("arguments").asText());
                            }
                        }
                    }
                } catch (Exception e) {

                }
            }

            private void handleStreamEnd() {
                if (!toolCallMap.isEmpty()) {
                    ArrayNode toolCallsNode = mapper.createArrayNode();
                    for (ToolCallAccum acc : toolCallMap.values()) {
                        ObjectNode tc = mapper.createObjectNode();
                        tc.put("id", acc.id);
                        tc.put("type", acc.type);
                        ObjectNode func = mapper.createObjectNode();
                        func.put("name", acc.name);
                        func.put("arguments", acc.args.toString());
                        tc.set("function", func);
                        toolCallsNode.add(tc);
                    }
                    ObjectNode assistantMsg = mapper.createObjectNode();
                    assistantMsg.put("role", "assistant");
                    assistantMsg.put("content", contentBuf.toString());
                    if (reasoningBuf.length() > 0) {
                        assistantMsg.put("reasoning_content", reasoningBuf.toString());
                    }
                    assistantMsg.set("tool_calls", toolCallsNode);
                    messages.add(assistantMsg);

                    CompletableFuture.runAsync(() -> {
                        for (ToolCallAccum acc : toolCallMap.values()) {
                            try {
                                @SuppressWarnings("unchecked")
                                Map<String, Object> args = mapper.readValue(acc.args.toString(), Map.class);
                                if (mcpClientManager.isApprovalRequired(acc.name)
                                        && !callback.onToolApprovalRequired(acc.name, args)) {
                                    String cancelMsg = "用户取消了操作: " + acc.name + "，会话已中止。";

                                    callback.onError(cancelMsg);
                                    future.complete(null);
                                    return;
                                }
                                String result = mcpClientManager.callTool(acc.name, args);
                                callback.onToolCall(acc.name, acc.args.toString(), result, isErrorResult(result));

                                ObjectNode toolMsg = mapper.createObjectNode();
                                toolMsg.put("role", "tool");
                                toolMsg.put("tool_call_id", acc.id);
                                toolMsg.put("content", result);
                                messages.add(toolMsg);
                            } catch (Exception e) {
                                callback.onToolCall(acc.name, acc.args.toString(), "执行失败: " + e.getMessage(), true);
                            }
                        }
                        runToolLoop(provider, messages, toolsArray, null, modelConfig, callback, 1)
                                .thenRun(() -> future.complete(null))
                                .exceptionally(e -> { future.completeExceptionally(e); return null; });
                    }, Runnable::run);
                } else {
                    callback.onComplete();
                    future.complete(null);
                }
            }

            @Override
            public void onClosed(EventSource es) {
                if (!finished) {
                    finished = true;
                    handleStreamEnd();
                }
            }

            @Override
            public void onFailure(EventSource es, Throwable t, Response response) {
                if (t instanceof CancellationException || t instanceof InterruptedException) {
                    future.complete(null);
                    return;
                }
                handleSseFailure(response, t, "OpenAI", callback);
                future.completeExceptionally(t);
            }
        });
        return future;
    }

    // ══════════════════════════════════════════════════════════════════════════。
    // Anthropic streaming tool loop (depth 0, protocol-specific SSE handling)
    // ══════════════════════════════════════════════════════════════════════════。

    private CompletableFuture<Void> streamingToolLoopAnthropic(LlmProvider provider, ArrayNode messages, ArrayNode toolsArray,
                                                                String systemPrompt, ModelConfig modelConfig,
                                                                StreamingCallback callback) {
        ObjectNode body = mapper.createObjectNode();
        body.put("model", modelConfig.getModel());
        body.put("max_tokens", 4096);
        body.put("stream", true);
        if (systemPrompt != null) {
            body.put("system", systemPrompt);
        }
        body.set("messages", messages);
        body.set("tools", toolsArray);

        String endpoint = buildEndpoint(modelConfig.getBaseUrl(), Protocol.ANTHROPIC);

        Request okReq = buildRequest(endpoint, body, provider, modelConfig);
        CompletableFuture<Void> future = new CompletableFuture<>();

        EventSource.Factory factory = EventSources.createFactory(okClient);
        currentEventSource = factory.newEventSource(okReq, new EventSourceListener() {
            private boolean finished;
            private String stopReason;
            private final StringBuilder contentBuf = new StringBuilder();
            private final StringBuilder reasoningBuf = new StringBuilder();
            private final Map<Integer, ToolCallAccum> toolUseMap = new LinkedHashMap<>();

            @Override
            public void onEvent(EventSource es, String id, String type, String data) {
                if (finished) return;
                try {
                    JsonNode root = mapper.readTree(data);
                    String eventType = root.get("type").asText("");

                    if ("content_block_start".equals(eventType)) {
                        JsonNode block = root.get("content_block");
                        if (block != null) {
                            int idx = root.get("index").asInt(0);
                            String blockType = block.get("type").asText("");
                            if ("tool_use".equals(blockType)) {
                                ToolCallAccum acc = new ToolCallAccum();
                                acc.id = block.get("id").asText("");
                                acc.name = block.get("name").asText("");
                                toolUseMap.put(idx, acc);
                            } else if ("thinking".equals(blockType) && block.has("thinking")) {
                                String thinking = block.get("thinking").asText("");
                                if (!thinking.isEmpty()) {
                                    reasoningBuf.append(thinking);
                                    callback.onReasoningContent(thinking);
                                }
                            }
                        }
                    } else if ("content_block_delta".equals(eventType)) {
                        JsonNode delta = root.get("delta");
                        if (delta != null) {
                            String deltaType = delta.get("type").asText("");
                            if ("text_delta".equals(deltaType) && delta.has("text")) {
                                String text = delta.get("text").asText("");
                                if (!text.isEmpty()) {
                                    contentBuf.append(text);
                                    callback.onChunk(text);
                                }
                            } else if ("input_json_delta".equals(deltaType) && delta.has("partial_json")) {
                                int idx = root.get("index").asInt(0);
                                ToolCallAccum acc = toolUseMap.get(idx);
                                if (acc != null) {
                                    acc.args.append(delta.get("partial_json").asText(""));
                                }
                            } else if ("thinking_delta".equals(deltaType) && delta.has("thinking")) {
                                String thinking = delta.get("thinking").asText("");
                                if (!thinking.isEmpty()) {
                                    reasoningBuf.append(thinking);
                                    callback.onReasoningContent(thinking);
                                }
                            }
                        }
                    } else if ("message_delta".equals(eventType)) {
                        JsonNode msgDelta = root.get("delta");
                        if (msgDelta != null && msgDelta.has("stop_reason")) {
                            stopReason = msgDelta.get("stop_reason").asText("");
                        }
                    } else if ("message_stop".equals(eventType)) {
                        finished = true;
                        handleStreamEnd();
                    }
                } catch (Exception e) {
                }
            }

            private void handleStreamEnd() {
                if ("tool_use".equals(stopReason) && !toolUseMap.isEmpty()) {
                    ArrayNode contentBlocks = mapper.createArrayNode();
                    if (contentBuf.length() > 0) {
                        contentBlocks.add(mapper.createObjectNode().put("type", "text").put("text", contentBuf.toString()));
                    }
                    for (ToolCallAccum acc : toolUseMap.values()) {
                        ObjectNode toolUseNode = mapper.createObjectNode();
                        toolUseNode.put("type", "tool_use");
                        toolUseNode.put("id", acc.id);
                        toolUseNode.put("name", acc.name);
                        try {
                            toolUseNode.set("input", mapper.readTree(acc.args.toString()));
                        } catch (Exception e) {
                            toolUseNode.putObject("input");
                        }
                        contentBlocks.add(toolUseNode);
                    }
                    ObjectNode assistantMsg = mapper.createObjectNode();
                    assistantMsg.put("role", "assistant");
                    assistantMsg.set("content", contentBlocks);
                    if (reasoningBuf.length() > 0) {
                        assistantMsg.put("reasoning_content", reasoningBuf.toString());
                    }
                    messages.add(assistantMsg);

                    CompletableFuture.runAsync(() -> {
                        ArrayNode resultBlocks = mapper.createArrayNode();
                        for (ToolCallAccum acc : toolUseMap.values()) {
                            try {
                                @SuppressWarnings("unchecked")
                                Map<String, Object> args = mapper.readValue(acc.args.toString(), Map.class);
                                if (mcpClientManager.isApprovalRequired(acc.name)
                                        && !callback.onToolApprovalRequired(acc.name, args)) {
                                    String cancelMsg = "用户取消了操作: " + acc.name + "，会话已中止。";
                                    callback.onError(cancelMsg);
                                    future.complete(null);
                                    return;
                                }
                                String result = mcpClientManager.callTool(acc.name, args);
                                callback.onToolCall(acc.name, acc.args.toString(), result, isErrorResult(result));

                                resultBlocks.add(mapper.createObjectNode()
                                        .put("type", "tool_result")
                                        .put("tool_use_id", acc.id)
                                        .put("content", result));
                            } catch (Exception e) {
                                callback.onToolCall(acc.name, acc.args.toString(), "执行失败: " + e.getMessage(), true);
                                resultBlocks.add(mapper.createObjectNode()
                                        .put("type", "tool_result")
                                        .put("tool_use_id", acc.id)
                                        .put("content", "执行失败: " + e.getMessage()));
                            }
                        }
                        ObjectNode userMsg = mapper.createObjectNode();
                        userMsg.put("role", "user");
                        userMsg.set("content", resultBlocks);
                        messages.add(userMsg);

                        runToolLoop(provider, messages, toolsArray, systemPrompt, modelConfig, callback, 1)
                                .thenRun(() -> future.complete(null))
                                .exceptionally(e -> { future.completeExceptionally(e); return null; });
                    }, Runnable::run);
                } else {
                    callback.onComplete();
                    future.complete(null);
                }
            }

            @Override
            public void onClosed(EventSource es) {
                if (!finished) {
                    finished = true;
                    handleStreamEnd();
                }
            }

            @Override
            public void onFailure(EventSource es, Throwable t, Response response) {
                if (t instanceof CancellationException || t instanceof InterruptedException) {
                    future.complete(null);
                    return;
                }
                handleSseFailure(response, t, "Anthropic", callback);
                future.completeExceptionally(t);
            }
        });
        return future;
    }

    // ══════════════════════════════════════════════════════════════════════════。
    // Error handling
    // ══════════════════════════════════════════════════════════════════════════。

    private void handleSseFailure(Response response, Throwable t, String name, StreamingCallback callback) {
        if (response != null) {
            try {
                String errorBody = response.body() != null ? response.body().string() : "";
                callback.onError("API 错误 (" + response.code() + "): " + extractError(errorBody));
            } catch (IOException ex) {
                callback.onError("API 错误 (" + response.code() + ")");
            }
        } else {
            callback.onError("请求异常: " + t.getMessage());
        }
    }

    private Void handleAsyncError(Throwable e, String name, StreamingCallback callback) {
        if (e instanceof CancellationException || (e.getCause() != null && e.getCause() instanceof CancellationException)) {
            return null;
        }
        callback.onError("请求异常: " + (e.getCause() != null ? e.getCause().getMessage() : e.getMessage()));
        return null;
    }

    private static boolean isErrorResult(String result) {
        return result != null && (result.startsWith("错误:") || result.startsWith("调用工具失败:"));
    }

    private String extractError(String json) {
        try {
            JsonNode root = mapper.readTree(json);
            JsonNode error = root.get("error");
            if (error != null) {
                return error.get("message").asText(json);
            }
            return json;
        } catch (Exception e) {
            return json;
        }
    }

    // ══════════════════════════════════════════════════════════════════════════。
    // Title generation
    // ══════════════════════════════════════════════════════════════════════════。

    public void generateTitle(String userInput, String agentReply, ModelConfig modelConfig, Consumer<String> callback) {
        if (modelConfig == null || !modelConfig.isValid()) {
            callback.accept(null);
            return;
        }
        String prompt = "Create a short Chinese title for this chat. Return only the title.\n\nUser:\n"
                + userInput + "\nAssistant:\n" + agentReply;
        LlmProvider provider = providerFor(modelConfig.getProtocol());
        doTitleRequest(provider, prompt, modelConfig)
                .thenAccept(callback)
                .exceptionally(e -> {
                    callback.accept(null);
                    return null;
                });
    }

    private CompletableFuture<String> doTitleRequest(LlmProvider provider, String prompt, ModelConfig modelConfig) {
        try {
            ObjectNode body = provider.buildTitleRequestBody(prompt, modelConfig.getModel(), mapper);
            String endpoint = buildEndpoint(modelConfig.getBaseUrl(), provider.protocol());
            Request okReq = buildRequest(endpoint, body, provider, modelConfig);

            return executeAsync(okReq)
                    .thenApply(response -> {
                        try {
                            String respBody = response.body().string();
                            if (response.code() != 200) {
                                return null;
                            }
                            return provider.extractTitle(respBody, mapper);
                        } catch (IOException e) {
                        } catch (Exception e) {
                        }
                        return null;
                    });
        } catch (Exception e) {

            return CompletableFuture.completedFuture(null);
        }
    }
}
