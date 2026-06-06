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
        } catch (Exception ignored) {

        }

        SwingUtilities.invokeLater(() -> {
            // 启动页 (JWindow, 无边框)
            JWindow splash = new JWindow();
            JPanel splashPanel = new JPanel(new BorderLayout());
            splashPanel.setBackground(new Color(0xF5, 0xF5, 0xF5));
            splashPanel.setBorder(BorderFactory.createLineBorder(new Color(0xB0, 0xB0, 0xB0)));

            JLabel titleLabel = new JLabel("JavaAgent", SwingConstants.CENTER);
            titleLabel.setFont(new Font("SansSerif", Font.BOLD, 28));
            splashPanel.add(titleLabel, BorderLayout.CENTER);

            JLabel statusLabel = new JLabel("正在启动...", SwingConstants.CENTER);
            statusLabel.setFont(new Font("SansSerif", Font.PLAIN, 14));
            statusLabel.setForeground(Color.GRAY);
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
                    JFrame mainFrame = new JFrame("JavaAgent");
                    mainWindow.show(mainFrame);
                });
            }, "mcp-init").start();
        });
    }
}
