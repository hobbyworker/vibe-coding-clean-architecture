"""The HTTP routes: they turn requests into use case calls and back."""

from typing import Annotated

from fastapi import Depends, FastAPI, Request
from fastapi.responses import JSONResponse

from ..domain.accept_changes import AcceptChanges
from ..domain.get_changes import GetChanges
from ..domain.todo import InvalidTitle, TodoChange
from .forms import InvalidRequest, read_push, read_since, write_changes, write_error


async def _push(request: Request) -> list[TodoChange]:
    return read_push(request.headers.get("content-type"), await request.body())


def _since(request: Request) -> int:
    return read_since(request.query_params.getlist("since"))


def create_web(accept_changes: AcceptChanges, get_changes: GetChanges) -> FastAPI:
    # spec/openapi.yaml describes the API, so FastAPI does not generate a second description.
    app = FastAPI(openapi_url=None)

    @app.exception_handler(InvalidRequest)
    def invalid_request(_: Request, error: InvalidRequest) -> JSONResponse:
        return JSONResponse(write_error("invalid_request", str(error)), 400)

    @app.exception_handler(InvalidTitle)
    def invalid_title(_: Request, error: InvalidTitle) -> JSONResponse:
        return JSONResponse(write_error("invalid_title", str(error)), 400)

    @app.get("/health")
    def get_health() -> JSONResponse:
        return JSONResponse({"status": "ok"})

    # The routes below are not async: they wait for the database, so FastAPI runs them on other threads.
    @app.get("/todos/changes")
    def pull(since: Annotated[int, Depends(_since)]) -> JSONResponse:
        return JSONResponse(write_changes(get_changes(since)))

    @app.post("/todos/changes")
    def push(changes: Annotated[list[TodoChange], Depends(_push)]) -> JSONResponse:
        return JSONResponse(write_changes(accept_changes(changes)))

    return app
