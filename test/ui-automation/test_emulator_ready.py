"""Offline tests for the emulator startup probe. No real ADB calls."""
import unittest
from unittest.mock import Mock, patch

import emulator_ready as ready


class StartupTests(unittest.TestCase):
    def setUp(self):
        self.device = Mock()
        self.dialog = "mCurrentFocus=Window{f20 u0 Application Not Responding: com.android.systemui}"
        self.launcher = "mCurrentFocus=Window{83 u0 com.android.launcher/com.android.launcher.Main}"
        self.xml = (b'<hierarchy><node package="android" resource-id="android:id/aerr_wait" '
                    b'clickable="true" enabled="true" bounds="[30,90][130,180]"/></hierarchy>')

    def test_only_a_live_system_dialog_can_be_handled(self):
        for focus in [self.dialog.replace("mCurrentFocus", "LAST ANR"),
                      self.dialog.replace("com.android.systemui", "top.ihomy.app"), self.launcher]:
            self.assertFalse(ready.wait_system(self.device, focus))
        self.device.call.assert_not_called()
        self.device.call.return_value = self.xml
        self.device.focus.return_value = self.dialog
        self.assertTrue(ready.wait_system(self.device, self.dialog))
        command = self.device.shell.call_args.args[0]
        self.assertIn(self.dialog, command)
        self.assertIn("input tap 80 135", command)

    def test_do_not_dismiss_an_unrelated_window_or_kill_an_app(self):
        self.device.call.return_value = self.xml
        self.device.focus.return_value = self.launcher
        self.assertFalse(ready.wait_system(self.device, self.dialog))
        self.device.shell.assert_not_called()
        for xml in [self.xml.replace(b"_wait", b"_close"), self.xml.replace(b'package="android"', b'package="x"'),
                    self.xml.replace(b'true', b'false'), self.xml[:-7]]:
            self.assertIsNone(ready.wait_control(xml))

    def test_never_treat_historical_anr_as_a_focused_dialog(self):
        self.device.call.return_value = f"1\n1\n{self.launcher}\n02:20 am_anr: [0,...]\n".encode()
        with patch.object(ready.time, "sleep"):
            ready.wait_ready(self.device, timeout=5, stable=0, recover=True)
        self.assertEqual(self.device.call.call_count, 2)
        self.device.shell.assert_not_called()

    def test_system_wait_is_never_pressed_twice_while_focus_is_slow_to_clear(self):
        timeline = [(self.dialog, "1"), (self.dialog, "1"), (self.launcher, "2"), (self.launcher, "2")]
        with patch.object(ready.time, "sleep"), patch.object(ready, "snapshot", side_effect=timeline), \
                patch.object(ready, "wait_system", return_value=True) as wait:
            ready.wait_ready(self.device, timeout=5, stable=0, recover=True)
        wait.assert_called_once_with(self.device, self.dialog)

    def test_transient_focus_change_does_not_press_the_next_window(self):
        timeline = [(self.dialog, "1"), (self.launcher, "1")]
        with patch.object(ready.time, "sleep"), patch.object(ready, "snapshot", side_effect=timeline), \
                patch.object(ready, "wait_system", return_value=False) as wait:
            ready.wait_ready(self.device, timeout=5, stable=0, recover=True)
        wait.assert_called_once_with(self.device, self.dialog)
        self.device.shell.assert_not_called()

    def test_back_off_mid_boot_and_restart_health_interval(self):
        timeline = [(self.launcher, ""), (self.launcher, ""), (self.launcher, "")]
        self.device.call.return_value = b"ihomy34\r\nOK\r\n"
        with patch.object(ready.time, "sleep"), patch.object(ready, "snapshot", side_effect=timeline) as probe, \
                patch.object(ready, "windows_available_mib", side_effect=[3200, 750, 1050, 2400, 2450]):
            ready.wait_ready(self.device, 10, 0, True, 2048, "ihomy34")
        self.assertEqual(probe.call_count, 3)
        self.assertEqual(self.device.call.call_count, 3)
        self.device.shell.assert_not_called()

    def test_cold_boot_waits_for_quiet_system_services(self):
        idle = b"4\n0.60 1.20 1.08 1/1039 1200\n"
        busy = b"4\n9.35 5.47 2.13 1/2474 4362\n"
        self.device.call.side_effect = [idle, idle, busy, idle, idle, idle]
        with patch.object(ready.time, "sleep"), patch.object(ready, "snapshot", return_value=(self.launcher, "")):
            ready.wait_ready(self.device, 10, 0, False, check_guest_load=True)
        self.assertEqual(self.device.call.call_count, 6)
        self.device.shell.assert_not_called()

    def test_reject_reused_port_before_probing_or_tapping(self):
        self.device.call.return_value = b"another_device\r\nOK\r\n"
        with patch.object(ready, "snapshot") as probe, self.assertRaisesRegex(RuntimeError, "changed"):
            ready.wait_ready(self.device, 10, 0, True, avd_name="ihomy34")
        probe.assert_not_called()
        self.device.shell.assert_not_called()

    def test_official_emulator_only(self):
        self.device.call.return_value = b"0\n1\n"
        with self.assertRaisesRegex(RuntimeError, "not an emulator"):
            ready.snapshot(self.device)
