# The Antigravity plugin

`lvm` is an [Antigravity plugin](https://antigravity.google/docs/plugins) for Gradle builds that use LVM's plugins. It teaches Antigravity how such a build is set up and how to work on it with the [`lvm` command](tui.md): the agent reads the build's modules and values of `lvm { }` with `lvm report` instead of guessing, checks changes with `lvm check`, moves the build to a new LVM release with a dry run first, and creates builds and modules the way LVM sets them up.

## Install

The plugin needs the `lvm` command on your `PATH`; [Install](tui.md#install) describes how to get it.

Each GitHub Release attaches `lvm-antigravity-plugin-vX.Y.Z.zip`, which holds a top-level `lvm/` directory. Unpack the archive and pass the extracted `lvm` directory to the Antigravity CLI, or copy it directly into `~/.gemini/config/plugins/lvm` for all workspaces or `.agents/plugins/lvm` for one workspace:

```bash
agy plugin install path/to/lvm
```

To install from a checkout of this repository instead:

```bash
agy plugin install path/to/LVM-KMP/antigravity-plugin
```

Manage the installed plugin in the Antigravity App under **Customizations > Installed**, or from the CLI with `agy plugin list`, `agy plugin enable lvm`, `agy plugin disable lvm` and `agy plugin uninstall lvm`.

## Skills

Antigravity loads the plugin's skills automatically when a request needs them. Each skill also runs as a slash command:

| Command | What Antigravity does |
|---|---|
| `/lvm-conventions` | Explains how a build with LVM works: where each value of `lvm { }` comes from, the plugins and their declarations in the root project, the `lvmLibs` catalog, the flat source layout and where secrets belong. Antigravity uses it whenever it works in such a build |
| `/lvm-check` | Runs `lvm check`, reports the errors and warnings with their files, and applies the fixes you agree to |
| `/lvm-upgrade` | Reads the release notes up to the target version, by default the latest release, runs `lvm upgrade --dry-run`, and applies the upgrade once you agree, then checks and builds the build |
| `/lvm-new` | Creates a build with `lvm new` after agreeing on its options with you, or adds a module set up like the build's other modules |

Read-only commands such as `lvm --version`, `lvm report`, `lvm check --json` and `lvm upgrade --dry-run` only read the build. The agent asks before running commands that write files, such as `lvm check --fix` or `lvm upgrade`.

## Develop the plugin

The plugin lives in [`antigravity-plugin/`](../antigravity-plugin). To test local changes, validate and install the directory with `agy`:

```bash
agy plugin validate --strict antigravity-plugin
agy plugin install ./antigravity-plugin
```

The [plugins workflow](../.github/workflows/plugin.yml) runs `agy plugin validate --strict antigravity-plugin` and checks that `version` in [`antigravity-plugin/plugin.json`](../antigravity-plugin/plugin.json) matches `VERSION_NAME` in `gradle.properties`. [Releasing](../RELEASING.md) describes how the plugin's version and release archive change with a release.
