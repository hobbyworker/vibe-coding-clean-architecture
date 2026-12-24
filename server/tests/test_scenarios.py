"""The server scenarios of spec/scenarios.md, one test each."""

import sqlite3
from contextlib import closing
from pathlib import Path

import pytest
from api_calls import EMPTY, assert_refused, change, pull, push, stored
from fastapi.testclient import TestClient

from todo_server.container import create_app


def test_s01_an_empty_server(api: TestClient) -> None:
    response = api.get("/todos/changes")
    assert response.status_code == 200
    assert response.json() == EMPTY


def test_s02_push_one(api: TestClient) -> None:
    sent = change()
    expected = {"changes": [stored(sent, 1)], "latestRevision": 1}
    response = push(api, sent)
    assert response.status_code == 200
    assert response.json() == expected
    assert pull(api, 0) == expected


def test_s03_the_title_is_trimmed(api: TestClient) -> None:
    assert push(api, change("  Buy milk  ")).json()["changes"][0]["title"] == "Buy milk"
    assert pull(api)["changes"][0]["title"] == "Buy milk"


def test_s04_one_blank_title_refuses_the_request(api: TestClient) -> None:
    assert_refused(push(api, change(), change("   ")), "invalid_title")
    assert pull(api) == EMPTY


def test_s05_the_title_length_counts_code_points(api: TestClient) -> None:
    for letter in ("가", "😀"):
        assert push(api, change(letter * 200)).status_code == 200
        assert_refused(push(api, change(letter * 201)), "invalid_title")
    assert [todo["title"] for todo in pull(api)["changes"]] == ["가" * 200, "😀" * 200]


def test_s06_the_change_received_last_wins(api: TestClient) -> None:
    first = change("First")
    second = {**first, "title": "Second"}
    push(api, first)
    push(api, second)
    assert pull(api) == {"changes": [stored(second, 2)], "latestRevision": 2}


def test_s07_since_returns_only_later_changes(api: TestClient) -> None:
    for title in ("One", "Two", "Three"):
        push(api, change(title))
    pulled = pull(api, 2)
    assert [(todo["title"], todo["revision"]) for todo in pulled["changes"]] == [("Three", 3)]
    assert pulled["latestRevision"] == 3


def test_s08_a_deletion_is_kept(api: TestClient) -> None:
    sent = change(deleted=True)
    push(api, sent)
    assert pull(api)["changes"] == [stored(sent, 1)]


def test_s09_invalid_requests(api: TestClient) -> None:
    without_title = change()
    del without_title["title"]
    assert_refused(push(api, change(), without_title), "invalid_request")
    assert_refused(push(api, change(), change(color="red")), "invalid_request")
    assert_refused(push(api, change(), change(id="not-a-uuid")), "invalid_request")
    assert_refused(push(api, change(), change(dueDate="2026-02-30")), "invalid_request")
    assert_refused(push(api, change(), change(dueDate="31.12.2026")), "invalid_request")
    assert_refused(push(api), "invalid_request")
    assert pull(api) == EMPTY


def test_s10_a_bad_since(api: TestClient) -> None:
    for since in ("-1", "abc"):
        assert_refused(api.get("/todos/changes", params={"since": since}), "invalid_request")


def test_s11_health(api: TestClient) -> None:
    response = api.get("/health")
    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_s12_a_due_date_is_set_and_removed(api: TestClient) -> None:
    sent = change()
    for revision, due_date in enumerate(("2026-12-31", None), 1):
        expected = [stored({**sent, "dueDate": due_date}, revision)]
        assert push(api, {**sent, "dueDate": due_date}).json()["changes"] == expected
        assert pull(api)["changes"] == expected


def test_s13_a_push_without_a_due_date_keeps_it(api: TestClient) -> None:
    dated = change("Old", dueDate="2026-12-31")
    push(api, dated)
    renamed = {**dated, "title": "New", "isDone": True}
    del renamed["dueDate"]
    other = change("Other")

    returned = push(api, renamed, other).json()["changes"]

    assert returned == [stored({**renamed, "dueDate": "2026-12-31"}, 2), stored(other, 3)]
    assert pull(api)["changes"] == returned


def test_s14_a_database_from_before_due_dates(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    path = tmp_path / "old.db"
    milk, tea = change("Milk"), change("Tea", deleted=True)
    with closing(sqlite3.connect(path)) as db, db:
        db.execute(
            "CREATE TABLE todos (id TEXT PRIMARY KEY, title TEXT NOT NULL, is_done INTEGER NOT NULL, "
            "updated_at INTEGER NOT NULL, deleted INTEGER NOT NULL, revision INTEGER NOT NULL UNIQUE)"
        )
        rows = [(milk["id"], "Milk", 0, 1796292930123, 0, 4), (tea["id"], "Tea", 0, 1796292930123, 1, 7)]
        db.executemany("INSERT INTO todos VALUES (?, ?, ?, ?, ?, ?)", rows)
    monkeypatch.setenv("TODO_DB", str(path))

    for _ in range(2):  # the second start finds the column already there
        with TestClient(create_app()) as api:
            assert pull(api) == {"changes": [stored(milk, 4), stored(tea, 7)], "latestRevision": 7}

    with TestClient(create_app()) as api:
        dated = {**milk, "dueDate": "2026-12-31"}
        assert push(api, dated).json()["changes"] == [stored(dated, 8)]
