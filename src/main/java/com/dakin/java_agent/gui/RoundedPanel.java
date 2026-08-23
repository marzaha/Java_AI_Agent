package com.dakin.java_agent.gui;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;

/** Lightweight rounded surface used by the message composer. */
public class RoundedPanel extends JPanel {
    private final int arc;
    private boolean focused;

    public RoundedPanel(LayoutManager layout, int arc) {
        super(layout);
        this.arc = arc;
        setOpaque(false);
    }

    public void setFocused(boolean focused) {
        if (this.focused != focused) {
            this.focused = focused;
            repaint();
        }
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRoundRect(1, 1, getWidth() - 3, getHeight() - 3, arc, arc);
        g.setColor(focused ? UiTheme.ACCENT : UiTheme.BORDER);
        g.setStroke(new BasicStroke(focused ? 1.5f : 1f));
        g.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, arc, arc);
        g.dispose();
        super.paintComponent(graphics);
    }
}
