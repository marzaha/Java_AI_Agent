package com.dakin.java_agent.mcp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.HashMap;
import java.util.Map;

/**
 * 单个 MCP Server 的配置信息。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class McpServerConfig {

    public enum TransportType {
        STDIO, SSE, STREAMABLE
    }

    private String name;
    private TransportType transport;
    private String command;
    private String url;
    private Map<String, String> env = new HashMap<>();
    private boolean enabled = true;
    private boolean builtin = false;
    private String builtinType;

    public McpServerConfig() {
    }

    public McpServerConfig(String name, TransportType transport, String command, String url,
                           Map<String, String> env, boolean enabled, boolean builtin, String builtinType) {
        this.name = name;
        this.transport = transport;
        this.command = command;
        this.url = url;
        this.env = env != null ? env : new HashMap<>();
        this.enabled = enabled;
        this.builtin = builtin;
        this.builtinType = builtinType;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String name;
        private TransportType transport;
        private String command;
        private String url;
        private Map<String, String> env = new HashMap<>();
        private boolean enabled = true;
        private boolean builtin = false;
        private String builtinType;

        public Builder name(String name) {
            this.name = name;
            return this;
        }

        public Builder transport(TransportType transport) {
            this.transport = transport;
            return this;
        }

        public Builder command(String command) {
            this.command = command;
            return this;
        }

        public Builder url(String url) {
            this.url = url;
            return this;
        }

        public Builder env(Map<String, String> env) {
            this.env = env != null ? env : new HashMap<>();
            return this;
        }

        public Builder enabled(boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        public Builder builtin(boolean builtin) {
            this.builtin = builtin;
            return this;
        }

        public Builder builtinType(String builtinType) {
            this.builtinType = builtinType;
            return this;
        }

        public McpServerConfig build() {
            return new McpServerConfig(name, transport, command, url, env, enabled, builtin, builtinType);
        }
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public TransportType getTransport() {
        return transport;
    }

    public void setTransport(TransportType transport) {
        this.transport = transport;
    }

    public String getCommand() {
        return command;
    }

    public void setCommand(String command) {
        this.command = command;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public Map<String, String> getEnv() {
        return env;
    }

    public void setEnv(Map<String, String> env) {
        this.env = env;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isBuiltin() {
        return builtin;
    }

    public void setBuiltin(boolean builtin) {
        this.builtin = builtin;
    }

    public String getBuiltinType() {
        return builtinType;
    }

    public void setBuiltinType(String builtinType) {
        this.builtinType = builtinType;
    }
}
