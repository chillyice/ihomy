"""Offline Apple review account roster. No credentials, account creation or network calls."""
import argparse
from contextlib import contextmanager
from dataclasses import dataclass, replace, fields
import os
from pathlib import Path
import re
import tempfile
from uuid import UUID, uuid4

HOST = re.compile(r"review(?:-[a-z0-9]{1,20})?\.(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}")
TRANSITIONS = {
    "PREPARED": {"activate": "ACTIVE", "retire": "RETIRED"},
    "ACTIVE": {"pause": "PAUSED", "retire": "RETIRED"},
    "PAUSED": {"resume": "ACTIVE", "retire": "RETIRED"},
    "RETIRED": {},
}


@dataclass(frozen=True)
class Plan:
    state: str
    cycle: str
    host: str
    family: str
    owner: str
    peer: str
    disposable: str

    def __post_init__(self):
        if self.state not in TRANSITIONS or len(self.host) > 253 or not HOST.fullmatch(self.host):
            raise ValueError("Invalid state or dedicated host")
        if str(UUID(self.cycle, version=4)) != self.cycle:
            raise ValueError("Invalid cycle")
        actors = (self.owner, self.peer, self.disposable)
        if len(set(actors)) != 3 or not all(re.fullmatch("[1-9][0-9]{0,17}", key)
                                           for key in (*actors, self.family)):
            raise ValueError("Expected distinct positive account IDs and a family ID")

    def change(self, action, replacement=None):
        target = TRANSITIONS[self.state].get(action)
        if not target or (replacement is not None and action != "resume"):
            raise ValueError("Transition not permitted")
        # A previous session may never become current by resuming an old roster.
        cycle = str(uuid4()) if action == "resume" else self.cycle
        return replace(self, state=target, cycle=cycle,
                       disposable=self.disposable if replacement is None else replacement)

    def render(self):
        return "".join(f"{field.name}={getattr(self, field.name)}\n" for field in fields(self))

    @classmethod
    def parse(cls, raw):
        if len(raw) > 1024:
            raise ValueError("Invalid plan size")
        data = {}
        for line in raw.splitlines():
            key, value = line.split("=")
            if key in data:
                raise ValueError("Duplicate field")
            data[key] = value
        if set(data) != {f.name for f in fields(cls)}:
            raise ValueError("Invalid fields")
        return cls(**data)


@contextmanager
def locked(folder):
    lock = folder / ".review.lock"
    handle = lock.open("x", encoding="ascii")
    try:
        yield
    finally:
        handle.close()
        lock.unlink()


def write(folder, action, plan=None, replacement=None):
    if not folder.is_absolute() or folder.resolve() != folder or folder.is_symlink():
        raise ValueError("Use an absolute, non-linked directory")
    if folder.is_relative_to(Path(__file__).resolve().parents[2]):
        raise ValueError("Keep the roster outside the repository")
    if action == "prepare":
        if plan is None or plan.state != "PREPARED":
            raise ValueError("Initial state must be PREPARED")
        folder.mkdir(mode=0o700, exist_ok=False)
    path = folder / "review.plan"
    with locked(folder):
        if path.is_symlink():
            raise ValueError("Linked plan")
        if action != "prepare":
            with path.open("rb") as stream:
                current = Plan.parse(stream.read(1025).decode("ascii"))
            plan = current.change(action, replacement)
        tmp = tempfile.NamedTemporaryFile(dir=folder, delete=False)
        try:
            with tmp:
                tmp.write(plan.render().encode("ascii"))
                tmp.flush()
                os.fsync(tmp.fileno())
            os.replace(tmp.name, path)
        finally:
            Path(tmp.name).unlink(missing_ok=True)
    return plan


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    actions = parser.add_subparsers(dest="action", required=True)
    create = actions.add_parser("prepare")
    for field in ("host", "family", "owner", "peer", "disposable"):
        create.add_argument("--" + field, required=True)
    for action in ("activate", "pause", "retire"):
        actions.add_parser(action)
    actions.add_parser("resume").add_argument("--disposable")
    args = parser.parse_args()
    try:
        if args.action == "prepare":
            plan = Plan("PREPARED", str(uuid4()), args.host, args.family, args.owner, args.peer, args.disposable)
            result = write(args.folder, args.action, plan)
        else:
            result = write(args.folder, args.action, replacement=getattr(args, "disposable", None))
    except (OSError, ValueError):
        parser.error("Plan not written. Check path, roster, state and lock.")
    print("Local roster:", result.state, "| No remote changes. Recheck storage markers before starting.")


if __name__ == "__main__":
    main()
