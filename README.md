# vibe-coding-clean-architecture

A to-do app that syncs between devices, written by telling Claude Code what to do, with the structure kept by
rules it can read and checks it cannot skip.

| Folder | What |
|---|---|
| [`CLAUDE.md`](CLAUDE.md), [`.claude/`](.claude) | What Claude is told: commands, decisions, a rule file per layer, the Stop hook |
| [`spec/`](spec) | What the app does, the names, the API, and the scenarios that decide when work is done |
| [`tools/`](tools) | The check between the layers, and its tests |
| [`android/`](android) | The app: Jetpack Compose (MVVM), Room |
| [`server/`](server) | The sync server: FastAPI, SQLite |

Needs [mise](https://mise.jdx.dev/) and, for the app, the Android SDK. The first time, run `mise trust` in this folder.

```sh
mise run check   # the rules between the layers
mise run ci      # everything
mise run serve   # the server on http://127.0.0.1:8000
```
