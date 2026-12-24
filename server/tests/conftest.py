from collections.abc import Iterator
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from todo_server.container import create_app


@pytest.fixture
def api(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> Iterator[TestClient]:
    """The whole server on an empty database."""
    monkeypatch.setenv("TODO_DB", str(tmp_path / "todo.db"))
    with TestClient(create_app()) as client:
        yield client
