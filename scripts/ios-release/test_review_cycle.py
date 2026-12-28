from pathlib import Path
import tempfile
import unittest
from uuid import uuid4

from review_cycle import Plan, write


class ReviewCycleTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name).resolve() / "round"
        self.plan = Plan("PREPARED", str(uuid4()), "review.example.invalid", "71", "711", "712", "713")
        self.path = self.folder / "review.plan"

    def test_suspend_resume_replace_disposable_and_retire(self):
        write(self.folder, "prepare", self.plan)
        active = write(self.folder, "activate")
        self.assertEqual(active.cycle, self.plan.cycle)
        paused = write(self.folder, "pause")
        self.assertEqual(paused.state, "PAUSED")
        resumed = write(self.folder, "resume", replacement="714")
        self.assertNotEqual(resumed.cycle, active.cycle)
        self.assertEqual(resumed.disposable, "714")
        self.assertEqual(resumed.owner, active.owner)
        self.assertEqual(resumed.peer, active.peer)
        final = write(self.folder, "retire")
        for action in ("resume", "activate", "pause", "retire"):
            with self.assertRaises(ValueError):
                write(self.folder, action)
        self.assertEqual(Plan.parse(self.path.read_text(encoding="ascii")), final)

    def test_no_overwrite_or_default_roster(self):
        with self.assertRaises(OSError):
            write(self.folder, "activate")
        write(self.folder, "prepare", self.plan)
        with self.assertRaises(FileExistsError):
            write(self.folder, "prepare", self.plan)
        with self.assertRaises(ValueError):
            write(self.folder, "resume")
        self.assertEqual(self.plan.render(), self.path.read_text(encoding="ascii"))

    def test_reject_ambiguous_values(self):
        raw = self.plan.render()
        for bad in [raw + "host=review.example.invalid\n", raw + "unknown=y\n",
                    raw.replace("712", "711"), raw.replace("713", "0"),
                    raw.replace("review.example.invalid", "ihomy.top"),
                    raw.replace("review.example.invalid", "review.invalid:443"),
                    raw.replace("PREPARED", "active"), raw.replace("71\n", "71 \n")]:
            with self.assertRaises(ValueError):
                Plan.parse(bad)

    def test_concurrent_writer_fails_without_mutating(self):
        write(self.folder, "prepare", self.plan)
        (self.folder / ".review.lock").touch()
        with self.assertRaises(FileExistsError):
            write(self.folder, "activate")
        self.assertEqual(self.plan.render(), self.path.read_text(encoding="ascii"))

    def test_no_repository_writes(self):
        with self.assertRaises(ValueError):
            write(Path(__file__).resolve().parent / "unused", "prepare", self.plan)
