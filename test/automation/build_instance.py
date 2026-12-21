"""Build the automation backend and web client from the current checkout."""

import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile


ROOT = Path(__file__).resolve().parents[2]
RUNTIME = ROOT / "data" / "automation"


def build_backend():
    source = ROOT / "backend"
    # Other sessions may be using backend/target. Maven gets its own clean tree.
    with tempfile.TemporaryDirectory(prefix="ihomy-automation-build-") as directory:
        backend = Path(directory) / "backend"
        shutil.copytree(source / "src" / "main", backend / "src" / "main",
                        ignore=shutil.ignore_patterns("external.yml", "external.yml.bak"))
        shutil.copytree(source / ".mvn", backend / ".mvn")
        wrapper = "mvnw.cmd" if os.name == "nt" else "mvnw"
        for filename in ("pom.xml", wrapper):
            shutil.copy2(source / filename, backend / filename)
        subprocess.run([str(backend / wrapper), "-B", "-q", "-Dmaven.test.skip=true", "package"],
                       cwd=backend, check=True)
        shutil.copy2(backend / "target" / "ihomy-backend.jar", RUNTIME / "ihomy-backend.jar")
        shutil.copy2(ROOT / "VERSION", RUNTIME / "VERSION")


def build_web():
    frontend = ROOT / "frontend"
    npm = shutil.which("npm.cmd" if os.name == "nt" else "npm")
    if not (frontend / "node_modules" / "vite").is_dir():
        subprocess.run([npm, "ci"], cwd=frontend, check=True)
    # Use the project build entry and a dedicated output. A distinct mode keeps
    # local development sign-in presets out of the web bundle.
    subprocess.run([npm, "run", "build", "--", "--mode", "test", "--outDir",
                    str(RUNTIME / "web"), "--emptyOutDir"], cwd=frontend, check=True,
                   env={**os.environ, "VITE_API_BASE": "/api"})


if __name__ == "__main__":
    RUNTIME.mkdir(parents=True, exist_ok=True)
    if sys.argv[1:] not in ([], ["backend"], ["web"]):
        sys.exit("Usage: build_instance.py [backend|web]")
    if sys.argv[1:] != ["web"]:
        build_backend()
    if sys.argv[1:] != ["backend"]:
        build_web()
