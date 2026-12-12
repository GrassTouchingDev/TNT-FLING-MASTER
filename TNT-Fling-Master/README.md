# TNT FLING MASTER

A client-side manual TNT trajectory and target-guidance mod for Minecraft 26.2 and newer.

## Controls

The default keybindings are configurable under **Options → Controls**:

- **G** — select the lit TNT currently under the crosshair.
- **H** — select the living entity currently under the crosshair.

The action bar reports fuse time, the estimated first collision (or fuse position if no collision is predicted), and manual yaw/pitch correction for the selected TNT and target. For a selected target it also gives a half-second constant-velocity lead estimate; this does not account for acceleration, collisions, or server latency. TNT prediction uses current world collision shapes and velocity, but cannot predict future changes in TNT motion. Look at a player or mob and press **H** to display the guidance. The mod does not turn the camera, switch items, cast, reel, or attack.

## Build

Use Java 25. On Windows, run `gradlew.bat build`; the mod jar is written to `build/libs`.
