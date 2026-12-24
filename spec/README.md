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
| `updatedAt` | timestamp, UTC, milliseconds | Set by the device each time the user changes the to-do: now, or 1 ms after the previous value if now is not later. Orders the list; not used to resolve conflicts. |
| `dueDate` | date `YYYY-MM-DD`, or null | Optional; null means none. A calendar day without a time or time zone, in the years 0001–9999. It may be in the past. |
| `deleted` | boolean | Deleting marks the to-do instead of removing it, so the deletion can reach the other devices. Deleted to-dos are not shown. |

Whitespace in the title rule means the 25 characters with the Unicode `White_Space` property: U+0009–U+000D, U+0020, U+0085, U+00A0, U+1680, U+2000–U+200A, U+2028, U+2029, U+202F, U+205F and U+3000. Other characters, such as U+001C–U+001F or U+200B, are not whitespace and stay.

A title is Unicode text. Some languages' strings (Kotlin, C#, JavaScript) can hold half of a UTF-16 surrogate pair, which is no character: an app treats such a title as breaking the title rule, so it is never saved and never held back by the server refusing it.

A to-do is **overdue** when it is not done and its `dueDate` is before today, the current date in the device's time zone. One due today is not overdue. This is worked out on the device, never stored or sent.

The server adds `revision`, an integer, to every change it accepts (see [Sync](#sync)).

The list shows to-dos that are not deleted, most recently changed first (`updatedAt`, newest first; equal times by `id`). It does not show which are pending.

## Use cases

| Use case | What it does |
|---|---|
| `ObserveTodos` | The current list, updated whenever it changes |
| `AddTodo(title)` | Checks the title, creates a to-do (new id, not done, `updatedAt` now), saves it locally and marks it pending |
| `RenameTodo(id, title)` | Checks the title, saves, marks pending |
| `SetTodoDone(id, isDone)` | Saves, marks pending |
| `SetTodoDueDate(id, dueDate)` | Sets, changes or (null) removes the due date, saves, marks pending |
| `DeleteTodo(id)` | Marks the to-do deleted, saves, marks pending |
| `DeleteDoneTodos` | Marks every to-do that is done on this device at that moment deleted, saves them all or none, marks them pending |
| `SyncTodos` | Sends the pending changes, then fetches the changes other devices made |
| `ObserveToday` | Today's date in the device's time zone, updated when the day or the time zone changes |

Renaming to the same title (after trimming) or setting the same `isDone` or `dueDate` changes nothing: nothing is saved or marked pending. `DeleteDoneTodos` with no done to-do changes nothing either.

Errors (`TodoError`): `invalidTitle` (the title breaks the rule above; nothing is saved), `notFound` (no to-do with that id, or it is deleted), `syncFailed` (the server could not be reached, refused the request, or gave an answer the app cannot read; changes the server has not accepted stay pending). A failure of the device's own database is none of these: it means a bug or a broken device, and the app does not handle it specially.

## The screen

One screen: a field with an add button above the list. Each to-do has a checkbox for done, its title, and a delete button that deletes without asking. Pressing the title opens a dialog to rename it, with the cursor after the title and the keyboard open. Enter, on the screen or on a hardware keyboard, does what the add button or the dialog's save button does, also while a Korean syllable is being composed. An empty list says so.

- Each to-do shows its due date, or a way to add one. Pressing it opens a date picker, which can also remove the date. A new to-do has none until it is set there.
- An overdue to-do shows its date in the error color with the word "Overdue", so color is not the only sign. This also updates when the day changes while the app is open, and within a minute when the time zone does.
- While at least one to-do in the list is done, a "Delete done" button is above the list. Pressing it opens a dialog that says how many to-dos will be deleted, on every device, and that this cannot be undone. Confirming deletes the to-dos that are done at that moment; cancelling changes nothing. The number follows the list while the dialog is open, and the dialog closes when no done to-do is left.
- `invalidTitle`: a message at the field or in the dialog, which keeps what the user typed. After a successful add the field is empty.
- `syncFailed`: a small message on the screen until a sync succeeds. It blocks nothing.
- `notFound`: the rename dialog or the date picker closes; the to-do is already gone from the list.
- The words are in English, and in Korean on a device set to Korean.
- On Android 17 and later, the app asks for the local network permission when it first opens. If the user refuses, the app works as it does without a connection (`syncFailed`) and does not ask again by itself. When the permission is granted, it syncs at once.

## Roles and names

These names are fixed. New code uses them; it does not invent another name for the same role.

| Role | Name | Layer | Responsibility |
|---|---|---|---|
| To-do entity | `Todo` | Domain | The fields, the title rule and what overdue means |
| Errors | `TodoError` | Domain | The three errors above |
| Repository contract | `TodoRepository` | Domain | What the use cases need from storage: observe, get, save one or several at once, make a change without a pull coming in between, sync |
| Use cases | `ObserveTodos`, `AddTodo`, `RenameTodo`, `SetTodoDone`, `SetTodoDueDate`, `DeleteTodo`, `DeleteDoneTodos`, `SyncTodos`, `ObserveToday` | Domain | One action each |
| To-do on its way | `TodoChange` | Data | A to-do as the app sends or receives it: a `Todo` and whether its due date is known |
| Local data source | `TodoLocalDataSource` | Data | The device database: to-dos, pending marks, which due dates are known, the sync cursor |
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
  1. **Push.** Send every pending to-do, whole, to `POST /todos/changes`, at most 500 in one request (the server's limit); more go in several requests. Each time the server accepts a request, clear the pending marks of the to-dos in it, except for a to-do that changed again while it was being sent (its `updatedAt` no longer matches); that one stays pending.
  2. **Pull.** Fetch `GET /todos/changes?since=<cursor>`. Write each returned to-do into the local database, except a to-do that is pending locally: the local change will be sent next time and will win. This writing never comes between the moment a use case reads a to-do and the moment it saves it; otherwise the change would be made from values the pull has just replaced, and could erase a due date the app had only now learned. Then store `latestRevision` as the new cursor.
- **Conflicts: the change the server receives last wins**, as a whole to-do, except that an absent `dueDate` keeps the one the server has. The server gives each accepted change the next revision number, so "last" means the highest revision.
- **When:** after every change, when the app opens or comes back to the front, and every 60 seconds while it is in front. Only one sync runs at a time: asking for a sync while one is running joins it and gets its result. A change made meanwhile stays pending and goes with the next sync.
- **Failures:** to-dos in a request the server did not accept stay pending, the cursor moves only when a pull succeeds, and the next sync tries again.
- **Due dates and older versions:** in a request or a response, an absent `dueDate` means the sender does not know it; null means there is none. The app knows a to-do's due date once the server has sent the field or the user has set it. Until then it shows none and pushes the to-do without `dueDate`. This includes a new to-do without a due date.
- **Updating the app** from a version without due dates keeps the list and the pending marks, treats every due date as not known, and sets the cursor to 0, so the next pull brings everything.
- **Updating the server comes first.** A server from before due dates refuses a whole request when one to-do in it has a `dueDate`, and a sync whose push fails does not pull. So while no pending to-do has a `dueDate` to send, the app syncs with such a server as before. From the first one on, every sync is `syncFailed`: the changes in the refused request, also those without a `dueDate`, stay pending, and nothing from other devices comes in until the server is updated. The app does not work around this.
- **Unknown fields:** the app ignores fields it does not know in a response, at any level, so the server can add a field without stopping the apps already installed. An answer without a field the app needs is still one it cannot read: `syncFailed`. This is for responses only; the server still refuses extra fields in a request (see [Server](#server)).

## Server

- Implements [`openapi.yaml`](openapi.yaml) and stores the list in SQLite.
- Accepting a change applies the same title rule (it stores the trimmed title), gives the change the next revision, and replaces the whole to-do with that id, except that an absent `dueDate` keeps the stored one (null for a new id). An id given twice in one request is two changes, in the order given; the response has both. A request with any invalid to-do is rejected as a whole, and nothing is stored.
- Opening a database from before due dates keeps every to-do and its revision, with `dueDate` null.
- Every to-do in a response has `dueDate`, null when there is none.
- `GET /todos/changes?since=n` returns every to-do whose revision is greater than `n`, ordered by revision, with deleted ones included so that deletions reach every device. There is no paging; that is a known limit.
- A request must take exactly these forms. Anything else is refused with 400 `invalid_request`, and nothing is stored; a request in these forms with a title that breaks the title rule is refused with 400 `invalid_title`.
  - A push is a JSON object, sent as `application/json` (parameters such as `charset=utf-8` are allowed), with only `changes`: 1 to 500 to-dos, each with the fields `id`, `title`, `isDone`, `updatedAt` and `deleted`, optionally `dueDate`, and no others, in their JSON types (`true`, not `"true"` or `1`).
  - `id`: 32 hexadecimal digits in groups of 8-4-4-4-12 joined by hyphens, in either case. The server keeps it in lowercase.
  - `title`: a string without an unpaired UTF-16 surrogate, such as the JSON escape `\ud800` on its own.
  - `updatedAt`: `YYYY-MM-DDTHH:MM:SS`, then optionally `.` and one or more digits, then `Z` or an offset `+HH:MM` or `-HH:MM` of at most 23:59 (RFC 3339; the `T` may be `t`). The date and time must exist, in the years 0001–9999 both as written and in UTC: no `24:00`, no leap second `:60`. The server keeps milliseconds and drops any further digits.
  - `dueDate`: absent, null, or a date that exists, exactly `YYYY-MM-DD`, in the years 0001–9999.
  - `since`: absent, which means 0, or given once as decimal digits from 0 to 9223372036854775807 (2^63 − 1).
- Bodies are UTF-8, as JSON between systems must be (RFC 8259). How a server treats a body in another encoding is outside this contract.
