# LVM for Antigravity

`lvm` is an Antigravity plugin for Gradle builds that use [LVM](https://github.com/Lavmee/LVM-KMP)'s convention plugins. It teaches the agent how LVM builds are structured and how to inspect, check, upgrade and create them using the `lvm` command.

## Prerequisites

Install the `lvm` command on your `PATH`; see [Install](https://github.com/Lavmee/LVM-KMP/blob/main/docs/tui.md#install).

## Skills

| Command | What the agent does |
|---|---|
| `/lvm-conventions` | Explains how a build with LVM works: where each value of `lvm { }` comes from, the plugins and their declarations in the root project, the `lvmLibs` catalog, the flat source layout and where secrets belong |
| `/lvm-check` | Runs `lvm check`, reports the errors and warnings with their files, and applies the fixes you agree to |
| `/lvm-upgrade` | Reads the release notes up to the target version, runs `lvm upgrade --dry-run`, and applies the upgrade once you agree, then checks and builds the build |
| `/lvm-new` | Creates a build with `lvm new` after agreeing on its options with you, or adds a module set up like the build's other modules |

## Documentation

See [The Antigravity plugin](https://github.com/Lavmee/LVM-KMP/blob/main/docs/antigravity.md) for installation, usage and development details.
