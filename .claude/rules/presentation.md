---
paths:
  - "android/presentation/**"
---

# Presentation

What the screen shows and what the user can do.

- Call use cases and nothing else. If the use case you need does not exist, create it in `domain`.
- Every change the user makes takes the same path in `TodoListViewModel`: save first, then sync. A new action uses
  that path; it does not build its own.
- Give the screen values it can draw. A problem is a value such as `Problem.InvalidTitle`; the words are in the app.
