from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]


class IOSCameraFrameAgeBindingTests(unittest.TestCase):
    def test_swift_uses_importable_c_accessor_for_shared_frame_age_limit(self):
        header = (ROOT / "core/live/include/vena_camera_source_policy.h").read_text(encoding="utf-8")
        source = (ROOT / "core/live/vena_camera_source_policy.c").read_text(encoding="utf-8")
        swift_paths = [
            "Apple/Sources/Core/CameraSourcePolicy.swift",
            "Apple/Sources/Services/MetaWearablesController.swift",
        ]

        self.assertIn("int64_t vena_camera_frame_max_age_ns(void);", header)
        self.assertIn("int64_t vena_camera_frame_max_age_ns(void)", source)
        self.assertIn("return VENA_CAMERA_FRAME_MAX_AGE_NS;", source)
        for relative_path in swift_paths:
            text = (ROOT / relative_path).read_text(encoding="utf-8")
            self.assertIn("vena_camera_frame_max_age_ns()", text, relative_path)
            self.assertNotIn("VENA_CAMERA_FRAME_MAX_AGE_NS", text, relative_path)


if __name__ == "__main__":
    unittest.main()
