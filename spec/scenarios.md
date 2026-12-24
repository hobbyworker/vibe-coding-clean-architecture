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
| S9 | A missing field other than `dueDate`, an extra field, an id that is not a UUID, a `dueDate` that is not a real date in the form `YYYY-MM-DD`, or an empty `changes` | 400 `invalid_request`; nothing is stored |
| S10 | `since` that is negative or not a number | 400 `invalid_request` |
| S11 | `GET /health` | 200 `{"status": "ok"}` |
| S12 | Push a to-do with a `dueDate`, then with null | It is returned with the date, then with null |
| S13 | Push without `dueDate`: an id that has one, and a new id | The first keeps its date and takes the other fields; the new one has null |
| S14 | Start the server on a database from before due dates | The same to-dos and revisions, with `dueDate` null; a due date can be pushed |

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
| A13 | Device A sets, changes and removes a due date, and both sync each time | A's list changes at once and the change is pending; B then shows the same |
| A14 | To-dos due yesterday, today and tomorrow, and one due yesterday but done; then midnight passes | Only the one due yesterday and not done is overdue; after midnight the one due today is too |
| A15 | Update an app from before due dates that has to-dos, pending changes and a cursor | All are kept; the next sync sends the pending ones and brings in the due dates other devices set |
| A16 | After that update, rename a to-do before the first sync; the server has a due date for it | The new title is sent and the due date stays |
| A17 | The server is from before due dates | While no pending change has a due date, changes sync. With one that has, a sync is `syncFailed`: it and a change without a due date in the same request stay pending, and another device's change does not come in. Once the server is updated, one sync sends both and brings that change in |
| A18 | Delete the done to-dos while some are done and some are not; both devices sync | The done ones disappear from A's list at once and are pending; the others stay unchanged. B then no longer shows them, and the server keeps them as deleted |
| A19 | Delete the done to-dos when none is done | Nothing is saved or marked pending |
| A20 | Update an app from before due dates, then delete the done to-dos before the first sync; the server has a due date for one | The deletion is sent and the due date stays on the server |
