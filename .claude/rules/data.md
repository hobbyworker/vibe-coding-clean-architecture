---
paths:
  - "android/data/**"
  - "server/src/todo_server/data/**"
---

# Data

How to-dos are stored and sent. This is the only layer that knows the database and HTTP.

- Database rows and API models never leave this layer. `TodoMapper` turns them into `Todo` and back.
- Turn network, HTTP and response-reading errors into `syncFailed` at the edge of this layer. Let cancellation and
  errors of the device's own database through.
- No rules here. If you are about to check a title or decide who wins, look for it in `domain` or `spec/`.
- Anything that writes more than one row is one transaction.
