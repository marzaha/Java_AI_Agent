package com.dakin.java_agent;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JWindow;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import com.dakin.java_agent.gui.MainWindow;
import com.dakin.java_agent.gui.UiTheme;
import com.formdev.flatlaf.FlatLightLaf;

/**
 * 应用入口类，负责显示启动页并启动主窗口。
 */
public class Main {

    public static void main(String[] args) {
        // 设置系统 Look & Feel
        try {
           // UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            UIManager.setLookAndFeel(new FlatLightLaf());
            UiTheme.install();
        } catch (Exception ignored) {

        }

        SwingUtilities.invokeLater(() -> {
            // 启动页 (JWindow, 无边框)
            JWindow splash = new JWindow();
            JPanel splashPanel = new JPanel(new BorderLayout());
            splashPanel.setBackground(Color.WHITE);
            splashPanel.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER));

            JLabel titleLabel = new JLabel("JavaAgent", SwingConstants.CENTER);
            titleLabel.setFont(new Font("Microsoft YaHei UI", Font.BOLD, 30));
            titleLabel.setForeground(UiTheme.TEXT);
            splashPanel.add(titleLabel, BorderLayout.CENTER);

            JLabel statusLabel = new JLabel("正在启动...", SwingConstants.CENTER);
            statusLabel.setFont(new Font("SansSerif", Font.PLAIN, 14));
            statusLabel.setForeground(UiTheme.MUTED);
            splashPanel.add(statusLabel, BorderLayout.SOUTH);

            splash.setContentPane(splashPanel);
            splash.setSize(360, 180);
            splash.setLocationRelativeTo(null);
            splash.setVisible(true);

            // 后台初始化 MCP，完成后切换主窗口
            MainWindow mainWindow = new MainWindow();
            new Thread(() -> {
                mainWindow.initializeMcp();
                SwingUtilities.invokeLater(() -> {
                    splash.dispose();
                    JFrame mainFrame = new JFrame("JavaAgent · 通用 Agent 客户端");
                    mainWindow.show(mainFrame);
                });
            }, "mcp-init").start();
        });
    }
}
