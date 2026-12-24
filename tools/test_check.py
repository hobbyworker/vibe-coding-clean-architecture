"""Each rule must catch a violation planted for it, and leave correct code alone."""

import tempfile
import unittest
from pathlib import Path

from check import check


class CheckTest(unittest.TestCase):
    def setUp(self) -> None:
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)

    def write(self, path: str, text: str) -> None:
        file = self.root / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(text, encoding="utf-8")

    def problems(self) -> list[str]:
        return [f"{p.file.relative_to(self.root).as_posix()}:{p.line}" for p in check(self.root)]

    # Build files

    def test_allowed_dependencies_pass(self) -> None:
        self.write("android/domain/build.gradle.kts", "dependencies {\n    api(libs.kotlinx.coroutines.core)\n    testImplementation(libs.junit)\n}")
        self.write("android/presentation/build.gradle.kts", 'implementation(project(":domain"))\n// implementation(project(":data"))')
        self.write("android/app/build.gradle.kts", 'implementation(project(":domain"))\nimplementation(project(":data"))')
        self.assertEqual([], self.problems())

    def test_presentation_must_not_depend_on_data(self) -> None:
        self.write("android/presentation/build.gradle.kts", 'dependencies {\n    implementation(project(":data"))\n}')
        self.assertEqual(["android/presentation/build.gradle.kts:2"], self.problems())

    def test_the_other_ways_to_write_a_dependency(self) -> None:
        self.write("android/data/build.gradle.kts", 'api(project(path = ":presentation"))\nimplementation(projects.app)')
        self.assertEqual(["android/data/build.gradle.kts:1", "android/data/build.gradle.kts:2"], self.problems())

    def test_the_domain_uses_no_other_library(self) -> None:
        self.write("android/domain/build.gradle.kts", "implementation(libs.retrofit)")
        self.assertEqual(["android/domain/build.gradle.kts:1"], self.problems())

    # Kotlin

    def test_a_screen_must_not_use_data_or_domain(self) -> None:
        self.write("android/app/src/main/kotlin/TodoListScreen.kt",
                   "import com.example.todo.presentation.TodoListViewModel\nimport com.example.todo.data.local.TodoDao\nval todo: com.example.todo.domain.Todo? = null")
        self.assertEqual([f"android/app/src/main/kotlin/TodoListScreen.kt:{n}" for n in (2, 3)], self.problems())

    def test_the_composition_root_may_use_everything(self) -> None:
        self.write("android/app/src/main/kotlin/AppContainer.kt", "import com.example.todo.data.local.TodoDao\nval now = Instant.now()\nval id = UUID.randomUUID()")
        self.assertEqual([], self.problems())

    def test_hidden_inputs(self) -> None:
        self.write("android/domain/src/main/kotlin/AddTodo.kt", "val a = Instant.now()\nval b = UUID.randomUUID()\nval c = UUID::randomUUID\nval d = ZoneId.systemDefault()")
        self.write("android/presentation/src/main/kotlin/VM.kt", "val today = LocalDate.now()")
        self.assertEqual([f"android/domain/src/main/kotlin/AddTodo.kt:{n}" for n in (1, 2, 3, 4)]
                         + ["android/presentation/src/main/kotlin/VM.kt:1"], self.problems())

    def test_comments_and_strings_do_not_count(self) -> None:
        self.write("android/domain/src/main/kotlin/Todo.kt", '// Instant.now()\n/* UUID.randomUUID()\n*/\nval url = "https://Instant.now"')
        self.assertEqual([], self.problems())

    def test_tests_may_use_anything(self) -> None:
        self.write("android/domain/src/test/kotlin/T.kt", "val id = UUID.randomUUID()")
        self.assertEqual([], self.problems())

    # Server

    def test_allowed_imports_pass(self) -> None:
        self.write("server/src/todo_server/domain/use_cases.py", "from datetime import datetime\nfrom uuid import UUID\nfrom .store import TodoStore")
        self.write("server/src/todo_server/data/sqlite_store.py", "import sqlite3\nfrom todo_server.domain import Todo\nfrom ..domain import Changes")
        self.write("server/src/todo_server/container.py", "from todo_server.data import SqliteTodoStore\nfrom todo_server.web import build_app")
        self.assertEqual([], self.problems())

    def test_web_must_not_import_data(self) -> None:
        self.write("server/src/todo_server/web/api.py", "from todo_server.data import SqliteTodoStore\nfrom ..data.sqlite_store import x\nfrom todo_server import data")
        self.assertEqual([f"server/src/todo_server/web/api.py:{n}" for n in (1, 2, 3)], self.problems())

    def test_the_domain_reaches_nothing_outside(self) -> None:
        self.write("server/src/todo_server/domain/todo.py", "import sqlite3\nfrom pydantic import BaseModel\nfrom datetime import datetime\nnow = datetime.now()")
        self.assertEqual([f"server/src/todo_server/domain/todo.py:{n}" for n in (1, 2, 4)], self.problems())


if __name__ == "__main__":
    unittest.main()
