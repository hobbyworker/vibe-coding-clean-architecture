# vibe-coding-clean-architecture

A to-do app that syncs between devices, written by telling Claude Code what to do, with the structure kept by
rules it can read and checks it cannot skip. The example of a series on
[hobbyworker.me](https://hobbyworker.me/en/posts/2026-12-29-vibe-coding-clean-architecture-1-why-structure-collapses/).

| Folder | What |
|---|---|
| [`CLAUDE.md`](CLAUDE.md), [`.claude/rules/`](.claude/rules) | What Claude is told: commands, decisions, and a rule file per layer, read only when that layer is touched |
| [`.claude/settings.json`](.claude/settings.json) | What Claude cannot skip: a Stop hook that runs the check, and the files it may not edit |
| [`.claude/skills/`](.claude/skills) | `/add-feature`, the steps for one more feature |
| [`spec/`](spec) | What the app does, the names, the API, and the scenarios that decide when work is done |
| [`docs/plan.md`](docs/plan.md) | The plan Claude made and followed, one step per session |
| [`tools/`](tools) | The check between the layers, and its tests |
| [`android/`](android) | The app: Jetpack Compose (MVVM), Room. One Gradle module per layer |
| [`server/`](server) | The sync server: FastAPI, SQLite. One package per layer |

## Follow the series

Each tag is the state at the end of that post.

| Tag | State |
|---|---|
| `part-3` | The guide, the checks, the first spec and empty modules. No code yet: start here to build it yourself |
| `part-4` | The app and the server work |
| `part-5` | Due dates, and a button that deletes the done to-dos |
| `part-6` | What a review and using the app by hand found, fixed; the guide corrected |

```sh
git switch -c my-app part-3
```

Your run will differ from the one in the posts. `spec/` and `mise run ci` are what decide whether it is done.

## Run

Needs [mise](https://mise.jdx.dev/) (it installs Java, Python and uv) and, for the app, the Android SDK. The first
time, run `mise trust` in this folder.

```sh
mise run check   # the rules between the layers
mise run ci      # everything: the check, all tests, and the app built
mise run serve   # the server on http://127.0.0.1:8000
```

With the server running and an emulator open, install the app:

```sh
cd android
mise exec -- ./gradlew :app:installDebug
```

The app talks to `http://10.0.2.2:8000`, which is your computer as the emulator sees it. For another address, add
`-PtodoServerUrl=http://10.0.2.2:8001`. On Android 17 the app asks to connect to nearby devices; allow it, or it cannot
reach the server on your computer.

The server has no login and is meant for your own computer. Do not put it on the internet as it is.

## License

[MIT](LICENSE). What each layer is for, and the same app in other languages and frameworks:
[clean-architecture-examples](https://github.com/hobbyworker/clean-architecture-examples).
