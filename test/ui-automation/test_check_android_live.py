import unittest
from unittest.mock import Mock, patch

import check_android_live as live


def block(name, start, foreground=True):
    return (
        f"  * ServiceRecord{{abc u0 {name}}}\n"
        f"    isForeground={str(foreground).lower()}\n"
        f"    startRequested=true lastStartId={start}\n"
    )


class ForegroundReminders(unittest.TestCase):
    def test_selects_live_service_among_system_records(self):
        dump = (block("com.android.systemui/.dump.SystemUIAuxiliaryDumpService", 5)
                + block(live.COMPONENT, 1) + block("example/.Other", 7))
        self.assertEqual(live.service_id(dump), 1)

    def test_rejects_stopped_missing_and_ambiguous_services(self):
        for dump in ("", block(live.COMPONENT, 1, False), block(live.COMPONENT, 1) * 2,
                     block("foreign." + live.COMPONENT, 4), block(live.COMPONENT, "unknown")):
            with self.subTest(dump=dump), self.assertRaises(RuntimeError):
                live.service_id(dump)

    def test_never_operates_on_release_package(self):
        device = Mock(pkg="top.ihomy.app")
        with self.assertRaises(ValueError):
            live.check(device, 1)
        device.check.assert_not_called()
        device.shell.assert_not_called()

    def test_detects_duplicate_start_and_process_replacement(self):
        from collections import Counter
        device = Mock(pkg=live.PACKAGE, guard="guard")
        device.check.return_value = device.incidents.return_value = Counter()
        device.call.return_value = b"UsbFfs tcp:19482 tcp:19482\n"
        device.shell.return_value = "Status: ok\nWaitTime: 9"
        with patch.object(live.time, "sleep"):
            for updated in [("42", 2), ("43", 1)]:
                with self.subTest(updated=updated), \
                        patch.object(live, "current", side_effect=[("42", 1), updated]), \
                        self.assertRaisesRegex(RuntimeError, "重启"):
                    live.check(device, 1)
