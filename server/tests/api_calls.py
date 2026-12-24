"""What the tests over HTTP share."""

import uuid
from typing import Any

from fastapi.testclient import TestClient

EMPTY = {"changes": [], "latestRevision": 0}


def change(title: str = "Buy milk", **fields: Any) -> dict[str, Any]:
    return {
        "id": str(uuid.uuid4()),
        "title": title,
        "isDone": False,
        "updatedAt": "2026-12-03T10:15:30.123Z",
        "deleted": False,
        **fields,
    }


def stored(sent: dict[str, Any], revision: int) -> dict[str, Any]:
    """The to-do as the server returns it after it was sent."""
    return {"dueDate": None, **sent, "revision": revision}


def push(api: TestClient, *changes: Any) -> Any:
    return api.post("/todos/changes", json={"changes": list(changes)})


def pull(api: TestClient, since: int = 0) -> Any:
    response = api.get("/todos/changes", params={"since": since})
    assert response.status_code == 200
    return response.json()


def assert_refused(response: Any, code: str) -> None:
    assert response.status_code == 400, response.text
    body = response.json()
    assert body == {"error": {"code": code, "message": body["error"]["message"]}}
    assert isinstance(body["error"]["message"], str)
