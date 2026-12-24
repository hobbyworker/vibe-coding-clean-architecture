"""AcceptChanges and GetChanges on SqliteTodoStore, with a database file."""

from concurrent.futures import ThreadPoolExecutor
from datetime import UTC, date, datetime
from pathlib import Path

import pytest

from todo_server.data.sqlite_store import SqliteTodoStore
from todo_server.domain.accept_changes import AcceptChanges
from todo_server.domain.get_changes import GetChanges
from todo_server.domain.todo import Changes, InvalidTitle, Todo, TodoChange

NOW = datetime(2026, 12, 3, 10, 15, 30, 123000, tzinfo=UTC)


def change(
    todo_id: str,
    title: str = "Buy milk",
    *,
    is_done: bool = False,
    updated_at: datetime = NOW,
    deleted: bool = False,
    due_date: date | None = None,
    due_date_known: bool = True,
) -> TodoChange:
    return TodoChange(
        id=todo_id, title=title, is_done=is_done, updated_at=updated_at, deleted=deleted,
        due_date=due_date, due_date_known=due_date_known,
    )  # fmt: skip


def stored(
    todo_id: str,
    revision: int,
    title: str = "Buy milk",
    *,
    is_done: bool = False,
    updated_at: datetime = NOW,
    deleted: bool = False,
    due_date: date | None = None,
) -> Todo:
    return Todo(
        id=todo_id, title=title, is_done=is_done, updated_at=updated_at, deleted=deleted,
        due_date=due_date, revision=revision,
    )  # fmt: skip


@pytest.fixture
def path(tmp_path: Path) -> Path:
    return tmp_path / "todo.db"


@pytest.fixture
def store(path: Path) -> SqliteTodoStore:
    return SqliteTodoStore(path)


@pytest.fixture
def accept(store: SqliteTodoStore) -> AcceptChanges:
    return AcceptChanges(store)


@pytest.fixture
def get(store: SqliteTodoStore) -> GetChanges:
    return GetChanges(store)


def test_an_empty_store(get: GetChanges) -> None:
    assert get(0) == Changes([], 0)


def test_each_change_gets_the_next_revision(accept: AcceptChanges, get: GetChanges) -> None:
    assert accept([change("a"), change("b")]) == Changes([stored("a", 1), stored("b", 2)], 2)
    assert accept([change("c")]) == Changes([stored("c", 3)], 3)
    assert get(1) == Changes([stored("b", 2), stored("c", 3)], 3)
    assert get(3) == Changes([], 3)


def test_the_same_id_replaces_the_whole_todo(accept: AcceptChanges, get: GetChanges) -> None:
    accept([change("a", "First"), change("b")])
    later = datetime(2027, 1, 1, tzinfo=UTC)
    accept([change("a", "Second", is_done=True, updated_at=later, deleted=True)])
    assert get(0) == Changes(
        [stored("b", 2), stored("a", 3, "Second", is_done=True, updated_at=later, deleted=True)], 3
    )


def test_the_same_id_twice_in_one_request_is_two_changes(accept: AcceptChanges, get: GetChanges) -> None:
    accepted = accept([change("a", "First"), change("a", "Second")])
    assert accepted == Changes([stored("a", 1, "First"), stored("a", 2, "Second")], 2)
    assert get(0) == Changes([stored("a", 2, "Second")], 2)


def test_a_due_date_that_is_not_known_keeps_the_one_before_it(accept: AcceptChanges, get: GetChanges) -> None:
    day = date(2026, 12, 31)
    accepted = accept([change("a", due_date=day), change("a", "Second", due_date_known=False)])
    assert accepted == Changes([stored("a", 1, due_date=day), stored("a", 2, "Second", due_date=day)], 2)
    assert accept([change("a")]).todos == [stored("a", 3)]
    assert get(0).todos == [stored("a", 3)]


def test_the_trimmed_title_is_stored(accept: AcceptChanges, get: GetChanges) -> None:
    accept([change("a", " Tea ")])
    assert get(0).todos == [stored("a", 1, "Tea")]


def test_one_invalid_title_stores_nothing(accept: AcceptChanges, get: GetChanges) -> None:
    with pytest.raises(InvalidTitle):
        accept([change("a"), change("b", " ")])
    assert get(0) == Changes([], 0)


def test_a_failure_while_saving_stores_nothing(store: SqliteTodoStore) -> None:
    broken = change("b", None)  # type: ignore[arg-type]  # the database refuses it after "a" was written
    with pytest.raises(Exception, match="NOT NULL"):
        store.save([change("a"), broken])
    assert store.changes_since(0) == Changes([], 0)


def test_a_deletion_is_kept(accept: AcceptChanges, get: GetChanges) -> None:
    accept([change("a", deleted=True)])
    assert get(0).todos == [stored("a", 1, deleted=True)]


def test_everything_is_there_after_opening_the_file_again(path: Path, accept: AcceptChanges) -> None:
    accept([change("a"), change("b", deleted=True)])
    again = SqliteTodoStore(path)
    assert again.changes_since(0) == Changes([stored("a", 1), stored("b", 2, deleted=True)], 2)
    assert again.save([change("c")]).latest_revision == 3


@pytest.mark.parametrize(
    "updated_at",
    [datetime(1, 1, 1, tzinfo=UTC), datetime(9999, 12, 31, 23, 59, 59, 999000, tzinfo=UTC)],
    ids=["first", "last"],
)
def test_the_first_and_last_times_are_kept_exactly(
    accept: AcceptChanges, get: GetChanges, updated_at: datetime
) -> None:
    accept([change("a", updated_at=updated_at)])
    assert get(0).todos == [stored("a", 1, updated_at=updated_at)]


def test_requests_at_the_same_time_never_share_a_revision(accept: AcceptChanges, get: GetChanges) -> None:
    def push(number: int) -> list[int]:
        return [todo.revision for todo in accept([change(f"{number}-{n}") for n in range(5)]).todos]

    with ThreadPoolExecutor(8) as threads:
        given = list(threads.map(push, range(40)))
    assert all(revisions == list(range(revisions[0], revisions[0] + 5)) for revisions in given)
    assert sorted(revision for revisions in given for revision in revisions) == list(range(1, 201))
    assert get(0).latest_revision == 200
