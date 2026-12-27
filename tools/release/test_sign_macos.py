import io
import subprocess
import unittest
from unittest.mock import call, patch

from sign_macos import sign


OK = subprocess.CompletedProcess([], 0, stderr="")
UNAVAILABLE = subprocess.CompletedProcess(
    [], 1, stderr="libgradient_plugin.dylib: The timestamp service is not available.\n"
)


class MacSigningTest(unittest.TestCase):
    def setUp(self):
        self.run = self.enterContext(patch("sign_macos.subprocess.run", return_value=OK))
        self.sleep = self.enterContext(patch("sign_macos.time.sleep"))
        self.log = self.enterContext(patch("sys.stderr", new_callable=io.StringIO))

    def test_recovers_without_restarting_batch_or_skipping_timestamp(self):
        self.run.side_effect = [OK, UNAVAILABLE, OK, OK]
        self.assertEqual(sign("ID", ["first.dylib", "plugin.dylib", "LMusic.app"]), 0)
        commands = [c.args[0] for c in self.run.call_args_list]
        self.assertEqual([cmd[-1] for cmd in commands],
                         ["first.dylib", "plugin.dylib", "plugin.dylib", "LMusic.app"])
        self.assertEqual(commands[1], commands[2])
        for cmd in commands:
            self.assertIn("--timestamp", cmd)
            self.assertIn("runtime", cmd)
        self.sleep.assert_called_once_with(3)

    def test_persistent_outage_stops_before_next_file(self):
        self.run.return_value = UNAVAILABLE
        self.assertEqual(sign("ID", ["plugin.dylib", "LMusic.app"]), 1)
        self.assertEqual(self.run.call_count, 4)
        self.assertEqual(self.sleep.call_args_list, [call(3), call(10), call(30)])
        self.assertEqual(self.run.call_args.args[0][-1], "plugin.dylib")

    def test_identity_failure_is_immediate(self):
        self.run.return_value = subprocess.CompletedProcess([], 2, stderr="no identity found")
        self.assertEqual(sign("ID", ["probe"]), 2)
        self.run.assert_called_once()
        self.sleep.assert_not_called()
        self.assertIn("no identity found", self.log.getvalue())

    def test_hung_codesign_is_bounded(self):
        self.run.side_effect = subprocess.TimeoutExpired("codesign", 20)
        self.assertEqual(sign("ID", ["probe"]), 124)
        self.assertEqual(self.run.call_args.kwargs["timeout"], 20)
        self.sleep.assert_not_called()

    def test_dmg_and_local_adhoc_keep_their_flags(self):
        self.assertEqual(sign("ID", ["LMusic.dmg"]), 0)
        self.assertEqual(self.run.call_args.args[0],
                         ["codesign", "--force", "--sign", "ID", "--timestamp", "LMusic.dmg"])
        self.assertEqual(sign("-", ["LMusic.app"]), 0)
        self.assertEqual(self.run.call_args.args[0],
                         ["codesign", "--force", "--sign", "-", "LMusic.app"])
