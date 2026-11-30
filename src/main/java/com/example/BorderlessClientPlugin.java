
package com.example;

import com.google.inject.Inject;
import com.google.inject.Provides;

import java.awt.*;
import java.awt.event.*;

import java.util.HashSet;
import java.util.Set;
import java.util.ArrayList;
import java.util.Locale;

import javax.swing.*;

import net.runelite.api.Client;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.Keybind;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

@PluginDescriptor(
        name = "Borderless Client",
        description = "Borderless window, native Windows snapping, "
                + "OBS-compatible fullscreen and movable sidebar controls",
        tags = {
                "window",
                "borderless",
                "fullscreen",
                "obs",
                "recording",
                "windows",
                "snap"
        },
        enabledByDefault = false
)
@SuppressWarnings({"unused", "InjectableField"})
public class BorderlessClientPlugin extends Plugin

{
    private static final String VERSION = "v0.7.8.1";

    private static final String GROUP =
            "borderlessclient";

    private static final String DECOR =
            "JRootPane.useWindowDecorations";

    private static final String TRAILING =
            "JTabbedPane.trailingComponent";

    private static final int BUTTON_SIZE = 23;
    private static final int BUTTON_MARGIN = 2;
    private static final int POSITION_SCALE = 10000;

    private static final int DEFAULT_POSITION_X =
            POSITION_SCALE;

    private static final int DEFAULT_POSITION_Y = 0;

    @Inject
    @SuppressWarnings("unused")
    private Client client;

    @Inject
    @SuppressWarnings("unused")
    private BorderlessClientConfig config;

    @Inject
    @SuppressWarnings("unused")
    private ConfigManager configManager;

    @Provides
    BorderlessClientConfig provideConfig(
            ConfigManager manager)
    {
        return manager.getConfig(
                BorderlessClientConfig.class
        );
    }

    // ========================================
    // WINDOW STATE
    // ========================================

    private JFrame frame;
    private Canvas canvas;

    private JMenuBar originalMenuBar;

    private Object originalDecor;
    private Object originalTrailing;

    private int originalStyle;
    private int windowedState;

    private boolean originalUndecorated;
    private boolean originalMenuVisible;
    private boolean applied;
    private boolean fullscreen;
    private boolean switching;
    private boolean correcting;
    private boolean windowedAlwaysOnTop;
    private boolean dragging;

    private Rectangle windowedBounds;
    private Rectangle fullscreenBounds;
    private Rectangle maximizeRestoreBounds;

    private GraphicsDevice device;
    private GraphicsConfiguration graphics;

    private Point dragOffset;

    private BorderlessResizeHandler resizeHandler;

    // V0.7.8 native Windows integration.

    private NativeWindowsHandler nativeWindowsHandler;

    private Timer correctionTimer;
    private Timer sidebarTimer;

    // ========================================
    // SIDEBAR STATE
    // ========================================

    private JTabbedPane sidebar;

    private JPanel wrapper;
    private JPanel controls;

    private JButton maximizeButton;

    private JWindow expansionWindow;
    private JButton expansionButton;

    // ========================================
    // EXPANSION BUTTON POSITIONING
    // ========================================

    private int buttonPositionX =
            DEFAULT_POSITION_X;

    private int buttonPositionY =
            DEFAULT_POSITION_Y;

    private boolean buttonDragging;
    private boolean suppressExpansionClick;
    private boolean savingButtonPosition;

    private Point buttonDragOffset;

    // ========================================
    // KEYBOARD STATE
    // ========================================

    private final Set<Integer> pressed =
            new HashSet<>();

    private final Set<Integer> consumed =
            new HashSet<>();

    // ========================================
    // ORIGINAL TOOLBAR STATE
    // ========================================

    private final java.util.List<AbstractButton> originals =
            new ArrayList<>();

    private final java.util.List<Container> observed =
            new ArrayList<>();

    private boolean refreshQueued;

    // ========================================
    // COMPONENT LISTENERS
    // ========================================

    private final java.beans.PropertyChangeListener buttonListener =
            e ->
            {
                String property = e.getPropertyName();

                if ("icon".equals(property)
                        || "disabledIcon".equals(property)
                        || "enabled".equals(property)
                        || "visible".equals(property)
                        || "toolTipText".equals(property)
                        || "text".equals(property))
                {
                    queueRefresh();
                }
            };

    private final ComponentAdapter visibilityListener =
            new ComponentAdapter()
            {
                @Override
                public void componentShown(ComponentEvent e)
                {
                    queueRefresh();
                }

                @Override
                public void componentHidden(ComponentEvent e)
                {
                    queueRefresh();
                }
            };

    private final ContainerAdapter containerListener =
            new ContainerAdapter()
            {
                @Override
                public void componentAdded(ContainerEvent e)
                {
                    queueRefresh();
                }

                @Override
                public void componentRemoved(ContainerEvent e)
                {
                    queueRefresh();
                }
            };

    private final WindowStateListener stateListener =
            e ->
            {
                updateMaximize();
                updateExpansion();
            };

    private final ComponentAdapter frameListener =
            new ComponentAdapter()
            {
                @Override
                public void componentMoved(ComponentEvent e)
                {
                    scheduleCorrection();
                    updateExpansion();
                }

                @Override
                public void componentResized(ComponentEvent e)
                {
                    scheduleCorrection();
                    updateExpansion();
                }

                @Override
                public void componentHidden(ComponentEvent e)
                {
                    updateExpansion();
                }

                @Override
                public void componentShown(ComponentEvent e)
                {
                    updateExpansion();
                }
            };

    // ========================================
    // V0.7.8 NATIVE WINDOWS INTEGRATION
    // ========================================

    private void installNativeWindows()
    {
        if (frame == null
                || fullscreen
                || !config.enableWindowsSnapping())
        {
            return;
        }

        try
        {
            if (nativeWindowsHandler == null)
            {
                nativeWindowsHandler =
                        new NativeWindowsHandler(frame);
            }

            if (!nativeWindowsHandler.isInstalled())
            {
                boolean success =
                        nativeWindowsHandler.install();

                if (!success)
                {
                    System.out.println(
                            "[Borderless] Using Java window management"
                    );
                }
            }
            else if (!nativeWindowsHandler.isActive())
            {
                nativeWindowsHandler.resume();
            }
        }
        catch (RuntimeException | LinkageError e)
        {
            System.err.println(
                    "[Borderless] Native Windows error: "
                            + e
            );

            removeNativeWindows();
        }
    }

    // ========================================
    // SUSPEND NATIVE WINDOWS INTEGRATION
    // ========================================

    private void suspendNativeWindows()
    {
        if (nativeWindowsHandler == null)
        {
            return;
        }

        try
        {
            nativeWindowsHandler.uninstall();
        }
        catch (RuntimeException | LinkageError e)
        {
            System.err.println(
                    "[Borderless] Native suspension failed: "
                            + e
            );
        }
    }

    // ========================================
    // REMOVE NATIVE WINDOWS INTEGRATION
    // ========================================

    private void removeNativeWindows()
    {
        if (nativeWindowsHandler == null)
        {
            return;
        }

        try
        {
            nativeWindowsHandler.uninstall();

            if (!nativeWindowsHandler.isInstalled())
            {
                nativeWindowsHandler = null;
            }
            else
            {
                System.err.println(
                        "[Borderless] Native handler remains installed"
                );
            }
        }
        catch (RuntimeException | LinkageError e)
        {
            System.err.println(
                    "[Borderless] Native cleanup failed: "
                            + e
            );
        }
    }

    // ========================================
    // UPDATE NATIVE WINDOWS SETTINGS
    // ========================================

    private void updateNativeWindows()
    {
        if (!applied || frame == null)
        {
            return;
        }

        if (fullscreen
                || !config.enableWindowsSnapping())
        {
            suspendNativeWindows();
        }
        else
        {
            installNativeWindows();
        }
    }

    // ========================================
    // BEGIN NATIVE WINDOWS DRAGGING
    // ========================================

    private boolean beginNativeWindowDrag()
    {
        if (fullscreen
                || !config.enableWindowsSnapping()
                || !config.nativeWindowDragging()
                || nativeWindowsHandler == null
                || !nativeWindowsHandler.isActive())
        {
            return false;
        }

        try
        {
            return nativeWindowsHandler.beginNativeDrag();
        }
        catch (RuntimeException | LinkageError e)
        {
            System.err.println(
                    "[Borderless] Native drag failed: "
                            + e
            );

            return false;
        }
    }

    // ========================================
    // FIND RUNELITE SIDEBAR
    // ========================================

    private JTabbedPane findSidebar(Container c)
    {
        for (Component child : c.getComponents())
        {
            if (child instanceof JTabbedPane
                    && ((JTabbedPane) child).getTabPlacement()
                    == JTabbedPane.RIGHT)
            {
                return (JTabbedPane) child;
            }

            if (child instanceof Container)
            {
                JTabbedPane found =
                        findSidebar((Container) child);

                if (found != null)
                {
                    return found;
                }
            }
        }

        return null;
    }

    // ========================================
    // CREATE CONTROL BUTTON
    // ========================================

    private JButton button(
            Icon icon,
            String tip,
            Runnable action,
            boolean close)
    {
        JButton b = new JButton(icon);

        Dimension d = new Dimension(
                BUTTON_SIZE,
                BUTTON_SIZE
        );

        b.setPreferredSize(d);
        b.setMinimumSize(d);
        b.setMaximumSize(d);

        b.setToolTipText(tip);

        b.getAccessibleContext()
                .setAccessibleName(tip);

        b.setFocusable(false);
        b.setFocusPainted(false);
        b.setBorderPainted(false);
        b.setContentAreaFilled(false);
        b.setOpaque(false);

        b.setBorder(
                BorderFactory.createEmptyBorder()
        );

        b.setMargin(new Insets(0, 0, 0, 0));

        b.addActionListener(e ->
        {
            if (applied && frame != null)
            {
                action.run();
            }
        });

        b.addMouseListener(new MouseAdapter()
        {
            @Override
            public void mouseEntered(MouseEvent e)
            {
                if (b.isEnabled())
                {
                    b.setBackground(
                            close
                                    ? new Color(185, 45, 35)
                                    : new Color(65, 65, 65)
                    );

                    b.setContentAreaFilled(true);
                    b.setOpaque(true);
                    b.repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e)
            {
                b.setContentAreaFilled(false);
                b.setOpaque(false);
                b.repaint();
            }
        });

        return b;
    }

    // ========================================
    // WINDOW CONTROL ICONS
    // ========================================

    private Icon symbol(String type)
    {
        return new Icon()
        {
            @Override
            public int getIconWidth()
            {
                return 16;
            }

            @Override
            public int getIconHeight()
            {
                return 16;
            }

            @Override
            public void paintIcon(
                    Component c,
                    Graphics g,
                    int x,
                    int y)
            {
                Graphics2D p =
                        (Graphics2D) g.create();

                try
                {
                    p.translate(x, y);

                    p.setRenderingHint(
                            RenderingHints.KEY_ANTIALIASING,
                            RenderingHints.VALUE_ANTIALIAS_ON
                    );

                    p.setColor(
                            new Color(220, 220, 220)
                    );

                    switch (type)
                    {
                        case "min":
                            p.drawLine(3, 9, 12, 9);
                            break;

                        case "max":
                            p.drawRect(3, 3, 9, 9);
                            break;

                        case "restore":
                            p.drawRect(2, 5, 8, 8);
                            p.drawLine(6, 2, 13, 2);
                            p.drawLine(13, 2, 13, 9);
                            break;

                        case "close":
                            p.drawLine(3, 3, 12, 12);
                            p.drawLine(12, 3, 3, 12);
                            break;

                        case "expand":
                            p.setStroke(
                                    new BasicStroke(2)
                            );

                            p.drawLine(10, 3, 5, 8);
                            p.drawLine(5, 8, 10, 13);
                            break;
                    }
                }
                finally
                {
                    p.dispose();
                }
            }
        };
    }

    // ========================================
    // SCALE ORIGINAL RUNELITE ICONS
    // ========================================

    private Icon scaled(Icon icon)
    {
        return new Icon()
        {
            @Override
            public int getIconWidth()
            {
                return 16;
            }

            @Override
            public int getIconHeight()
            {
                return 16;
            }

            @Override
            public void paintIcon(
                    Component c,
                    Graphics g,
                    int x,
                    int y)
            {
                int w = icon.getIconWidth();
                int h = icon.getIconHeight();

                if (w <= 0 || h <= 0)
                {
                    return;
                }

                double s = Math.min(
                        16.0 / w,
                        16.0 / h
                );

                Graphics2D p =
                        (Graphics2D) g.create();

                try
                {
                    p.translate(
                            x + (16 - w * s) / 2,
                            y + (16 - h * s) / 2
                    );

                    p.scale(s, s);

                    icon.paintIcon(c, p, 0, 0);
                }
                finally
                {
                    p.dispose();
                }
            }
        };
    }

    // ========================================
    // OBSERVE ORIGINAL TOOLBAR
    // ========================================

    private void observe(Container c)
    {
        if (!observed.contains(c))
        {
            observed.add(c);

            c.addContainerListener(
                    containerListener
            );
        }

        for (Component child : c.getComponents())
        {
            if (child instanceof AbstractButton)
            {
                AbstractButton b =
                        (AbstractButton) child;

                if (!originals.contains(b))
                {
                    originals.add(b);

                    b.addPropertyChangeListener(
                            buttonListener
                    );

                    b.addComponentListener(
                            visibilityListener
                    );
                }
            }
            else if (child instanceof Container)
            {
                observe((Container) child);
            }
        }
    }

    private void unobserve()
    {
        for (AbstractButton b : originals)
        {
            b.removePropertyChangeListener(
                    buttonListener
            );

            b.removeComponentListener(
                    visibilityListener
            );
        }

        for (Container c : observed)
        {
            c.removeContainerListener(
                    containerListener
            );
        }

        originals.clear();
        observed.clear();
    }

    private void queueRefresh()
    {
        if (refreshQueued)
        {
            return;
        }

        refreshQueued = true;

        SwingUtilities.invokeLater(() ->
        {
            refreshQueued = false;

            if (applied && controls != null)
            {
                rebuild();
            }
        });
    }

    // ========================================
    // REBUILD SIDEBAR BUTTONS
    // ========================================

    private void rebuild()
    {
        if (controls == null)
        {
            return;
        }

        unobserve();

        controls.removeAll();

        if (originalMenuBar != null)
        {
            observe(originalMenuBar);

            for (AbstractButton b : originals)
            {
                if (!b.isVisible()
                        || b.getIcon() == null)
                {
                    continue;
                }

                String tip = b.getToolTipText();

                if (tip == null || tip.isEmpty())
                {
                    tip = b.getText();
                }

                if (tip == null || tip.isEmpty())
                {
                    tip = b.getAccessibleContext()
                            .getAccessibleName();
                }

                if (tip == null || tip.isEmpty())
                {
                    tip = "RuneLite control";
                }

                JButton proxy = button(
                        scaled(b.getIcon()),
                        tip,
                        () ->
                        {
                            if (b.isEnabled()
                                    && b.isVisible())
                            {
                                b.doClick(0);
                            }

                            queueRefresh();
                        },
                        false
                );

                proxy.setEnabled(b.isEnabled());

                if (b.getDisabledIcon() != null)
                {
                    proxy.setDisabledIcon(
                            scaled(b.getDisabledIcon())
                    );
                }

                proxy.setComponentPopupMenu(
                        b.getComponentPopupMenu()
                );

                controls.add(proxy);
            }
        }

        controls.add(
                button(
                        symbol("min"),
                        "Minimize",
                        this::minimize,
                        false
                )
        );

        maximizeButton = button(
                symbol("max"),
                "Maximize",
                this::maximize,
                false
        );

        controls.add(maximizeButton);

        controls.add(
                button(
                        symbol("close"),
                        "Close RuneLite",
                        () -> frame.dispatchEvent(
                                new WindowEvent(
                                        frame,
                                        WindowEvent.WINDOW_CLOSING
                                )
                        ),
                        true
                )
        );

        updateMaximize();

        controls.revalidate();
        controls.repaint();

        if (wrapper != null)
        {
            wrapper.revalidate();
        }

        if (sidebar != null)
        {
            sidebar.revalidate();
            sidebar.repaint();
        }

        scheduleCorrection();
    }

    // ========================================
    // INSTALL SIDEBAR CONTROLS
    // ========================================

    private void installControls()
    {
        if (sidebar == null || wrapper != null)
        {
            return;
        }

        originalTrailing =
                sidebar.getClientProperty(TRAILING);

        wrapper = new JPanel(
                new BorderLayout()
        );

        wrapper.setBackground(
                new Color(30, 30, 30)
        );

        controls = new JPanel(
                new GridLayout(0, 1, 0, 3)
        );

        controls.setBackground(
                new Color(30, 30, 30)
        );

        controls.setBorder(
                BorderFactory.createEmptyBorder(
                        4, 0, 2, 0
                )
        );

        JPanel group = new JPanel(
                new BorderLayout()
        );

        group.setOpaque(false);

        sidebar.putClientProperty(
                TRAILING,
                null
        );

        if (originalTrailing instanceof Component)
        {
            group.add(
                    (Component) originalTrailing,
                    BorderLayout.NORTH
            );
        }

        group.add(
                controls,
                BorderLayout.SOUTH
        );

        wrapper.add(
                group,
                BorderLayout.SOUTH
        );

        rebuild();

        sidebar.putClientProperty(
                TRAILING,
                wrapper
        );

        sidebar.revalidate();
        frame.validate();
    }

    // ========================================
    // REMOVE SIDEBAR CONTROLS
    // ========================================

    private void removeControls()
    {
        unobserve();

        if (sidebar != null
                && wrapper != null
                && sidebar.getClientProperty(TRAILING)
                == wrapper)
        {
            sidebar.putClientProperty(
                    TRAILING,
                    null
            );

            if (originalTrailing instanceof Component)
            {
                Component c =
                        (Component) originalTrailing;

                if (c.getParent() != null)
                {
                    c.getParent().remove(c);
                }
            }

            sidebar.putClientProperty(
                    TRAILING,
                    originalTrailing
            );

            sidebar.revalidate();
            sidebar.repaint();
        }

        wrapper = null;
        controls = null;
        maximizeButton = null;
        originalTrailing = null;
    }

    private void updateControls()
    {
        if (!applied)
        {
            return;
        }

        if (config.showTitlebarControls()
                && (!fullscreen
                || config.showFullscreenControls()))
        {
            installControls();
        }
        else
        {
            removeControls();
        }

        updateMaximize();
        updateExpansion();
        scheduleCorrection();
    }

    // ========================================
    // MAXIMIZE ICON STATE
    // ========================================

    private void updateMaximize()
    {
        if (maximizeButton == null || frame == null)
        {
            return;
        }

        boolean restore =
                fullscreen
                        || (frame.getExtendedState()
                        & Frame.MAXIMIZED_BOTH)
                        == Frame.MAXIMIZED_BOTH;

        maximizeButton.setIcon(
                symbol(restore ? "restore" : "max")
        );

        String tip =
                fullscreen
                        ? "Exit fullscreen"
                        : restore
                        ? "Restore window"
                        : "Maximize";

        maximizeButton.setToolTipText(tip);

        maximizeButton.getAccessibleContext()
                .setAccessibleName(tip);
    }

    // ========================================
    // POSITION UTILITIES
    // ========================================

    private int clamp(int value, int min, int max)
    {
        return Math.max(
                min,
                Math.min(value, max)
        );
    }

    private void loadButtonPosition()
    {
        if (config.rememberButtonPosition())
        {
            buttonPositionX = clamp(
                    config.buttonPositionX(),
                    0,
                    POSITION_SCALE
            );

            buttonPositionY = clamp(
                    config.buttonPositionY(),
                    0,
                    POSITION_SCALE
            );
        }
        else
        {
            buttonPositionX = DEFAULT_POSITION_X;
            buttonPositionY = DEFAULT_POSITION_Y;
        }
    }

    private void saveButtonPosition()
    {
        if (!config.rememberButtonPosition())
        {
            return;
        }

        savingButtonPosition = true;

        try
        {
            configManager.setConfiguration(
                    GROUP,
                    "buttonPositionX",
                    buttonPositionX
            );

            configManager.setConfiguration(
                    GROUP,
                    "buttonPositionY",
                    buttonPositionY
            );
        }
        finally
        {
            savingButtonPosition = false;
        }
    }

    private void resetButtonPosition()
    {
        cancelButtonDrag();

        buttonPositionX = DEFAULT_POSITION_X;
        buttonPositionY = DEFAULT_POSITION_Y;

        savingButtonPosition = true;

        try
        {
            configManager.setConfiguration(
                    GROUP,
                    "buttonPositionX",
                    DEFAULT_POSITION_X
            );

            configManager.setConfiguration(
                    GROUP,
                    "buttonPositionY",
                    DEFAULT_POSITION_Y
            );
        }
        finally
        {
            savingButtonPosition = false;
        }

        updateExpansion();

        System.out.println(
                "[Borderless] Expansion button position reset"
        );
    }

    // ========================================
    // AVAILABLE BUTTON MOVEMENT AREA
    // ========================================

    private Rectangle getButtonMovementArea()
    {
        if (frame == null)
        {
            return new Rectangle();
        }

        Rectangle bounds = frame.getBounds();

        int width =
                expansionWindow != null
                        ? expansionWindow.getWidth()
                        : BUTTON_SIZE;

        int height =
                expansionWindow != null
                        ? expansionWindow.getHeight()
                        : BUTTON_SIZE;

        return new Rectangle(
                bounds.x + BUTTON_MARGIN,
                bounds.y + BUTTON_MARGIN,

                Math.max(
                        0,
                        bounds.width
                                - width
                                - BUTTON_MARGIN * 2
                ),

                Math.max(
                        0,
                        bounds.height
                                - height
                                - BUTTON_MARGIN * 2
                )
        );
    }

    // ========================================
    // RELATIVE POSITION TO SCREEN POSITION
    // ========================================

    private void positionExpansionWindow()
    {
        if (expansionWindow == null
                || frame == null
                || buttonDragging)
        {
            return;
        }

        Rectangle area = getButtonMovementArea();

        int x = area.x + (int) Math.round(
                area.width
                        * (buttonPositionX
                        / (double) POSITION_SCALE)
        );

        int y = area.y + (int) Math.round(
                area.height
                        * (buttonPositionY
                        / (double) POSITION_SCALE)
        );

        Point current =
                expansionWindow.getLocation();

        if (current.x != x || current.y != y)
        {
            expansionWindow.setLocation(x, y);
        }
    }

    // ========================================
    // SCREEN POSITION TO RELATIVE POSITION
    // ========================================

    private void updateRelativePosition(int x, int y)
    {
        Rectangle area = getButtonMovementArea();

        if (area.width > 0)
        {
            buttonPositionX = clamp(
                    (int) Math.round(
                            (x - area.x)
                                    / (double) area.width
                                    * POSITION_SCALE
                    ),
                    0,
                    POSITION_SCALE
            );
        }

        if (area.height > 0)
        {
            buttonPositionY = clamp(
                    (int) Math.round(
                            (y - area.y)
                                    / (double) area.height
                                    * POSITION_SCALE
                    ),
                    0,
                    POSITION_SCALE
            );
        }
    }

    // ========================================
    // CHECK REPOSITION HOTKEY
    // ========================================

    private boolean repositionHotkeyHeld(MouseEvent e)
    {
        Keybind k = config.repositionHotkey();

        if (k == null
                || Keybind.NOT_SET.equals(k))
        {
            return false;
        }

        int keyCode = k.getKeyCode();
        int modifiers = k.getModifiers();

        boolean keyHeld =
                keyCode == KeyEvent.VK_UNDEFINED
                        || pressed.contains(keyCode);

        boolean modifiersHeld =
                (e.getModifiersEx() & modifiers)
                        == modifiers;

        return keyHeld && modifiersHeld;
    }

    private boolean canRepositionButton()
    {
        return config.allowButtonRepositioning()
                && !config.lockButtonPosition();
    }

    // ========================================
    // CANCEL EXPANSION BUTTON DRAG
    // ========================================

    private void cancelButtonDrag()
    {
        boolean wasDragging = buttonDragging;

        buttonDragging = false;
        buttonDragOffset = null;

        if (wasDragging)
        {
            suppressExpansionClick = true;
        }

        if (expansionButton != null)
        {
            expansionButton.setCursor(
                    Cursor.getDefaultCursor()
            );

            expansionButton.getModel()
                    .setArmed(false);

            expansionButton.getModel()
                    .setPressed(false);
        }
    }

    // ========================================
    // MOVABLE EXPANSION BUTTON LISTENER
    // ========================================

    private final MouseAdapter expansionDragListener =
            new MouseAdapter()
            {
                @Override
                public void mousePressed(MouseEvent e)
                {
                    if (!SwingUtilities.isLeftMouseButton(e))
                    {
                        return;
                    }

                    suppressExpansionClick = false;

                    if (!canRepositionButton()
                            || !repositionHotkeyHeld(e)
                            || expansionWindow == null)
                    {
                        return;
                    }

                    buttonDragging = true;
                    suppressExpansionClick = true;

                    Point mouse =
                            e.getLocationOnScreen();

                    Point location =
                            expansionWindow.getLocation();

                    buttonDragOffset = new Point(
                            mouse.x - location.x,
                            mouse.y - location.y
                    );

                    expansionButton.getModel()
                            .setArmed(false);

                    expansionButton.getModel()
                            .setPressed(false);

                    expansionButton.setCursor(
                            Cursor.getPredefinedCursor(
                                    Cursor.MOVE_CURSOR
                            )
                    );

                    e.consume();
                }

                @Override
                public void mouseDragged(MouseEvent e)
                {
                    if (!buttonDragging
                            || buttonDragOffset == null
                            || expansionWindow == null
                            || frame == null)
                    {
                        return;
                    }

                    Point mouse =
                            e.getLocationOnScreen();

                    Rectangle area =
                            getButtonMovementArea();

                    int x = clamp(
                            mouse.x - buttonDragOffset.x,
                            area.x,
                            area.x + area.width
                    );

                    int y = clamp(
                            mouse.y - buttonDragOffset.y,
                            area.y,
                            area.y + area.height
                    );

                    expansionWindow.setLocation(x, y);

                    updateRelativePosition(x, y);

                    expansionButton.getModel()
                            .setArmed(false);

                    e.consume();
                }

                @Override
                public void mouseReleased(MouseEvent e)
                {
                    if (!buttonDragging)
                    {
                        return;
                    }

                    if (!SwingUtilities.isLeftMouseButton(e))
                    {
                        return;
                    }

                    suppressExpansionClick = true;

                    cancelButtonDrag();

                    saveButtonPosition();

                    positionExpansionWindow();

                    e.consume();

                    System.out.println(
                            "[Borderless] Expansion button position: "
                                    + buttonPositionX
                                    + ", "
                                    + buttonPositionY
                    );
                }
            };

    // ========================================
    // EXPANSION BUTTON CONTEXT MENU
    // ========================================

    private JPopupMenu createExpansionMenu()
    {
        JPopupMenu menu = new JPopupMenu();

        menu.setLightWeightPopupEnabled(false);

        JCheckBoxMenuItem lock =
                new JCheckBoxMenuItem(
                        "Lock button position"
                );

        lock.setSelected(
                config.lockButtonPosition()
        );

        lock.addActionListener(e ->
        {
            configManager.setConfiguration(
                    GROUP,
                    "lockButtonPosition",
                    lock.isSelected()
            );

            if (lock.isSelected())
            {
                cancelButtonDrag();
            }
        });

        JCheckBoxMenuItem remember =
                new JCheckBoxMenuItem(
                        "Remember button position"
                );

        remember.setSelected(
                config.rememberButtonPosition()
        );

        remember.addActionListener(e ->
        {
            configManager.setConfiguration(
                    GROUP,
                    "rememberButtonPosition",
                    remember.isSelected()
            );

            if (remember.isSelected())
            {
                saveButtonPosition();
            }
        });

        JMenuItem reset = new JMenuItem(
                "Reset button position"
        );

        reset.addActionListener(
                e -> resetButtonPosition()
        );

        menu.add(lock);
        menu.add(remember);
        menu.addSeparator();
        menu.add(reset);

        menu.addPopupMenuListener(
                new javax.swing.event.PopupMenuListener()
                {
                    @Override
                    public void popupMenuWillBecomeVisible(
                            javax.swing.event.PopupMenuEvent e)
                    {
                        lock.setSelected(
                                config.lockButtonPosition()
                        );

                        remember.setSelected(
                                config.rememberButtonPosition()
                        );
                    }

                    @Override
                    public void popupMenuWillBecomeInvisible(
                            javax.swing.event.PopupMenuEvent e)
                    {
                        SwingUtilities.invokeLater(
                                () -> updateExpansion()
                        );
                    }

                    @Override
                    public void popupMenuCanceled(
                            javax.swing.event.PopupMenuEvent e)
                    {
                        SwingUtilities.invokeLater(
                                () -> updateExpansion()
                        );
                    }
                }
        );

        return menu;
    }

    // ========================================
    // UPDATE EXPANSION BUTTON TOOLTIP
    // ========================================

    private void updateExpansionTooltip()
    {
        if (expansionButton == null)
        {
            return;
        }

        String tooltip;

        if (canRepositionButton())
        {
            tooltip =
                    "<html>"
                            + "Expand RuneLite sidebar"
                            + "<br>Hold reposition hotkey and drag to move"
                            + "<br>Right-click for positioning options"
                            + "</html>";
        }
        else
        {
            tooltip =
                    "<html>"
                            + "Expand RuneLite sidebar"
                            + "<br>Button position locked or movement disabled"
                            + "<br>Right-click for positioning options"
                            + "</html>";
        }

        if (!tooltip.equals(
                expansionButton.getToolTipText()))
        {
            expansionButton.setToolTipText(tooltip);
        }
    }

    // ========================================
    // CREATE EXPANSION WINDOW
    // ========================================

    private void createExpansionWindow()
    {
        if (expansionWindow != null
                || frame == null)
        {
            return;
        }

        expansionWindow = new JWindow(frame);

        expansionWindow.setFocusableWindowState(
                false
        );

        expansionWindow.setAutoRequestFocus(
                false
        );

        JPanel p = new JPanel(
                new BorderLayout()
        );

        p.setBackground(
                new Color(30, 30, 30)
        );

        expansionButton = button(
                symbol("expand"),
                "Expand RuneLite sidebar",
                () ->
                {
                    if (buttonDragging
                            || suppressExpansionClick)
                    {
                        return;
                    }

                    expandSidebar();
                },
                false
        );

        expansionButton.addMouseListener(
                expansionDragListener
        );

        expansionButton.addMouseMotionListener(
                expansionDragListener
        );

        expansionButton.setComponentPopupMenu(
                createExpansionMenu()
        );

        p.add(
                expansionButton,
                BorderLayout.CENTER
        );

        expansionWindow.setContentPane(p);

        expansionWindow.pack();

        updateExpansionTooltip();

        positionExpansionWindow();
    }

    // ========================================
    // PERSISTENT SIDEBAR EXPANSION
    // ========================================

    private void updateExpansion()
    {
        boolean popupVisible =
                expansionButton != null
                        && expansionButton.getComponentPopupMenu()
                        != null
                        && expansionButton.getComponentPopupMenu()
                        .isVisible();

        boolean show =
                applied
                        && frame != null
                        && sidebar != null
                        && config.persistentSidebarToggle()
                        && frame.isShowing()
                        && (frame.isActive() || popupVisible)
                        && (frame.getExtendedState()
                        & Frame.ICONIFIED) == 0
                        && (!sidebar.isShowing()
                        || sidebar.getWidth() <= 0
                        || sidebar.getHeight() <= 0)
                        && !switching;

        if (!show)
        {
            if (buttonDragging)
            {
                cancelButtonDrag();
                saveButtonPosition();
            }

            if (expansionWindow != null
                    && expansionWindow.isVisible())
            {
                if (popupVisible)
                {
                    expansionButton
                            .getComponentPopupMenu()
                            .setVisible(false);
                }

                expansionWindow.setVisible(false);
            }

            return;
        }

        if (expansionWindow == null)
        {
            createExpansionWindow();
        }

        updateExpansionTooltip();

        if (!buttonDragging && !popupVisible)
        {
            positionExpansionWindow();
        }

        if (expansionWindow != null
                && !expansionWindow.isVisible())
        {
            expansionWindow.setVisible(true);
        }
    }

    // ========================================
    // EXPAND RUNELITE SIDEBAR
    // ========================================

    private void expandSidebar()
    {
        if (frame == null || canvas == null)
        {
            return;
        }

        AbstractButton toggle =
                findToggle(originalMenuBar);

        if (toggle != null && toggle.isEnabled())
        {
            toggle.doClick(0);
        }
        else
        {
            long now = System.currentTimeMillis();

            int mods = InputEvent.CTRL_DOWN_MASK;

            KeyboardFocusManager k =
                    KeyboardFocusManager
                            .getCurrentKeyboardFocusManager();

            k.dispatchEvent(
                    new KeyEvent(
                            canvas,
                            KeyEvent.KEY_PRESSED,
                            now,
                            mods,
                            KeyEvent.VK_F11,
                            KeyEvent.CHAR_UNDEFINED
                    )
            );

            k.dispatchEvent(
                    new KeyEvent(
                            canvas,
                            KeyEvent.KEY_RELEASED,
                            now,
                            mods,
                            KeyEvent.VK_F11,
                            KeyEvent.CHAR_UNDEFINED
                    )
            );
        }

        SwingUtilities.invokeLater(
                this::updateExpansion
        );
    }

    // ========================================
    // FIND ORIGINAL SIDEBAR TOGGLE
    // ========================================

    private AbstractButton findToggle(Container c)
    {
        if (c == null)
        {
            return null;
        }

        for (Component child : c.getComponents())
        {
            if (child instanceof AbstractButton)
            {
                AbstractButton b =
                        (AbstractButton) child;

                String t = b.getToolTipText();

                if (t != null)
                {
                    t = t.toLowerCase(Locale.ROOT);

                    if (t.contains("sidebar")
                            && (t.contains("toggle")
                            || t.contains("expand")
                            || t.contains("show")
                            || t.contains("open")
                            || t.contains("collapse")))
                    {
                        return b;
                    }
                }
            }
            else if (child instanceof Container)
            {
                AbstractButton b =
                        findToggle((Container) child);

                if (b != null)
                {
                    return b;
                }
            }
        }

        return null;
    }

    // ========================================
    // MINIMIZE WINDOW
    // ========================================

    private void minimize()
    {
        if (frame == null)
        {
            return;
        }

        if (fullscreen)
        {
            configManager.setConfiguration(
                    GROUP,
                    "fullscreen",
                    false
            );

            exitFullscreen();
        }

        frame.setExtendedState(
                frame.getExtendedState()
                        | Frame.ICONIFIED
        );

        updateExpansion();
    }

    // ========================================
    // MAXIMIZE / RESTORE WINDOW
    // ========================================

    private void maximize()
    {
        if (frame == null)
        {
            return;
        }

        if (fullscreen)
        {
            configManager.setConfiguration(
                    GROUP,
                    "fullscreen",
                    false
            );

            return;
        }

        if ((frame.getExtendedState()
                & Frame.MAXIMIZED_BOTH)
                == Frame.MAXIMIZED_BOTH)
        {
            frame.setExtendedState(Frame.NORMAL);

            if (maximizeRestoreBounds != null)
            {
                frame.setBounds(
                        maximizeRestoreBounds
                );

                maximizeRestoreBounds = null;
            }
        }
        else
        {
            maximizeRestoreBounds =
                    frame.getBounds();

            frame.setExtendedState(
                    Frame.MAXIMIZED_BOTH
            );
        }

        updateMaximize();
        updateExpansion();
    }

    // ========================================
    // FULLSCREEN BOUNDS PROTECTION
    // ========================================

    private void scheduleCorrection()
    {
        if (fullscreen
                && !switching
                && !correcting
                && fullscreenBounds != null
                && frame != null
                && !frame.getBounds().equals(
                fullscreenBounds)
                && correctionTimer != null)
        {
            correctionTimer.restart();
        }
    }

    private void enforceBounds()
    {
        if (!fullscreen
                || switching
                || correcting
                || frame == null
                || fullscreenBounds == null
                || !frame.isDisplayable()
                || frame.getBounds().equals(
                fullscreenBounds))
        {
            return;
        }

        correcting = true;

        try
        {
            frame.setBounds(fullscreenBounds);
            frame.validate();
            frame.repaint();
        }
        finally
        {
            correcting = false;
        }

        updateExpansion();
    }

    // ========================================
    // RELEASE FULLSCREEN DEVICE
    // ========================================

    private void releaseDevice()
    {
        if (device != null
                && device.getFullScreenWindow() == frame)
        {
            device.setFullScreenWindow(null);
        }
    }

    // ========================================
    // OBS-COMPATIBLE FULLSCREEN
    // ========================================

    private void applyFullscreen()
    {
        if (!fullscreen
                || switching
                || device == null
                || graphics == null
                || frame == null)
        {
            return;
        }

        switching = true;

        correctionTimer.stop();

        if (buttonDragging)
        {
            cancelButtonDrag();
            saveButtonPosition();
        }

        updateExpansion();

        try
        {
            boolean compatibility =
                    config.obsCompatibilityMode();

            boolean hideTaskbar =
                    config.hideTaskbar();

            // Release Java fullscreen only if
            // this window currently owns it.

            releaseDevice();

            if (frame.getExtendedState() != Frame.NORMAL)
            {
                frame.setExtendedState(Frame.NORMAL);
            }

            // Preserve the monitor selected when
            // entering fullscreen.

            fullscreenBounds =
                    new Rectangle(graphics.getBounds());

            if (hideTaskbar)
            {
                frame.setAlwaysOnTop(true);

                if (!compatibility)
                {
                    // Legacy fullscreen implementation.

                    device.setFullScreenWindow(frame);
                }

                // OBS compatibility mode avoids
                // requesting Java fullscreen.
            }
            else
            {
                Insets insets =
                        Toolkit.getDefaultToolkit()
                                .getScreenInsets(graphics);

                fullscreenBounds.x += insets.left;
                fullscreenBounds.y += insets.top;

                fullscreenBounds.width = Math.max(
                        1,
                        fullscreenBounds.width
                                - insets.left
                                - insets.right
                );

                fullscreenBounds.height = Math.max(
                        1,
                        fullscreenBounds.height
                                - insets.top
                                - insets.bottom
                );

                frame.setAlwaysOnTop(
                        windowedAlwaysOnTop
                );
            }

            // Resize the existing window without
            // disposing or recreating its native peer.

            if (!frame.getBounds().equals(
                    fullscreenBounds))
            {
                frame.setBounds(fullscreenBounds);
            }

            updateControls();

            frame.validate();
            frame.repaint();

            System.out.println(
                    "[Borderless] Fullscreen implementation: "
                            + (compatibility
                            ? "OBS-compatible borderless"
                            : "Legacy fullscreen")
            );

            System.out.println(
                    "[Borderless] Taskbar: "
                            + (hideTaskbar
                            ? "Hidden"
                            : "Visible")
            );

            System.out.println(
                    "[Borderless] Exclusive fullscreen active: "
                            + (device.getFullScreenWindow() == frame)
            );

            System.out.println(
                    "[Borderless] Fullscreen monitor: "
                            + device.getIDstring()
            );

            System.out.println(
                    "[Borderless] Fullscreen bounds: "
                            + fullscreenBounds
            );
        }
        finally
        {
            switching = false;

            scheduleCorrection();
            updateExpansion();
        }
    }

    // ========================================
    // ENTER FULLSCREEN
    // ========================================

    private void enterFullscreen()
    {
        if (fullscreen || frame == null)
        {
            return;
        }

        windowedBounds = frame.getBounds();

        windowedState = frame.getExtendedState();

        windowedAlwaysOnTop =
                frame.isAlwaysOnTop();

        graphics = frame.getGraphicsConfiguration();

        device = graphics.getDevice();

        dragging = false;
        dragOffset = null;

        fullscreen = true;

        // V0.7.8:
        // Remove native snapping integration before
        // switching to fullscreen.

        suspendNativeWindows();

        if (resizeHandler != null)
        {
            resizeHandler.setFullscreen(true);
        }

        applyFullscreen();

        frame.requestFocus();
    }

    // ========================================
    // EXIT FULLSCREEN
    // ========================================

    private void exitFullscreen()
    {
        if (!fullscreen || frame == null)
        {
            return;
        }

        fullscreen = false;

        correctionTimer.stop();

        if (buttonDragging)
        {
            cancelButtonDrag();
            saveButtonPosition();
        }

        releaseDevice();

        device = null;
        graphics = null;
        fullscreenBounds = null;

        frame.setAlwaysOnTop(
                windowedAlwaysOnTop
        );

        frame.setExtendedState(Frame.NORMAL);

        if (windowedBounds != null)
        {
            frame.setBounds(windowedBounds);
        }

        frame.setExtendedState(windowedState);

        if (resizeHandler != null)
        {
            resizeHandler.setFullscreen(false);
        }

        // V0.7.8:
        // Restore native Windows snapping when
        // returning to windowed mode.
        //
        // Do not reinstall during plugin shutdown.

        if (applied)
        {
            updateNativeWindows();
        }

        updateControls();

        frame.validate();
        frame.repaint();
        frame.requestFocus();

        windowedBounds = null;
    }

    // ========================================
    // HOTKEY MATCHING
    // ========================================

    private boolean matches(
            Keybind k,
            KeyEvent e)
    {
        return k != null
                && !Keybind.NOT_SET.equals(k)
                && k.matches(e);
    }

    // ========================================
    // KEYBOARD HOTKEYS
    // ========================================

    private final KeyEventDispatcher keys =
            e ->
            {
                if (!applied || frame == null)
                {
                    return false;
                }

                int code = e.getKeyCode();

                if (e.getID() == KeyEvent.KEY_RELEASED)
                {
                    pressed.remove(code);

                    if (consumed.remove(code))
                    {
                        e.consume();
                        return true;
                    }

                    return false;
                }

                if (!frame.isFocused()
                        || e.getID() != KeyEvent.KEY_PRESSED)
                {
                    return false;
                }

                if (consumed.contains(code))
                {
                    e.consume();
                    return true;
                }

                boolean first = pressed.add(code);

                if (matches(
                        config.fullscreenHotkey(),
                        e))
                {
                    consumed.add(code);

                    if (first)
                    {
                        configManager.setConfiguration(
                                GROUP,
                                "fullscreen",
                                !config.fullscreen()
                        );
                    }

                    e.consume();
                    return true;
                }

                if (fullscreen
                        && matches(
                        config.taskbarHotkey(),
                        e))
                {
                    consumed.add(code);

                    if (first)
                    {
                        configManager.setConfiguration(
                                GROUP,
                                "hideTaskbar",
                                !config.hideTaskbar()
                        );
                    }

                    e.consume();
                    return true;
                }

                return false;
            };

    // ========================================
    // WINDOW FOCUS
    // ========================================

    private final WindowAdapter focusListener =
            new WindowAdapter()
            {
                @Override
                public void windowLostFocus(WindowEvent e)
                {
                    if (!switching)
                    {
                        pressed.clear();
                        consumed.clear();
                    }

                    dragging = false;
                    dragOffset = null;

                    if (buttonDragging)
                    {
                        cancelButtonDrag();
                        saveButtonPosition();
                    }

                    if (resizeHandler != null)
                    {
                        resizeHandler.cancelResize();
                    }

                    SwingUtilities.invokeLater(
                            () -> updateExpansion()
                    );
                }

                @Override
                public void windowGainedFocus(WindowEvent e)
                {
                    SwingUtilities.invokeLater(
                            () -> updateExpansion()
                    );
                }
            };

    // ========================================
    // DRAG HOTKEY
    // ========================================

    private boolean dragHeld(MouseEvent e)
    {
        Keybind k = config.dragHotkey();

        return k != null
                && !Keybind.NOT_SET.equals(k)
                && (k.getKeyCode() == KeyEvent.VK_UNDEFINED
                || pressed.contains(k.getKeyCode()))
                && (e.getModifiersEx() & k.getModifiers())
                == k.getModifiers();
    }

    // ========================================
    // V0.7.8 NATIVE WINDOW DRAGGING
    // ========================================

    private final MouseAdapter dragListener =
            new MouseAdapter()
            {
                @Override
                public void mousePressed(MouseEvent e)
                {
                    if (frame == null
                            || fullscreen
                            || e.isConsumed()
                            || !SwingUtilities.isLeftMouseButton(e)
                            || !dragHeld(e)
                            || (resizeHandler != null
                            && resizeHandler.isResizing()))
                    {
                        return;
                    }

                    // Prefer native Windows dragging.
                    //
                    // Windows handles the move operation
                    // and may provide native Snap Assist.

                    if (beginNativeWindowDrag())
                    {
                        dragging = false;
                        dragOffset = null;

                        e.consume();

                        return;
                    }

                    // Fall back to the original Java
                    // window movement implementation.

                    dragging = true;

                    dragOffset =
                            e.getLocationOnScreen();

                    e.consume();
                }

                @Override
                public void mouseDragged(MouseEvent e)
                {
                    if (!dragging
                            || fullscreen
                            || dragOffset == null
                            || frame == null)
                    {
                        return;
                    }

                    Point p = e.getLocationOnScreen();

                    frame.setLocation(
                            frame.getX()
                                    + p.x - dragOffset.x,
                            frame.getY()
                                    + p.y - dragOffset.y
                    );

                    dragOffset = p;

                    e.consume();
                }

                @Override
                public void mouseReleased(MouseEvent e)
                {
                    if (dragging)
                    {
                        e.consume();
                    }

                    dragging = false;
                    dragOffset = null;
                }
            };

    // ========================================
    // PLUGIN STARTUP
    // ========================================

    @Override
    protected void startUp()
    {
        SwingUtilities.invokeLater(this::enable);
    }

    private void enable()
    {
        if (applied)
        {
            return;
        }

        canvas = client.getCanvas();

        Window w =
                SwingUtilities.getWindowAncestor(canvas);

        if (!(w instanceof JFrame))
        {
            return;
        }

        frame = (JFrame) w;

        JRootPane root = frame.getRootPane();

        originalUndecorated =
                frame.isUndecorated();

        originalStyle =
                root.getWindowDecorationStyle();

        originalDecor =
                root.getClientProperty(DECOR);

        originalMenuBar = frame.getJMenuBar();

        originalMenuVisible =
                originalMenuBar != null
                        && originalMenuBar.isVisible();

        Rectangle bounds = frame.getBounds();

        int state = frame.getExtendedState();

        root.putClientProperty(DECOR, false);

        frame.dispose();

        if (originalMenuBar != null)
        {
            originalMenuBar.setVisible(false);
        }

        root.setWindowDecorationStyle(
                JRootPane.NONE
        );

        frame.setUndecorated(true);

        frame.setExtendedState(Frame.NORMAL);

        frame.setBounds(bounds);

        frame.setVisible(true);

        frame.setExtendedState(state);

        canvas.addMouseListener(dragListener);

        canvas.addMouseMotionListener(
                dragListener
        );

        KeyboardFocusManager
                .getCurrentKeyboardFocusManager()
                .addKeyEventDispatcher(keys);

        frame.addWindowFocusListener(
                focusListener
        );

        frame.addWindowStateListener(
                stateListener
        );

        frame.addComponentListener(
                frameListener
        );

        resizeHandler =
                new BorderlessResizeHandler(
                        frame,
                        config
                );

        resizeHandler.install();

        // Load saved relative button position.

        loadButtonPosition();

        // Fullscreen correction timer.

        correctionTimer = new Timer(
                50,
                e -> enforceBounds()
        );

        correctionTimer.setRepeats(false);

        sidebar = findSidebar(
                frame.getContentPane()
        );

        applied = true;

        if (config.fullscreen())
        {
            enterFullscreen();
        }
        else
        {
            // V0.7.8:
            // Install native integration only after
            // the JFrame's native peer exists.

            installNativeWindows();
        }

        updateControls();

        // Existing sidebar visibility monitoring.

        sidebarTimer = new Timer(
                150,
                e ->
                {
                    if (!applied || frame == null)
                    {
                        return;
                    }

                    if (sidebar == null)
                    {
                        sidebar = findSidebar(
                                frame.getContentPane()
                        );

                        if (sidebar != null)
                        {
                            updateControls();
                        }
                    }

                    updateExpansion();
                }
        );

        sidebarTimer.start();

        frame.revalidate();
        frame.repaint();

        System.out.println(
                "[Borderless] " + VERSION + " enabled"
        );

        System.out.println(
                "[Borderless] OBS compatibility mode: "
                        + config.obsCompatibilityMode()
        );

        System.out.println(
                "[Borderless] Windows snapping enabled: "
                        + config.enableWindowsSnapping()
        );

        System.out.println(
                "[Borderless] Native dragging enabled: "
                        + config.nativeWindowDragging()
        );

        System.out.println(
                "[Borderless] Native Windows integration active: "
                        + (nativeWindowsHandler != null
                        && nativeWindowsHandler.isActive())
        );

        System.out.println(
                "[Borderless] Sidebar detected: "
                        + (sidebar != null)
        );

        System.out.println(
                "[Borderless] Expansion button position: "
                        + buttonPositionX
                        + ", "
                        + buttonPositionY
        );
    }

    // ========================================
    // CONFIGURATION CHANGES
    // ========================================

    @Subscribe
    public void onConfigChanged(ConfigChanged e)
    {
        if (!GROUP.equals(e.getGroup()))
        {
            return;
        }

        String key = e.getKey();

        if (savingButtonPosition
                && ("buttonPositionX".equals(key)
                || "buttonPositionY".equals(key)))
        {
            return;
        }

        SwingUtilities.invokeLater(() ->
        {
            if (!applied)
            {
                return;
            }

            switch (key)
            {
                case "fullscreen":

                    if (config.fullscreen())
                    {
                        enterFullscreen();
                    }
                    else
                    {
                        exitFullscreen();
                    }

                    break;

                // OBS compatibility and taskbar
                // settings are applied immediately.

                case "hideTaskbar":
                case "obsCompatibilityMode":

                    if (fullscreen)
                    {
                        applyFullscreen();
                    }

                    break;

                // V0.7.8:
                // Native Windows integration settings.

                case "enableWindowsSnapping":
                case "nativeWindowDragging":

                    dragging = false;
                    dragOffset = null;

                    updateNativeWindows();

                    break;

                // Sidebar controls.

                case "showTitlebarControls":
                case "showFullscreenControls":
                case "persistentSidebarToggle":

                    updateControls();

                    break;

                // Expansion button movement.

                case "allowButtonRepositioning":
                case "lockButtonPosition":
                case "repositionHotkey":

                    if (buttonDragging)
                    {
                        cancelButtonDrag();
                        saveButtonPosition();
                    }

                    updateExpansionTooltip();
                    updateExpansion();

                    break;

                case "rememberButtonPosition":

                    if (config.rememberButtonPosition())
                    {
                        saveButtonPosition();
                    }

                    updateExpansion();

                    break;

                case "buttonPositionX":
                case "buttonPositionY":

                    if (!buttonDragging
                            && config.rememberButtonPosition())
                    {
                        loadButtonPosition();
                        updateExpansion();
                    }

                    break;
            }
        });
    }

    // ========================================
    // PLUGIN SHUTDOWN
    // ========================================

    @Override
    protected void shutDown()
    {
        SwingUtilities.invokeLater(this::restore);
    }

    private void restore()
    {
        if (!applied || frame == null)
        {
            return;
        }

        applied = false;

        // V0.7.8:
        // Remove the native window procedure before
        // disposing or recreating the JFrame.

        removeNativeWindows();

        if (buttonDragging)
        {
            cancelButtonDrag();
        }

        saveButtonPosition();

        if (sidebarTimer != null)
        {
            sidebarTimer.stop();
            sidebarTimer = null;
        }

        if (correctionTimer != null)
        {
            correctionTimer.stop();
        }

        // Remove movable expansion button.

        if (expansionButton != null)
        {
            expansionButton.removeMouseListener(
                    expansionDragListener
            );

            expansionButton.removeMouseMotionListener(
                    expansionDragListener
            );

            JPopupMenu popup =
                    expansionButton.getComponentPopupMenu();

            if (popup != null)
            {
                popup.setVisible(false);
            }

            expansionButton.setComponentPopupMenu(null);

            expansionButton = null;
        }

        if (expansionWindow != null)
        {
            expansionWindow.dispose();
            expansionWindow = null;
        }

        removeControls();

        if (fullscreen && frame.isDisplayable())
        {
            exitFullscreen();
        }

        releaseDevice();

        fullscreen = false;
        switching = false;
        correcting = false;

        device = null;
        graphics = null;
        fullscreenBounds = null;

        if (resizeHandler != null)
        {
            resizeHandler.uninstall();
            resizeHandler = null;
        }

        canvas.removeMouseListener(
                dragListener
        );

        canvas.removeMouseMotionListener(
                dragListener
        );

        KeyboardFocusManager
                .getCurrentKeyboardFocusManager()
                .removeKeyEventDispatcher(keys);

        frame.removeWindowFocusListener(
                focusListener
        );

        frame.removeWindowStateListener(
                stateListener
        );

        frame.removeComponentListener(
                frameListener
        );

        pressed.clear();
        consumed.clear();

        dragging = false;
        dragOffset = null;

        buttonDragging = false;
        buttonDragOffset = null;
        suppressExpansionClick = false;

        refreshQueued = false;

        // Restore original RuneLite decorations.

        if (frame.isDisplayable())
        {
            Rectangle bounds = frame.getBounds();

            int state = frame.getExtendedState();

            JRootPane root = frame.getRootPane();

            frame.dispose();

            frame.setUndecorated(
                    originalUndecorated
            );

            root.setWindowDecorationStyle(
                    originalStyle
            );

            root.putClientProperty(
                    DECOR,
                    originalDecor
            );

            if (originalMenuBar != null)
            {
                frame.setJMenuBar(
                        originalMenuBar
                );

                originalMenuBar.setVisible(
                        originalMenuVisible
                );
            }

            frame.setExtendedState(Frame.NORMAL);

            frame.setBounds(bounds);

            frame.setVisible(true);

            frame.setExtendedState(state);

            frame.revalidate();
            frame.repaint();
        }

        // Retry native cleanup if the original
        // window destruction completed removal.

        if (nativeWindowsHandler != null)
        {
            removeNativeWindows();
        }

        frame = null;
        canvas = null;
        sidebar = null;
        originalMenuBar = null;
        windowedBounds = null;
        maximizeRestoreBounds = null;
        correctionTimer = null;

        System.out.println(
                "[Borderless] " + VERSION + " disabled"
        );
    }
}
