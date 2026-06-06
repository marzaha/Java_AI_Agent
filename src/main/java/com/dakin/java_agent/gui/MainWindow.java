package com.dakin.java_agent.gui;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.imageio.ImageIO;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.ListSelectionEvent;
import javax.swing.filechooser.FileNameExtensionFilter;

import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.embed.swing.JFXPanel;
import javafx.scene.Scene;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import netscape.javascript.JSObject;

import com.dakin.java_agent.agent.Agent;
import com.dakin.java_agent.agent.StreamingCallback;
import com.dakin.java_agent.chat.ChatMessage;
import com.dakin.java_agent.config.Config;
import com.dakin.java_agent.config.ModelConfig;
import com.dakin.java_agent.config.SystemPromptConfig;
import com.dakin.java_agent.mcp.McpClientManager;
import com.dakin.java_agent.model.Message;
import com.dakin.java_agent.model.MessageRole;
import com.dakin.java_agent.model.Session;
import com.dakin.java_agent.model.SessionStorage;
import com.dakin.java_agent.model.ToolCallInfo;

/**
 * 主窗口界面（Swing + JFXPanel），提供类似 ChatGPT 的会话交互体验。
 * 左侧为会话列表，右侧为聊天记录和输入框。聊天区域使。JFXPanel 嵌入 WebView。
 */
public class MainWindow {

    private final Agent agent;
    private Config config;
    private final List<Session> sessions;
    private Session currentSession;
    private JFrame mainFrame;

    private JList<String> sessionListView;
    private DefaultListModel<String> sessionListModel;
    private JFXPanel chatJfxPanel;
    private WebEngine chatEngine;
    private JTextArea inputField;
    private JButton sendButton;
    private JButton imageButton;
    private JComboBox<String> modelCombo;
    private JComboBox<String> systemPromptCombo;
    private JLabel statusLabel;
    private McpClientManager mcpClientManager;
    private JSplitPane splitPane;
    private JButton dividerBtn;
    private JPanel leftExpanded;
    private boolean leftCollapsed = false;
    private static final int LEFT_EXPANDED_WIDTH = 220;

    private volatile boolean isWaiting = false;
    private boolean suppressSessionSelection = false;
    private final StringBuilder streamingContent = new StringBuilder();
    private Message currentStreamingMessage = null;
    private final List<Extension> mdExtensions = List.of(TablesExtension.create());
    private final Parser mdParser = Parser.builder().extensions(mdExtensions).build();
    private final HtmlRenderer mdRenderer = HtmlRenderer.builder().extensions(mdExtensions).build();

    private final List<File> pendingImages = new ArrayList<>();
    private JPanel imagePreviewPanel;
    private final Set<Integer> expandedReasoningIndices = new HashSet<>();
    private final Set<String> expandedToolCallKeys = new HashSet<>();
    private final javax.swing.Timer refreshTimer = new javax.swing.Timer(30, e -> {
        if (currentStreamingMessage != null) {
            updateStreamingChat();
        }
    });

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss");

    public MainWindow() {
        agent = new Agent();
        config = Config.load();
        sessions = new ArrayList<>();

        mcpClientManager = new McpClientManager();
        agent.setMcpClientManager(mcpClientManager);
    }

    /**
     * 初始。MCP 连接（应在后台线程调用，避免阻塞 UI）。
     */
    public void initializeMcp() {
        mcpClientManager.connectAll(config.getMcpServers());
        SwingUtilities.invokeLater(this::updateStatusLabel);
    }

    /**
     * 在指定的 JFrame 上显示主窗口。
     */
    public void show(JFrame frame) {
        this.mainFrame = frame;
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (mcpClientManager != null) {
                    mcpClientManager.disconnectAll();
                }
                System.exit(0);
            }
        });

        // 菜单。
        frame.setJMenuBar(createMenuBar());

        // 左侧会话。
        buildLeftPanel();

        // 右侧聊天区域
        JPanel rightPanel = buildRightPanel();

        // 分隔面板
        splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftExpanded, rightPanel);
        splitPane.setDividerLocation(LEFT_EXPANDED_WIDTH);
        splitPane.setResizeWeight(0.0);

        // 分隔线切换按。
        dividerBtn = new JButton("\u00AB");
        dividerBtn.setFont(dividerBtn.getFont().deriveFont(12f));
        dividerBtn.setMargin(new Insets(0, 4, 0, 4));
        dividerBtn.setFocusable(false);
        dividerBtn.setOpaque(false);
        dividerBtn.setContentAreaFilled(false);
        dividerBtn.setBorderPainted(false);
        dividerBtn.setVisible(false);
        dividerBtn.addActionListener(e -> toggleLeftPanel());

        // 叠加层：将切换按钮放在分隔线。
        JLayeredPane centerPane = new JLayeredPane();
        centerPane.setLayout(null);
        splitPane.setBounds(0, 0, 1000, 700);
        centerPane.add(splitPane, JLayeredPane.DEFAULT_LAYER);
        centerPane.add(dividerBtn, JLayeredPane.PALETTE_LAYER);

        centerPane.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                splitPane.setBounds(0, 0, centerPane.getWidth(), centerPane.getHeight());
                syncDividerBtnPosition();
            }
        });

        splitPane.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, e -> syncDividerBtnPosition());

        // 鼠标悬停显示/隐藏切换按钮
        centerPane.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int divLoc = splitPane.getDividerLocation();
                boolean nearDivider = Math.abs(e.getX() - divLoc) < 30;
                dividerBtn.setVisible(nearDivider || leftCollapsed);
            }
        });

        frame.setLayout(new BorderLayout());
        frame.add(centerPane, BorderLayout.CENTER);
        frame.setSize(1000, 700);
        frame.setLocationRelativeTo(null);

        frame.setVisible(true);

        SwingUtilities.invokeLater(() -> {
            splitPane.setDividerLocation(LEFT_EXPANDED_WIDTH);
            syncDividerBtnPosition();
        });

        updateStatusLabel();
        refreshModelCombo();
        loadHistorySessions();
        createNewSession();
    }

    private void syncDividerBtnPosition() {
        if (dividerBtn == null || splitPane == null) return;
        int divLoc = splitPane.getDividerLocation();
        dividerBtn.setBounds(divLoc - 14, splitPane.getHeight() / 2 - 14, 28, 28);
        dividerBtn.repaint();
    }

    /**
     * 创建顶部菜单栏。
     */
    private JMenuBar createMenuBar() {
        JMenuBar menuBar = new JMenuBar();

        JMenu fileMenu = new JMenu("文件");
        JMenuItem newSessionItem = new JMenuItem("新建会话");
        newSessionItem.addActionListener(e -> createNewSession());
        JMenuItem exitItem = new JMenuItem("退出");
        exitItem.addActionListener(e -> System.exit(0));
        fileMenu.add(newSessionItem);
        fileMenu.addSeparator();
        fileMenu.add(exitItem);

        JMenu configMenu = new JMenu("管理");
        JMenuItem modelConfigItem = new JMenuItem("模型");
        modelConfigItem.addActionListener(e -> showConfigDialog());
        JMenuItem mcpConfigItem = new JMenuItem("MCP");
        mcpConfigItem.addActionListener(e -> showMcpConfigDialog());
        JMenuItem spConfigItem = new JMenuItem("系统提示词");
        spConfigItem.addActionListener(e -> showSystemPromptDialog());
        configMenu.add(modelConfigItem);
        configMenu.addSeparator();
        configMenu.add(mcpConfigItem);
        configMenu.addSeparator();
        configMenu.add(spConfigItem);

        menuBar.add(fileMenu);
        menuBar.add(configMenu);
        return menuBar;
    }

    /**
     * 构建左侧会话栏。
     */
    private void buildLeftPanel() {
        sessionListModel = new DefaultListModel<>();
        sessionListView = new JList<>(sessionListModel);
        sessionListView.setCellRenderer(new SessionCellRenderer());
        sessionListView.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        sessionListView.addListSelectionListener(this::onSessionSelectionChanged);
        // 右键菜单
        sessionListView.setComponentPopupMenu(createSessionContextMenu());

        // ── 模型选择 ──
        JLabel modelLabel = new JLabel("模型");
        modelLabel.setFont(new Font("Monospaced", Font.PLAIN, 11));
        modelLabel.setForeground(Color.GRAY);
        modelCombo = new JComboBox<>();
        modelCombo.addActionListener(e -> {
            String selected = (String) modelCombo.getSelectedItem();
            if (selected != null) {
                config.setActiveModel(selected);
                try {
                    config.save();
                } catch (Exception ex) {
                }
                updateStatusLabel();
            }
        });

        JPanel modelBox = new JPanel();
        modelBox.setLayout(new BoxLayout(modelBox, BoxLayout.Y_AXIS));
        modelBox.add(modelLabel);
        modelBox.add(modelCombo);

        // ── 系统提示词选择 ──
        JLabel promptLabel = new JLabel("系统提示词");
        promptLabel.setFont(new Font("Monospaced", Font.PLAIN, 11));
        promptLabel.setForeground(Color.GRAY);
        systemPromptCombo = new JComboBox<>();
        refreshSystemPromptCombo();
        systemPromptCombo.addActionListener(e -> {
            String selected = (String) systemPromptCombo.getSelectedItem();
            if (selected == null || currentSession == null) return;
            if ("无".equals(selected)) {
                currentSession.setSystemPrompt(null);
            } else {
                for (SystemPromptConfig sp : config.getSystemPrompts()) {
                    if (sp.getName().equals(selected)) {
                        currentSession.setSystemPrompt(sp.getPrompt());
                        break;
                    }
                }
            }
        });

        JPanel promptBox = new JPanel();
        promptBox.setLayout(new BoxLayout(promptBox, BoxLayout.Y_AXIS));
        promptBox.add(promptLabel);
        promptBox.add(systemPromptCombo);

        // ── 新建会话 ──
        JButton newSessionBtn = new JButton("+ 新建会话");
        newSessionBtn.setFocusable(false);
        newSessionBtn.addActionListener(e -> createNewSession());
        newSessionBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, newSessionBtn.getPreferredSize().height));

        // ── 会话记录标题 ──
        JLabel title = new JLabel("会话记录");
        title.setFont(new Font("Monospaced", Font.PLAIN, 12));
        title.setForeground(Color.GRAY);
        title.setBorder(new EmptyBorder(4, 6, 4, 6));

        JPanel topBar = new JPanel();
        topBar.setLayout(new BoxLayout(topBar, BoxLayout.Y_AXIS));
        topBar.setBorder(new EmptyBorder(6, 6, 4, 6));
        topBar.add(modelBox);
        topBar.add(Box.createVerticalStrut(2));
        topBar.add(promptBox);
        topBar.add(Box.createVerticalStrut(4));
        topBar.add(new JSeparator());
        topBar.add(Box.createVerticalStrut(2));
        topBar.add(newSessionBtn);
        topBar.add(Box.createVerticalStrut(2));
        topBar.add(new JSeparator());
        topBar.add(Box.createVerticalStrut(2));
        topBar.add(title);

        JScrollPane sessionScroll = new JScrollPane(sessionListView);

        leftExpanded = new JPanel(new BorderLayout());
        leftExpanded.add(topBar, BorderLayout.NORTH);
        leftExpanded.add(sessionScroll, BorderLayout.CENTER);
        leftExpanded.setPreferredSize(new Dimension(LEFT_EXPANDED_WIDTH, 0));
    }

    private void onSessionSelectionChanged(ListSelectionEvent e) {
        if (suppressSessionSelection || e.getValueIsAdjusting()) return;
        int idx = sessionListView.getSelectedIndex();
        if (idx >= 0 && idx < sessions.size()) {
            switchSession(idx);
        }
    }

    private JPopupMenu createSessionContextMenu() {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem deleteItem = new JMenuItem("删除");
        deleteItem.addActionListener(ev -> {
            int idx = sessionListView.getSelectedIndex();
            if (idx >= 0) {
                deleteSession(idx);
            }
        });
        menu.add(deleteItem);
        return menu;
    }

    /**
     * 切换左侧会话栏展开/收起。
     */
    private void toggleLeftPanel() {
        leftCollapsed = !leftCollapsed;
        leftExpanded.setVisible(!leftCollapsed);
        if (leftCollapsed) {
            splitPane.setDividerLocation(0);
        } else {
            splitPane.setDividerLocation(LEFT_EXPANDED_WIDTH);
        }
        if (dividerBtn != null) {
            dividerBtn.setText(leftCollapsed ? "\u00BB" : "\u00AB");
        }
    }

    /**
     * 创建右侧聊天面板。
     */
    private JPanel buildRightPanel() {
        // 聊天 WebView（嵌。JFXPanel。
        chatJfxPanel = new JFXPanel();
        Platform.runLater(() -> {
            WebView webView = new WebView();
            chatEngine = webView.getEngine();
            chatEngine.setJavaScriptEnabled(true);
            chatEngine.setUserStyleSheetLocation(null);

            // 注册 JS 桥接
            JSBridge bridge = new JSBridge();
            chatEngine.getLoadWorker().stateProperty().addListener((obs, oldState, newState) -> {
                if (newState == Worker.State.SUCCEEDED) {
                    JSObject win = (JSObject) chatEngine.executeScript("window");
                    win.setMember("bridge", bridge);
                }
            });

            Scene scene = new Scene(webView);
            chatJfxPanel.setScene(scene);
        });

        // 输入。
        inputField = new JTextArea(3, 0);
        inputField.setFont(new Font("Monospaced", Font.PLAIN, 14));
        inputField.setLineWrap(true);
        inputField.setWrapStyleWord(true);
        JScrollPane inputScroll = new JScrollPane(inputField);
        inputField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    if (e.isShiftDown()) {
                        inputField.insert("\n", inputField.getCaretPosition());
                        e.consume();
                    } else if (!isWaiting && (!inputField.getText().trim().isEmpty() || !pendingImages.isEmpty())) {
                        sendMessage();
                        e.consume();
                    }
                }
                if ((e.isControlDown() || e.isMetaDown()) && e.getKeyCode() == KeyEvent.VK_V) {
                    if (pasteImageFromClipboard()) {
                        e.consume();
                    }
                }
            }
        });

        inputField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                updateSendButton();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                updateSendButton();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                updateSendButton();
            }

            private void updateSendButton() {
                if (!isWaiting) {
                    sendButton.setEnabled(!inputField.getText().trim().isEmpty() || !pendingImages.isEmpty());
                }
            }
        });

        // 发送按。
        sendButton = new JButton("发送");
        sendButton.setEnabled(false);
        sendButton.addActionListener(e -> {
            if (isWaiting) {
                agent.cancel();
                currentStreamingMessage = null;
                streamingContent.setLength(0);
                refreshTimer.stop();
                resetSendButton();
            } else if (!inputField.getText().trim().isEmpty() || !pendingImages.isEmpty()) {
                sendMessage();
            }
        });

        // 图片按钮
        imageButton = new JButton("\uD83D\uDCC1");
        imageButton.setToolTipText("选择图片");
        imageButton.setFocusable(false);
        imageButton.addActionListener(e -> chooseImages());

        // 状态标。
        statusLabel = new JLabel("当前模型: (未设置)");
        statusLabel.setFont(new Font("Monospaced", Font.PLAIN, 14));
        statusLabel.setForeground(Color.DARK_GRAY);
        statusLabel.setBorder(new EmptyBorder(5, 10, 0, 10));

        // 图片预览面板
        imagePreviewPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        imagePreviewPanel.setVisible(false);

        // 输入。
        JPanel inputRow = new JPanel(new BorderLayout(5, 0));
        inputRow.setBorder(new EmptyBorder(10, 10, 10, 10));
        inputRow.add(imageButton, BorderLayout.WEST);
        inputRow.add(inputScroll, BorderLayout.CENTER);
        inputRow.add(sendButton, BorderLayout.EAST);

        // 输入包装
        JPanel inputWrapper = new JPanel(new BorderLayout());
        inputWrapper.add(imagePreviewPanel, BorderLayout.NORTH);
        inputWrapper.add(inputRow, BorderLayout.CENTER);

        // 底部面板
        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.add(statusLabel, BorderLayout.NORTH);
        bottomPanel.add(inputWrapper, BorderLayout.CENTER);

        // 右侧整体
        JPanel rightPanel = new JPanel(new BorderLayout());
        rightPanel.add(chatJfxPanel, BorderLayout.CENTER);
        rightPanel.add(bottomPanel, BorderLayout.SOUTH);

        return rightPanel;
    }

    /**
     * 刷新系统提示词下拉列表选项。
     */
    private void refreshSystemPromptCombo() {
        if (systemPromptCombo == null) return;
        String current = (String) systemPromptCombo.getSelectedItem();
        systemPromptCombo.removeAllItems();
        systemPromptCombo.addItem("无");
        for (SystemPromptConfig sp : config.getSystemPrompts()) {
            systemPromptCombo.addItem(sp.getName());
        }
        if (current != null) {
            systemPromptCombo.setSelectedItem(current);
        } else {
            systemPromptCombo.setSelectedItem("无");
        }
    }

    /**
     * 根据当前会话状态更新系统提示词选择器。
     */
    private void updateSystemPromptComboState() {
        if (systemPromptCombo == null || currentSession == null) return;
        boolean hasUserMsg = currentSession.getMessages().stream()
                .anyMatch(m -> m.getRole() == MessageRole.USER);
        systemPromptCombo.setEnabled(!hasUserMsg);

        String sp = currentSession.getSystemPrompt();
        if (sp != null && !sp.isEmpty()) {
            for (SystemPromptConfig spc : config.getSystemPrompts()) {
                if (spc.getPrompt().equals(sp)) {
                    systemPromptCombo.setSelectedItem(spc.getName());
                    return;
                }
            }
            systemPromptCombo.setSelectedItem("无");
        } else {
            systemPromptCombo.setSelectedItem("无");
        }
    }

    /**
     * 获取内置默认提示词内容。
     */
    private String getBuiltinPromptContent() {
        for (SystemPromptConfig sp : config.getSystemPrompts()) {
            if (sp.isBuiltin()) return sp.getPrompt();
        }
        return "";
    }

    /**
     * 从磁盘加载所有历史会话。
     */
    private void loadHistorySessions() {
        List<Session> history = SessionStorage.loadAll();
        for (Session s : history) {
            sessions.add(s);
            sessionListModel.addElement(s.getName());
        }
    }

    /**
     * 创建新会话。
     */
    private void createNewSession() {
        if (currentSession != null && !hasUserOrAgentMessage(currentSession)) {
            JOptionPane.showMessageDialog(mainFrame, "已经是新会话", "提示", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        currentSession = new Session("新会话");
        sessionListView.clearSelection();
        refreshChat();
        if (systemPromptCombo != null) {
            systemPromptCombo.setSelectedItem("默认助手");
            systemPromptCombo.setEnabled(true);
        }
        currentSession.setSystemPrompt(getBuiltinPromptContent());

        appendSystemMessage("欢迎使用 JavaAgent!").setSendToLlm(false);
        appendSystemMessage("Type your request at the bottom and click Send to start.").setSendToLlm(false);
    }

    private boolean hasUserOrAgentMessage(Session session) {
        for (Message msg : session.getMessages()) {
            if (msg.getRole() == MessageRole.USER || msg.getRole() == MessageRole.AGENT) {
                return true;
            }
        }
        return false;
    }

    private boolean nameExists(String name) {
        for (Session s : sessions) {
            if (s.getName().equals(name)) return true;
        }
        return false;
    }

    private void maybeGenerateSessionName() {
        if (currentSession == null) return;
        String currentName = currentSession.getName();
        if (!currentName.startsWith("新会话")) return;

        String userInput = null;
        String agentReply = null;
        for (Message msg : currentSession.getMessages()) {
            if (msg.getRole() == MessageRole.USER && userInput == null) userInput = msg.getContent();
            if (msg.getRole() == MessageRole.AGENT && agentReply == null) agentReply = msg.getContent();
        }
        if (userInput == null || agentReply == null) return;

        ModelConfig modelConfig = config.getActiveModelConfig();
        if (modelConfig == null) return;

        String truncatedUser = userInput.length() > 200 ? userInput.substring(0, 200) : userInput;
        String truncatedAgent = agentReply.length() > 200 ? agentReply.substring(0, 200) : agentReply;

        agent.generateTitle(truncatedUser, truncatedAgent, modelConfig, title -> {
            if (title == null || title.isEmpty()) return;
            String newName = title.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
            if (newName.isEmpty()) return;
            if (nameExists(newName)) {
                newName = newName + " " + (System.currentTimeMillis() % 10000);
            }
            int idx = sessions.indexOf(currentSession);
            if (idx >= 0) {
                currentSession.setName(newName);
                final String finalName = newName;
                final int finalIdx = idx;
                SwingUtilities.invokeLater(() -> {
                    sessionListModel.set(finalIdx, finalName);
                    SessionStorage.save(currentSession);
                });
            }
        });
    }

    private void switchSession(int index) {
        currentSession = sessions.get(index);
        refreshChat();
        updateSystemPromptComboState();
    }

    /**
     * 刷新 WebView 聊天显示。
     */
    private void refreshChat() {
        StringBuilder html = new StringBuilder("""
                <!DOCTYPE html><html><head><meta charset="UTF-8"><style>
                body {
                  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', 'Microsoft YaHei', sans-serif;
                  font-size: 15px; margin: 12px; line-height: 1.65; color: #1a1a1a;
                }
                h1 { font-size: 1.4em; font-weight: 700; margin: 16px 0 8px; border-bottom: 1px solid #e8e8e8; padding-bottom: 6px; }
                h2 { font-size: 1.25em; font-weight: 700; margin: 14px 0 6px; }
                h3 { font-size: 1.1em; font-weight: 700; margin: 12px 0 6px; }
                h4 { font-size: 1.05em; font-weight: 700; margin: 10px 0 4px; }
                p { margin: 6px 0; }
                ul, ol { margin: 6px 0; padding-left: 24px; }
                li { margin: 3px 0; }
                a { color: #0969da; text-decoration: none; }
                a:hover { text-decoration: underline; }
                pre {
                  font-family: 'Cascadia Code', 'JetBrains Mono', 'Fira Code', 'Consolas', monospace;
                  font-size: 13px; background: #f6f8fa; padding: 12px; border-radius: 6px;
                  margin: 8px 0; overflow-x: auto; line-height: 1.5;
                }
                code {
                  font-family: 'Cascadia Code', 'JetBrains Mono', 'Fira Code', 'Consolas', monospace;
                  font-size: 0.9em; background: #f0f0f0; padding: 2px 6px; border-radius: 4px;
                }
                pre code { background: none; padding: 0; border-radius: 0; font-size: inherit; }
                blockquote {
                  border-left: 4px solid #d0d7de; margin: 8px 0; padding: 4px 16px;
                  color: #57606a; background: #f8f9fa; border-radius: 0 4px 4px 0;
                }
                table { border-collapse: collapse; margin: 8px 0; width: 100%; }
                th, td { border: 1px solid #d0d7de; padding: 8px 12px; text-align: left; }
                th { background: #f6f8fa; font-weight: 600; }
                tr:nth-child(even) { background: #fafbfc; }
                hr { border: none; border-top: 1px solid #d0d7de; margin: 16px 0; }
                strong { font-weight: 600; }
                img.emoji { height: 1.2em; width: 1.2em; margin: 0 0.05em 0 0.1em; vertical-align: -0.2em; }
                .reasoning-link, .tool-link { cursor: pointer; text-decoration: none; }
                .reasoning-link:hover { text-decoration: underline; }
                .tool-link:hover { text-decoration: underline; }
                #scroll-btn { position:fixed; right:16px; bottom:16px; width:36px; height:36px;
                  background:#4caf50; color:#fff; border-radius:50%; display:none;
                  align-items:center; justify-content:center; cursor:pointer;
                  font-size:18px; box-shadow:0 2px 8px rgba(0,0,0,.2); z-index:99; }
                #scroll-btn:hover { background:#388e3c; }
                </style></head><body>
                <div id="scroll-btn" onclick="scrollToBottom()">&#9660;</div>""");
        List<Message> msgs = currentSession != null ? currentSession.getMessages() : List.of();
        for (int i = 0; i < msgs.size(); i++) {
            Message msg = msgs.get(i);
            String time = msg.getTime() != null ? msg.getTime() : LocalDateTime.now().format(TIME_FORMATTER);
            html.append(buildMessageHtml(msg, time, i));
        }
        html.append("""
                <script>
                var scrollPinned=true,scrollDebounce=0;
                function scrollToBottom(){ window.scrollTo({top:document.body.scrollHeight,behavior:'instant'}); scrollPinned=true; document.getElementById('scroll-btn').style.display='none'; }
                window.addEventListener('scroll',function(){var atBottom=(window.innerHeight+window.scrollY)>=document.body.scrollHeight-30;if(atBottom&&Date.now()-scrollDebounce>300){scrollPinned=true;document.getElementById('scroll-btn').style.display='none';}else if(!atBottom){scrollPinned=false;scrollDebounce=Date.now();document.getElementById('scroll-btn').style.display='flex';}},{passive:true});
                document.addEventListener('wheel',function(e){if(Math.abs(e.deltaY)>Math.abs(e.deltaX)){e.preventDefault();window.scrollBy({top:e.deltaY*2,behavior:'smooth'})}},{passive:false});
                scrollToBottom();
                </script></body></html>""");
        Platform.runLater(() -> chatEngine.loadContent(html.toString()));
    }

    /**
     * 流式输出时增量更新最后一条消息，保持滚动状态。
     */
    private void updateStreamingChat() {
        if (currentStreamingMessage == null) return;
        List<Message> msgs = currentSession.getMessages();
        int idx = msgs.indexOf(currentStreamingMessage);
        if (idx < 0) return;
        String time = currentStreamingMessage.getTime() != null
                ? currentStreamingMessage.getTime()
                : LocalDateTime.now().format(TIME_FORMATTER);
        String html = buildAgentMessageHtml(currentStreamingMessage, time, idx);
        String escaped = escapeForJs(html);
        Platform.runLater(() -> {
            Boolean pinned = (Boolean) chatEngine.executeScript("scrollPinned");
            if (pinned != null && pinned) {
                chatEngine.executeScript(
                        "document.getElementById('streaming-msg').outerHTML='" + escaped + "';" +
                                "window.scrollTo(0,document.body.scrollHeight);");
            } else {
                chatEngine.executeScript(
                        "document.getElementById('streaming-msg').outerHTML='" + escaped + "';");
            }
        });
    }

    private static String escapeForJs(String s) {
        return s.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }

    /**
     * 发送用户消息。
     */
    private void sendMessage() {
        String input = inputField.getText().trim();
        if (input.isEmpty() && pendingImages.isEmpty()) return;

        inputField.setText("");
        inputField.setEnabled(false);
        sendButton.setText("中止");
        sendButton.setEnabled(true);
        isWaiting = true;

        String time = LocalDateTime.now().format(TIME_FORMATTER);

        List<String> imagePaths = new ArrayList<>();
        for (File img : pendingImages) {
            String stored = copyImageToStorage(img);
            if (stored != null) imagePaths.add(stored);
        }
        pendingImages.clear();
        refreshImagePreview();

        if (currentSession.getFileId() == null) {
            sessions.add(0, currentSession);
            sessionListModel.add(0, currentSession.getName());
            sessionListView.setSelectedIndex(0);
        }

        Message userMsg = new Message(MessageRole.USER, input, time, imagePaths);
        currentSession.addMessage(userMsg);
        refreshChat();
        SessionStorage.save(currentSession);

        ModelConfig modelConfig = config.getActiveModelConfig();
        List<ChatMessage> chatHistory = new ArrayList<>();
        if (currentSession.getSystemPrompt() != null && !currentSession.getSystemPrompt().isEmpty()) {
            chatHistory.add(new ChatMessage("system", currentSession.getSystemPrompt()));
        }
        currentSession.getMessages().stream()
                .filter(Message::isSendToLlm)
                .map(m -> {
                    ChatMessage cm = new ChatMessage(toApiRole(m.getRole()), m.getContent());
                    cm.setReasoningContent(m.getReasoningContent());
                    cm.setImagePaths(m.getImagePaths());
                    return cm;
                })
                .forEach(chatHistory::add);

        agent.process(input, imagePaths, chatHistory, modelConfig, new StreamingCallback() {
            private final String respTime = LocalDateTime.now().format(TIME_FORMATTER);
            private final StringBuilder reasoningBuilder = new StringBuilder();
            private boolean first = true;
            private boolean reasoningAutoExpanded = false;
            private boolean contentStarted = false;

            @Override
            public void onChunk(String chunk) {
                SwingUtilities.invokeLater(() -> {
                    first = false;
                    contentStarted = true;
                    streamingContent.append(chunk);
                    if (currentStreamingMessage == null) {
                        currentStreamingMessage = new Message(MessageRole.AGENT, streamingContent.toString(), respTime);
                        if (reasoningBuilder.length() > 0) {
                            currentStreamingMessage.setReasoningContent(reasoningBuilder.toString());
                        }
                        currentSession.addMessage(currentStreamingMessage);
                        refreshChat();
                        refreshTimer.start();
                    } else {
                        if (reasoningAutoExpanded) {
                            int idx = currentSession.getMessages().indexOf(currentStreamingMessage);
                            if (idx >= 0) expandedReasoningIndices.remove(idx);
                            reasoningAutoExpanded = false;
                        }
                        currentStreamingMessage.setContent(streamingContent.toString());
                    }
                });
            }

            @Override
            public void onReasoningContent(String content) {
                SwingUtilities.invokeLater(() -> {
                    first = false;
                    reasoningBuilder.append(content);
                    if (currentStreamingMessage == null) {
                        currentStreamingMessage = new Message(MessageRole.AGENT, "", respTime);
                        currentStreamingMessage.setReasoningContent(reasoningBuilder.toString());
                        currentSession.addMessage(currentStreamingMessage);
                        int idx = currentSession.getMessages().size() - 1;
                        expandedReasoningIndices.add(idx);
                        reasoningAutoExpanded = true;
                        refreshChat();
                        refreshTimer.start();
                    } else if (!contentStarted && !reasoningAutoExpanded && reasoningBuilder.length() > 0) {
                        currentStreamingMessage.setReasoningContent(reasoningBuilder.toString());
                        int idx = currentSession.getMessages().indexOf(currentStreamingMessage);
                        if (idx >= 0) {
                            expandedReasoningIndices.add(idx);
                            reasoningAutoExpanded = true;
                        }
                    } else {
                        currentStreamingMessage.setReasoningContent(reasoningBuilder.toString());
                    }
                });
            }

            @Override
            public void onToolCall(String toolName, String args, String result, boolean isError) {
                SwingUtilities.invokeLater(() -> {
                    if (currentStreamingMessage == null) {
                        currentStreamingMessage = new Message(MessageRole.AGENT, "", respTime);
                        currentSession.addMessage(currentStreamingMessage);
                    }
                    currentStreamingMessage.getToolCalls().add(
                            new ToolCallInfo(toolName, args, result, isError));
                    refreshChat();
                });
            }

            @Override
            public boolean onToolApprovalRequired(String toolName, Map<String, Object> args) {
                try {
                    AtomicBoolean approved = new AtomicBoolean(false);
                    java.util.concurrent.FutureTask<Void> task = new java.util.concurrent.FutureTask<>(() -> {
                        StringBuilder argsStr = new StringBuilder();
                        if (args != null) {
                            for (Map.Entry<String, Object> e : args.entrySet()) {
                                String val = String.valueOf(e.getValue());
                                if (val.length() > 200) val = val.substring(0, 200) + "...";
                                argsStr.append("  ").append(e.getKey()).append(": ").append(val).append("\n");
                            }
                        }
                        String message = "工具 \"" + toolName + "\" 请求执行，是否允许？\n\n参数:\n" + argsStr;
                        int result = JOptionPane.showConfirmDialog(mainFrame, message,
                                "工具执行审批 - " + toolName,
                                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                        approved.set(result == JOptionPane.YES_OPTION);
                    }, (Void) null);
                    SwingUtilities.invokeLater(task);
                    task.get();
                    return approved.get();
                } catch (Exception e) {
                    return false;
                }
            }

            @Override
            public void onComplete() {
                SwingUtilities.invokeLater(() -> {
                    refreshTimer.stop();
                    if (first && currentStreamingMessage == null) {
                        Message emptyMsg = new Message(MessageRole.AGENT,
                                "（API 未返回有效内容，请检查协议和模型配置是否正确。", respTime);
                        currentSession.addMessage(emptyMsg);
                        refreshChat();
                    }
                    if (currentStreamingMessage != null) {
                        if (reasoningBuilder.length() > 0) {
                            currentStreamingMessage.setReasoningContent(reasoningBuilder.toString());
                        }
                        updateStreamingChat();
                        Platform.runLater(() ->
                                chatEngine.executeScript(
                                        "var el=document.getElementById('streaming-msg');if(el)el.removeAttribute('id');"));
                    }
                    currentStreamingMessage = null;
                    streamingContent.setLength(0);
                    reasoningBuilder.setLength(0);
                    reasoningAutoExpanded = false;
                    contentStarted = false;
                    SessionStorage.save(currentSession);
                    resetSendButton();
                    maybeGenerateSessionName();
                });
            }

            @Override
            public void onError(String error) {
                SwingUtilities.invokeLater(() -> {
                    refreshTimer.stop();
                    Message errMsg = new Message(MessageRole.AGENT, error, respTime);
                    currentSession.addMessage(errMsg);
                    refreshChat();
                    currentStreamingMessage = null;
                    streamingContent.setLength(0);
                    reasoningBuilder.setLength(0);
                    reasoningAutoExpanded = false;
                    contentStarted = false;
                    SessionStorage.save(currentSession);
                    resetSendButton();
                });
            }
        });
    }

    /**
     * 构建单条消息。HTML 片段。
     */
    private String buildMessageHtml(Message msg, String timeStr, int index) {
        return switch (msg.getRole()) {
            case USER -> buildUserMessageHtml(msg, timeStr);
            case AGENT -> buildAgentMessageHtml(msg, timeStr, index);
            case SYSTEM -> "<div style='margin-bottom:4px; text-align:center;'>"
                    + "<span style='color:gray;font-size:11px;background:#fafafa;padding:3px 10px;border-radius:12px;'>"
                    + EmojiUtils.replaceEmojiInText(escapeHtml(msg.getContent())) + "</span></div>";
        };
    }

    private String buildUserMessageHtml(Message msg, String timeStr) {
        StringBuilder html = new StringBuilder();
        html.append("<div style='margin-bottom:4px; background:#e8f4fd; padding:6px; border-radius:6px; border-left:4px solid #2196f3;'>");
        html.append("<div style='color:rgb(0,100,200);font-size:13px;font-weight:600;margin-bottom:2px;'>[")
                .append(timeStr).append("] User</div>");
        html.append("<div style='color:#333;font-size:15px;'>").append(EmojiUtils.replaceEmojiInText(escapeHtml(msg.getContent()))).append("</div>");
        if (msg.getImagePaths() != null && !msg.getImagePaths().isEmpty()) {
            html.append("<div style='margin-top:4px;'>");
            for (String imgPath : msg.getImagePaths()) {
                String url = pathToFileUrl(imgPath);
                html.append("<a href='#' onclick='bridge.onFileLink(\"").append(escapeHtml(url)).append("\")'>")
                        .append("<img src='").append(url)
                        .append("' width='80' height='80' style='object-fit:cover;border-radius:4px;margin-right:4px;'></a>");
            }
            html.append("</div>");
        }
        html.append("</div>");
        return html.toString();
    }

    private String buildAgentMessageHtml(Message msg, String timeStr, int index) {
        StringBuilder agentHtml = new StringBuilder();
        boolean isStreaming = msg == currentStreamingMessage;
        agentHtml.append("<div ").append(isStreaming ? "id=\"streaming-msg\" " : "")
                .append("style='margin-bottom:4px; background:#f5f5f5; padding:6px; border-radius:6px; border-left:4px solid #4caf50;'>");
        agentHtml.append("<div style='color:rgb(0,150,0);font-size:13px;font-weight:600;margin-bottom:2px;'>[")
                .append(timeStr).append("] Agent</div>");

        if (msg.getReasoningContent() != null && !msg.getReasoningContent().isEmpty()) {
            boolean expanded = expandedReasoningIndices.contains(index);
            agentHtml.append("<div style='margin-top:2px; margin-bottom:6px;'>");
            String arrow = expanded ? "\u25BC" : "\u25B6";
            agentHtml.append("<span class='reasoning-link' onclick='bridge.onToggleReasoning(")
                    .append(index).append(")' style='font-size:12px; color:#b0a000;'>思考过无").append(arrow).append("</span>");
            if (expanded) {
                agentHtml.append("<div style='margin-top:2px; background:#fffef2; padding:4px 8px; border-left:3px solid #ffc107; font-size:12px; color:#888; border-radius:4px;'>");
                agentHtml.append(EmojiUtils.replaceEmojiInText(escapeHtml(msg.getReasoningContent())));
                agentHtml.append("</div>");
            }
            agentHtml.append("</div>");
        }

        if (msg.getToolCalls() != null && !msg.getToolCalls().isEmpty()) {
            for (int ti = 0; ti < msg.getToolCalls().size(); ti++) {
                ToolCallInfo tc = msg.getToolCalls().get(ti);
                String key = index + "_" + ti;
                boolean expanded = expandedToolCallKeys.contains(key);
                String borderColor = tc.isError() ? "#e53935" : "#43a047";
                String bgColor = tc.isError() ? "#fff5f5" : "#f1f8e9";
                String arrow = expanded ? "\u25BC" : "\u25B6";
                agentHtml.append("<div style='margin-top:2px; margin-bottom:4px;'>");
                agentHtml.append("<span class='tool-link' onclick='bridge.onToggleTool(\"").append(key)
                        .append("\")' style='font-size:12px; color:").append(borderColor).append(";'>");
                agentHtml.append("\uD83D\uDD27 ").append(escapeHtml(tc.getToolName())).append(" ").append(arrow).append("</span>");
                if (expanded) {
                    agentHtml.append("<div style='margin-top:2px; background:").append(bgColor)
                            .append("; padding:4px 8px; border-left:3px solid ").append(borderColor)
                            .append("; font-size:12px; color:#555; border-radius:4px;'>");
                    agentHtml.append("<div style='color:#888;'>参数: <code>")
                            .append(EmojiUtils.replaceEmojiInText(escapeHtml(tc.getArgs()))).append("</code></div>");
                    agentHtml.append("<div style='margin-top:2px; white-space:pre-wrap;'>")
                            .append(EmojiUtils.replaceEmojiInText(escapeHtml(tc.getResult()))).append("</div>");
                    agentHtml.append("</div>");
                }
                agentHtml.append("</div>");
            }
        }

        String rendered = EmojiUtils.replaceEmojiInText(markdownToHtml(msg.getContent()));
        agentHtml.append("<div style='color:#333;font-size:15px;'>").append(rendered).append("</div>");
        agentHtml.append("</div>");
        return agentHtml.toString();
    }

    /**
     * 生成 file:// URL。
     */
    private String pathToFileUrl(String path) {
        return Paths.get(path).toAbsolutePath().normalize().toUri().toString();
    }

    /**
     * Markdown 。HTML。
     */
    private String markdownToHtml(String markdown) {
        if (markdown == null || markdown.isEmpty()) return "";
        return mdRenderer.render(mdParser.parse(markdown));
    }

    private String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private String escapeAttr(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * 恢复发送按钮。
     */
    private void resetSendButton() {
        isWaiting = false;
        sendButton.setText("发送");
        inputField.setEnabled(true);
        inputField.requestFocus();
        sendButton.setEnabled(!inputField.getText().trim().isEmpty());
    }

    /**
     * 追加系统消息。
     */
    private Message appendSystemMessage(String msg) {
        String time = LocalDateTime.now().format(TIME_FORMATTER);
        Message message = new Message(MessageRole.SYSTEM, msg, time);
        currentSession.addMessage(message);
        refreshChat();
        return message;
    }

    /**
     * 刷新模型下拉列表。
     */
    private void refreshModelCombo() {
        if (modelCombo == null) return;
        String current = (String) modelCombo.getSelectedItem();
        modelCombo.removeAllItems();
        for (ModelConfig mc : config.getModels()) {
            modelCombo.addItem(mc.getName());
        }
        if (current != null) {
            modelCombo.setSelectedItem(current);
        } else {
            modelCombo.setSelectedItem(config.getActiveModel());
        }
        updateStatusLabel();
    }

    /**
     * 更新状态栏。
     */
    private void updateStatusLabel() {
        if (statusLabel == null) return;
        ModelConfig active = config.getActiveModelConfig();
        StringBuilder text = new StringBuilder();
        if (active != null) {
            text.append("当前模型: ").append(active.getName()).append(" (").append(active.getProtocol()).append(")");
        } else {
            text.append("当前模型: (未设置)");
        }
        int enabledCount = (int) config.getMcpServers().stream().filter(s -> s.isEnabled()).count();
        if (enabledCount > 0) {
            int connectedCount = mcpClientManager != null ? mcpClientManager.getConnectedCount() : 0;
            text.append("  |  MCP: ").append(connectedCount).append("/").append(enabledCount);
        }
        statusLabel.setText(text.toString());
    }

    /**
     * 显示模型配置对话框。
     */
    private void showConfigDialog() {
        boolean saved = new ConfigDialog(config, mainFrame).showDialog();
        if (saved) {
            config = Config.load();
            refreshModelCombo();
            refreshSystemPromptCombo();
            updateSystemPromptComboState();
            updateStatusLabel();
        }
    }

    /**
     * 显示 MCP 配置对话框。
     */
    private void showMcpConfigDialog() {
        boolean saved = new McpConfigDialog(config, mainFrame).showDialog();
        if (saved) {
            config = Config.load();
            refreshMcpConnection();
        }
    }

    /**
     * 显示系统提示词管理对话框。
     */
    private void showSystemPromptDialog() {
        boolean saved = new SystemPromptDialog(config, mainFrame).showDialog();
        if (saved) {
            config = Config.load();
            refreshSystemPromptCombo();
            updateSystemPromptComboState();
        }
    }

    /**
     * 刷新 MCP 连接。
     */
    private void refreshMcpConnection() {
        if (mcpClientManager != null) {
            mcpClientManager.disconnectAll();
            mcpClientManager.connectAll(config.getMcpServers());
        }
        updateStatusLabel();
    }

    /**
     * 删除会话。
     */
    private void deleteSession(int index) {
        if (index < 0 || index >= sessions.size()) return;
        Session target = sessions.get(index);

        int confirm = JOptionPane.showConfirmDialog(mainFrame,
                "确定删除会话 \"" + target.getName() + "\"?",
                "删除会话", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) return;

        boolean wasCurrent = (target == currentSession);
        if (target.getFileId() != null) {
            SessionStorage.delete(target.getFileId());
        }

        suppressSessionSelection = true;
        try {
            sessions.remove(index);
            sessionListModel.remove(index);
        } finally {
            suppressSessionSelection = false;
        }

        if (wasCurrent) {
            currentSession = new Session("新会话");
            sessionListView.clearSelection();
            refreshChat();
            if (systemPromptCombo != null) {
                systemPromptCombo.setSelectedItem("默认助手");
                systemPromptCombo.setEnabled(true);
            }
            currentSession.setSystemPrompt(getBuiltinPromptContent());
            appendSystemMessage("欢迎使用 JavaAgent!").setSendToLlm(false);
            appendSystemMessage("Type your request at the bottom and click Send to start.").setSendToLlm(false);
        } else {
            int curIdx = sessions.indexOf(currentSession);
            if (curIdx >= 0) {
                suppressSessionSelection = true;
                try {
                    sessionListView.setSelectedIndex(curIdx);
                } finally {
                    suppressSessionSelection = false;
                }
            }
        }
    }

    /**
     * 选择图片文件。
     */
    private void chooseImages() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("选择图片");
        chooser.setFileFilter(new FileNameExtensionFilter("图片文件", "jpg", "jpeg", "png", "gif", "webp"));
        chooser.setMultiSelectionEnabled(true);
        int result = chooser.showOpenDialog(mainFrame);
        if (result == JFileChooser.APPROVE_OPTION) {
            for (File file : chooser.getSelectedFiles()) {
                if (!pendingImages.contains(file)) {
                    pendingImages.add(file);
                }
            }
            refreshImagePreview();
            sendButton.setEnabled(!inputField.getText().trim().isEmpty() || !pendingImages.isEmpty());
        }
    }

    /**
     * 刷新图片预览面板。
     */
    private void refreshImagePreview() {
        imagePreviewPanel.removeAll();
        if (pendingImages.isEmpty()) {
            imagePreviewPanel.setVisible(false);
        } else {
            imagePreviewPanel.setVisible(true);
            for (File file : pendingImages) {
                imagePreviewPanel.add(createThumbnailPanel(file));
            }
        }
        imagePreviewPanel.revalidate();
        imagePreviewPanel.repaint();
    }

    /**
     * 创建图片缩略图面板。
     */
    private JPanel createThumbnailPanel(File file) {
        JPanel box = new JPanel(new FlowLayout(FlowLayout.LEFT, 2, 2));
        try {
            BufferedImage bi = ImageIO.read(file);
            if (bi != null) {
                Image scaled = bi.getScaledInstance(48, 48, Image.SCALE_SMOOTH);
                JLabel imgLabel = new JLabel(new ImageIcon(scaled));
                box.add(imgLabel);
            }
        } catch (Exception e) {
        }

        JButton removeBtn = new JButton("\u00D7");
        removeBtn.setFont(removeBtn.getFont().deriveFont(Font.BOLD, 10f));
        removeBtn.setFocusable(false);
        removeBtn.setMargin(new Insets(0, 2, 0, 2));
        removeBtn.addActionListener(ev -> {
            pendingImages.remove(file);
            refreshImagePreview();
            sendButton.setEnabled(!inputField.getText().trim().isEmpty() || !pendingImages.isEmpty());
        });
        box.add(removeBtn);
        return box;
    }

    /**
     */
    private String copyImageToStorage(File source) {
        try {
            Path dir = Paths.get(System.getProperty("user.dir"), ".javaagent", "images");
            Files.createDirectories(dir);
            String name = source.getName().toLowerCase();
            int dot = name.lastIndexOf('.');
            String ext = dot > 0 ? name.substring(dot) : "";
            String targetName = "img_" + System.currentTimeMillis() + "_" + (int) (Math.random() * 10000) + ext;
            Path target = dir.resolve(targetName);
            Files.copy(source.toPath(), target, StandardCopyOption.REPLACE_EXISTING);
            return target.toString();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * 从剪贴板粘贴图片。使。AWT 剪贴板。
     */
    private boolean pasteImageFromClipboard() {
        try {
            java.awt.datatransfer.Clipboard awtClipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
            if (awtClipboard.isDataFlavorAvailable(DataFlavor.imageFlavor)) {
                Image awtImage = (Image) awtClipboard.getData(DataFlavor.imageFlavor);
                BufferedImage bi = awtImageToBufferedImage(awtImage);
                if (bi != null) {
                    File file = saveBufferedImage(bi);
                    if (file != null) {
                        addPendingImage(file);
                        return true;
                    }
                }
            }
        } catch (Exception e) {
        }
        return false;
    }

    private void addPendingImage(File file) {
        pendingImages.add(file);
        refreshImagePreview();
        sendButton.setEnabled(!inputField.getText().trim().isEmpty() || !pendingImages.isEmpty());
    }

    /**
     * AWT Image 。BufferedImage。
     */
    private BufferedImage awtImageToBufferedImage(Image awtImage) {
        int w = awtImage.getWidth(null);
        int h = awtImage.getHeight(null);
        if (w <= 0 || h <= 0) return null;
        BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = bi.createGraphics();
        g2d.drawImage(awtImage, 0, 0, null);
        g2d.dispose();
        return bi;
    }

    /**
     * 保存 BufferedImage 。PNG。
     */
    private File saveBufferedImage(BufferedImage bi) {
        try {
            Path dir = Paths.get(System.getProperty("user.dir"), ".javaagent", "images");
            Files.createDirectories(dir);
            String name = "img_clip_" + System.currentTimeMillis() + "_" + (int) (Math.random() * 10000) + ".png";
            Path target = dir.resolve(name);
            ImageIO.write(bi, "png", target.toFile());
            return target.toFile();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * 显示图片预览对话框。
     */
    private void showImagePreviewDialog(File file) {
        JDialog dialog = new JDialog(mainFrame, "图片预览", true);
        dialog.setSize(800, 600);
        dialog.setLocationRelativeTo(mainFrame);

        try {
            BufferedImage bi = ImageIO.read(file);
            if (bi != null) {
                JLabel imgLabel = new JLabel(new ImageIcon(bi));
                JScrollPane scrollPane = new JScrollPane(imgLabel);
                scrollPane.getViewport().setBackground(Color.BLACK);
                dialog.add(scrollPane);
            }
        } catch (Exception e) {
        }

        dialog.setVisible(true);
    }

    /**
     * 判断文件是否为图片。
     */
    private boolean isImageFile(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        return name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg")
                || name.endsWith(".gif") || name.endsWith(".webp") || name.endsWith(".bmp");
    }

    private static String toApiRole(MessageRole role) {
        return switch (role) {
            case USER -> "user";
            case AGENT -> "assistant";
            case SYSTEM -> "system";
        };
    }

    // ---- JavaScript 桥接 ----

    /**
     * JS 桥接类，处理 WebView 中的交互点击。
     */
    public class JSBridge {
        public void onToggleReasoning(int index) {
            SwingUtilities.invokeLater(() -> {
                if (expandedReasoningIndices.contains(index)) {
                    expandedReasoningIndices.remove(index);
                } else {
                    expandedReasoningIndices.add(index);
                }
                refreshChat();
            });
        }

        public void onToggleTool(String key) {
            SwingUtilities.invokeLater(() -> {
                if (expandedToolCallKeys.contains(key)) {
                    expandedToolCallKeys.remove(key);
                } else {
                    expandedToolCallKeys.add(key);
                }
                refreshChat();
            });
        }

        public void onFileLink(String url) {
            SwingUtilities.invokeLater(() -> {
                try {
                    Path path = Paths.get(new java.net.URI(url));
                    if (Files.exists(path) && isImageFile(path)) {
                        showImagePreviewDialog(path.toFile());
                    }
                } catch (Exception ex) {
                }
            });
        }
    }

    // ---- 会话列表单元格渲染器 ----

    private class SessionCellRenderer extends JPanel implements ListCellRenderer<String> {
        private final JLabel nameLabel = new JLabel();
        private final JLabel menuLabel = new JLabel("\u22EF");

        SessionCellRenderer() {
            setLayout(new BorderLayout(4, 0));
            setBorder(new EmptyBorder(4, 8, 4, 4));
            add(nameLabel, BorderLayout.CENTER);
            add(menuLabel, BorderLayout.EAST);
            menuLabel.setFont(menuLabel.getFont().deriveFont(Font.BOLD, 16f));
            menuLabel.setForeground(new Color(0x78, 0x78, 0x78));

            menuLabel.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    menuLabel.setForeground(new Color(0x33, 0x33, 0x33));
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    menuLabel.setForeground(new Color(0x78, 0x78, 0x78));
                }
            });
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends String> list,
                                                      String value, int index, boolean selected, boolean cellHasFocus) {
            nameLabel.setText(value);
            if (selected) {
                setBackground(new Color(0xD0, 0xD0, 0xD0));
            } else if (cellHasFocus) {
                setBackground(new Color(0xE8, 0xE8, 0xE8));
            } else {
                setBackground(Color.WHITE);
            }
            setOpaque(true);
            return this;
        }
    }
}
