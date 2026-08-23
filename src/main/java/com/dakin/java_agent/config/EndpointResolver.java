package com.dakin.java_agent.config;

import java.net.URI;
import java.net.URISyntaxException;

/** Resolves either a provider base URL or an already complete API endpoint. */
public final class EndpointResolver {
    private EndpointResolver() {
    }

    public static String resolve(String configuredUrl, Protocol protocol) {
        if (configuredUrl == null || configuredUrl.isBlank()) {
            throw new IllegalArgumentException("Base URL 不能为空");
        }
        String value = configuredUrl.trim();
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Base URL 格式无效: " + e.getMessage(), e);
        }
        if (uri.getScheme() == null || uri.getHost() == null
                || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalArgumentException("Base URL 必须是 http 或 https 地址");
        }

        String route = protocol == Protocol.ANTHROPIC ? "messages" : "chat/completions";
        String path = uri.getPath() == null ? "" : uri.getPath();
        String normalizedPath = trimTrailingSlash(path);
        if (normalizedPath.endsWith("/chat/completions") || normalizedPath.endsWith("/messages")) {
            return value;
        }

        String suffix = normalizedPath.endsWith("/v1") ? "/" + route : "/v1/" + route;
        String resolvedPath = normalizedPath + suffix;
        try {
            return new URI(uri.getScheme(), uri.getAuthority(), resolvedPath, uri.getQuery(), uri.getFragment()).toString();
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("无法构建 API 地址", e);
        }
    }

    private static String trimTrailingSlash(String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '/') {
            end--;
        }
        return value.substring(0, end);
    }
}
