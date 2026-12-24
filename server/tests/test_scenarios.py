"""The server scenarios of spec/scenarios.md, one test each."""

from api_calls import EMPTY, assert_refused, change, pull, push
from fastapi.testclient import TestClient


def test_s01_an_empty_server(api: TestClient) -> None:
    response = api.get("/todos/changes")
    assert response.status_code == 200
    assert response.json() == EMPTY


def test_s02_push_one(api: TestClient) -> None:
    sent = change()
    expected = {"changes": [{**sent, "revision": 1}], "latestRevision": 1}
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
    assert pull(api) == {"changes": [{**second, "revision": 2}], "latestRevision": 2}


def test_s07_since_returns_only_later_changes(api: TestClient) -> None:
    for title in ("One", "Two", "Three"):
        push(api, change(title))
    pulled = pull(api, 2)
    assert [(todo["title"], todo["revision"]) for todo in pulled["changes"]] == [("Three", 3)]
    assert pulled["latestRevision"] == 3


def test_s08_a_deletion_is_kept(api: TestClient) -> None:
    sent = change(deleted=True)
    push(api, sent)
    assert pull(api)["changes"] == [{**sent, "revision": 1}]


def test_s09_invalid_requests(api: TestClient) -> None:
    without_title = change()
    del without_title["title"]
    assert_refused(push(api, change(), without_title), "invalid_request")
    assert_refused(push(api, change(), change(color="red")), "invalid_request")
    assert_refused(push(api, change(), change(id="not-a-uuid")), "invalid_request")
    assert_refused(push(api), "invalid_request")
    assert pull(api) == EMPTY


def test_s10_a_bad_since(api: TestClient) -> None:
    for since in ("-1", "abc"):
        assert_refused(api.get("/todos/changes", params={"since": since}), "invalid_request")


def test_s11_health(api: TestClient) -> None:
    response = api.get("/health")
    assert response.status_code == 200
    assert response.json() == {"status": "ok"}
