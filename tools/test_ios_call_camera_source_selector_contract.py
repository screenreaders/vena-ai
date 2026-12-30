import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = (ROOT / "Apple/Sources/App/AppModel.swift").read_text()
VIEW = (ROOT / "Apple/Sources/App/RootView.swift").read_text()
POLICY = (ROOT / "Apple/Sources/Core/CameraSourcePolicy.swift").read_text()


class IOSCallCameraSourceSelectorContractTests(unittest.TestCase):
    def test_call_source_selector_is_separate_and_accessible(self):
        self.assertIn("setAutomaticCameraSource", APP)
        self.assertIn('call.camera_source_auto', VIEW)
        self.assertIn('call.camera_source_phone', VIEW)
        self.assertIn('call.camera_source_meta', VIEW)
        self.assertIn(".accessibilityLabel(L(\"call.camera_source\"))", VIEW)
        self.assertIn("model.isUsingMetaCamera", VIEW)
        for locale in ("en", "pl"):
            strings = (ROOT / f"Apple/Resources/{locale}.lproj/Localizable.strings").read_text()
            for key in (
                "call.camera_source",
                "call.camera_source_auto",
                "call.camera_source_phone",
                "call.camera_source_auto_selected",
                "call.camera_source_phone_selected",
                "call.camera_source_meta_active_phone_selected",
                "call.camera_source_meta_active_auto_selected",
            ):
                self.assertIn(f'"{key}" =', strings)

    def test_call_source_selection_falls_back_and_applies_to_active_camera(self):
        self.assertIn("updated.automaticCameraSource = automatic", APP)
        self.assertIn("await saveSettings(updated)", APP)
        self.assertIn("await applyCameraState(enabled: true)", APP)
        self.assertIn("Int32(VENA_CAMERA_SOURCE_META.rawValue)", POLICY)
        self.assertIn("Int32(VENA_CAMERA_SOURCE_PHONE.rawValue)", POLICY)
        self.assertIn("metaWearables.isDeviceConnected", APP)
        self.assertIn("metaWearables.checkCameraPermission()", APP)
        self.assertIn('call.camera_source_phone', VIEW)
        self.assertIn(".disabled(!model.isCameraEnabled || model.isUsingMetaCamera)", VIEW)


if __name__ == "__main__":
    unittest.main()
