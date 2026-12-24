# Scenarios

The behavior the app and the server must pass. Each row is one test, named after its number. Work is done when these pass, not when it looks done.

## Server

| # | Scenario | Expected |
|---|---|---|
| S1 | An empty server: `GET /todos/changes` | `changes` is empty, `latestRevision` is 0 |
| S2 | Push one to-do | It comes back with `revision` 1; `GET` with `since=0` returns it; `latestRevision` is 1 |
| S3 | Push a title with spaces around it, `"  Buy milk  "` | Stored and returned as `"Buy milk"` |
| S4 | Push a request where one title is only spaces, next to a valid to-do | 400 `invalid_title`; neither to-do is stored |
| S5 | Push titles of 200 and 201 code points, written in Korean and emoji | 200 code points is accepted; 201 is 400 `invalid_title` |
| S6 | Push the same id twice with different titles | One to-do with the second title and revision 2 |
| S7 | After three pushes, `GET` with `since=2` | Only the change with revision 3 |
| S8 | Push a to-do with `deleted: true` | It is returned with `deleted: true` (the deletion is kept, not removed) |
| S9 | A missing field, an extra field, an id that is not a UUID, or an empty `changes` | 400 `invalid_request`; nothing is stored |
| S10 | `since` that is negative or not a number | 400 `invalid_request` |
| S11 | `GET /health` | 200 `{"status": "ok"}` |

## App

The app runs these against a fake server in its tests. A device below is one instance of the app with its own local database.

| # | Scenario | Expected |
|---|---|---|
| A1 | Add a to-do | It is at the top of the list at once, before any sync, and marked pending |
| A2 | Add a to-do whose title is only spaces | `invalidTitle`; nothing is saved |
| A3 | Rename, mark done, delete | The list changes at once; a deleted to-do disappears |
| A4 | Change to-dos while the server is unreachable | The changes stay pending; once the server is back, a sync sends them and clears the marks |
| A5 | Device A adds a to-do and syncs; device B syncs | Device B shows the to-do |
| A6 | Devices A and B rename the same to-do while offline; A syncs, then B syncs, then A syncs | Both show B's title (the server received it last) |
| A7 | A pull brings a change to a to-do that is pending locally | The local change stays; the next push sends it and it wins |
| A8 | A sync fails while pulling, after its push went through | Nothing is lost: the server has the pushed changes, the cursor stays where it was, and the next sync brings everything in |
| A9 | The user changes a to-do while a sync is sending it | The new change stays pending and is sent by the next sync |
| A10 | Close the app and open it again | The list and the pending marks are still there |
| A11 | More to-dos are pending than one push may carry (500) | The sync sends them in several pushes of at most 500, and every one reaches the server |
| A12 | Device A deletes a to-do and syncs; device B syncs | Device B no longer shows it, and the server keeps it as deleted |
