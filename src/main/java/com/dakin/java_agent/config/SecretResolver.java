package com.dakin.java_agent.config;

import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Supports literal secrets as well as env:NAME and ${NAME} references. */
public final class SecretResolver {
    private static final Pattern ENV_PLACEHOLDER = Pattern.compile("^\\$\\{([A-Za-z_][A-Za-z0-9_]*)}$");

    private SecretResolver() {
    }

    public static String resolve(String value) {
        return resolve(value, System::getenv);
    }

    static String resolve(String value, Function<String, String> environment) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String trimmed = value.trim();
        String variable = null;
        if (trimmed.regionMatches(true, 0, "env:", 0, 4)) {
            variable = trimmed.substring(4).trim();
        } else {
            Matcher matcher = ENV_PLACEHOLDER.matcher(trimmed);
            if (matcher.matches()) {
                variable = matcher.group(1);
            }
        }
        if (variable == null) {
            return trimmed;
        }
        if (variable.isBlank()) {
            throw new IllegalArgumentException("环境变量名不能为空");
        }
        String resolved = environment.apply(variable);
        if (resolved == null || resolved.isBlank()) {
            throw new IllegalArgumentException("环境变量 " + variable + " 未设置");
        }
        return resolved;
    }
}
