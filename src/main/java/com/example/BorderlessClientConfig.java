
package com.example;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

import net.runelite.client.config.*;

@ConfigGroup("borderlessclient")
public interface BorderlessClientConfig extends Config
{
	// ========================================
	// WINDOW MOVEMENT
	// ========================================

	@ConfigItem(
			keyName = "dragHotkey",
			name = "Drag hotkey",
			description = "Hold this key and left-click to move the window",
			position = 0
	)
	default Keybind dragHotkey()
	{
		return new Keybind(
				KeyEvent.VK_UNDEFINED,
				InputEvent.ALT_DOWN_MASK
		);
	}

	@ConfigItem(
			keyName = "enableResizing",
			name = "Enable resizing",
			description = "Allow resizing the borderless window",
			position = 1
	)
	default boolean enableResizing()
	{
		return true;
	}

	@Range(min = 2, max = 20)
	@ConfigItem(
			keyName = "resizeBorder",
			name = "Resize border width",
			description = "Width of the invisible resize area in pixels",
			position = 2
	)
	default int resizeBorder()
	{
		return 6;
	}

	// ========================================
	// FULLSCREEN SETTINGS
	// ========================================

	@ConfigItem(
			keyName = "fullscreen",
			name = "Borderless fullscreen",
			description = "Enable borderless fullscreen mode",
			position = 3
	)
	default boolean fullscreen()
	{
		return false;
	}

	@ConfigItem(
			keyName = "fullscreenHotkey",
			name = "Fullscreen hotkey",
			description = "Toggle fullscreen mode",
			position = 4
	)
	default Keybind fullscreenHotkey()
	{
		return new Keybind(KeyEvent.VK_F11, 0);
	}

	@ConfigItem(
			keyName = "hideTaskbar",
			name = "Hide taskbar in fullscreen",
			description = "Cover the Windows taskbar",
			position = 5
	)
	default boolean hideTaskbar()
	{
		return true;
	}

	@ConfigItem(
			keyName = "taskbarHotkey",
			name = "Taskbar visibility hotkey",
			description = "Toggle taskbar visibility in fullscreen",
			position = 6
	)
	default Keybind taskbarHotkey()
	{
		return new Keybind(KeyEvent.VK_F10, 0);
	}

	@ConfigItem(
			keyName = "obsCompatibilityMode",
			name = "OBS compatibility mode",
			description = "Avoid exclusive fullscreen transitions "
					+ "to improve recording compatibility",
			position = 7
	)
	default boolean obsCompatibilityMode()
	{
		return true;
	}

	// ========================================
	// WINDOWS INTEGRATION
	// ========================================

	@ConfigSection(
			name = "Windows integration",
			description = "Native Windows window management",
			position = 8
	)
	String windowsSection = "windowsSection";

	@ConfigItem(
			keyName = "enableWindowsSnapping",
			name = "Enable Windows snapping",
			description = "Enable native Windows keyboard snapping "
					+ "and Snap Layouts",
			position = 0,
			section = windowsSection
	)
	default boolean enableWindowsSnapping()
	{
		return true;
	}

	@ConfigItem(
			keyName = "nativeWindowDragging",
			name = "Native window dragging",
			description = "Use experimental native Windows dragging. "
					+ "Disable to use Java window movement.",
			position = 1,
			section = windowsSection
	)
	default boolean nativeWindowDragging()
	{
		return false;
	}

	// ========================================
	// SIDEBAR CONTROLS
	// ========================================

	@ConfigSection(
			name = "Sidebar controls",
			description = "Integrated RuneLite sidebar controls",
			position = 9
	)
	String sidebarSection = "sidebarSection";

	@ConfigItem(
			keyName = "showTitlebarControls",
			name = "Show sidebar window controls",
			description = "Display controls in the existing sidebar",
			position = 0,
			section = sidebarSection
	)
	default boolean showTitlebarControls()
	{
		return false;
	}

	@ConfigItem(
			keyName = "showFullscreenControls",
			name = "Show controls in fullscreen",
			description = "Keep sidebar controls visible in fullscreen",
			position = 1,
			section = sidebarSection
	)
	default boolean showFullscreenControls()
	{
		return false;
	}

	@ConfigItem(
			keyName = "persistentSidebarToggle",
			name = "Persistent sidebar toggle",
			description = "Show an expansion arrow when the sidebar is hidden",
			position = 2,
			section = sidebarSection
	)
	default boolean persistentSidebarToggle()
	{
		return true;
	}

	// ========================================
	// EXPANSION BUTTON POSITIONING
	// ========================================

	@ConfigSection(
			name = "Expansion button positioning",
			description = "Customize the expansion button location",
			position = 10
	)
	String positioningSection = "positioningSection";

	@ConfigItem(
			keyName = "allowButtonRepositioning",
			name = "Allow button repositioning",
			description = "Allow dragging the sidebar expansion button",
			position = 0,
			section = positioningSection
	)
	default boolean allowButtonRepositioning()
	{
		return true;
	}

	@ConfigItem(
			keyName = "repositionHotkey",
			name = "Reposition hotkey",
			description = "Hold this key while dragging the expansion button",
			position = 1,
			section = positioningSection
	)
	default Keybind repositionHotkey()
	{
		return new Keybind(
				KeyEvent.VK_UNDEFINED,
				InputEvent.SHIFT_DOWN_MASK
		);
	}

	@ConfigItem(
			keyName = "rememberButtonPosition",
			name = "Remember button position",
			description = "Save the expansion button position between sessions",
			position = 2,
			section = positioningSection
	)
	default boolean rememberButtonPosition()
	{
		return true;
	}

	@ConfigItem(
			keyName = "lockButtonPosition",
			name = "Lock button position",
			description = "Prevent the expansion button from being moved",
			position = 3,
			section = positioningSection
	)
	default boolean lockButtonPosition()
	{
		return false;
	}

	// ========================================
	// SAVED BUTTON POSITION
	// ========================================

	@ConfigItem(
			keyName = "buttonPositionX",
			name = "Button horizontal position",
			description = "Saved relative horizontal position",
			hidden = true
	)
	default int buttonPositionX()
	{
		return 10000;
	}

	@ConfigItem(
			keyName = "buttonPositionY",
			name = "Button vertical position",
			description = "Saved relative vertical position",
			hidden = true
	)
	default int buttonPositionY()
	{
		return 0;
	}
}
