"""The request forms of spec/README.md (Server), beyond the scenarios."""

import json
from typing import Any

import pytest
from api_calls import EMPTY, assert_refused, change, pull, push, stored
from fastapi.testclient import TestClient


def post(api: TestClient, body: bytes | str, content_type: str | None = "application/json") -> Any:
    headers = {} if content_type is None else {"Content-Type": content_type}
    return api.post("/todos/changes", content=body, headers=headers)


def test_500_changes_are_accepted_and_501_refused(api: TestClient) -> None:
    assert_refused(push(api, *(change() for _ in range(501))), "invalid_request")
    assert pull(api) == EMPTY
    assert push(api, *(change() for _ in range(500))).json()["latestRevision"] == 500


@pytest.mark.parametrize(
    "content_type", ["application/json; charset=utf-8", "application/json;charset=UTF-8", "Application/JSON"]
)
def test_accepted_content_types(api: TestClient, content_type: str) -> None:
    assert post(api, json.dumps({"changes": [change()]}), content_type).status_code == 200


@pytest.mark.parametrize("content_type", [None, "", "text/plain", "application/json5", "application/problem+json"])
def test_other_content_types_are_refused(api: TestClient, content_type: str | None) -> None:
    assert_refused(post(api, json.dumps({"changes": [change()]}), content_type), "invalid_request")
    assert pull(api) == EMPTY


@pytest.mark.parametrize(
    "body",
    [
        b"",
        b"{",
        b"null",
        b"[]",
        b"{}",
        b'{"changes": null}',
        b'{"changes": {}}',
        b'{"changes": [null]}',
        b"[" * 200_000,
        b"9" * 10_000,
        json.dumps({"changes": [change()], "extra": 1}).encode(),
        json.dumps({"changes": [change()]}).encode("utf-16"),
        json.dumps({"changes": [change("Tea")]}).encode().replace(b"Tea", b"Te\xff"),
        json.dumps({"changes": [change("Tea")]}).encode().replace(b"Tea", b"\xed\xa0\x80"),
        json.dumps({"changes": [change("Tea")]}).encode().replace(b'"isDone"', b'"title": "Milk", "isDone"'),
    ],
    ids=[
        "nothing", "broken JSON", "null", "list", "no changes", "changes null", "changes object", "to-do null",
        "deeply nested", "huge number", "extra key", "UTF-16", "not UTF-8", "surrogate in UTF-8", "same field twice",
    ],
)  # fmt: skip
def test_other_bodies_are_refused(api: TestClient, body: bytes) -> None:
    assert_refused(post(api, body), "invalid_request")
    assert pull(api) == EMPTY


@pytest.mark.parametrize(
    ("field", "value"),
    [
        ("id", None),
        ("id", "0b7e3c1e5d4a4f6b9a1c2e3f4a5b6c7d"),
        ("id", "0b7e3c1e-5d4a-4f6b-9a1c-2e3f4a5b6c7d\n"),
        ("id", "٠b7e3c1e-5d4a-4f6b-9a1c-2e3f4a5b6c7d"),
        ("title", None),
        ("title", 1),
        ("title", "Tea\ud800"),
        ("title", "\udc00Tea"),
        ("isDone", "true"),
        ("isDone", 1),
        ("isDone", None),
        ("deleted", "yes"),
        ("deleted", 0),
        ("updatedAt", None),
        ("updatedAt", 1764756930123),
        ("updatedAt", "2026-12-03T10:15:30"),
        ("updatedAt", "2026-12-03 10:15:30Z"),
        ("updatedAt", "2026-12-03T10:15:30z"),
        ("updatedAt", "2026-12-03T10:15:30.Z"),
        ("updatedAt", "2026-12-03T10:15:30Z\n"),
        ("updatedAt", "٢٠٢٦-12-03T10:15:30Z"),
        ("updatedAt", "2026-02-29T10:15:30Z"),
        ("updatedAt", "2026-12-03T24:00:00Z"),
        ("updatedAt", "2026-12-03T23:59:60Z"),
        ("updatedAt", "2026-12-03T10:15:30+24:00"),
        ("updatedAt", "2026-12-03T10:15:30+09:60"),
        ("updatedAt", "0000-12-31T23:59:59Z"),
        ("updatedAt", "0001-01-01T00:59:59+01:00"),
        ("updatedAt", "9999-12-31T23:00:00-01:00"),
        ("dueDate", ""),
        ("dueDate", 20261231),
        ("dueDate", False),
        ("dueDate", "20261231"),
        ("dueDate", "2026-W53-4"),
        ("dueDate", "2026-12-31\n"),
        ("dueDate", "٢٠٢٦-12-31"),
        ("dueDate", "2026-02-29"),
        ("dueDate", "0000-12-31"),
        ("dueDate", "2026-12-31T00:00:00Z"),
    ],
)
def test_values_in_other_forms_are_refused(api: TestClient, field: str, value: Any) -> None:
    # json.dumps writes half of a surrogate pair as an escape such as \ud800, which is how an app could send it.
    body = json.dumps({"changes": [change(), change(**{field: value})]})
    assert_refused(post(api, body), "invalid_request")
    assert pull(api) == EMPTY


@pytest.mark.parametrize(
    ("sent", "kept"),
    [
        ("2026-12-03T10:15:30Z", "2026-12-03T10:15:30.000Z"),
        ("2026-12-03t10:15:30.1Z", "2026-12-03T10:15:30.100Z"),
        ("2026-12-03T10:15:30.1239999999999Z", "2026-12-03T10:15:30.123Z"),
        ("2026-12-03T10:15:59.9999Z", "2026-12-03T10:15:59.999Z"),
        ("1969-12-31T23:59:59.9999Z", "1969-12-31T23:59:59.999Z"),
        ("2026-12-03T19:15:30.123+09:00", "2026-12-03T10:15:30.123Z"),
        ("2026-12-03T10:15:30.123-23:59", "2026-12-04T10:14:30.123Z"),
        ("2026-12-03T10:15:30-00:00", "2026-12-03T10:15:30.000Z"),
        ("0001-01-01T00:00:00Z", "0001-01-01T00:00:00.000Z"),
        ("9999-12-31T23:59:59.9999Z", "9999-12-31T23:59:59.999Z"),
    ],
)
def test_times_are_kept_in_utc_to_the_millisecond(api: TestClient, sent: str, kept: str) -> None:
    assert push(api, change(updatedAt=sent)).json()["changes"][0]["updatedAt"] == kept
    assert pull(api)["changes"][0]["updatedAt"] == kept


@pytest.mark.parametrize("due_date", ["0001-01-01", "2028-02-29", "9999-12-31", None])
def test_due_dates_are_kept_exactly(api: TestClient, due_date: str | None) -> None:
    push(api, change(dueDate=due_date))
    assert pull(api)["changes"][0]["dueDate"] == due_date


def test_an_upper_case_id_is_the_same_todo(api: TestClient) -> None:
    sent = change()
    push(api, sent)
    assert push(api, {**sent, "id": sent["id"].upper()}).json()["changes"] == [stored(sent, 2)]
    assert len(pull(api)["changes"]) == 1


@pytest.mark.parametrize("title", ["😀", "a\u0000b", "\u001fTea\u200b"], ids=ascii)
def test_unusual_text_comes_back_unchanged(api: TestClient, title: str) -> None:
    # json.dumps writes 😀 as the pair of escapes \ud83d\ude00, which is a character and not a lone half.
    assert post(api, json.dumps({"changes": [change(title)]})).status_code == 200
    assert pull(api)["changes"][0]["title"] == title


def test_the_form_is_checked_before_the_title_rule(api: TestClient) -> None:
    assert_refused(push(api, change(" "), change(isDone="yes")), "invalid_request")
    assert_refused(push(api, change(" ", isDone="yes")), "invalid_request")


@pytest.mark.parametrize(
    "query",
    ["since=", "since=+1", "since=%2B1", "since=1.0", "since=1_0", "since=%201", "since=1%0A", "since=%D9%A1",
     "since=1&since=1", "since=9223372036854775808", f"since={'9' * 5000}"],
    ids=lambda query: query[:30],
)  # fmt: skip
def test_since_in_other_forms_is_refused(api: TestClient, query: str) -> None:
    assert_refused(api.get(f"/todos/changes?{query}"), "invalid_request")


def test_since_can_be_the_largest_revision(api: TestClient) -> None:
    push(api, change())
    assert pull(api, 2**63 - 1) == {"changes": [], "latestRevision": 1}
