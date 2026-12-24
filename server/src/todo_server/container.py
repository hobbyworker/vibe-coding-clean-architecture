"""Creates and connects everything. The only place that knows the concrete classes."""

import os
from pathlib import Path

import uvicorn
from fastapi import FastAPI

from .data.sqlite_store import SqliteTodoStore
from .domain.accept_changes import AcceptChanges
from .domain.get_changes import GetChanges
from .web.app import create_web

DEFAULT_DATABASE = Path(__file__).resolve().parents[2] / "todo.db"  # server/todo.db


def create_app() -> FastAPI:
    store = SqliteTodoStore(Path(os.environ.get("TODO_DB", DEFAULT_DATABASE)))
    return create_web(AcceptChanges(store), GetChanges(store))


def main() -> None:
    uvicorn.run(create_app(), host="127.0.0.1", port=int(os.environ.get("PORT", "8000")))
