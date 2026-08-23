package com.dakin.java_agent.gui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JPasswordField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import com.dakin.java_agent.config.Config;
import com.dakin.java_agent.config.ModelConfig;
import com.dakin.java_agent.config.Protocol;
import com.dakin.java_agent.config.EndpointResolver;
import com.dakin.java_agent.config.SecretResolver;
import com.dakin.java_agent.util.JsonUtils;

/**
 * 模型配置管理对话框（Swing），支持添加、删除、编辑多个模型配置。
 */
public class ConfigDialog {

    private final JDialog dialog;
    private final Config config;
    private final List<ModelConfig> modelList;
    private ModelConfig selectedModel;

    private JList<String> nameList;
    private DefaultListModel<String> nameListModel;
    private JTextField nameField;
    private JComboBox<Protocol> protocolBox;
    private JTextField modelField;
    private JPasswordField apiKeyField;
    private JTextField baseUrlField;
    private JCheckBox streamCheck;
    private JButton testButton;
    private JTextField workspaceField;

    private boolean saved = false;

    public ConfigDialog(Config config, Frame owner) {
        this.config = config;
        this.modelList = new ArrayList<>();
        for (ModelConfig mc : config.getModels()) {
            modelList.add(mc.copy());
        }

        dialog = new JDialog(owner, "模型配置管理", true);
        dialog.setResizable(false);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(new EmptyBorder(10, 10, 10, 10));
        root.add(buildLeftPanel(), BorderLayout.WEST);
        root.add(buildRightPanel(), BorderLayout.CENTER);
        root.add(buildButtonPanel(), BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.pack();
        dialog.setSize(700, 450);
        dialog.setLocationRelativeTo(owner);

        if (!modelList.isEmpty()) {
            nameList.setSelectedIndex(0);
            loadModelIntoForm(modelList.get(0));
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
        for (ModelConfig mc : modelList) {
            nameListModel.addElement(mc.getName());
        }
        nameList = new JList<>(nameListModel);
        nameList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        nameList.setVisibleRowCount(-1);
        nameList.setFixedCellWidth(130);
        nameList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;
            int idx = nameList.getSelectedIndex();
            if (idx >= 0 && idx < modelList.size()) {
                saveFormToCurrentModel();
                selectedModel = modelList.get(idx);
                loadModelIntoForm(selectedModel);
            }
        });

        JScrollPane listScroll = new JScrollPane(nameList);
        listScroll.setBorder(BorderFactory.createTitledBorder("模型列表"));

        JButton addBtn = new JButton("添加");
        addBtn.addActionListener(e -> addModel());
        JButton delBtn = new JButton("删除");
        delBtn.addActionListener(e -> deleteModel());

        JPanel btnRow = new JPanel(new GridLayout(1, 2, 5, 0));
        btnRow.add(addBtn);
        btnRow.add(delBtn);

        JPanel box = new JPanel(new BorderLayout(5, 5));
        box.add(listScroll, BorderLayout.CENTER);
        box.add(btnRow, BorderLayout.SOUTH);
        return box;
    }

    private JPanel buildRightPanel() {
        nameField = new JTextField();
        protocolBox = new JComboBox<>(Protocol.values());
        modelField = new JTextField();
        apiKeyField = new JPasswordField();
        apiKeyField.setToolTipText("可留空，或使用 env:OPENAI_API_KEY / ${OPENAI_API_KEY}");
        baseUrlField = new JTextField();
        streamCheck = new JCheckBox("流式输出");
        workspaceField = new JTextField(config.getWorkspace());
        JButton workspaceButton = new JButton("选择...");
        workspaceButton.addActionListener(e -> chooseWorkspace());
        JPanel workspacePanel = new JPanel(new BorderLayout(5, 0));
        workspacePanel.add(workspaceField, BorderLayout.CENTER);
        workspacePanel.add(workspaceButton, BorderLayout.EAST);

        testButton = new JButton("检测连通");
        testButton.addActionListener(e -> testConnection());

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("配置详情"));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        addFormRow(form, gbc, 0, "配置名称:", nameField);
        addFormRow(form, gbc, 1, "协议:", protocolBox);
        addFormRow(form, gbc, 2, "Base URL:", baseUrlField);
        addFormRow(form, gbc, 3, "API Key:", apiKeyField);
        addFormRow(form, gbc, 4, "模型名称:", modelField);
        addFormRow(form, gbc, 5, "Agent 工作区:", workspacePanel);

        gbc.gridx = 0; gbc.gridy = 6; gbc.gridwidth = 2;
        form.add(streamCheck, gbc);

        gbc.gridy = 7;
        form.add(testButton, gbc);

        // spacer
        gbc.gridy = 8; gbc.weighty = 1.0; gbc.fill = GridBagConstraints.VERTICAL;
        form.add(Box.createVerticalGlue(), gbc);

        JPanel box = new JPanel(new BorderLayout());
        box.add(form, BorderLayout.CENTER);
        return box;
    }

    private void addFormRow(JPanel form, GridBagConstraints gbc, int row, String labelText, JComponent field) {
        gbc.gridx = 0; gbc.gridy = row; gbc.gridwidth = 1; gbc.weightx = 0.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        JLabel label = new JLabel(labelText);
        form.add(label, gbc);

        gbc.gridx = 1; gbc.weightx = 1.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        form.add(field, gbc);
    }

    private void chooseWorkspace() {
        JFileChooser chooser = new JFileChooser(workspaceField.getText().trim());
        chooser.setDialogTitle("选择 Agent 工作区");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(dialog) == JFileChooser.APPROVE_OPTION) {
            workspaceField.setText(chooser.getSelectedFile().getAbsolutePath());
        }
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

    private void loadModelIntoForm(ModelConfig mc) {
        selectedModel = mc;
        if (mc != null) {
            nameField.setText(mc.getName());
            protocolBox.setSelectedItem(mc.getProtocol());
            modelField.setText(mc.getModel());
            apiKeyField.setText(mc.getApiKey());
            baseUrlField.setText(mc.getBaseUrl());;
            streamCheck.setSelected(mc.isStream());
        }
        updateFormState();
    }

    private void saveFormToCurrentModel() {
        if (selectedModel != null) {
            selectedModel.setName(nameField.getText().trim());
            selectedModel.setProtocol((Protocol) protocolBox.getSelectedItem());
            selectedModel.setModel(modelField.getText().trim());
            selectedModel.setApiKey(new String(apiKeyField.getPassword()).trim());
            selectedModel.setBaseUrl(baseUrlField.getText().trim());
            selectedModel.setStream(streamCheck.isSelected());
            int idx = modelList.indexOf(selectedModel);
            if (idx >= 0) {
                nameListModel.set(idx, selectedModel.getName());
            }
        }
    }

    private void addModel() {
        saveFormToCurrentModel();
        int num = modelList.size() + 1;
        String name = "新配置" + num;
        while (nameExists(name)) {
            num++;
            name = "新配置" + num;
        }
        ModelConfig mc = new ModelConfig();
        mc.setName(name);
        mc.setProtocol(Protocol.OPENAI);
        modelList.add(mc);
        nameListModel.addElement(name);
        nameList.setSelectedIndex(modelList.size() - 1);
        loadModelIntoForm(mc);
    }

    private void deleteModel() {
        int idx = nameList.getSelectedIndex();
        if (idx < 0) return;
        if (modelList.size() <= 1) {
            JOptionPane.showMessageDialog(dialog, "至少保留一个模型配置", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        modelList.remove(idx);
        nameListModel.remove(idx);
        int newIdx = Math.min(idx, modelList.size() - 1);
        nameList.setSelectedIndex(newIdx);
        if (newIdx >= 0) {
            loadModelIntoForm(modelList.get(newIdx));
        } else {
            selectedModel = null;
            nameField.setText("");
            protocolBox.setSelectedItem(null);
            modelField.setText("");
            apiKeyField.setText("");
            baseUrlField.setText("");
            streamCheck.setSelected(true);
            updateFormState();
        }
    }

    private void updateFormState() {
        boolean enabled = selectedModel != null;
        nameField.setEnabled(enabled);
        protocolBox.setEnabled(enabled);
        modelField.setEnabled(enabled);
        apiKeyField.setEnabled(enabled);
        baseUrlField.setEnabled(enabled);
        streamCheck.setEnabled(enabled);
        testButton.setEnabled(enabled);
    }

    private boolean nameExists(String name) {
        for (ModelConfig mc : modelList) {
            if (mc.getName().equals(name)) return true;
        }
        return false;
    }

    private void testConnection() {
        saveFormToCurrentModel();
        if (selectedModel == null) {
            JOptionPane.showMessageDialog(dialog, "请先选择一个模型配置", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String validateMsg = validateModel(selectedModel);
        if (validateMsg != null) {
            JOptionPane.showMessageDialog(dialog, validateMsg, "配置不完整", JOptionPane.WARNING_MESSAGE);
            return;
        }

        testButton.setEnabled(false);
        testButton.setText("检测中...");
        ModelConfig mc = selectedModel.copy();

        SwingWorker<String, Void> worker = new SwingWorker<>() {
            @Override
            protected String doInBackground() { return doTestConnection(mc); }
            @Override
            protected void done() {
                testButton.setText("检测连通");
                testButton.setEnabled(true);
                try {
                    String result = get();
                    JOptionPane.showMessageDialog(dialog, result, "检测结果", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(dialog, "检测异常: " + e.getCause().getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
    }

    private String doTestConnection(ModelConfig mc) {
        try {
            ObjectMapper mapper = JsonUtils.MAPPER;
            String endpoint = EndpointResolver.resolve(mc.getBaseUrl(), mc.getProtocol());
            String apiKey = SecretResolver.resolve(mc.getApiKey());

            String bodyStr, authHeader, authValue;
            if (mc.getProtocol() == Protocol.OPENAI) {
                ArrayNode messages = mapper.createArrayNode();
                messages.add(mapper.createObjectNode().put("role", "user").put("content", "hi"));
                ObjectNode reqBody = mapper.createObjectNode();
                reqBody.put("model", mc.getModel());
                reqBody.set("messages", messages);
                bodyStr = reqBody.toString();
                authHeader = "Authorization";
                authValue = "Bearer " + apiKey;
            } else {
                ArrayNode messages = mapper.createArrayNode();
                messages.add(mapper.createObjectNode().put("role", "user").put("content", "hi"));
                ObjectNode reqBody = mapper.createObjectNode();
                reqBody.put("model", mc.getModel());
                reqBody.put("max_tokens", 10);
                reqBody.set("messages", messages);
                bodyStr = reqBody.toString();
                authHeader = "x-api-key";
                authValue = apiKey;
            }

            Request.Builder builder = new Request.Builder()
                    .url(endpoint)
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(bodyStr, MediaType.get("application/json; charset=utf-8")));

            if (!apiKey.isBlank()) {
                builder.header(authHeader, authValue);
            }

            if (mc.getProtocol() == Protocol.ANTHROPIC) {
                builder.header("anthropic-version", "2023-06-01");
            }

            OkHttpClient client = new OkHttpClient.Builder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .readTimeout(Duration.ofSeconds(30))
                    .build();

            try (Response response = client.newCall(builder.build()).execute()) {
                String respBody = response.body() != null ? response.body().string() : "";
                if (response.code() == 200) {
                    return "连通成功！API 响应正常。";
                } else {
                    JsonNode root = mapper.readTree(respBody);
                    JsonNode error = root.get("error");
                    String msg = error != null && error.get("message") != null
                            ? error.get("message").asText() : respBody;
                    return "连通失败(" + response.code() + "): " + msg;
                }
            }
        } catch (Exception e) {

            return "连通失败 " + e.getMessage();
        }
    }

    private String validateModel(ModelConfig mc) {
        if (mc.getName().isEmpty()) return "配置名称不能为空";
        if (mc.getModel().isEmpty()) return "模型名称不能为空";
        if (mc.getBaseUrl().isEmpty()) return "Base URL 不能为空";
        try {
            EndpointResolver.resolve(mc.getBaseUrl(), mc.getProtocol());
            SecretResolver.resolve(mc.getApiKey());
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        return null;
    }

    private void saveConfig() {
        saveFormToCurrentModel();
        String workspace = workspaceField.getText().trim();
        if (workspace.isEmpty() || !java.nio.file.Files.isDirectory(java.nio.file.Paths.get(workspace))) {
            JOptionPane.showMessageDialog(dialog, "Agent 工作区必须是已存在的目录", "配置不完整", JOptionPane.WARNING_MESSAGE);
            return;
        }
        for (int i = 0; i < modelList.size(); i++) {
            for (int j = i + 1; j < modelList.size(); j++) {
                if (modelList.get(i).getName().equals(modelList.get(j).getName())) {
                    JOptionPane.showMessageDialog(dialog, "配置名称不能重复: " + modelList.get(i).getName(), "错误", JOptionPane.ERROR_MESSAGE);
                    return;
                }
            }
        }
        for (ModelConfig mc : modelList) {
            String msg = validateModel(mc);
            if (msg != null) {
                JOptionPane.showMessageDialog(dialog, "配置 [" + mc.getName() + "] " + msg, "配置不完整", JOptionPane.WARNING_MESSAGE);
                return;
            }
        }

        config.getModels().clear();
        config.getModels().addAll(modelList);
        config.setWorkspace(java.nio.file.Paths.get(workspace).toAbsolutePath().normalize().toString());
        if (modelList.isEmpty()) {
            config.setActiveModel("");
        } else {
            boolean exists = modelList.stream().anyMatch(m -> m.getName().equals(config.getActiveModel()));
            if (!exists) config.setActiveModel(modelList.get(0).getName());
        }
        try {
            config.save();
            saved = true;
            dialog.dispose();
        } catch (Exception ex) {

            JOptionPane.showMessageDialog(dialog, "保存失败: " + ex.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
        }
    }
}
