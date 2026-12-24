"""What the use cases need from storage."""

from collections.abc import Sequence
from typing import Protocol

from .todo import Changes, TodoChange


class TodoStore(Protocol):
    def save(self, changes: Sequence[TodoChange]) -> Changes:
        """Gives each change the next revision, in order, and replaces the to-do with that id.

        All or nothing, and safe to call from several threads: no two changes get the same revision.
        Returns every change given, also when an id comes twice.
        """
        ...

    def changes_since(self, revision: int) -> Changes:
        """The to-dos with a greater revision, ordered by revision, deleted ones included.

        The list and the latest revision are from the same moment.
        """
        ...
