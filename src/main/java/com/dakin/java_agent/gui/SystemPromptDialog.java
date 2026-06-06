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
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.border.EmptyBorder;

import com.dakin.java_agent.config.Config;
import com.dakin.java_agent.config.SystemPromptConfig;

/**
 * 系统提示词管理对话框（Swing），支持添加、删除、编辑多套提示词。
 */
public class SystemPromptDialog {

    private final JDialog dialog;
    private final Config config;
    private final List<SystemPromptConfig> promptList;
    private SystemPromptConfig selectedPrompt;

    private JList<String> nameList;
    private DefaultListModel<String> nameListModel;
    private JTextField nameField;
    private JTextArea promptArea;

    private boolean saved = false;

    public SystemPromptDialog(Config config, Frame owner) {
        this.config = config;
        this.promptList = new ArrayList<>();
        for (SystemPromptConfig sp : config.getSystemPrompts()) {
            SystemPromptConfig copy = new SystemPromptConfig(sp.getName(), sp.getPrompt());
            copy.setBuiltin(sp.isBuiltin());
            promptList.add(copy);
        }

        dialog = new JDialog(owner, "系统提示词管理", true);
        dialog.setResizable(false);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(new EmptyBorder(10, 10, 10, 10));
        root.add(buildLeftPanel(), BorderLayout.WEST);
        root.add(buildRightPanel(), BorderLayout.CENTER);
        root.add(buildButtonPanel(), BorderLayout.SOUTH);

        dialog.setContentPane(root);
        dialog.pack();
        dialog.setSize(700, 420);
        dialog.setLocationRelativeTo(owner);

        if (!promptList.isEmpty()) {
            nameList.setSelectedIndex(0);
            loadPromptIntoForm(promptList.get(0));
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
        for (SystemPromptConfig sp : promptList) {
            nameListModel.addElement((sp.isBuiltin() ? "[内置] " : "") + sp.getName());
        }
        nameList = new JList<>(nameListModel);
        nameList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        nameList.setVisibleRowCount(-1);
        nameList.setFixedCellWidth(120);
        nameList.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;
            int idx = nameList.getSelectedIndex();
            if (idx >= 0 && idx < promptList.size()) {
                saveFormToCurrentPrompt();
                selectedPrompt = promptList.get(idx);
                loadPromptIntoForm(selectedPrompt);
            }
        });

        JScrollPane listScroll = new JScrollPane(nameList);
        listScroll.setBorder(BorderFactory.createTitledBorder("提示词列表"));

        JButton addBtn = new JButton("添加");
        addBtn.addActionListener(e -> addPrompt());
        JButton delBtn = new JButton("删除");
        delBtn.addActionListener(e -> deletePrompt());

        JPanel btnRow = new JPanel(new GridLayout(1, 2, 5, 0));
        btnRow.add(addBtn);
        btnRow.add(delBtn);

        JPanel box = new JPanel(new BorderLayout(5, 5));
        box.add(listScroll, BorderLayout.CENTER);
        box.add(btnRow, BorderLayout.SOUTH);
        return box;
    }

    private JPanel buildRightPanel() {
        JLabel detailTitle = new JLabel("提示词详情");
        detailTitle.setFont(new Font("Monospaced", Font.PLAIN, 13));

        nameField = new JTextField();
        promptArea = new JTextArea(14, 30);
        promptArea.setLineWrap(true);
        promptArea.setWrapStyleWord(true);
        JScrollPane promptScroll = new JScrollPane(promptArea);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(new EmptyBorder(5, 5, 5, 5));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(3, 3, 3, 3);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        gbc.gridx = 0; gbc.gridy = 0; gbc.gridwidth = 2;
        form.add(detailTitle, gbc);

        // 名称。
        gbc.gridx = 0; gbc.gridy = 1; gbc.gridwidth = 1; gbc.weightx = 0.0;
        JLabel nameLabel = new JLabel("名称:");
        nameLabel.setPreferredSize(new Dimension(55, nameLabel.getPreferredSize().height));
        form.add(nameLabel, gbc);
        gbc.gridx = 1; gbc.weightx = 1.0;
        form.add(nameField, gbc);

        // 内容。
        gbc.gridx = 0; gbc.gridy = 2; gbc.weightx = 0.0; gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        form.add(new JLabel("内容:"), gbc);
        gbc.gridx = 1; gbc.weightx = 1.0; gbc.weighty = 1.0; gbc.fill = GridBagConstraints.BOTH;
        form.add(promptScroll, gbc);

        JPanel box = new JPanel(new BorderLayout());
        box.add(form, BorderLayout.CENTER);
        return box;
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

    private void loadPromptIntoForm(SystemPromptConfig sp) {
        selectedPrompt = sp;
        if (sp != null) {
            nameField.setText(sp.getName());
            promptArea.setText(sp.getPrompt());
        }
        updateFormState();
    }

    private void saveFormToCurrentPrompt() {
        if (selectedPrompt != null && !selectedPrompt.isBuiltin()) {
            selectedPrompt.setName(nameField.getText().trim());
            selectedPrompt.setPrompt(promptArea.getText());
            int idx = promptList.indexOf(selectedPrompt);
            if (idx >= 0) {
                nameListModel.set(idx, selectedPrompt.getName());
            }
        }
    }

    private void addPrompt() {
        saveFormToCurrentPrompt();
        int num = promptList.size() + 1;
        String name = "提示词" + num;
        while (nameExists(name)) {
            num++;
            name = "提示词" + num;
        }
        SystemPromptConfig sp = new SystemPromptConfig(name, "");
        promptList.add(sp);
        nameListModel.addElement(name);
        nameList.setSelectedIndex(promptList.size() - 1);
        loadPromptIntoForm(sp);
    }

    private void deletePrompt() {
        int idx = nameList.getSelectedIndex();
        if (idx < 0) return;
        if (promptList.get(idx).isBuiltin()) {
            JOptionPane.showMessageDialog(dialog, "内置提示词无法删除", "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }
        promptList.remove(idx);
        nameListModel.remove(idx);
        int newIdx = Math.min(idx, promptList.size() - 1);
        nameList.setSelectedIndex(newIdx);
        if (newIdx >= 0) {
            loadPromptIntoForm(promptList.get(newIdx));
        } else {
            selectedPrompt = null;
            nameField.setText("");
            promptArea.setText("");
            updateFormState();
        }
    }

    private void updateFormState() {
        boolean enabled = selectedPrompt != null;
        boolean isBuiltin = enabled && selectedPrompt.isBuiltin();
        nameField.setEnabled(enabled && !isBuiltin);
        promptArea.setEnabled(enabled && !isBuiltin);
    }

    private boolean nameExists(String name) {
        for (SystemPromptConfig sp : promptList) {
            if (sp.getName().equals(name)) return true;
        }
        return false;
    }

    private void saveConfig() {
        saveFormToCurrentPrompt();
        for (int i = 0; i < promptList.size(); i++) {
            for (int j = i + 1; j < promptList.size(); j++) {
                if (promptList.get(i).getName().equals(promptList.get(j).getName())) {
                    JOptionPane.showMessageDialog(dialog, "名称不能重复: " + promptList.get(i).getName(), "错误", JOptionPane.ERROR_MESSAGE);
                    return;
                }
            }
        }
        for (SystemPromptConfig sp : promptList) {
            if (sp.isBuiltin()) continue;
            if (sp.getName().isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "提示词名称不能为空", "配置不完整", JOptionPane.WARNING_MESSAGE);
                return;
            }
        }

        config.getSystemPrompts().clear();
        config.getSystemPrompts().addAll(promptList);
        try {
            config.save();
            saved = true;
            dialog.dispose();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(dialog, "保存失败: " + ex.getMessage(), "错误", JOptionPane.ERROR_MESSAGE);
        }
    }
}
