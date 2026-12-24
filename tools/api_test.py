"""Starts the server on an empty database and runs spec/api-tests against it, on any operating system."""

import os
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PORT = "8765"
URL = f"http://127.0.0.1:{PORT}"


def wait_until_up(server: subprocess.Popen[bytes]) -> bool:
    for _ in range(100):
        if server.poll() is not None:
            return False
        try:
            urllib.request.urlopen(f"{URL}/health", timeout=1).close()
            return True
        except OSError:
            time.sleep(0.2)
    return False


def main() -> int:
    # On Windows a process may still hold the database for a moment after it ends.
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as folder:
        server = subprocess.Popen(
            ["uv", "run", "--project", "server", "uvicorn", "--factory", "todo_server.container:create_app",
             "--host", "127.0.0.1", "--port", PORT, "--log-level", "warning"],
            cwd=ROOT, env={**os.environ, "TODO_DB": str(Path(folder) / "todo.db")},
        )
        try:
            if not wait_until_up(server):
                print("The server did not start.", file=sys.stderr)
                return 1
            tests = ["uv", "run", "--project", "spec/api-tests", "pytest", "-q", "spec/api-tests"]
            return subprocess.run(tests, cwd=ROOT, env={**os.environ, "API_BASE_URL": URL}).returncode
        finally:
            server.terminate()
            server.wait(timeout=10)


if __name__ == "__main__":
    sys.exit(main())
