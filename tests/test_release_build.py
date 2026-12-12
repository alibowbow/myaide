"""데이터 탈취 방어: the APK the phone installs is never debuggable (run-as copies every file, a debugger reads the keys)."""
import pathlib
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
import build  # noqa: E402
import verify_release_candidate  # noqa: E402

BADGING = "package: name='dev.jun.gyeot' versionCode='723' versionName='0.4.698'\nsdkVersion:'33'\n"


class ReleaseBuild(unittest.TestCase):
    def test_badging_of_a_debuggable_apk_is_refused(self):
        self.assertTrue(verify_release_candidate.debuggable(BADGING + 'application-debuggable\nlaunchable-activity: name=\'x\'\n'))
        self.assertFalse(verify_release_candidate.debuggable(BADGING + "launchable-activity: name='x'\n"))

    def test_gradle_keeps_the_release_type_not_debuggable(self):
        build.check_release_build()
        with tempfile.TemporaryDirectory() as old:
            (pathlib.Path(old) / 'app').mkdir()
            text = (ROOT / 'app/build.gradle').read_text()
            (pathlib.Path(old) / 'app/build.gradle').write_text(text.replace('debuggable false', 'debuggable true'))
            root, build.ROOT = build.ROOT, pathlib.Path(old)
            try:
                with self.assertRaises(SystemExit):
                    build.check_release_build()
            finally:
                build.ROOT = root


if __name__ == '__main__':
    unittest.main()
