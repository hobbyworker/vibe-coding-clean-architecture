---
paths:
  - "android/app/**"
  - "server/src/todo_server/container.py"
  - "server/src/todo_server/web/**"
---

# App and web

The outermost layer.

- Only `AppContainer` knows the concrete classes. It creates and connects; it decides nothing.
- A screen draws the state it is given and passes on what the user pressed. It uses `presentation` only.
- Words the user reads are in `strings.xml`.
- On the server, `web` turns HTTP into use case calls and back. It does not know `data`.
