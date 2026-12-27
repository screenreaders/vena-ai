#!/usr/bin/env python3
"""Source wiring regression for the Android Meta camera permission status."""

from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAIN_ACTIVITY = ROOT / "app/src/main/java/pl/proactivelive/app/MainActivity.java"


class MetaCameraPermissionStatusUiTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.source = MAIN_ACTIVITY.read_text(encoding="utf-8")
        cls.settings = cls.source.split("private void showSettings(", 1)[1].split(
            "private void showLocalTtsCatalog(", 1
        )[0]
        cls.refresh = cls.source.split("private void refreshMetaCameraPermissionStatus()", 1)[1].split(
            "private void startMetaRegistrationMonitoring()", 1
        )[0]
        cls.activity_result = cls.source.split("protected void onActivityResult(", 1)[1].split(
            "private PortableBackup snapshotBackup(", 1
        )[0]

    def assert_token(self, token: str, text: str, message: str) -> None:
        if token not in text:
            self.fail(message)

    def test_settings_renders_and_refreshes_the_actual_sdk_permission_status(self) -> None:
        self.assert_token("metaCameraPermissionStatusLabel", self.source,
                          "The settings UI does not own a permission-status label.")
        self.assert_token("refreshMetaCameraPermissionStatus();", self.settings,
                          "Opening Settings does not request a fresh DAT permission status.")
        self.assert_token("renderMetaCameraPermissionStatus(granted);", self.refresh,
                          "The fresh DAT result is not rendered in the settings UI.")
        status_renderer = self.source.split("private void renderMetaCameraPermissionStatus(", 1)[1].split(
            "private void startMetaRegistrationMonitoring()", 1
        )[0]
        for status in ("diagnostics_permission_not_confirmed", "diagnostics_permission_granted",
                       "diagnostics_permission_missing"):
            self.assert_token("R.string." + status, status_renderer,
                              "The settings status does not distinguish " + status + ".")

    def test_permission_activity_result_updates_the_visible_status(self) -> None:
        result_handler = self.activity_result.split("if (requestCode == META_CAMERA_PERMISSION)", 1)[1].split(
            "if (requestCode == SCREEN_SHARE_PERMISSION)", 1
        )[0]
        self.assert_token("renderMetaCameraPermissionStatus(granted);", result_handler,
                          "Permission request result is not rendered as the observed DAT status.")


if __name__ == "__main__":
    unittest.main()
