package com.dakin.java_agent.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EndpointResolverTest {
    @Test
    void appendsOpenAiRouteToHost() {
        assertEquals("https://api.example.com/v1/chat/completions",
                EndpointResolver.resolve("https://api.example.com", Protocol.OPENAI));
    }

    @Test
    void appendsAnthropicRouteToVersionedBase() {
        assertEquals("https://api.example.com/v1/messages",
                EndpointResolver.resolve("https://api.example.com/v1/", Protocol.ANTHROPIC));
    }

    @Test
    void preservesCompleteGatewayEndpointAndQuery() {
        String endpoint = "https://gateway.example.com/openai/deployments/demo/chat/completions?api-version=2025-01-01";
        assertEquals(endpoint, EndpointResolver.resolve(endpoint, Protocol.OPENAI));
    }

    @Test
    void preservesProxyPrefix() {
        assertEquals("http://localhost:11434/ollama/v1/chat/completions",
                EndpointResolver.resolve("http://localhost:11434/ollama", Protocol.OPENAI));
    }

    @Test
    void rejectsNonHttpUrls() {
        assertThrows(IllegalArgumentException.class,
                () -> EndpointResolver.resolve("file:///tmp/model", Protocol.OPENAI));
    }
}
