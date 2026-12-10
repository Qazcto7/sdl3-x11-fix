package com.kazim.sdl3x11fix;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

public record Sdl3X11FixConfig(
        Mode mode,
        int maxLegacyNvidiaMajor,
        boolean respectEnvOverride
) {
    public enum Mode {
        AUTO,
        FORCE_X11,
        DISABLED;

        public static Mode parse(String value) {
            if (value == null) {
                return AUTO;
            }
            return switch (value.trim().toLowerCase(Locale.ROOT)) {
                case "force_x11", "force", "x11", "always" -> FORCE_X11;
                case "disabled", "off", "false", "none" -> DISABLED;
                default -> AUTO;
            };
        }
    }

    private static final String FILE_NAME = "sdl3-x11-fix.properties";
    public static final int DEFAULT_MAX_LEGACY_NVIDIA_MAJOR = 555;

    public static Sdl3X11FixConfig load(Logger logger) {
        Path configPath = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
        Properties props = new Properties();

        if (Files.isRegularFile(configPath)) {
            try (InputStream in = Files.newInputStream(configPath)) {
                props.load(in);
            } catch (IOException e) {
                logger.warn("[SDL3-X11-Fix] Failed to read {}, using defaults.", configPath, e);
            }
        } else {
            props.setProperty("mode", "auto");
            props.setProperty("maxLegacyNvidiaMajor", Integer.toString(DEFAULT_MAX_LEGACY_NVIDIA_MAJOR));
            props.setProperty("respectEnvOverride", "true");
            try {
                Files.createDirectories(configPath.getParent());
                try (OutputStream out = Files.newOutputStream(configPath)) {
                    props.store(out,
                            "SDL3 X11 Fix configuration\n"
                                    + "mode: auto | force_x11 | disabled\n"
                                    + "maxLegacyNvidiaMajor: NVIDIA driver major versions strictly below this value trigger X11 on Wayland (default: 555, covers 470.x)\n"
                                    + "respectEnvOverride: if true, do not override an explicit SDL_VIDEODRIVER or SDL_VIDEO_DRIVER environment variable");
                }
            } catch (IOException e) {
                logger.warn("[SDL3-X11-Fix] Failed to write default config to {}.", configPath, e);
            }
        }

        Mode mode = Mode.parse(props.getProperty("mode", "auto"));
        int maxMajor = DEFAULT_MAX_LEGACY_NVIDIA_MAJOR;
        String rawMax = props.getProperty("maxLegacyNvidiaMajor");
        if (rawMax != null && !rawMax.isBlank()) {
            try {
                maxMajor = Integer.parseInt(rawMax.trim());
            } catch (NumberFormatException e) {
                logger.warn("[SDL3-X11-Fix] Invalid maxLegacyNvidiaMajor '{}', using default {}.",
                        rawMax, DEFAULT_MAX_LEGACY_NVIDIA_MAJOR);
            }
        }
        boolean respectEnv = Boolean.parseBoolean(props.getProperty("respectEnvOverride", "true").trim());

        return new Sdl3X11FixConfig(mode, maxMajor, respectEnv);
    }
}
