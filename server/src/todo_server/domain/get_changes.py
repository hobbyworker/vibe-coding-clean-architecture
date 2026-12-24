from .store import TodoStore
from .todo import Changes


class GetChanges:
    """The to-dos that changed after a revision."""

    def __init__(self, store: TodoStore) -> None:
        self._store = store

    def __call__(self, since: int) -> Changes:
        return self._store.changes_since(since)
