from collections.abc import Sequence
from dataclasses import replace

from .store import TodoStore
from .todo import Changes, TodoChange, clean_title


class AcceptChanges:
    """Stores the changes an app sends. One invalid title refuses them all."""

    def __init__(self, store: TodoStore) -> None:
        self._store = store

    def __call__(self, changes: Sequence[TodoChange]) -> Changes:
        return self._store.save([replace(change, title=clean_title(change.title)) for change in changes])
