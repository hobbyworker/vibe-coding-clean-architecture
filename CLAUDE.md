# To-do app

A to-do list that stays the same on every device: an Android app and a small sync server.
`spec/` decides what they do. The code follows it.

## Commands

- `mise run check`: the rules between the layers. Takes seconds; run it after every change.
- `mise run test:server`, `mise run test:app`: the tests of one side.
- `mise run ci`: everything. Run it before you say a task is done, and show the result.

## Where things are

- `spec/`: behavior, names, the API, and the scenarios that decide when work is done
- `android/`: one Gradle module per layer: `domain`, `data`, `presentation`, `app`
- `server/src/todo_server/`: one package per layer: `domain`, `data`, `web`, and `container.py`
- `tools/check.py`: what `mise run check` runs

## Decisions the code does not show

- A change in behavior starts in `spec/`. If a request needs behavior the spec does not have, propose the
  change to the spec first and wait for an answer.
- A new user action is a new use case in `domain`, even when it is three lines long.
- When a check or the build stops you, move the code to the layer where it belongs. Do not add a module
  dependency, loosen the check, or change a scenario to get past it.
- Names come from the table in `spec/README.md`. Do not invent a second name for the same role.
