"""TodoStore on SQLite."""

import sqlite3
from collections.abc import Iterator, Sequence
from contextlib import closing, contextmanager
from datetime import UTC, datetime, timedelta
from pathlib import Path

from ..domain.todo import Changes, Todo, TodoChange

# A to-do is never removed and a replaced one gets a higher revision, so MAX(revision) is the latest one given.
_SCHEMA = """
CREATE TABLE IF NOT EXISTS todos (
    id         TEXT PRIMARY KEY,
    title      TEXT NOT NULL,
    is_done    INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,  -- milliseconds since 1970 in UTC
    deleted    INTEGER NOT NULL,
    revision   INTEGER NOT NULL UNIQUE
)
"""

_SAVE = """
INSERT INTO todos (id, title, is_done, updated_at, deleted, revision) VALUES (?, ?, ?, ?, ?, ?)
ON CONFLICT (id) DO UPDATE SET
    title = excluded.title, is_done = excluded.is_done, updated_at = excluded.updated_at,
    deleted = excluded.deleted, revision = excluded.revision
"""

_SINCE = """
SELECT id, title, is_done, updated_at, deleted, revision FROM todos WHERE revision > ? ORDER BY revision
"""

_EPOCH = datetime(1970, 1, 1, tzinfo=UTC)
_MILLISECOND = timedelta(milliseconds=1)


class SqliteTodoStore:
    def __init__(self, path: Path) -> None:
        self._path = path
        with self._transaction("IMMEDIATE") as db:
            db.execute(_SCHEMA)

    def save(self, changes: Sequence[TodoChange]) -> Changes:
        # IMMEDIATE takes the write lock before the latest revision is read, so no other request can read the same one.
        with self._transaction("IMMEDIATE") as db:
            first = _latest_revision(db) + 1
            todos = [_with_revision(change, revision) for revision, change in enumerate(changes, first)]
            db.executemany(_SAVE, [_to_row(todo) for todo in todos])
            return Changes(todos, _latest_revision(db))

    def changes_since(self, revision: int) -> Changes:
        with self._transaction("DEFERRED") as db:
            todos = [_from_row(row) for row in db.execute(_SINCE, (revision,))]
            return Changes(todos, _latest_revision(db))

    @contextmanager
    def _transaction(self, mode: str) -> Iterator[sqlite3.Connection]:
        """One connection for one transaction: requests run on several threads, and none is shared between them."""
        with closing(sqlite3.connect(self._path, timeout=30, isolation_level=None)) as db:
            with db:  # commits, or rolls back on an exception
                db.execute(f"BEGIN {mode}")
                yield db


def _latest_revision(db: sqlite3.Connection) -> int:
    return db.execute("SELECT COALESCE(MAX(revision), 0) FROM todos").fetchone()[0]


def _with_revision(change: TodoChange, revision: int) -> Todo:
    return Todo(
        id=change.id,
        title=change.title,
        is_done=change.is_done,
        updated_at=change.updated_at,
        deleted=change.deleted,
        revision=revision,
    )


def _to_row(todo: Todo) -> tuple[str, str, bool, int, bool, int]:
    updated_at = (todo.updated_at - _EPOCH) // _MILLISECOND
    return todo.id, todo.title, todo.is_done, updated_at, todo.deleted, todo.revision


def _from_row(row: tuple[str, str, int, int, int, int]) -> Todo:
    todo_id, title, is_done, updated_at, deleted, revision = row
    return Todo(
        id=todo_id,
        title=title,
        is_done=bool(is_done),
        updated_at=_EPOCH + updated_at * _MILLISECOND,
        deleted=bool(deleted),
        revision=revision,
    )
