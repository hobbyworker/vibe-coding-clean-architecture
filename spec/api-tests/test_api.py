"""The server scenarios of spec/scenarios.md (S1–S13) and the request forms of spec/README.md, over HTTP,
against the server at API_BASE_URL. S14 needs an older database, so it is in server/tests.

Start the server on an empty database first:
S1 checks that it is empty, and the other tests only count on what they themselves send.
"""

import json
import os
import uuid
from collections.abc import Iterator
from typing import Any

import httpx2
import pytest

BASE_URL = os.environ.get("API_BASE_URL", "http://127.0.0.1:8000")


@pytest.fixture(scope="session")
def api() -> Iterator[httpx2.Client]:
    with httpx2.Client(base_url=BASE_URL, timeout=10) as client:
        yield client


def change(title: str = "Buy milk", *, todo_id: str | None = None, deleted: bool = False) -> dict[str, Any]:
    return {
        "id": todo_id or str(uuid.uuid4()),
        "title": title,
        "isDone": False,
        "updatedAt": "2026-12-03T10:15:30.123Z",
        "deleted": deleted,
    }


def push(api: httpx2.Client, *changes: dict[str, Any]) -> httpx2.Response:
    return api.post("/todos/changes", json={"changes": list(changes)})


def latest(api: httpx2.Client) -> int:
    response = api.get("/todos/changes", params={"since": 0})
    assert response.status_code == 200
    return response.json()["latestRevision"]


def changes_since(api: httpx2.Client, since: int) -> list[dict[str, Any]]:
    response = api.get("/todos/changes", params={"since": since})
    assert response.status_code == 200
    return response.json()["changes"]


def test_s1_empty_server(api: httpx2.Client) -> None:
    response = api.get("/todos/changes")
    assert response.status_code == 200
    assert response.json() == {"changes": [], "latestRevision": 0}


def test_s2_push_one(api: httpx2.Client) -> None:
    before = latest(api)
    sent = change()
    response = push(api, sent)
    assert response.status_code == 200
    stored = {**sent, "dueDate": None, "revision": before + 1}
    assert response.json() == {"changes": [stored], "latestRevision": before + 1}
    assert changes_since(api, before) == [stored]


def test_s3_title_is_trimmed(api: httpx2.Client) -> None:
    before = latest(api)
    assert push(api, change("  Buy milk  ")).json()["changes"][0]["title"] == "Buy milk"
    assert changes_since(api, before)[0]["title"] == "Buy milk"


def test_s4_one_blank_title_rejects_the_request(api: httpx2.Client) -> None:
    before = latest(api)
    response = push(api, change("Buy milk"), change("   "))
    assert response.status_code == 400
    assert response.json()["error"]["code"] == "invalid_title"
    assert latest(api) == before


@pytest.mark.parametrize("letter", ["가", "😀"])
def test_s5_title_length_counts_code_points(api: httpx2.Client, letter: str) -> None:
    assert push(api, change(letter * 200)).status_code == 200
    response = push(api, change(letter * 201))
    assert response.status_code == 400
    assert response.json()["error"]["code"] == "invalid_title"


def test_s6_the_change_received_last_wins(api: httpx2.Client) -> None:
    before = latest(api)
    todo_id = str(uuid.uuid4())
    push(api, change("First", todo_id=todo_id))
    push(api, change("Second", todo_id=todo_id))
    mine = [todo for todo in changes_since(api, before) if todo["id"] == todo_id]
    assert [(todo["title"], todo["revision"]) for todo in mine] == [("Second", before + 2)]


def test_s7_since_returns_only_later_changes(api: httpx2.Client) -> None:
    before = latest(api)
    for title in ("One", "Two", "Three"):
        push(api, change(title))
    later = changes_since(api, before + 2)
    assert [(todo["title"], todo["revision"]) for todo in later] == [("Three", before + 3)]


def test_s8_a_deletion_is_kept(api: httpx2.Client) -> None:
    before = latest(api)
    push(api, change(deleted=True))
    assert changes_since(api, before)[0]["deleted"] is True


def _without_title() -> dict[str, Any]:
    todo = change()
    del todo["title"]
    return todo


@pytest.mark.parametrize(
    "body",
    [
        {"changes": [_without_title()]},
        {"changes": [{**change(), "color": "red"}]},
        {"changes": [change(todo_id="not-a-uuid")]},
        {"changes": [{**change(), "isDone": "yes"}]},
        {"changes": [{**change(), "updatedAt": "2026-12-03T10:15:30"}]},
        {"changes": [{**change(), "dueDate": "2026-02-30"}]},
        {"changes": []},
        {"changes": [change()], "extra": True},
    ],
    ids=["missing field", "extra field", "bad id", "isDone not boolean", "time without zone", "no such date", "empty", "extra key"],
)
def test_s9_invalid_requests(api: httpx2.Client, body: dict[str, Any]) -> None:
    before = latest(api)
    response = api.post("/todos/changes", json=body)
    assert response.status_code == 400
    assert response.json()["error"]["code"] == "invalid_request"
    assert latest(api) == before


@pytest.mark.parametrize("since", ["-1", "abc"])
def test_s10_bad_since(api: httpx2.Client, since: str) -> None:
    response = api.get("/todos/changes", params={"since": since})
    assert response.status_code == 400
    assert response.json()["error"]["code"] == "invalid_request"


def test_s11_health(api: httpx2.Client) -> None:
    response = api.get("/health")
    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


def test_s12_a_due_date_is_set_and_removed(api: httpx2.Client) -> None:
    before = latest(api)
    sent = change()
    for due_date in ("2026-12-31", None):
        assert push(api, {**sent, "dueDate": due_date}).json()["changes"][0]["dueDate"] == due_date
        assert [todo["dueDate"] for todo in changes_since(api, before)] == [due_date]


def test_s13_a_push_without_a_due_date_keeps_it(api: httpx2.Client) -> None:
    before = latest(api)
    sent = change("Old")
    push(api, {**sent, "dueDate": "2026-12-31"})
    returned = push(api, {**sent, "title": "New"}, change("Other")).json()["changes"]
    assert [(todo["title"], todo["dueDate"]) for todo in returned] == [("New", "2026-12-31"), ("Other", None)]
    assert changes_since(api, before) == returned


def test_updated_at_comes_back_in_utc(api: httpx2.Client) -> None:
    sent = {**change(), "updatedAt": "2026-12-03T19:15:30.123+09:00"}
    assert push(api, sent).json()["changes"][0]["updatedAt"] == "2026-12-03T10:15:30.123Z"


@pytest.mark.parametrize("space", ["\u0085", "\u00a0", "\u3000"], ids=["U+0085", "U+00A0", "U+3000"])
def test_title_trims_unicode_whitespace(api: httpx2.Client, space: str) -> None:
    before = latest(api)
    push(api, change(f"{space}Tea{space}"))
    assert changes_since(api, before)[0]["title"] == "Tea"


@pytest.mark.parametrize("other", ["\u001f", "\u200b"], ids=["U+001F", "U+200B"])
def test_title_keeps_characters_that_are_not_whitespace(api: httpx2.Client, other: str) -> None:
    before = latest(api)
    push(api, change(f"{other}Tea{other}"))
    assert changes_since(api, before)[0]["title"] == f"{other}Tea{other}"


def test_a_title_with_an_unpaired_surrogate_is_refused(api: httpx2.Client) -> None:
    before = latest(api)
    # json.dumps writes the lone surrogate as the escape \ud800, which is how an app could send it.
    body = json.dumps({"changes": [change("Tea\ud800")]})
    response = api.post("/todos/changes", content=body, headers={"Content-Type": "application/json"})
    assert response.status_code == 400
    assert response.json()["error"]["code"] == "invalid_request"
    assert latest(api) == before


def test_a_body_that_is_not_utf8_is_refused(api: httpx2.Client) -> None:
    before = latest(api)
    body = json.dumps({"changes": [change("Tea")]}).encode().replace(b"Tea", b"Te\xff")
    response = api.post("/todos/changes", content=body, headers={"Content-Type": "application/json"})
    assert response.status_code == 400
    assert response.json()["error"]["code"] == "invalid_request"
    assert latest(api) == before


def test_an_id_in_upper_case_is_kept_in_lower_case(api: httpx2.Client) -> None:
    before = latest(api)
    todo_id = str(uuid.uuid4())
    push(api, change(todo_id=todo_id.upper()))
    assert changes_since(api, before)[0]["id"] == todo_id


@pytest.mark.parametrize(
    ("field", "value"),
    [
        ("id", "{0b7e3c1e-5d4a-4f6b-9a1c-2e3f4a5b6c7d}"),
        ("id", "0b7e3c1e5d4a4f6b9a1c2e3f4a5b6c7d"),
        ("updatedAt", "2026-12-03 10:15:30.123Z"),
        ("updatedAt", "2026-12-03T10:15:30.123+0900"),
        ("updatedAt", "2026-12-03T10:15Z"),
        ("updatedAt", "2026-12-03T24:00:00Z"),
        ("updatedAt", "2026-12-03T23:59:60Z"),
        ("updatedAt", "0001-01-01T00:00:00+01:00"),
        ("updatedAt", "9999-12-31T23:59:59-01:00"),
        ("dueDate", "0000-01-01"),
        ("dueDate", "2026-1-1"),
        ("dueDate", "2026-12-31T00:00:00Z"),
        ("dueDate", ""),
        ("dueDate", 20261231),
    ],
    ids=[
        "id in braces",
        "id without hyphens",
        "space for T",
        "offset without colon",
        "no seconds",
        "24:00",
        "leap second",
        "before year 1 in UTC",
        "after year 9999 in UTC",
        "due in year 0",
        "due date without zeros",
        "due date with a time",
        "empty due date",
        "due date as a number",
    ],
)
def test_values_in_other_forms_are_refused(api: httpx2.Client, field: str, value: str) -> None:
    before = latest(api)
    response = push(api, {**change(), field: value})
    assert response.status_code == 400
    assert response.json()["error"]["code"] == "invalid_request"
    assert latest(api) == before


@pytest.mark.parametrize(
    "query",
    ["since=1.0", "since=%2B1", "since=1_0", "since=1&since=2", "since=9223372036854775808"],
    ids=["decimal point", "plus sign", "underscore", "twice", "above 2**63 - 1"],
)
def test_since_in_other_forms_is_refused(api: httpx2.Client, query: str) -> None:
    response = api.get(f"/todos/changes?{query}")
    assert response.status_code == 400
    assert response.json()["error"]["code"] == "invalid_request"


def test_since_can_be_the_largest_revision(api: httpx2.Client) -> None:
    response = api.get("/todos/changes", params={"since": "9223372036854775807"})
    assert response.status_code == 200
    assert response.json()["changes"] == []
