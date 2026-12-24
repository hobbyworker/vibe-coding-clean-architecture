"""The rules between the layers that the build cannot check.

    mise run check                 for people and CI: prints the problems, exit code 1
    python tools/check.py --hook   for the Stop hook of Claude Code: prints to stderr, exit code 2

Every message says what is wrong and where the code belongs, because the reader is often Claude.
Only the standard library is used, so it runs anywhere Python does.
"""

import ast
import re
import sys
from collections.abc import Iterator
from pathlib import Path
from typing import NamedTuple


class Problem(NamedTuple):
    file: Path
    line: int
    text: str


# --- Android ----------------------------------------------------------------------------------------------------

PACKAGE = "com.example.todo"

# What each Gradle module may depend on. A line in a build file is all it takes to open a wall, so the build files
# are checked against this table.
MODULES: dict[str, set[str]] = {
    "domain": set(),
    "data": {"domain"},
    "presentation": {"domain"},
    "app": {"domain", "data", "presentation"},
}

# The only libraries the domain may use, by their names in gradle/libs.versions.toml.
DOMAIN_LIBRARIES = {"kotlinx.coroutines.core"}

COMPOSITION_ROOT = "AppContainer.kt"

HIDDEN_INPUTS_KOTLIN = re.compile(
    r"\b(?:Instant|LocalDate|LocalDateTime|LocalTime|OffsetDateTime|ZonedDateTime|Clock\.System)\.now\b"
    r"|\bSystem\.(?:currentTimeMillis|nanoTime)\b"
    r"|\bUUID(?:\.|::)randomUUID\b"
    r"|\bUuid\.random\b"
    r"|\bRandom\.(?:Default|next\w+)\b"
    r"|\bZoneId\.systemDefault\b"
    r"|\b(?:TimeZone|Locale)\.getDefault\b"
)

_DEPENDENCY = re.compile(r"\b(\w*(?:[iI]mplementation|[aA]pi|[cC]ompileOnly|[rR]untimeOnly))\s*\((.*)")
_PROJECT = re.compile(r"""project\(\s*(?:path\s*=\s*)?["']:([\w:-]+)["']|\bprojects\.(\w+)""")
_LIBRARY = re.compile(r"\blibs\.([\w.]+)")
_LAYER_USE = re.compile(re.escape(PACKAGE) + r"\.(domain|data|presentation)\b")
_KOTLIN_NOISE = re.compile(r'"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|//[^\n]*|/\*[\s\S]*?\*/')


def without_noise(kotlin: str) -> str:
    """The code without comments and strings, with every line still on its line."""
    return _KOTLIN_NOISE.sub(lambda match: "\n" * match[0].count("\n"), kotlin)


def check_build_files(android: Path) -> Iterator[Problem]:
    for module, allowed in MODULES.items():
        build = android / module / "build.gradle.kts"
        if not build.exists():
            continue
        # Strings stay here (":data" is one); only comments go.
        code = re.sub(r"//[^\n]*", "", build.read_text(encoding="utf-8"))
        for number, line in enumerate(code.splitlines(), 1):
            for match in _PROJECT.finditer(line):
                target = match[1] or match[2]
                if target not in allowed:
                    yield Problem(build, number, (
                        f"the {module} module must not depend on {target}. Remove this line and move the code that "
                        f"needs it: presentation and data meet only through a use case or an interface in domain."
                    ))
            if module != "domain":
                continue
            dependency = _DEPENDENCY.search(line)
            if dependency and not dependency[1].lower().startswith("test"):
                for library in _LIBRARY.findall(dependency[2]):
                    if library not in DOMAIN_LIBRARIES:
                        yield Problem(build, number, (
                            f"the domain must not use the library {library}. Declare an interface in domain for what "
                            f"you need and implement it in data."
                        ))


def check_kotlin(android: Path) -> Iterator[Problem]:
    for module in MODULES:
        for file in sorted((android / module / "src" / "main").rglob("*.kt")):
            for number, line in enumerate(without_noise(file.read_text(encoding="utf-8")).splitlines(), 1):
                if module == "app" and file.name != COMPOSITION_ROOT:
                    for layer in _LAYER_USE.findall(line):
                        if layer != "presentation":
                            yield Problem(file, number, (
                                f"only {COMPOSITION_ROOT} may use {layer} in the app. A screen uses presentation: put "
                                f"what it needs in the view model."
                            ))
                if module in ("domain", "presentation") and (hidden := HIDDEN_INPUTS_KOTLIN.search(line)):
                    yield Problem(file, number, (
                        f"{hidden[0]} is a hidden input. Take it as a constructor parameter and pass the real one in "
                        f"{COMPOSITION_ROOT}, so tests can fix it."
                    ))


# --- Server -----------------------------------------------------------------------------------------------------

SERVER_PACKAGE = "todo_server"

# What each package of the server may import from the others. container.py may import everything.
SERVER_LAYERS: dict[str, set[str]] = {"domain": set(), "data": {"domain"}, "web": {"domain"}}

# Standard library modules that reach outside the program. Anything not in the standard library is refused as well.
OUTSIDE_WORLD = {"sqlite3", "os", "pathlib", "socket", "http", "urllib", "subprocess", "random", "secrets", "time"}

HIDDEN_CALLS_PYTHON = {"datetime.now", "datetime.utcnow", "datetime.today", "date.today", "uuid4", "uuid.uuid4"}


def _imports(node: ast.AST, package: str) -> list[str]:
    if isinstance(node, ast.Import):
        return [alias.name for alias in node.names]
    if isinstance(node, ast.ImportFrom):
        module = node.module or ""
        if node.level:  # from .x import y, from ..data import z
            base = package.split(".")[: len(package.split(".")) - node.level + 1]
            module = ".".join([*base, module]).strip(".")
        # `from todo_server import data` names the layer in the second half.
        return [f"{module}.{alias.name}" for alias in node.names] if module == SERVER_PACKAGE else [module]
    return []


def check_python(server: Path) -> Iterator[Problem]:
    root = server / "src" / SERVER_PACKAGE
    for layer, allowed in SERVER_LAYERS.items():
        for file in sorted((root / layer).rglob("*.py")):
            package = ".".join([SERVER_PACKAGE, *file.relative_to(root).parent.parts])
            for node in ast.walk(ast.parse(file.read_text(encoding="utf-8"), str(file))):
                for name in _imports(node, package):
                    parts = name.split(".")
                    if parts[0] == SERVER_PACKAGE:
                        target = parts[1] if len(parts) > 1 else ""
                        if target != layer and target not in allowed:
                            yield Problem(file, node.lineno, (
                                f"{layer} must not import {name}. {layer} may use only "
                                f"{', '.join(sorted(allowed)) or 'itself'}; container.py connects the rest."
                            ))
                    elif layer == "domain" and (parts[0] not in sys.stdlib_module_names or parts[0] in OUTSIDE_WORLD):
                        yield Problem(file, node.lineno, (
                            f"the domain must not import {name}. Declare what you need in domain/store.py and "
                            f"implement it in data."
                        ))
                if layer == "domain" and isinstance(node, ast.Call) and ast.unparse(node.func) in HIDDEN_CALLS_PYTHON:
                    yield Problem(file, node.lineno, (
                        f"{ast.unparse(node.func)}() is a hidden input. Take it as a parameter and pass the real one in "
                        f"container.py, so tests can fix it."
                    ))


def check(root: Path) -> list[Problem]:
    return [*check_build_files(root / "android"), *check_kotlin(root / "android"), *check_python(root / "server")]


def main() -> int:
    root = Path(__file__).resolve().parent.parent
    hook = "--hook" in sys.argv[1:]
    problems = check(root)
    out = sys.stderr if hook else sys.stdout
    for problem in problems:
        print(f"{problem.file.relative_to(root).as_posix()}:{problem.line}: {problem.text}", file=out)
    if not problems:
        if not hook:
            print("The layers are in order.")
        return 0
    print(f"\n{len(problems)} problem(s). Fix the code, not the check.", file=out)
    return 2 if hook else 1


if __name__ == "__main__":
    sys.exit(main())
