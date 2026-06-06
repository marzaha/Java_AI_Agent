package com.dakin.java_agent.chat;

import java.util.ArrayList;
import java.util.List;
/**
 * 通用聊天消息，用于 Agent 与大模型 API 交互。
 */
public class ChatMessage {
    private String role;
    private String content;
    private String reasoningContent;
    private List<String> imagePaths;

    public ChatMessage(String role, String content) {
        this.role = role;
        this.content = content;
        this.reasoningContent = null;
        this.imagePaths = new ArrayList<>();
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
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

    public List<String> getImagePaths() {
        return imagePaths;
    }

    public void setImagePaths(List<String> imagePaths) {
        this.imagePaths = imagePaths;
    }
}
