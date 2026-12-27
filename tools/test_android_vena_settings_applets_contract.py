#!/usr/bin/env python3
"""Source wiring contract for Android's shared-core settings applets."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]


class AndroidVenaSettingsAppletsContract(unittest.TestCase):
    def assert_source_contains(self, source, phrase):
        self.assertTrue(phrase in source, f"Missing source contract: {phrase}")

    def test_native_catalog_controls_applet_pages_without_rebuilding_settings(self):
        activity = (ROOT / "app/src/main/java/pl/proactivelive/app/MainActivity.java").read_text(encoding="utf-8")
        cmake = (ROOT / "app/src/main/cpp/CMakeLists.txt").read_text(encoding="utf-8")
        jni_path = ROOT / "app/src/main/cpp/vena_settings_applet_jni.c"
        self.assertTrue(jni_path.is_file(), "Android needs a JNI adapter for the shared C applet catalog.")
        jni = jni_path.read_text(encoding="utf-8")
        self.assert_source_contains(cmake, "vena_settings_applet_jni.c")
        self.assert_source_contains(jni, "vena_settings_applet_id_at")
        self.assert_source_contains(jni, "vena_settings_applet_for_item")
        for phrase in (
            "nativeAppletCount", "nativeAppletIdAt", "nativeAppletForItem", "settingsAppletPages",
            "settingsPageForItem", "applySettingsAppletVisibility", "settingsAppletPages.get(appletId)",
            "page.setVisibility", "saveSettings = startFromShortcut", "settingsActions.setVisibility",
        ):
            self.assert_source_contains(activity, phrase)

        show_applet = activity[activity.index("private void showSettingsApplet"):activity.index("private void showSettings(")]
        for phrase in ("applySettingsAppletVisibility()", "settingsAppletPages.isEmpty()", "firstFocusable"):
            self.assert_source_contains(show_applet, phrase)

    def test_each_settings_domain_uses_shared_catalog_item_routing(self):
        activity = (ROOT / "app/src/main/java/pl/proactivelive/app/MainActivity.java").read_text(encoding="utf-8")
        for item in (
            "SETTINGS_ITEM_GEMINI_API_KEY", "SETTINGS_ITEM_GEMINI_MODEL", "SETTINGS_ITEM_SPEECH_VOICE",
            "SETTINGS_ITEM_LOCAL_TTS", "SETTINGS_ITEM_TRANSCRIPTION", "SETTINGS_ITEM_META_REGISTRATION",
            "SETTINGS_ITEM_PHONE_CAMERA_QUALITY", "SETTINGS_ITEM_SHORTCUT_SHAKE",
            "SETTINGS_ITEM_HELP_GUIDE", "SETTINGS_ITEM_DIAGNOSTIC_META_CAMERA",
            "SETTINGS_ITEM_LATEST_CHANGES", "SETTINGS_ITEM_APP_VERSION",
        ):
            self.assert_source_contains(activity, item)
        self.assert_source_contains(activity, "nativeAppletForItem(itemId)")
        self.assert_source_contains(activity, "private LinearLayout settingsPageForItems(int... itemIds)")
        self.assert_source_contains(activity, "for (int itemId : itemIds)")
        self.assert_source_contains(activity, "appletOwnsItem(appletId, itemId)")
        show_settings = " ".join(activity[activity.index("private void showSettings("):activity.index("private void showLocalTtsCatalog(")].split())
        expected_groups = (
            "settingsPageForItems(SETTINGS_ITEM_SPEECH_VOICE, SETTINGS_ITEM_LOCAL_TTS, "
            "SETTINGS_ITEM_LOCAL_TTS_SPEED, SETTINGS_ITEM_LOCAL_TTS_VOLUME, SETTINGS_ITEM_TRANSCRIPTION, "
            "SETTINGS_ITEM_ECHO_PROTECTION)",
            "settingsPageForItems(SETTINGS_ITEM_SYSTEM_PROMPT, SETTINGS_ITEM_GREETING, "
            "SETTINGS_ITEM_GEMINI_API_KEY, SETTINGS_ITEM_GEMINI_MODEL)",
            "settingsPageForItems(SETTINGS_ITEM_SHORTCUT_SHAKE, SETTINGS_ITEM_SHORTCUT_SENSITIVITY, "
            "SETTINGS_ITEM_SHORTCUT_PIN_CONVERSATION)",
            "settingsPageForItems(SETTINGS_ITEM_META_REGISTRATION, SETTINGS_ITEM_META_CAMERA_PERMISSION, "
            "SETTINGS_ITEM_PHONE_CAMERA_QUALITY, SETTINGS_ITEM_META_CAMERA_QUALITY, "
            "SETTINGS_ITEM_AUTO_CAMERA_SOURCE, SETTINGS_ITEM_CAPTURE_FRIENDLY_NAMES, "
            "SETTINGS_ITEM_CAPTURE_DATE_NAME, SETTINGS_ITEM_CAPTURE_FOLDER)",
            "settingsPageForItems(SETTINGS_ITEM_HELP_GUIDE)",
            "settingsPageForItems(SETTINGS_ITEM_DIAGNOSTIC_PHONE_CAMERA, SETTINGS_ITEM_DIAGNOSTIC_META_CAMERA, "
            "SETTINGS_ITEM_DIAGNOSTIC_MICROPHONE, SETTINGS_ITEM_DIAGNOSTIC_LIVE_PROVIDER)",
            "settingsPageForItems(SETTINGS_ITEM_LATEST_CHANGES)",
            "settingsPageForItems(SETTINGS_ITEM_APP_VERSION, SETTINGS_ITEM_AUTHORS, SETTINGS_ITEM_BACKUP_DATA)",
        )
        for group in expected_groups:
            self.assert_source_contains(show_settings, group)

    def test_applet_buttons_have_accessible_labels_and_valid_focus_targets(self):
        activity = (ROOT / "app/src/main/java/pl/proactivelive/app/MainActivity.java").read_text(encoding="utf-8")
        for phrase in (
            "setContentDescription(getString(SETTINGS_APPLET_LABELS[index]))",
            "applet.setId(View.generateViewId())", "appletButtons.get(index + 1).getId()",
            "applet.setFocusable(true)",
        ):
            self.assert_source_contains(activity, phrase)


if __name__ == "__main__":
    unittest.main()
