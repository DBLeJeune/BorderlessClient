package com.example;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.MouseEvent;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

public class BorderlessResizeHandler
        implements AWTEventListener
{
    private final JFrame frame;
    private final BorderlessClientConfig config;

    private int direction = Cursor.DEFAULT_CURSOR;

    private boolean resizing;
    private boolean fullscreen;

    private Point startMouse;
    private Rectangle startBounds;

    private Component cursorComponent;
    private Cursor originalComponentCursor;

    public BorderlessResizeHandler(
            JFrame frame,
            BorderlessClientConfig config)
    {
        this.frame = frame;
        this.config = config;
    }

    public void install()
    {
        Toolkit.getDefaultToolkit()
                .addAWTEventListener(
                        this,
                        AWTEvent.MOUSE_EVENT_MASK
                                | AWTEvent.MOUSE_MOTION_EVENT_MASK
                );
    }

    public void uninstall()
    {
        Toolkit.getDefaultToolkit()
                .removeAWTEventListener(this);

        cancelResize();
    }

    public void setFullscreen(boolean fullscreen)
    {
        this.fullscreen = fullscreen;

        if (fullscreen)
        {
            cancelResize();
        }
    }

    public void cancelResize()
    {
        resizing = false;
        direction = Cursor.DEFAULT_CURSOR;

        startMouse = null;
        startBounds = null;

        restoreCursor();
    }

    private void restoreCursor()
    {
        if (cursorComponent != null)
        {
            cursorComponent.setCursor(
                    originalComponentCursor
            );

            cursorComponent = null;
            originalComponentCursor = null;
        }
    }

    private void updateCursor(
            Component source,
            int cursorDirection)
    {
        if (cursorDirection == Cursor.DEFAULT_CURSOR)
        {
            restoreCursor();
            return;
        }

        if (cursorComponent != source)
        {
            restoreCursor();

            cursorComponent = source;

            originalComponentCursor =
                    source.isCursorSet()
                            ? source.getCursor()
                            : null;
        }

        switch (cursorDirection)
        {
            case Cursor.N_RESIZE_CURSOR:
                source.setCursor(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR));
                break;

            case Cursor.NE_RESIZE_CURSOR:
                source.setCursor(Cursor.getPredefinedCursor(Cursor.NE_RESIZE_CURSOR));
                break;

            case Cursor.E_RESIZE_CURSOR:
                source.setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
                break;

            case Cursor.SE_RESIZE_CURSOR:
                source.setCursor(Cursor.getPredefinedCursor(Cursor.SE_RESIZE_CURSOR));
                break;

            case Cursor.S_RESIZE_CURSOR:
                source.setCursor(Cursor.getPredefinedCursor(Cursor.S_RESIZE_CURSOR));
                break;

            case Cursor.SW_RESIZE_CURSOR:
                source.setCursor(Cursor.getPredefinedCursor(Cursor.SW_RESIZE_CURSOR));
                break;

            case Cursor.W_RESIZE_CURSOR:
                source.setCursor(Cursor.getPredefinedCursor(Cursor.W_RESIZE_CURSOR));
                break;

            case Cursor.NW_RESIZE_CURSOR:
                source.setCursor(Cursor.getPredefinedCursor(Cursor.NW_RESIZE_CURSOR));
                break;

            default:
                restoreCursor();
                break;
        }
    }

    @Override
    public void eventDispatched(AWTEvent event)
    {
        if (!(event instanceof MouseEvent))
        {
            return;
        }

        MouseEvent mouse = (MouseEvent) event;

        if (!(mouse.getSource() instanceof Component))
        {
            return;
        }

        Component source =
                (Component) mouse.getSource();

        if (source != frame
                && SwingUtilities.getWindowAncestor(source)
                != frame)
        {
            return;
        }

        if (fullscreen || !config.enableResizing())
        {
            cancelResize();
            return;
        }

        switch (mouse.getID())
        {
            case MouseEvent.MOUSE_MOVED:

                direction = getResizeDirection(
                        mouse.getLocationOnScreen()
                );

                updateCursor(source, direction);

                break;

            case MouseEvent.MOUSE_EXITED:

                if (!resizing)
                {
                    restoreCursor();
                }

                break;

            case MouseEvent.MOUSE_PRESSED:

                if (!SwingUtilities
                        .isLeftMouseButton(mouse))
                {
                    break;
                }

                direction = getResizeDirection(
                        mouse.getLocationOnScreen()
                );

                if (direction != Cursor.DEFAULT_CURSOR)
                {
                    resizing = true;

                    startMouse =
                            mouse.getLocationOnScreen();

                    startBounds =
                            frame.getBounds();

                    mouse.consume();
                }

                break;

            case MouseEvent.MOUSE_DRAGGED:

                if (resizing)
                {
                    resize(
                            mouse.getLocationOnScreen()
                    );

                    mouse.consume();
                }

                break;

            case MouseEvent.MOUSE_RELEASED:

                if (resizing)
                {
                    cancelResize();
                    mouse.consume();
                }

                break;

            default:
                break;
        }
    }

    private int getResizeDirection(Point mouse)
    {
        Rectangle bounds = frame.getBounds();

        if (!bounds.contains(mouse))
        {
            return Cursor.DEFAULT_CURSOR;
        }

        int border = config.resizeBorder();

        int x = mouse.x - bounds.x;
        int y = mouse.y - bounds.y;

        boolean left = x < border;

        boolean right =
                x >= bounds.width - border;

        boolean top = y < border;

        boolean bottom =
                y >= bounds.height - border;

        if (top && left)
            return Cursor.NW_RESIZE_CURSOR;

        if (top && right)
            return Cursor.NE_RESIZE_CURSOR;

        if (bottom && left)
            return Cursor.SW_RESIZE_CURSOR;

        if (bottom && right)
            return Cursor.SE_RESIZE_CURSOR;

        if (left)
            return Cursor.W_RESIZE_CURSOR;

        if (right)
            return Cursor.E_RESIZE_CURSOR;

        if (top)
            return Cursor.N_RESIZE_CURSOR;

        if (bottom)
            return Cursor.S_RESIZE_CURSOR;

        return Cursor.DEFAULT_CURSOR;
    }

    private void resize(Point mouse)
    {
        if (startMouse == null
                || startBounds == null)
        {
            return;
        }

        int dx = mouse.x - startMouse.x;
        int dy = mouse.y - startMouse.y;

        Rectangle bounds =
                new Rectangle(startBounds);

        boolean west =
                direction == Cursor.W_RESIZE_CURSOR
                        || direction == Cursor.NW_RESIZE_CURSOR
                        || direction == Cursor.SW_RESIZE_CURSOR;

        boolean east =
                direction == Cursor.E_RESIZE_CURSOR
                        || direction == Cursor.NE_RESIZE_CURSOR
                        || direction == Cursor.SE_RESIZE_CURSOR;

        boolean north =
                direction == Cursor.N_RESIZE_CURSOR
                        || direction == Cursor.NW_RESIZE_CURSOR
                        || direction == Cursor.NE_RESIZE_CURSOR;

        boolean south =
                direction == Cursor.S_RESIZE_CURSOR
                        || direction == Cursor.SW_RESIZE_CURSOR
                        || direction == Cursor.SE_RESIZE_CURSOR;

        if (west)
        {
            bounds.x += dx;
            bounds.width -= dx;
        }

        if (east)
        {
            bounds.width += dx;
        }

        if (north)
        {
            bounds.y += dy;
            bounds.height -= dy;
        }

        if (south)
        {
            bounds.height += dy;
        }

        Dimension minimum =
                frame.getMinimumSize();

        int minWidth =
                Math.max(300, minimum.width);

        int minHeight =
                Math.max(200, minimum.height);

        if (bounds.width < minWidth)
        {
            if (west)
            {
                bounds.x =
                        startBounds.x
                                + startBounds.width
                                - minWidth;
            }

            bounds.width = minWidth;
        }

        if (bounds.height < minHeight)
        {
            if (north)
            {
                bounds.y =
                        startBounds.y
                                + startBounds.height
                                - minHeight;
            }

            bounds.height = minHeight;
        }

        frame.setBounds(bounds);
    }
    public boolean isResizing()
    {
        return resizing;
    }
}