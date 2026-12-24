"""The forms of the API: reads requests exactly as spec/README.md (Server) gives them, and writes responses.

Written by hand because the usual tools accept more than the spec does: "yes" for true, other digits than 0–9,
bodies that are not UTF-8.
"""

import json
import re
from collections.abc import Sequence, Set
from datetime import UTC, date, datetime, timedelta
from typing import Any

from ..domain.todo import Changes, Todo, TodoChange

MAX_CHANGES = 500
MAX_REVISION = 2**63 - 1

_TODO_FIELDS = {"id", "title", "isDone", "updatedAt", "deleted"}
_OPTIONAL_TODO_FIELDS = {"dueDate"}
_ID = re.compile(r"[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}")
_TIME = re.compile(
    r"([0-9]{4})-([0-9]{2})-([0-9]{2})[Tt]([0-9]{2}):([0-9]{2}):([0-9]{2})(?:\.([0-9]+))?"
    r"(?:Z|([+-])([0-9]{2}):([0-9]{2}))"
)
_DATE = re.compile(r"([0-9]{4})-([0-9]{2})-([0-9]{2})")
_SINCE = re.compile(r"0*([0-9]{1,19})")


class InvalidRequest(Exception):
    """The request is not in the form the API takes."""


def read_since(values: Sequence[str]) -> int:
    """`values` is every `since` in the query."""
    if not values:
        return 0
    match = _SINCE.fullmatch(values[0])
    if len(values) > 1 or not match or int(match[1]) > MAX_REVISION:
        raise InvalidRequest(f"since must be given once, as decimal digits from 0 to {MAX_REVISION}.")
    return int(match[1])


def read_push(content_type: str | None, body: bytes) -> list[TodoChange]:
    if (content_type or "").partition(";")[0].strip().lower() != "application/json":
        raise InvalidRequest("The Content-Type must be application/json.")
    push = _object(_json(body), {"changes"}, "The body")
    changes = push["changes"]
    if not isinstance(changes, list) or not 1 <= len(changes) <= MAX_CHANGES:
        raise InvalidRequest(f"changes must be a list of 1 to {MAX_CHANGES} to-dos.")
    return [_change(value, f"changes[{index}]") for index, value in enumerate(changes)]


def write_changes(changes: Changes) -> dict[str, Any]:
    return {"changes": [_write_todo(todo) for todo in changes.todos], "latestRevision": changes.latest_revision}


def write_error(code: str, message: str) -> dict[str, Any]:
    return {"error": {"code": code, "message": message}}


def _json(body: bytes) -> Any:
    try:
        # Decoded here because json.loads would also take bytes in UTF-16 and UTF-32.
        return json.loads(body.decode("utf-8"), object_pairs_hook=_without_duplicates)
    except (ValueError, RecursionError) as error:
        raise InvalidRequest("The body must be JSON in UTF-8.") from error


def _without_duplicates(pairs: list[tuple[str, Any]]) -> dict[str, Any]:
    found = dict(pairs)
    if len(found) != len(pairs):
        raise InvalidRequest("A JSON object must not have the same field twice.")
    return found


def _object(value: Any, fields: set[str], name: str, optional: Set[str] = frozenset()) -> dict[str, Any]:
    if not isinstance(value, dict) or not fields <= value.keys() <= fields | optional:
        also = f" It may also have: {', '.join(sorted(optional))}." if optional else ""
        raise InvalidRequest(
            f"{name} must be an object with exactly these fields: {', '.join(sorted(fields))}.{also}"
        )
    return value


def _change(value: Any, name: str) -> TodoChange:
    fields = _object(value, _TODO_FIELDS, name, _OPTIONAL_TODO_FIELDS)
    todo_id, title = fields["id"], fields["title"]
    if not isinstance(todo_id, str) or not _ID.fullmatch(todo_id):
        raise InvalidRequest(f"{name}.id must be a UUID.")
    if not isinstance(title, str) or _has_surrogate(title):
        raise InvalidRequest(f"{name}.title must be a string of Unicode text.")
    return TodoChange(
        id=todo_id.lower(),
        title=title,
        is_done=_boolean(fields["isDone"], f"{name}.isDone"),
        updated_at=_time(fields["updatedAt"], f"{name}.updatedAt"),
        due_date=_date(fields.get("dueDate"), f"{name}.dueDate"),
        due_date_known="dueDate" in fields,
        deleted=_boolean(fields["deleted"], f"{name}.deleted"),
    )


def _has_surrogate(text: str) -> bool:
    # json.loads joins the two halves of a pair, so any surrogate left has no partner.
    return any("\ud800" <= character <= "\udfff" for character in text)


def _boolean(value: Any, name: str) -> bool:
    if not isinstance(value, bool):
        raise InvalidRequest(f"{name} must be true or false.")
    return value


def _time(value: Any, name: str) -> datetime:
    """In UTC, with the digits below the millisecond dropped."""
    match = _TIME.fullmatch(value) if isinstance(value, str) else None
    if match:
        year, month, day, hour, minute, second = (int(part) for part in match.groups()[:6])
        fraction, sign, offset_hours, offset_minutes = match.groups()[6:]
        millisecond = int((fraction or "")[:3].ljust(3, "0"))
        offset = timedelta(hours=int(offset_hours or 0), minutes=int(offset_minutes or 0))
        if offset < timedelta(days=1) and int(offset_minutes or 0) < 60:
            try:
                written = datetime(year, month, day, hour, minute, second, millisecond * 1000, tzinfo=UTC)
                return written + offset if sign == "-" else written - offset
            except (ValueError, OverflowError):  # no such date or time, or outside the years 0001–9999 in UTC
                pass
    raise InvalidRequest(f"{name} must be an RFC 3339 time with seconds and a time zone.")


def _date(value: Any, name: str) -> date | None:
    if value is None:
        return None
    match = _DATE.fullmatch(value) if isinstance(value, str) else None
    if match:
        try:
            return date(*(int(part) for part in match.groups()))
        except ValueError:  # no such date, or the year 0
            pass
    raise InvalidRequest(f"{name} must be null or a date as YYYY-MM-DD.")


def _write_todo(todo: Todo) -> dict[str, Any]:
    return {
        "id": todo.id,
        "title": todo.title,
        "isDone": todo.is_done,
        "updatedAt": todo.updated_at.replace(tzinfo=None).isoformat(timespec="milliseconds") + "Z",
        "dueDate": todo.due_date.isoformat() if todo.due_date else None,
        "deleted": todo.deleted,
        "revision": todo.revision,
    }
