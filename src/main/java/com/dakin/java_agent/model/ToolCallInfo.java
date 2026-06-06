package com.dakin.java_agent.model;

/** 一次工具调用的记录。 */
public class ToolCallInfo {
    private final String toolName;
    private final String args;
    private final String result;
    private final boolean isError;

    public ToolCallInfo(String toolName, String args, String result, boolean isError) {
        this.toolName = toolName;
        this.args = args;
        this.result = result;
        this.isError = isError;
    }

    public String getToolName() {
        return toolName;
    }

    public String getArgs() {
        return args;
    }

    public String getResult() {
        return result;
    }

    public boolean isError() {
        return isError;
    }
}
