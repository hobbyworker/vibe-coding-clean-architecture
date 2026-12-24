---
paths:
  - "android/domain/**"
  - "server/src/todo_server/domain/**"
---

# Domain

Rules and actions of the app. It must stay true if the database, the screen and the server all change.

- Every rule about a to-do lives here, once. If a screen or a database needs the rule, it calls this one.
- One use case class per action, with a single `invoke` (Kotlin) or `__call__` (Python).
- What the use cases need from outside is an interface declared here (`TodoRepository`, `TodoStore`) and
  implemented in `data`.
- The time, new ids, the time zone and the language are inputs. Take them as constructor parameters; the
  composition root passes the real ones, tests pass fixed ones.
- Fail with the errors in `spec/README.md`, never with an exception of a library.
- A use case of the app that reads a to-do and saves it does both inside one `repository.change { }`. Otherwise a pull
  can come in between, and the save puts old values back.
