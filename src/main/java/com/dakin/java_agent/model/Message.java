package com.dakin.java_agent.model;

import java.util.ArrayList;
import java.util.List;

/** 单条聊天消息。 */
public class Message {
    private final MessageRole role;
    private String content;
    private String reasoningContent;
    private final String time;
    private List<String> imagePaths;
    private List<ToolCallInfo> toolCalls;
    private boolean sendToLlm = true;

    public Message(MessageRole role, String content, String time) {
        this.role = role;
        this.content = content;
        this.time = time;
        this.imagePaths = new ArrayList<>();
        this.toolCalls = new ArrayList<>();
    }

    public Message(MessageRole role, String content, String time, List<String> imagePaths) {
        this.role = role;
        this.content = content;
        this.time = time;
        this.imagePaths = imagePaths != null ? imagePaths : new ArrayList<>();
        this.toolCalls = new ArrayList<>();
    }

    public MessageRole getRole() {
        return role;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getReasoningContent() {
        return reasoningContent;
    }

    public void setReasoningContent(String reasoningContent) {
        this.reasoningContent = reasoningContent;
    }

    public String getTime() {
        return time;
    }

    public List<String> getImagePaths() {
        return imagePaths;
    }

    public void setImagePaths(List<String> imagePaths) {
        this.imagePaths = imagePaths;
    }

    public List<ToolCallInfo> getToolCalls() {
        return toolCalls;
    }

    public void setToolCalls(List<ToolCallInfo> toolCalls) {
        this.toolCalls = toolCalls;
    }

    public boolean isSendToLlm() {
        return sendToLlm;
    }

    public void setSendToLlm(boolean sendToLlm) {
        this.sendToLlm = sendToLlm;
    }
}
