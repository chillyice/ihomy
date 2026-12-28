"""Check the read-only, two-copy reconciliation report. Never connect to a database."""
from pathlib import Path
import sys

EXPECTED = {"account", "membership", "consent_or_guardian", "health_consent",
            "health_share", "photo", "pending_cleanup", "stale_cleanup", "empty_reference", "empty_candidate"}


def conflicts(lines):
    counts = {}
    for line in lines:
        fields = line.rstrip("\r\n").split("\t")
        if len(fields) != 2 or fields[0] not in EXPECTED or fields[0] in counts or not fields[1].isascii() or not fields[1].isdigit():
            raise ValueError("Invalid or duplicate report category")
        counts[fields[0]] = int(fields[1])
    if set(counts) != EXPECTED:
        raise ValueError("Incomplete report")
    return {name: n for name, n in counts.items() if n}


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("Usage: python check.py report.tsv")
    try:
        problems = conflicts(Path(sys.argv[1]).read_text(encoding="utf-8-sig").splitlines())
    except (OSError, ValueError):
        sys.exit("STOP: report unreadable, invalid or incomplete")
    if problems:
        print(problems)
        sys.exit("STOP: resolve discrepancies offline before release")
    print("No differences in checked categories. File, log and external storage review still required.")
