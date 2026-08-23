package com.dakin.java_agent.gui;

import com.formdev.flatlaf.FlatClientProperties;

import javax.swing.JComponent;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Font;

/** Shared visual tokens and FlatLaf defaults for the desktop UI. */
public final class UiTheme {
    public static final Color ACCENT = new Color(0x5B, 0x5B, 0xE8);
    public static final Color ACCENT_HOVER = new Color(0x49, 0x49, 0xD1);
    public static final Color SIDEBAR = new Color(0xF5, 0xF6, 0xFA);
    public static final Color SURFACE = Color.WHITE;
    public static final Color CANVAS = new Color(0xF8, 0xF9, 0xFC);
    public static final Color BORDER = new Color(0xE4, 0xE7, 0xEC);
    public static final Color TEXT = new Color(0x1D, 0x24, 0x2F);
    public static final Color MUTED = new Color(0x66, 0x70, 0x85);

    private UiTheme() {
    }

    public static void install() {
        Font font = new Font("Microsoft YaHei UI", Font.PLAIN, 13);
        UIManager.put("defaultFont", font);
        UIManager.put("Component.arc", 10);
        UIManager.put("Button.arc", 10);
        UIManager.put("TextComponent.arc", 10);
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.trackArc", 999);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 0);
        UIManager.put("Component.focusColor", ACCENT);
        UIManager.put("Button.default.background", ACCENT);
        UIManager.put("Button.default.foreground", Color.WHITE);
        UIManager.put("TitlePane.unifiedBackground", true);
        UIManager.put("MenuBar.borderColor", BORDER);
        UIManager.put("Separator.foreground", BORDER);
        UIManager.put("ToolTip.background", new Color(0x24, 0x2B, 0x36));
        UIManager.put("ToolTip.foreground", Color.WHITE);
    }

    public static void primary(JComponent component) {
        component.putClientProperty(FlatClientProperties.STYLE,
                "background: #5B5BE8; foreground: #FFFFFF; hoverBackground: #4949D1; "
                        + "pressedBackground: #3F3FB8; borderWidth: 0; focusWidth: 0; arc: 12");
    }

    public static void subtle(JComponent component) {
        component.putClientProperty(FlatClientProperties.STYLE,
                "background: #FFFFFF; foreground: #344054; hoverBackground: #F2F4F7; "
                        + "borderColor: #E4E7EC; focusWidth: 0; arc: 10");
    }
}
