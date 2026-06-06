package com.dakin.java_agent.util;

import com.fasterxml.jackson.databind.ObjectMapper;

public final class JsonUtils {
    public static final ObjectMapper MAPPER = new ObjectMapper();

    private JsonUtils() {
    }
}
