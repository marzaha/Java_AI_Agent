package com.dakin.java_agent.mcp.builtin;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

class FileSystemBuiltinMcpProviderTest {
    @TempDir
    Path workspace;

    @Test
    void readsFilesInsideWorkspace() throws Exception {
        Files.writeString(workspace.resolve("hello.txt"), "hello");
        FileSystemBuiltinMcpProvider provider = new FileSystemBuiltinMcpProvider(workspace);

        String result = provider.callTool("file_read", Map.of("path", "hello.txt"));

        assertTrue(result.contains("hello"));
    }

    @Test
    void rejectsParentTraversal() {
        FileSystemBuiltinMcpProvider provider = new FileSystemBuiltinMcpProvider(workspace);

        String result = provider.callTool("file_read", Map.of("path", "../outside.txt"));

        assertTrue(result.startsWith("安全拦截:"));
    }

    @Test
    void rejectsAbsolutePathOutsideWorkspace() {
        FileSystemBuiltinMcpProvider provider = new FileSystemBuiltinMcpProvider(workspace);
        Path outside = workspace.getParent().resolve("outside.txt");

        String result = provider.callTool("file_write", Map.of("path", outside.toString(), "content", "unsafe"));

        assertTrue(result.startsWith("安全拦截:"));
    }
}
