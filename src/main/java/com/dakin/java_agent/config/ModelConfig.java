package com.dakin.java_agent.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 单个模型配置实体，包含名称、协议类型、模型名、API Key 和 Base URL。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ModelConfig {
    private String name = "";
    private Protocol protocol = Protocol.OPENAI;
    private String model = "";
    private String apiKey = "";
    private String baseUrl = "";
    private boolean stream = true;

    public ModelConfig() {
    }

    public ModelConfig(String name, Protocol protocol, String model, String apiKey, String baseUrl, boolean stream) {
        this.name = name;
        this.protocol = protocol;
        this.model = model;
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.stream = stream;
    }

    /** 检查当前配置是否填写完整。 */
    @JsonIgnore
    public boolean isValid() {
        return name != null && !name.isEmpty()
                && protocol != null
                && model != null && !model.isEmpty()
                && apiKey != null && !apiKey.isEmpty()
                && baseUrl != null && !baseUrl.isEmpty();
    }

    /** 创建当前配置的深拷贝。 */
    public ModelConfig copy() {
        ModelConfig copy = new ModelConfig();
        copy.setName(name);
        copy.setProtocol(protocol);
        copy.setModel(model);
        copy.setApiKey(apiKey);
        copy.setBaseUrl(baseUrl);
        copy.setStream(stream);
        return copy;
    }

    public boolean isStream() {
        return stream;
    }

    public void setStream(boolean stream) {
        this.stream = stream;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public Protocol getProtocol() {
        return protocol;
    }

    public void setProtocol(Protocol protocol) {
        this.protocol = protocol;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
