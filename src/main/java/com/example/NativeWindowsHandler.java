
package com.example;

import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.CallbackReference;

import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinDef.LPARAM;
import com.sun.jna.platform.win32.WinDef.LRESULT;
import com.sun.jna.platform.win32.WinDef.WPARAM;

import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.swing.JFrame;

@SuppressWarnings({
        "unused",
        "BooleanMethodIsAlwaysInverted",
        "FieldCanBeLocal",
        "LombokGetterMayBeUsed"
})
public final class NativeWindowsHandler
{
    private static final String VERSION = "v0.7.8.1";

    // ========================================
    // WINDOW STYLE CONSTANTS
    // ========================================

    private static final int GWL_STYLE = -16;
    private static final int GWLP_WNDPROC = -4;

    private static final int WS_CAPTION =
            0x00C00000;

    private static final int WS_THICKFRAME =
            0x00040000;

    private static final int WS_SYSMENU =
            0x00080000;

    private static final int WS_MINIMIZEBOX =
            0x00020000;

    private static final int WS_MAXIMIZEBOX =
            0x00010000;

    private static final int WS_VISIBLE =
            0x10000000;

    private static final int WS_MINIMIZE =
            0x20000000;

    private static final int WS_MAXIMIZE =
            0x01000000;

    private static final int STATE_MASK =
            WS_VISIBLE
                    | WS_MINIMIZE
                    | WS_MAXIMIZE;

    // ========================================
    // WINDOWS MESSAGE CONSTANTS
    // ========================================

    private static final int WM_NCCALCSIZE =
            0x0083;

    private static final int WM_NCDESTROY =
            0x0082;

    private static final int WM_CANCELMODE =
            0x001F;

    private static final int WM_SYSCOMMAND =
            0x0112;

    private static final int WM_ENTERSIZEMOVE =
            0x0231;

    private static final int WM_EXITSIZEMOVE =
            0x0232;

    private static final int SC_MOVE =
            0xF010;

    private static final int HTCAPTION = 2;

    private static final int VK_LBUTTON = 0x01;

    // ========================================
    // SETWINDOWPOS FLAGS
    // ========================================

    private static final int SWP_NOSIZE =
            0x0001;

    private static final int SWP_NOMOVE =
            0x0002;

    private static final int SWP_NOZORDER =
            0x0004;

    private static final int SWP_NOACTIVATE =
            0x0010;

    private static final int SWP_FRAMECHANGED =
            0x0020;

    // ========================================
    // CALLBACK LIFETIME PROTECTION
    // ========================================

    private static final Set<NativeWindowsHandler>
            LIVE_HANDLERS = ConcurrentHashMap.newKeySet();

    // ========================================
    // NATIVE WINDOW PROCEDURE
    // ========================================

    public interface WindowProcedure
            extends StdCallLibrary.StdCallCallback
    {
        LRESULT callback(
                HWND hwnd,
                int message,
                WPARAM wParam,
                LPARAM lParam
        );
    }

    // ========================================
    // USER32 INTERFACE
    // ========================================

    public interface WindowsApi
            extends StdCallLibrary
    {
        boolean IsWindow(HWND hwnd);

        int GetWindowLong(
                HWND hwnd,
                int index
        );

        int SetWindowLong(
                HWND hwnd,
                int index,
                int value
        );

        Pointer GetWindowLongPtr(
                HWND hwnd,
                int index
        );

        Pointer SetWindowLongPtr(
                HWND hwnd,
                int index,
                Pointer value
        );

        LRESULT CallWindowProc(
                Pointer previousProcedure,
                HWND hwnd,
                int message,
                WPARAM wParam,
                LPARAM lParam
        );

        LRESULT DefWindowProc(
                HWND hwnd,
                int message,
                WPARAM wParam,
                LPARAM lParam
        );

        boolean SetWindowPos(
                HWND hwnd,
                HWND insertAfter,
                int x,
                int y,
                int width,
                int height,
                int flags
        );

        boolean ReleaseCapture();

        short GetAsyncKeyState(int virtualKey);

        int RegisterWindowMessage(String message);

        boolean PostMessage(
                HWND hwnd,
                int message,
                WPARAM wParam,
                LPARAM lParam
        );
    }

    // ========================================
    // NATIVE STATE
    // ========================================

    private final JFrame frame;

    private WindowsApi api;

    private HWND hwnd;

    private int originalStyle;

    private int nativeDragMessage;

    private volatile Pointer originalProcedure;

    private WindowProcedure procedure;

    private Pointer procedurePointer;

    private volatile boolean installed;

    private volatile boolean borderlessActive;

    private volatile boolean dragRequested;

    private volatile boolean nativeDragging;

    // ========================================
    // CONSTRUCTOR
    // ========================================

    public NativeWindowsHandler(JFrame frame)
    {
        this.frame = frame;
    }

    public boolean isInstalled()
    {
        return installed;
    }

    public boolean isActive()
    {
        return installed && borderlessActive;
    }

    public boolean isNativeDragging()
    {
        return nativeDragging;
    }

    // ========================================
    // INSTALL NATIVE INTEGRATION
    // ========================================

    public boolean install()
    {
        if (installed)
        {
            return true;
        }

        if (!Platform.isWindows()
                || !frame.isDisplayable()
                || Native.POINTER_SIZE != 8)
        {
            return false;
        }

        try
        {
            api = Native.load(
                    "user32",
                    WindowsApi.class,
                    W32APIOptions.DEFAULT_OPTIONS
            );

            hwnd = new HWND(
                    Native.getComponentPointer(frame)
            );

            if (!api.IsWindow(hwnd))
            {
                return false;
            }

            nativeDragMessage =
                    api.RegisterWindowMessage(
                            "BorderlessClient.NativeDrag.v0781"
                    );

            if (nativeDragMessage == 0)
            {
                throw new IllegalStateException(
                        "Unable to register native drag message"
                );
            }

            originalStyle = api.GetWindowLong(
                    hwnd,
                    GWL_STYLE
            );

            originalProcedure =
                    api.GetWindowLongPtr(
                            hwnd,
                            GWLP_WNDPROC
                    );

            if (originalProcedure == null)
            {
                return false;
            }

            procedure = this::windowProcedure;

            procedurePointer =
                    CallbackReference.getFunctionPointer(
                            procedure
                    );

            // Keep the Java callback alive before
            // exposing its address to Windows.

            LIVE_HANDLERS.add(this);

            Native.setLastError(0);

            Pointer previous =
                    api.SetWindowLongPtr(
                            hwnd,
                            GWLP_WNDPROC,
                            procedurePointer
                    );

            if (previous == null)
            {
                LIVE_HANDLERS.remove(this);

                throw new IllegalStateException(
                        "Unable to install native window procedure. "
                                + "Windows error: "
                                + Native.getLastError()
                );
            }

            originalProcedure = previous;

            installed = true;

            resume();

            System.out.println(
                    "[Borderless] Native handler "
                            + VERSION
                            + " installed"
            );

            System.out.println(
                    "[Borderless] Native hit testing: passthrough"
            );

            return true;
        }
        catch (RuntimeException | LinkageError e)
        {
            System.err.println(
                    "[Borderless] Native installation failed: "
                            + e
            );

            uninstall();

            return false;
        }
    }

    // ========================================
    // ENABLE NATIVE WINDOW STYLES
    // ========================================

    public void resume()
    {
        if (!installed
                || hwnd == null
                || !api.IsWindow(hwnd))
        {
            return;
        }

        int currentStyle = api.GetWindowLong(
                hwnd,
                GWL_STYLE
        );

        // Preserve live visibility and window state.
        // Do not restore stale maximize/minimize flags.

        int style =
                (originalStyle & ~STATE_MASK)
                        | (currentStyle & STATE_MASK);

        // Preserve the styles responsible for
        // Windows keyboard snapping and Snap Layouts.

        style |= WS_CAPTION;
        style |= WS_THICKFRAME;
        style |= WS_SYSMENU;
        style |= WS_MINIMIZEBOX;
        style |= WS_MAXIMIZEBOX;

        borderlessActive = true;

        try
        {
            setStyle(style);

            refreshFrame();

            System.out.println(
                    "[Borderless] Native window styles enabled"
            );

            System.out.println(
                    "[Borderless] Native style: 0x"
                            + Integer.toHexString(style)
            );
        }
        catch (RuntimeException e)
        {
            borderlessActive = false;

            throw e;
        }
    }

    // ========================================
    // SUSPEND NATIVE INTEGRATION
    // ========================================

    public void suspend()
    {
        if (!installed
                || hwnd == null
                || !api.IsWindow(hwnd))
        {
            return;
        }

        borderlessActive = false;

        dragRequested = false;

        nativeDragging = false;

        restoreOriginalStyle();

        refreshFrame();

        System.out.println(
                "[Borderless] Native window styles suspended"
        );
    }

    // ========================================
    // STYLE MANAGEMENT
    // ========================================

    private void restoreOriginalStyle()
    {
        int currentStyle = api.GetWindowLong(
                hwnd,
                GWL_STYLE
        );

        int restoredStyle =
                (originalStyle & ~STATE_MASK)
                        | (currentStyle & STATE_MASK);

        setStyle(restoredStyle);
    }

    private void setStyle(int style)
    {
        Native.setLastError(0);

        int previous = api.SetWindowLong(
                hwnd,
                GWL_STYLE,
                style
        );

        int error = Native.getLastError();

        if (previous == 0 && error != 0)
        {
            throw new IllegalStateException(
                    "SetWindowLong failed: " + error
            );
        }
    }

    private void refreshFrame()
    {
        boolean result = api.SetWindowPos(
                hwnd,
                null,
                0,
                0,
                0,
                0,
                SWP_NOMOVE
                        | SWP_NOSIZE
                        | SWP_NOZORDER
                        | SWP_NOACTIVATE
                        | SWP_FRAMECHANGED
        );

        if (!result)
        {
            throw new IllegalStateException(
                    "SetWindowPos failed: "
                            + Native.getLastError()
            );
        }
    }

    // ========================================
    // NATIVE WINDOW PROCEDURE
    // ========================================

    private LRESULT windowProcedure(
            HWND window,
            int message,
            WPARAM wParam,
            LPARAM lParam)
    {
        try
        {
            if (message == WM_NCDESTROY)
            {
                borderlessActive = false;

                installed = false;

                dragRequested = false;

                nativeDragging = false;

                try
                {
                    return callOriginal(
                            window,
                            message,
                            wParam,
                            lParam
                    );
                }
                finally
                {
                    LIVE_HANDLERS.remove(this);
                }
            }

            // Registered message is processed on
            // the native window's owning thread.

            if (nativeDragMessage != 0
                    && message == nativeDragMessage)
            {
                return processNativeDrag(window);
            }

            if (borderlessActive)
            {
                switch (message)
                {
                    case WM_NCCALCSIZE:

                        // Preserve the borderless
                        // client area.

                        return new LRESULT(0);

                    case WM_ENTERSIZEMOVE:

                        nativeDragging = true;

                        dragRequested = false;

                        System.out.println(
                                "[Borderless] Native move loop entered"
                        );

                        break;

                    case WM_EXITSIZEMOVE:

                        nativeDragging = false;

                        dragRequested = false;

                        System.out.println(
                                "[Borderless] Native move loop exited"
                        );

                        break;

                    default:

                        break;
                }
            }

            // V0.7.8.1:
            //
            // Do not override WM_NCHITTEST.
            //
            // Let the original AWT window procedure
            // handle hit testing and normal input.

            return callOriginal(
                    window,
                    message,
                    wParam,
                    lParam
            );
        }
        catch (RuntimeException | LinkageError e)
        {
            System.err.println(
                    "[Borderless] Native procedure error: "
                            + e
            );

            dragRequested = false;

            nativeDragging = false;

            return callOriginal(
                    window,
                    message,
                    wParam,
                    lParam
            );
        }
    }

    private LRESULT callOriginal(
            HWND window,
            int message,
            WPARAM wParam,
            LPARAM lParam)
    {
        Pointer previous = originalProcedure;

        if (previous != null)
        {
            return api.CallWindowProc(
                    previous,
                    window,
                    message,
                    wParam,
                    lParam
            );
        }

        return api.DefWindowProc(
                window,
                message,
                wParam,
                lParam
        );
    }

    // ========================================
    // REQUEST NATIVE DRAGGING
    // ========================================

    public boolean beginNativeDrag()
    {
        if (!isActive()
                || hwnd == null
                || !api.IsWindow(hwnd)
                || nativeDragMessage == 0)
        {
            return false;
        }

        if (nativeDragging || dragRequested)
        {
            return false;
        }

        // Verify that the physical left mouse
        // button is still held.

        if ((api.GetAsyncKeyState(VK_LBUTTON)
                & 0x8000) == 0)
        {
            return false;
        }

        try
        {
            dragRequested = true;

            // Do not call ReleaseCapture here.
            //
            // This method is called from the
            // Java event-dispatch thread.
            //
            // Instead, post a registered message
            // to the native window thread.

            boolean posted = api.PostMessage(
                    hwnd,
                    nativeDragMessage,
                    new WPARAM(0),
                    new LPARAM(0)
            );

            if (!posted)
            {
                dragRequested = false;

                System.err.println(
                        "[Borderless] Native drag request failed"
                );

                return false;
            }

            System.out.println(
                    "[Borderless] Native drag requested"
            );

            return true;
        }
        catch (RuntimeException | LinkageError e)
        {
            dragRequested = false;

            System.err.println(
                    "[Borderless] Native drag request error: "
                            + e
            );

            return false;
        }
    }

    // ========================================
    // PROCESS DRAG ON NATIVE WINDOW THREAD
    // ========================================

    private LRESULT processNativeDrag(HWND window)
    {
        if (!borderlessActive
                || !installed
                || !dragRequested)
        {
            dragRequested = false;

            return new LRESULT(0);
        }

        if ((api.GetAsyncKeyState(VK_LBUTTON)
                & 0x8000) == 0)
        {
            dragRequested = false;

            System.out.println(
                    "[Borderless] Native drag cancelled: "
                            + "mouse button released"
            );

            return new LRESULT(0);
        }

        try
        {
            // Cancel the previous AWT mouse mode
            // on the correct native thread.

            callOriginal(
                    window,
                    WM_CANCELMODE,
                    new WPARAM(0),
                    new LPARAM(0)
            );

            boolean released =
                    api.ReleaseCapture();

            System.out.println(
                    "[Borderless] Native mouse capture released: "
                            + released
            );

            // Initiate a Windows-managed movement
            // operation instead of posting a
            // synthetic non-client mouse click.

            System.out.println(
                    "[Borderless] Starting SC_MOVE"
            );

            return api.DefWindowProc(
                    window,
                    WM_SYSCOMMAND,
                    new WPARAM(SC_MOVE | HTCAPTION),
                    new LPARAM(0)
            );
        }
        finally
        {
            dragRequested = false;

            nativeDragging = false;

            System.out.println(
                    "[Borderless] Native move command completed"
            );
        }
    }

    // ========================================
    // REMOVE NATIVE INTEGRATION
    // ========================================

    public void uninstall()
    {
        borderlessActive = false;

        dragRequested = false;

        nativeDragging = false;

        if (api == null || hwnd == null)
        {
            installed = false;

            LIVE_HANDLERS.remove(this);

            return;
        }

        try
        {
            if (!api.IsWindow(hwnd))
            {
                installed = false;

                LIVE_HANDLERS.remove(this);

                return;
            }

            if (!installed)
            {
                LIVE_HANDLERS.remove(this);

                return;
            }

            Pointer current =
                    api.GetWindowLongPtr(
                            hwnd,
                            GWLP_WNDPROC
                    );

            if (procedurePointer == null
                    || !procedurePointer.equals(current)
                    || originalProcedure == null)
            {
                // Another native component may
                // have installed its own callback.
                //
                // Do not overwrite that callback
                // chain or release our Java callback.

                System.err.println(
                        "[Borderless] Native callback chain "
                                + "changed externally"
                );

                return;
            }

            Native.setLastError(0);

            Pointer previous =
                    api.SetWindowLongPtr(
                            hwnd,
                            GWLP_WNDPROC,
                            originalProcedure
                    );

            if (previous == null)
            {
                System.err.println(
                        "[Borderless] Unable to restore "
                                + "original window procedure. "
                                + "Windows error: "
                                + Native.getLastError()
                );

                return;
            }

            installed = false;

            try
            {
                restoreOriginalStyle();

                refreshFrame();
            }
            finally
            {
                LIVE_HANDLERS.remove(this);
            }

            System.out.println(
                    "[Borderless] Native Windows integration removed"
            );
        }
        catch (RuntimeException | LinkageError e)
        {
            System.err.println(
                    "[Borderless] Native cleanup failed: "
                            + e
            );
        }
    }
}
