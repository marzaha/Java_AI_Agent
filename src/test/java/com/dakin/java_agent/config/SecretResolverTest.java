package com.dakin.java_agent.config;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SecretResolverTest {
    private final Map<String, String> env = Map.of("TEST_AGENT_KEY", "secret-value");

    @Test
    void acceptsLiteralAndEmptyValues() {
        assertEquals("literal", SecretResolver.resolve(" literal ", env::get));
        assertEquals("", SecretResolver.resolve("", env::get));
    }

    @Test
    void resolvesBothEnvironmentReferenceFormats() {
        assertEquals("secret-value", SecretResolver.resolve("env:TEST_AGENT_KEY", env::get));
        assertEquals("secret-value", SecretResolver.resolve("${TEST_AGENT_KEY}", env::get));
    }

    @Test
    void reportsMissingEnvironmentVariable() {
        assertThrows(IllegalArgumentException.class,
                () -> SecretResolver.resolve("env:MISSING_AGENT_KEY", env::get));
    }
}
