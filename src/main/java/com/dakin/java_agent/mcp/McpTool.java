package com.dakin.java_agent.mcp;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * 聚合后的 MCP Tool 描述，包含来源 Server 信息。
 */
public class McpTool {

    /** MCP Server 名称。 */
    private String serverName;

    /** 原始 tool 名称（来自 MCP Server）。 */
    private String originalName;

    /** 全局唯一名称（serverName + "/" + originalName）。 */
    private String qualifiedName;

    /** Tool 描述。 */
    private String description;

    /** 输入参数的 JSON Schema。 */
    private McpSchema.JsonSchema inputSchema;

    /** 是否需要人工审批后才能执行（如写文件、执行命令）。 */
    private boolean requiresApproval = false;

    public McpTool() {
    }

    public McpTool(String serverName, String originalName, String qualifiedName, String description,
                   McpSchema.JsonSchema inputSchema, boolean requiresApproval) {
        this.serverName = serverName;
        this.originalName = originalName;
        this.qualifiedName = qualifiedName;
        this.description = description;
        this.inputSchema = inputSchema;
        this.requiresApproval = requiresApproval;
    }

    public String getServerName() {
        return serverName;
    }

    public void setServerName(String serverName) {
        this.serverName = serverName;
    }

    public String getOriginalName() {
        return originalName;
    }

    public void setOriginalName(String originalName) {
        this.originalName = originalName;
    }

    public String getQualifiedName() {
        return qualifiedName;
    }

    public void setQualifiedName(String qualifiedName) {
        this.qualifiedName = qualifiedName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public McpSchema.JsonSchema getInputSchema() {
        return inputSchema;
    }

    public void setInputSchema(McpSchema.JsonSchema inputSchema) {
        this.inputSchema = inputSchema;
    }

    public boolean isRequiresApproval() {
        return requiresApproval;
    }

    public void setRequiresApproval(boolean requiresApproval) {
        this.requiresApproval = requiresApproval;
    }
}
