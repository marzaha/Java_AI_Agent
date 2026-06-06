package com.dakin.java_agent.gui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;

import com.dakin.java_agent.config.Config;
import com.dakin.java_agent.mcp.McpClientManager;
import com.dakin.java_agent.mcp.McpServerConfig;
import com.dakin.java_agent.mcp.McpTool;

/**
 * MCP Server 配置管理对话框（Swing），支持添加、删除、编辑多。MCP Server。
 */
public class McpConfigDialog {

    private final JDialog dialog;
    private final Config config;
    private final List<McpServerConfig> serverList;
    private McpServerConfig selectedServer;

    private JList<String> nameList;
    private DefaultListModel<String> nameListModel;
    private JTextField nameField;
    private JComboBox<McpServerConfig.TransportType> transportBox;
    private JTextField commandField;
    private JTextField urlField;
    private JTextArea envArea;
    private JCheckBox enabledCheck;
    private JButton testButton;
    private JButton viewToolsBtn;

    private boolean saved = false;

    public McpConfigDialog(Config config, Frame owner) {
        this.config = config;
        this.serverList = new ArrayList<>();
        for (McpServerConfig sc : config.getMcpServers()) {
            serverList.add(copy(sc));
        }

        dialog = new JDialog(owner, "MCP Server 配置管理", true);
        dialog.setResizable(false);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(new EmptyBorder(10, 10, 10, 10));
        root.add(buildLeftPanel(), BorderLayout.WEST);
        root.add(buildRightPanel(), BorderLayout.CENTER);
        root.add(buildButtonPanel(), BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.pack();
        dialog.setSize(600, 450);
        dialog.setLocationRelativeTo(owner);

        if (!serverList.isEmpty()) {
            nameList.setSelectedIndex(0);
            loadServerIntoForm(serverList.get(0));
        } else {
            updateFormState();
        }
    }

    /** 显示对话框并返回是否保存。*/
    public boolean showDialog() {
        dialog.setVisible(true);
        return saved;
    }

    private JPanel buildLeftPanel() {
        nameListModel = new DefaultListModel<>();
        for (McpServerConfig sc : serverList) {
            nameListModel.addElement((sc.isBuiltin() ? "[内置] " : "") + sc.getName());
        }
        nameList = new JList<>(nameListModel);
        nameList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        nameList.setVisibleRowCount(-1);
        nameList.setFixedCellWidth(130);
        nameList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;
            int idx = nameList.getSelectedIndex();
            if (idx >= 0 && idx < serverList.size()) {
                saveFormToCurrentServer();
                selectedServer = serverList.get(idx);
                loadServerIntoForm(selectedServer);
            }
        });

        JScrollPane listScroll = new JScrollPane(nameList);
        listScroll.setBorder(BorderFactory.createTitledBorder("Server 列表"));

        JButton addBtn = new JButton("添加");
        addBtn.addActionListener(e -> addServer());
        JButton delBtn = new JButton("删除");
        delBtn.addActionListener(e -> deleteServer());

        JPanel btnRow = new JPanel(new GridLayout(1, 2, 5, 0));
        btnRow.add(addBtn);
        btnRow.add(delBtn);

        JPanel box = new JPanel(new BorderLayout(5, 5));
        box.add(listScroll, BorderLayout.CENTER);
        box.add(btnRow, BorderLayout.SOUTH);
        return box;
    }

    private JPanel buildRightPanel() {
        JLabel detailTitle = new JLabel("配置详情");
        detailTitle.setFont(new Font("Monospaced", Font.PLAIN, 13));

        nameField = new JTextField();
        transportBox = new JComboBox<>(McpServerConfig.TransportType.values());
        transportBox.addActionListener(e -> updateTransportFields());
        commandField = new JTextField();
        urlField = new JTextField();
        envArea = new JTextArea(4, 20);
        envArea.setLineWrap(true);
        envArea.setWrapStyleWord(true);
        JScrollPane envScroll = new JScrollPane(envArea);
        enabledCheck = new JCheckBox("启用");
        enabledCheck.setSelected(true);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(new EmptyBorder(5, 5, 5, 5));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(3, 3, 3, 3);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0; gbc.gridy = 0; gbc.gridwidth = 2;
        form.add(detailTitle, gbc);

        addFormRow(form, gbc, 1, "名称:", nameField);
        addFormRow(form, gbc, 2, "传输方式:", transportBox);
        addFormRow(form, gbc, 3, "命令:", commandField);
        addFormRow(form, gbc, 4, "URL:", urlField);

        // 环境变量。
        gbc.gridx = 0; gbc.gridy = 5; gbc.gridwidth = 1; gbc.weightx = 0.0;
        form.add(new JLabel("环境变量:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.BOTH; gbc.weighty = 1.0;
        form.add(envScroll, gbc);

        gbc.gridx = 0; gbc.gridy = 6; gbc.gridwidth = 2; gbc.weighty = 0.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        form.add(enabledCheck, gbc);

        testButton = new JButton("检测连通");
        testButton.addActionListener(e -> testConnection());
        viewToolsBtn = new JButton("查看工具");
        viewToolsBtn.addActionListener(e -> viewTools());

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        btnRow.add(testButton);
        btnRow.add(viewToolsBtn);

        gbc.gridy = 7;
        form.add(btnRow, gbc);

        JPanel box = new JPanel(new BorderLayout());
        box.add(form, BorderLayout.CENTER);
        return box;
    }

    private void addFormRow(JPanel form, GridBagConstraints gbc, int row, String labelText, JComponent field) {
        gbc.gridx = 0; gbc.gridy = row; gbc.gridwidth = 1; gbc.weightx = 0.0; gbc.weighty = 0.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        JLabel label = new JLabel(labelText);
        label.setPreferredSize(new Dimension(55, label.getPreferredSize().height));
        form.add(label, gbc);

        gbc.gridx = 1; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        form.add(field, gbc);
    }

    private void updateTransportFields() {
        boolean editable = selectedServer != null && !selectedServer.isBuiltin();
        McpServerConfig.TransportType type = (McpServerConfig.TransportType) transportBox.getSelectedItem();
        boolean isStdio = type == McpServerConfig.TransportType.STDIO;
        commandField.setEnabled(editable && isStdio);
        urlField.setEnabled(editable && !isStdio);
    }

    private JPanel buildButtonPanel() {
        JPanel box = new JPanel(new FlowLayout(FlowLayout.CENTER, 5, 0));
        JButton saveBtn = new JButton("保存");
        saveBtn.addActionListener(e -> saveConfig());
        JButton cancelBtn = new JButton("取消");
        cancelBtn.addActionListener(e -> dialog.dispose());
        box.add(saveBtn);
        box.add(cancelBtn);
        return box;
    }

    private void loadServerIntoForm(McpServerConfig sc) {
        selectedServer = sc;
        if (sc != null) {
            nameField.setText(sc.getName());
            transportBox.setSelectedItem(sc.getTransport());
            commandField.setText(sc.getCommand() != null ? sc.getCommand() : "");
            urlField.setText(sc.getUrl() != null ? sc.getUrl() : "");
            envArea.setText(formatEnv(sc.getEnv()));
            enabledCheck.setSelected(sc.isEnabled());
        }
        updateFormState();
        updateTransportFields();
    }

    private void saveFormToCurrentServer() {
        if (selectedServer != null) {
            if (!selectedServer.isBuiltin()) {
                selectedServer.setName(nameField.getText().trim());
                selectedServer.setTransport((McpServerConfig.TransportType) transportBox.getSelectedItem());
                selectedServer.setCommand(commandField.getText().trim());
                selectedServer.setUrl(urlField.getText().trim());
                selectedServer.setEnv(parseEnv(envArea.getText()));
            }
            selectedServer.setEnabled(enabledCheck.isSelected());
            int idx = serverList.indexOf(selectedServer);
            if (idx >= 0) {
                nameListModel.set(idx, (selectedServer.isBuiltin() ? "[内置] " : "") + selectedServer.getName());
            }
        }
    }

    private void addServer() {
        saveFormToCurrentServer();
        int num = serverList.size() + 1;
        String name = "MCP Server " + num;
        while (nameExists(name)) { num++; name = "MCP Server " + num; }
        McpServerConfig sc = new McpServerConfig();
        sc.setName(name);
        sc.setTransport(McpServerConfig.TransportType.STDIO);
        sc.setCommand("");
        sc.setUrl("");
        sc.setEnv(new HashMap<>());
        sc.setEnabled(true);
        serverList.add(sc);
        nameListModel.addElement(name);
        nameList.setSelectedIndex(serverList.size() - 1);
        loadServerIntoForm(sc);
    }

    private void deleteServer() {
        int idx = nameList.getSelectedIndex();
        if (idx < 0) return;
        McpServerConfig sc = serverList.get(idx);
        if (sc.isBuiltin()) {
            JOptionPane.showMessageDialog(dialog, "内置 MCP Server 无法删除", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        serverList.remove(idx);
        nameListModel.remove(idx);
        int newIdx = Math.min(idx, serverList.size() - 1);
        nameList.setSelectedIndex(newIdx);
        if (newIdx >= 0) {
            loadServerIntoForm(serverList.get(newIdx));
        } else {
            selectedServer = null;
            nameField.setText("");
            transportBox.setSelectedItem(null);
            commandField.setText("");
            urlField.setText("");
            envArea.setText("");
            enabledCheck.setSelected(true);
            updateFormState();
        }
    }

    private void updateFormState() {
        boolean enabled = selectedServer != null;
        boolean isBuiltin = enabled && selectedServer.isBuiltin();
        nameField.setEnabled(enabled && !isBuiltin);
        transportBox.setEnabled(enabled && !isBuiltin);
        commandField.setEnabled(enabled && !isBuiltin);
        urlField.setEnabled(enabled && !isBuiltin);
        envArea.setEnabled(enabled && !isBuiltin);
        enabledCheck.setEnabled(enabled);
        testButton.setEnabled(enabled && !isBuiltin);
        viewToolsBtn.setEnabled(enabled);
    }

    private boolean nameExists(String name) {
        for (McpServerConfig sc : serverList) {
            if (sc.getName().equals(name)) return true;
        }
        return false;
    }

    private void saveConfig() {
        saveFormToCurrentServer();
        for (int i = 0; i < serverList.size(); i++) {
            for (int j = i + 1; j < serverList.size(); j++) {
                if (serverList.get(i).getName().equals(serverList.get(j).getName())) {
                    JOptionPane.showMessageDialog(dialog, "名称不能重复: " + serverList.get(i).getName(), "错误", JOptionPane.ERROR_MESSAGE);
                    return;
                }
            }
        }
        for (McpServerConfig sc : serverList) {
            if (sc.getName().isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "Server 名称不能为空", "配置不完整", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (sc.isBuiltin()) continue;
            if (sc.getTransport() == McpServerConfig.TransportType.STDIO && sc.getCommand().isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "[" + sc.getName() + "] STDIO 模式下命令不能为空", "配置不完整", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (sc.getTransport() != McpServerConfig.TransportType.STDIO && sc.getUrl().isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "[" + sc.getName() + "] SSE/Streamable 模式下 URL 不能为空", "配置不完整", JOptionPane.WARNING_MESSAGE);
                return;
            }
        }

        config.getMcpServers().clear();
        config.getMcpServers().addAll(serverList);
        try {
            config.save();
            saved = true;
            dialog.dispose();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(dialog, "保存失败: " + ex.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void viewTools() {
        saveFormToCurrentServer();
        if (selectedServer == null) {
            JOptionPane.showMessageDialog(dialog, "请先选择一个 MCP Server", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        viewToolsBtn.setEnabled(false);
        viewToolsBtn.setText("查询中...");

        SwingWorker<String, Void> worker = new SwingWorker<>() {
            @Override
            protected String doInBackground() {
                McpClientManager tempManager = new McpClientManager();
                try {
                    tempManager.connectAll(List.of(selectedServer));
                    List<McpTool> tools = tempManager.listAllTools();
                    if (tools.isEmpty()) return "未发现工具。请确认 MCP Server 已正确配置并运行。";
                    StringBuilder sb = new StringBuilder();
                    sb.append("共").append(tools.size()).append(" 个工具\n\n");
                    for (int i = 0; i < tools.size(); i++) {
                        McpTool tool = tools.get(i);
                        sb.append(i + 1).append(". ").append(tool.getOriginalName()).append("\n");
                        if (tool.getDescription() != null && !tool.getDescription().isEmpty()) {
                            sb.append("    描述: ").append(tool.getDescription()).append("\n");
                        }
                        if (tool.isRequiresApproval()) {
                            sb.append("    \u26A0 需要人工审批\n");
                        }
                        sb.append("\n");
                    }
                    return sb.toString();
                } catch (Exception e) {

                    return "查询失败: " + e.getMessage();
                } finally {
                    try { tempManager.disconnectAll(); } catch (Exception ignored) {}
                }
            }
            @Override
            protected void done() {
                viewToolsBtn.setText("查看工具");
                viewToolsBtn.setEnabled(false);
                try {
                    showResultDialog(get(), JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception e) {
                    showResultDialog("查询异常: " + e.getMessage(), JOptionPane.ERROR_MESSAGE);
                }
                viewToolsBtn.setEnabled(true);
            }
        };
        worker.execute();
    }

    private void testConnection() {
        saveFormToCurrentServer();
        if (selectedServer == null) {
            JOptionPane.showMessageDialog(dialog, "请先选择一个 MCP Server", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String validateMsg = validateServer(selectedServer);
        if (validateMsg != null) {
            JOptionPane.showMessageDialog(dialog, validateMsg, "配置不完整", JOptionPane.WARNING_MESSAGE);
            return;
        }
        testButton.setEnabled(false);
        testButton.setText("检测中...");

        SwingWorker<String, Void> worker = new SwingWorker<>() {
            @Override
            protected String doInBackground() { return doTestConnection(selectedServer); }
            @Override
            protected void done() {
                testButton.setText("检测连通");
                testButton.setEnabled(true);
                try {
                    String result = get();
                    int msgType = result.startsWith("连接成功") ? JOptionPane.INFORMATION_MESSAGE : JOptionPane.ERROR_MESSAGE;
                    showResultDialog(result, msgType);
                } catch (Exception e) {
                    showResultDialog("检测异常: " + stackTraceToString(e.getCause()), JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
    }

    private String doTestConnection(McpServerConfig cfg) {
        McpClientManager tempManager = new McpClientManager();
        try {
            tempManager.connectAll(List.of(cfg));
            int connected = tempManager.getConnectedCount();
            if (connected > 0) {
                List<McpTool> tools = tempManager.listAllTools();
                return "连接成功！发现" + tools.size() + " 个可用工具。";
            } else {
                String lastError = tempManager.getLastError();
                return lastError != null ? lastError : "连接失败：无法连接到 MCP Server，请检查命令或 URL 是否正确。";
            }
        } catch (Throwable e) {
            StringBuilder sb = new StringBuilder();
            sb.append("连接失败\n\n");
            sb.append("配置: ").append(cfg.getName()).append("\n");
            sb.append("传输: ").append(cfg.getTransport()).append("\n");
            if (cfg.getTransport() == McpServerConfig.TransportType.STDIO) {
                sb.append("命令: ").append(cfg.getCommand()).append("\n");
            } else {
                sb.append("URL: ").append(cfg.getUrl()).append("\n");
            }
            sb.append("\n异常: ").append(e.getClass().getName()).append("\n");
            sb.append("消息: ").append(e.getMessage()).append("\n\n");
            sb.append("完整堆栈:\n");
            sb.append(stackTraceToString(e));
            return sb.toString();
        } finally {
            try { tempManager.disconnectAll(); } catch (Exception ignored) {}
        }
    }

    private String validateServer(McpServerConfig sc) {
        if (sc.getName().isEmpty()) return "Server 名称不能为空";
        if (sc.getTransport() == McpServerConfig.TransportType.STDIO && sc.getCommand().isEmpty()) {
            return "STDIO 模式下命令不能为空";
        }
        if (sc.getTransport() != McpServerConfig.TransportType.STDIO && sc.getUrl().isEmpty()) {
            return "SSE/Streamable 模式下 URL 不能为空";
        }
        return null;
    }

    private void showResultDialog(String text, int messageType) {
        JTextArea textArea = new JTextArea(text);
        textArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        textArea.setEditable(false);
        textArea.setLineWrap(true);
        textArea.setWrapStyleWord(true);
        textArea.setColumns(60);
        textArea.setRows(20);
        JScrollPane scrollPane = new JScrollPane(textArea);
        String title = messageType == JOptionPane.INFORMATION_MESSAGE ? "Test Result" : "Test Failed";
        JOptionPane.showMessageDialog(dialog, scrollPane, title, messageType);
    }

    private static String stackTraceToString(Throwable t) {
        java.io.StringWriter sw = new java.io.StringWriter();
        java.io.PrintWriter pw = new java.io.PrintWriter(sw);
        t.printStackTrace(pw);
        return sw.toString();
    }

    private static String formatEnv(Map<String, String> env) {
        if (env == null || env.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : env.entrySet()) {
            sb.append(entry.getKey()).append("=").append(entry.getValue()).append("\n");
        }
        return sb.toString().trim();
    }

    private static Map<String, String> parseEnv(String text) {
        Map<String, String> map = new HashMap<>();
        if (text == null || text.isBlank()) return map;
        for (String line : text.split("\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            int eq = line.indexOf('=');
            if (eq > 0) {
                String key = line.substring(0, eq).trim();
                String value = line.substring(eq + 1).trim();
                if (!key.isEmpty()) map.put(key, value);
            }
        }
        return map;
    }

    private static McpServerConfig copy(McpServerConfig src) {
        McpServerConfig dst = new McpServerConfig();
        dst.setName(src.getName());
        dst.setTransport(src.getTransport());
        dst.setCommand(src.getCommand());
        dst.setUrl(src.getUrl());
        dst.setEnv(src.getEnv() != null ? new HashMap<>(src.getEnv()) : new HashMap<>());
        dst.setEnabled(src.isEnabled());
        dst.setBuiltin(src.isBuiltin());
        dst.setBuiltinType(src.getBuiltinType());
        return dst;
    }
}
