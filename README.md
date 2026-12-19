# SDL3 X11 Fix (Fabric 26.4.x)

A lightweight client-side Fabric mod for **Minecraft 26.4 / 26.4.1** that fixes infinite Vulkan swapchain creation loops on **Linux Wayland** systems running **legacy NVIDIA drivers** (such as `470.x`).

## Why is this needed?
Minecraft 26.4 migrated to SDL3 and defaults to native Wayland on Linux. Legacy NVIDIA drivers (e.g. `470.256.02`) cannot create a Vulkan swapchain on `VK_KHR_wayland_surface`, causing the game to hang/loop on startup unless `SDL_VIDEODRIVER=x11` is manually configured in the launcher.

## How it works
Before Minecraft calls `SDL_Init(SDL_INIT_VIDEO)` inside `RenderSystem.initBackendSystem()`, this mod automatically checks:
1. The OS is **Linux**.
2. The session is running on **Wayland** (`WAYLAND_DISPLAY` or `XDG_SESSION_TYPE=wayland`) with **XWayland** (`DISPLAY`) available.
3. An NVIDIA kernel driver older than `555` (configurable) is loaded via `/sys/module/nvidia/version` (or `/proc/driver/nvidia/version`).
4. No explicit `SDL_VIDEO_DRIVER` / `SDL_VIDEODRIVER` environment override is already set.

When all conditions match, it sets the SDL3 hint `SDL_VIDEO_DRIVER=x11` so the game launches cleanly over XWayland without requiring launcher environment variables.

## Configuration
Generated at `config/sdl3-x11-fix.properties` on first launch:
- `mode`: `auto` (default) | `force_x11` | `disabled`
- `maxLegacyNvidiaMajor`: `555` (NVIDIA driver major versions strictly below this value trigger X11 on Wayland)
- `respectEnvOverride`: `true` (respects explicit `SDL_VIDEODRIVER` / `SDL_VIDEO_DRIVER` env vars)

## Building
Requires JDK 25+ and a local Minecraft 26.4 / 26.4.1 + Fabric Loader 0.20.x installation (`~/.sklauncher` or `~/.minecraft`):
```bash
./build.sh
```
Output JAR: `build/libs/sdl3_x11_fix-mc26.4.x-1.0.1.jar`
