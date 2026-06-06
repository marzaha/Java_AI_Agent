package com.dakin.java_agent.config;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class SystemPromptConfig {
    private String name = "";
    private String prompt = "";
    private boolean builtin = false;

    public SystemPromptConfig() {
    }

    public SystemPromptConfig(String name, String prompt) {
        this.name = name;
        this.prompt = prompt;
        this.builtin = false;
    }

    public SystemPromptConfig(String name, String prompt, boolean builtin) {
        this.name = name;
        this.prompt = prompt;
        this.builtin = builtin;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPrompt() {
        return prompt;
    }

    public void setPrompt(String prompt) {
        this.prompt = prompt;
    }

    public boolean isBuiltin() {
        return builtin;
    }

    public void setBuiltin(boolean builtin) {
        this.builtin = builtin;
    }
}
