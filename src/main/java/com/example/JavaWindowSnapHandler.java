package com.example;

import java.awt.*;
import javax.swing.JFrame;

final class JavaWindowSnapHandler
{
    private JavaWindowSnapHandler() {}

    static Rectangle workArea(GraphicsConfiguration gc)
    {
        Rectangle screen = gc.getBounds();
        Insets i = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        return new Rectangle(screen.x + i.left, screen.y + i.top,
                Math.max(1, screen.width - i.left - i.right),
                Math.max(1, screen.height - i.top - i.bottom));
    }

    static Rectangle target(Rectangle screen, Rectangle work, Rectangle window,
                            Point pointer, int distance, Dimension minimum)
    {
        int d = Math.max(4, Math.min(64, distance));
        // Pointer edges take precedence; otherwise accept a window edge crossing
        // the usable desktop boundary while the pointer remains on this monitor.
        boolean left = pointer.x <= work.x + d;
        boolean right = pointer.x >= work.x + work.width - 1 - d;
        boolean top = pointer.y <= work.y + d;
        boolean bottom = pointer.y >= work.y + work.height - 1 - d;
        if (!left && !right && !top && !bottom)
        {
            left = window.x <= work.x + d;
            right = window.x + window.width >= work.x + work.width - d;
            top = window.y <= work.y + d;
            bottom = window.y + window.height >= work.y + work.height - d;
        }
        if (left && right) { left = pointer.x < screen.getCenterX(); right = !left; }
        if (top && bottom) { top = pointer.y < screen.getCenterY(); bottom = !top; }
        if (!left && !right && !top) return null;
        Rectangle r = new Rectangle(work);
        if (left || right)
        {
            r.width = Math.min(work.width, Math.max(minimum.width, left ? work.width / 2 : work.width - work.width / 2));
            if (right) r.x = work.x + work.width - r.width;
            if (top || bottom)
            {
                r.height = Math.min(work.height, Math.max(minimum.height, top ? work.height / 2 : work.height - work.height / 2));
                if (bottom) r.y = work.y + work.height - r.height;
            }
        }
        if (minimum.width > work.width || minimum.height > work.height) return null;
        return r;
    }

    static void snap(JFrame frame, Point pointer, int distance)
    {
        // Use the captured release coordinates, not a later pointer sample.
        for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices())
        {
            GraphicsConfiguration gc = device.getDefaultConfiguration();
            Rectangle screen = gc.getBounds();
            if (!screen.contains(pointer)) continue;
            Rectangle r = target(screen, workArea(gc), frame.getBounds(), pointer, distance, frame.getMinimumSize());
            System.out.println("[Borderless] Snap pointer=" + pointer + " minimum=" + frame.getMinimumSize() + " target=" + r);
            if (r != null)
            {
                frame.setExtendedState(Frame.NORMAL);
                frame.setBounds(r);
                frame.validate();
                frame.repaint();
                System.out.println("[Borderless] Snap applied bounds=" + frame.getBounds());
            }
            return;
        }
        System.out.println("[Borderless] Snap skipped: pointer outside monitor bounds " + pointer);
    }
}
