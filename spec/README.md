# Spec

What this app is, decided before the code: what it does, the roles its parts play and their names, the layers, how sync works, and the API between the app and the server. When the behavior changes, this folder changes first and the code follows.

- [`openapi.yaml`](openapi.yaml): the API the server implements and the app calls
- [`scenarios.md`](scenarios.md): the behavior the server and the app must pass
- [`api-tests/`](api-tests): the server scenarios as HTTP tests

## The app

A to-do list you can use on several devices. Each device keeps its own copy in a local database, so the app keeps working without a connection. When it is online, it exchanges changes with the server, so every device ends up with the same list.

Out of scope: accounts and sign-in. A server keeps one list, and every device that talks to it shares that list.

## A to-do

| Field | Type | Rule |
|---|---|---|
| `id` | UUID, lowercase string | Made by the device that creates the to-do. Never changes. |
| `title` | string | Leading and trailing whitespace is removed; the result must be 1–200 Unicode code points. |
| `isDone` | boolean | |
| `updatedAt` | timestamp, UTC, milliseconds | Set by the device each time the user changes the to-do. Orders the list; not used to resolve conflicts. |
| `deleted` | boolean | Deleting marks the to-do instead of removing it, so the deletion can reach the other devices. Deleted to-dos are not shown. |

Whitespace in the title rule means the 25 characters with the Unicode `White_Space` property: U+0009–U+000D, U+0020, U+0085, U+00A0, U+1680, U+2000–U+200A, U+2028, U+2029, U+202F, U+205F and U+3000. Other characters, such as U+001C–U+001F or U+200B, are not whitespace and stay.

A title is Unicode text. Some languages' strings (Kotlin, C#, JavaScript) can hold half of a UTF-16 surrogate pair, which is no character: an app treats such a title as breaking the title rule, so it is never saved and never held back by the server refusing it.

The server adds `revision`, an integer, to every change it accepts (see [Sync](#sync)).

The list shows to-dos that are not deleted, most recently changed first (`updatedAt`, newest first).

## Use cases

| Use case | What it does |
|---|---|
| `ObserveTodos` | The current list, updated whenever it changes |
| `AddTodo(title)` | Checks the title, creates a to-do (new id, not done, `updatedAt` now), saves it locally and marks it pending |
| `RenameTodo(id, title)` | Checks the title, saves, marks pending |
| `SetTodoDone(id, isDone)` | Saves, marks pending |
| `DeleteTodo(id)` | Marks the to-do deleted, saves, marks pending |
| `SyncTodos` | Sends the pending changes, then fetches the changes other devices made |

Errors (`TodoError`): `invalidTitle` (the title breaks the rule above; nothing is saved), `notFound` (no to-do with that id), `syncFailed` (the server could not be reached or refused the request; local changes stay pending). A failure of the device's own database is none of these: it means a bug or a broken device, and the app does not handle it specially.

## Roles and names

These names are fixed. New code uses them; it does not invent another name for the same role.

| Role | Name | Layer | Responsibility |
|---|---|---|---|
| To-do entity | `Todo` | Domain | The fields and the title rule |
| Errors | `TodoError` | Domain | The three errors above |
| Repository contract | `TodoRepository` | Domain | What the use cases need from storage: observe, get, save, sync |
| Use cases | `ObserveTodos`, `AddTodo`, `RenameTodo`, `SetTodoDone`, `DeleteTodo`, `SyncTodos` | Domain | One action each |
| Local data source | `TodoLocalDataSource` | Data | The device database: to-dos, pending marks, the sync cursor |
| Remote data source | `TodoRemoteDataSource` | Data | The server API |
| Repository | `OfflineFirstTodoRepository` | Data | Implements `TodoRepository`. The local database is the source of truth; it syncs with the remote |
| Mappers | `TodoMapper` | Data | Database model ↔ `Todo` ↔ API model |
| Screen state | `TodoListViewModel` | Presentation | What the screen shows and what the user can do |
| Composition root | `AppContainer` | App | Creates and wires everything |

On a server, the same idea applies with server roles: `Todo` and the title rule in the domain, `AcceptChanges` and `GetChanges` use cases, a `TodoStore` contract implemented on SQLite, and the HTTP routes as the outer layer.

## Layers

- **Domain** depends on nothing: no UI, database, or network framework.
- **Data** depends on Domain (it implements `TodoRepository`) and on the database and network frameworks.
- **Presentation** depends on Domain only. It calls use cases and never sees a database or API type.
- **App** depends on all three and is the only place that knows the concrete classes.

On Android each layer is a Gradle module; on the server each layer is a package. `mise run check` checks what the build cannot.

## Sync

- The screen reads only the local database and never waits for the server.
- Every change the user makes is saved locally and marked pending.
- `SyncTodos` does two steps:
  1. **Push.** Send every pending to-do, whole, to `POST /todos/changes`, at most 500 in one request (the server's limit); more go in several requests. When the server accepts them, clear their pending marks, except for a to-do that changed again while it was being sent (its `updatedAt` no longer matches); that one stays pending.
  2. **Pull.** Fetch `GET /todos/changes?since=<cursor>`. Write each returned to-do into the local database, except a to-do that is pending locally: the local change will be sent next time and will win. Then store `latestRevision` as the new cursor.
- **Conflicts: the change the server receives last wins**, as a whole to-do. The server gives each accepted change the next revision number, so "last" means the highest revision.
- **When:** after every change, when the app opens or comes back to the front, and every 60 seconds while it is open. Only one sync runs at a time: asking for a sync while one is running joins it and gets its result. A change made meanwhile stays pending and goes with the next sync.
- **Failures:** if a step fails, the pending marks and the cursor stay as they were, and the next sync tries again.

## Server

- Implements [`openapi.yaml`](openapi.yaml) and stores the list in SQLite.
- Accepting a change applies the same title rule (it stores the trimmed title), gives the change the next revision, and replaces the whole to-do with that id. A request with any invalid to-do is rejected as a whole, and nothing is stored.
- `GET /todos/changes?since=n` returns every to-do whose revision is greater than `n`, ordered by revision, with deleted ones included so that deletions reach every device. There is no paging; that is a known limit.
- A request must take exactly these forms. Anything else is refused with 400 `invalid_request`, and nothing is stored; a request in these forms with a title that breaks the title rule is refused with 400 `invalid_title`.
  - A push is a JSON object, sent as `application/json`, with only `changes`: 1 to 500 to-dos, each with exactly the five fields of [a to-do](#a-to-do) in their JSON types (`true`, not `"true"` or `1`).
  - `id`: 32 hexadecimal digits in groups of 8-4-4-4-12 joined by hyphens, in either case. The server keeps it in lowercase.
  - `title`: a string without an unpaired UTF-16 surrogate, such as the JSON escape `\ud800` on its own.
  - `updatedAt`: `YYYY-MM-DDTHH:MM:SS`, then optionally `.` and one or more digits, then `Z` or an offset `+HH:MM` or `-HH:MM` of at most 23:59 (RFC 3339; the `T` may be `t`). The date and time must exist, in the years 0001–9999 both as written and in UTC: no `24:00`, no leap second `:60`. The server keeps milliseconds and drops any further digits.
  - `since`: absent, which means 0, or given once as decimal digits from 0 to 9223372036854775807 (2^63 − 1).
- Bodies are UTF-8, as JSON between systems must be (RFC 8259). How a server treats a body in another encoding is outside this contract.
