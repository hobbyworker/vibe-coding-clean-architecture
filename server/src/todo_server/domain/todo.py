"""A to-do and the title rule."""

from dataclasses import dataclass
from datetime import date, datetime

MAX_TITLE_LENGTH = 200

# The 25 characters with the Unicode White_Space property. str.strip() without an argument is not the same:
# it also removes U+001C–U+001F.
WHITESPACE = (
    "\u0009\u000a\u000b\u000c\u000d\u0020\u0085\u00a0\u1680"
    "\u2000\u2001\u2002\u2003\u2004\u2005\u2006\u2007\u2008\u2009\u200a"
    "\u2028\u2029\u202f\u205f\u3000"
)


class InvalidTitle(Exception):
    """The title breaks the title rule."""


def clean_title(title: str) -> str:
    """The title as it is stored: trimmed, 1–200 code points. Raises InvalidTitle."""
    trimmed = title.strip(WHITESPACE)
    if not 1 <= len(trimmed) <= MAX_TITLE_LENGTH:
        raise InvalidTitle(f"A title must have 1 to {MAX_TITLE_LENGTH} characters.")
    return trimmed


@dataclass(frozen=True, slots=True, kw_only=True)
class TodoFields:
    """What a to-do has on its way in and in the store."""

    id: str
    title: str
    is_done: bool
    updated_at: datetime  # UTC, whole milliseconds
    due_date: date | None
    deleted: bool


@dataclass(frozen=True, slots=True, kw_only=True)
class TodoChange(TodoFields):
    """A to-do as an app sends it. AcceptChanges applies the title rule."""

    due_date_known: bool  # False when the app did not send one: due_date is None and says nothing


@dataclass(frozen=True, slots=True, kw_only=True)
class Todo(TodoFields):
    """A to-do as the server keeps it."""

    revision: int


@dataclass(frozen=True, slots=True)
class Changes:
    todos: list[Todo]
    latest_revision: int  # the highest on the server; 0 when it has none
