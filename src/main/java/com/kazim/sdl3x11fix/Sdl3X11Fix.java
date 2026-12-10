package com.kazim.sdl3x11fix;

import org.lwjgl.sdl.SDLHints;
import org.lwjgl.sdl.SDLVideo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Sdl3X11Fix {
    private static final Logger LOGGER = LoggerFactory.getLogger("SDL3-X11-Fix");
    private static final Path SYS_NVIDIA_VERSION = Path.of("/sys/module/nvidia/version");
    private static final Path PROC_NVIDIA_VERSION = Path.of("/proc/driver/nvidia/version");
    private static final Pattern PROC_VERSION_PATTERN = Pattern.compile("Kernel Module\\s+(\\d+(?:\\.\\d+)*)");
    private static final Pattern MAJOR_VERSION_PATTERN = Pattern.compile("^(\\d+)");

    private static volatile boolean applied = false;

    private Sdl3X11Fix() {
    }

    public static void applyBeforeSdlInit() {
        if (!isLinux()) {
            return;
        }

        Sdl3X11FixConfig config = Sdl3X11FixConfig.load(LOGGER);
        if (config.mode() == Sdl3X11FixConfig.Mode.DISABLED) {
            LOGGER.info("[SDL3-X11-Fix] Disabled via config.");
            return;
        }

        String envVideoDriver = firstNonBlank(System.getenv("SDL_VIDEO_DRIVER"), System.getenv("SDL_VIDEODRIVER"));
        if (config.respectEnvOverride() && envVideoDriver != null) {
            LOGGER.info("[SDL3-X11-Fix] Respecting existing environment video driver setting: '{}'.", envVideoDriver);
            return;
        }

        String x11Display = System.getenv("DISPLAY");
        if (x11Display == null || x11Display.isBlank()) {
            LOGGER.warn("[SDL3-X11-Fix] DISPLAY is not set (no X11/XWayland server detected); skipping x11 fallback.");
            return;
        }

        if (config.mode() == Sdl3X11FixConfig.Mode.FORCE_X11) {
            setX11Hint(!config.respectEnvOverride());
            LOGGER.info("[SDL3-X11-Fix] Mode is force_x11; set SDL_VIDEO_DRIVER=x11 (DISPLAY={}).", x11Display);
            return;
        }

        // AUTO mode: only intervene on Wayland sessions with a legacy NVIDIA driver.
        if (!isWaylandSession()) {
            LOGGER.debug("[SDL3-X11-Fix] Not running in a Wayland session; no action needed.");
            return;
        }

        Optional<String> nvidiaVersionOpt = readNvidiaDriverVersion();
        if (nvidiaVersionOpt.isEmpty()) {
            LOGGER.debug("[SDL3-X11-Fix] No NVIDIA kernel driver detected; keeping default SDL3 video driver.");
            return;
        }

        String nvidiaVersion = nvidiaVersionOpt.get();
        int major = parseMajorVersion(nvidiaVersion);
        if (major < 0) {
            LOGGER.warn("[SDL3-X11-Fix] Could not parse NVIDIA driver version '{}'; skipping.", nvidiaVersion);
            return;
        }

        if (major < config.maxLegacyNvidiaMajor()) {
            setX11Hint(!config.respectEnvOverride());
            LOGGER.info(
                    "[SDL3-X11-Fix] Detected Linux Wayland with legacy NVIDIA driver {} (< {}) and XWayland (DISPLAY={}). "
                            + "Setting SDL_VIDEO_DRIVER=x11 to avoid VK_KHR_wayland_surface Vulkan swapchain failure.",
                    nvidiaVersion,
                    config.maxLegacyNvidiaMajor(),
                    x11Display
            );
        } else {
            LOGGER.debug(
                    "[SDL3-X11-Fix] Detected NVIDIA driver {} (>= {}); keeping default SDL3 video driver.",
                    nvidiaVersion,
                    config.maxLegacyNvidiaMajor()
            );
        }
    }

    public static void logActiveDriverAfterInit() {
        if (!applied) {
            return;
        }
        String current = SDLVideo.SDL_GetCurrentVideoDriver();
        LOGGER.info("[SDL3-X11-Fix] SDL3 initialized with active video driver: '{}'.", current);
    }

    private static void setX11Hint(boolean overridePriority) {
        boolean ok = overridePriority
                ? SDLHints.SDL_SetHintWithPriority(SDLHints.SDL_HINT_VIDEO_DRIVER, "x11", SDLHints.SDL_HINT_OVERRIDE)
                : SDLHints.SDL_SetHint(SDLHints.SDL_HINT_VIDEO_DRIVER, "x11");
        applied = ok;
        if (!ok) {
            LOGGER.warn("[SDL3-X11-Fix] SDL_SetHint(SDL_VIDEO_DRIVER, x11) returned false.");
        }
    }

    private static boolean isLinux() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("linux");
    }

    private static boolean isWaylandSession() {
        String waylandDisplay = System.getenv("WAYLAND_DISPLAY");
        if (waylandDisplay != null && !waylandDisplay.isBlank()) {
            return true;
        }
        String sessionType = System.getenv("XDG_SESSION_TYPE");
        return sessionType != null && "wayland".equalsIgnoreCase(sessionType.trim());
    }

    static Optional<String> readNvidiaDriverVersion() {
        if (Files.isReadable(SYS_NVIDIA_VERSION)) {
            try {
                String content = Files.readString(SYS_NVIDIA_VERSION, StandardCharsets.UTF_8).trim();
                if (!content.isEmpty()) {
                    return Optional.of(content);
                }
            } catch (IOException ignored) {
                // Fall back to /proc/driver/nvidia/version
            }
        }

        if (Files.isReadable(PROC_NVIDIA_VERSION)) {
            try {
                String content = Files.readString(PROC_NVIDIA_VERSION, StandardCharsets.UTF_8);
                Matcher matcher = PROC_VERSION_PATTERN.matcher(content);
                if (matcher.find()) {
                    return Optional.of(matcher.group(1));
                }
            } catch (IOException ignored) {
                // No readable NVIDIA driver version
            }
        }

        return Optional.empty();
    }

    static int parseMajorVersion(String version) {
        if (version == null) {
            return -1;
        }
        Matcher matcher = MAJOR_VERSION_PATTERN.matcher(version.trim());
        if (!matcher.find()) {
            return -1;
        }
        try {
            return Integer.parseInt(matcher.group(1));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a.trim();
        }
        if (b != null && !b.isBlank()) {
            return b.trim();
        }
        return null;
    }
}
