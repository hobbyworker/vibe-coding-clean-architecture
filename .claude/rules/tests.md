---
paths:
  - "android/**/src/test/**"
  - "server/tests/**"
---

# Tests

- Each scenario in `spec/scenarios.md` has one test, named after its number (`a04_…`, `test_s04_…`).
- A failing scenario means the code is wrong. Do not weaken, skip or delete a test to make it pass. If you think
  the scenario itself is wrong, stop and say why.
- Use the in-memory doubles (`FakeTodoRepository`, `FakeTodoServer`, `TestClock`) rather than mocks.
