package com.dakin.java_agent.gui;

import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

import javax.swing.SwingUtilities;

import javafx.application.Platform;

/**
 * Swing/JavaFX 双线程工具类，封装两种 UI 线程的切换逻辑。
 */
public final class SwingFxUtils {

    private SwingFxUtils() {
    }

    /**
     * 在 Swing EDT 上执行。如果已在 EDT 则直接执行，否则通过 invokeLater 调度。
     */
    public static void runOnSwing(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }

    /**
     * 在 JavaFX FX 线程上执行。如果已在 FX 线程则直接执行，否则通过 Platform.runLater 调度。
     */
    public static void runOnFx(Runnable r) {
        if (Platform.isFxApplicationThread()) {
            r.run();
        } else {
            Platform.runLater(r);
        }
    }

    /**
     * 在 Swing EDT 上阻塞执行，返回结果。
     * 不能在 EDT 上调用（会死锁）。
     */
    public static <T> T runOnSwingAndWait(Callable<T> callable) {
        if (SwingUtilities.isEventDispatchThread()) {
            try {
                return callable.call();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        FutureTask<T> task = new FutureTask<>(callable);
        SwingUtilities.invokeLater(task);
        try {
            return task.get();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
