import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / "app/src/main/java/pl/proactivelive/app/MainActivity.java").read_text()
ACTIVE = (ROOT / "app/src/main/java/pl/proactivelive/app/ActiveCall.java").read_text()
STRINGS = (ROOT / "app/src/main/res/values/strings.xml").read_text()


class CallCameraSourceSelectorContractTest(unittest.TestCase):
    def test_call_has_distinct_accessible_phone_vs_meta_source_selector(self):
        self.assertIn("metaCameraSource", MAIN)
        self.assertIn("camera_source_phone", STRINGS)
        self.assertIn("camera_source_meta", STRINGS)
        self.assertIn("isUsingMetaCamera()", MAIN)

    def test_call_source_choice_persists_and_re_evaluates_active_camera(self):
        self.assertIn("AUTO_CAMERA_SOURCE_PREFERENCE", MAIN[MAIN.index("private void showCall()"):])
        self.assertIn("applyPreferredCameraSource()", ACTIVE)
        self.assertIn("cameraSourceSelector", MAIN)

    def test_meta_source_selection_checks_bluetooth_and_reports_fallback_accessibly(self):
        self.assertIn("BLUETOOTH_CONNECT", MAIN[MAIN.index("private void showCall()"):])
        self.assertIn("camera_source_fallback_phone", STRINGS)
        self.assertIn("camera_source_actual", STRINGS)


if __name__ == "__main__":
    unittest.main()
