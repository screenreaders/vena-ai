#!/usr/bin/env python3
"""Source contract for separate Android provider credential sections."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app/src/main/java/pl/proactivelive/app/MainActivity.java"


class AndroidProviderKeySectionsContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.activity = APP.read_text(encoding="utf-8")

    def test_live_provider_model_picker_is_actionable_before_provider_keys(self):
        models = self.activity[
            self.activity.index("content = modelsPage;"):
            self.activity.index("content = speechPage;")
        ]
        picker = "Button liveModelButton = button(0, ButtonStyle.SECONDARY, null)"
        picker_position = models.index(picker)
        gemini_position = models.index("heading(R.string.settings_provider_gemini, 18)")
        self.assertLess(
            picker_position,
            gemini_position,
            "The provider/model selector must be the first control before separate provider credentials.",
        )
        polish_path = ROOT / "app/src/main/res/values-pl/strings.xml"
        polish = polish_path.read_text(encoding="utf-8")
        polish_root = ET.parse(polish_path).getroot()
        models_entry = next(
            item.text for item in polish_root.findall("string")
            if item.attrib.get("name") == "settings_section_models"
        )
        self.assertEqual(models_entry, "Domyślny dostawca AI i model (Gemini/OpenAI)")
        english = (ROOT / "app/src/main/res/values/strings.xml").read_text(encoding="utf-8")
        self.assertIn("Zmień domyślnego dostawcę lub model", polish)
        self.assertIn("Change live provider or model", english)

    def test_gemini_openai_and_alibaba_have_distinct_visible_sections(self):
        models = self.activity[
            self.activity.index("content = modelsPage;"):
            self.activity.index("content = speechPage;")
        ]
        headings = (
            "heading(R.string.settings_provider_gemini, 18)",
            "heading(R.string.settings_provider_openai, 18)",
            "heading(R.string.settings_provider_alibaba, 18)",
        )
        positions = [models.index(item) for item in headings]
        self.assertEqual(positions, sorted(positions), "Provider sections must remain in Gemini, GPT, Alibaba order.")

    def test_openai_key_dialog_has_paste_and_official_key_page_actions(self):
        dialog = self.activity[
            self.activity.index("private void showOpenAiApiKeyDialog"):
            self.activity.index("private void addKeyVisibilityControl")
        ]
        self.assertIn("pasteKey(input)", dialog)
        self.assertIn("https://platform.openai.com/api-keys", dialog)
        self.assertIn("settings_openai_api_key_create", dialog)

    def test_alibaba_section_links_to_official_key_page_and_warns_about_broker(self):
        models = self.activity[
            self.activity.index("content = modelsPage;"):
            self.activity.index("content = speechPage;")
        ]
        self.assertIn("this::showQwenApiKeyDialog", models)
        self.assertIn("settings_qwen_broker_required", models)
        dialog = self.activity[
            self.activity.index("private void showQwenApiKeyDialog"):
            self.activity.index("private void showOpenAiApiKeyDialog")
        ]
        self.assertIn("pasteKey(input)", dialog)
        self.assertIn("https://bailian.console.aliyun.com/?tab=model#/api-key", dialog)
        self.assertIn("settings_qwen_api_key_create", dialog)
        self.assertIn("input.setText(\"\")", dialog)
        self.assertIn("setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS)", dialog)
        self.assertNotIn("OpenAIAPIKeyStore", dialog)
        self.assertNotIn("preferences.edit()", dialog)
        self.assertNotIn("setPositiveButton(R.string.save", dialog)

    def test_provider_labels_and_safety_text_are_localized_in_every_resource_language(self):
        names = (
            "settings_provider_gemini", "settings_provider_openai", "settings_provider_alibaba",
            "settings_openai_api_key_create", "settings_openai_api_key", "settings_openai_api_key_help",
            "settings_openai_api_key_missing", "settings_openai_api_key_saved", "openai_api_key_hint",
            "openai_api_key_missing", "openai_api_key_invalid", "openai_live_error",
            "settings_qwen_api_key_create", "settings_qwen_api_key_temporary", "qwen_api_key_hint",
            "qwen_api_key_temporary_info", "settings_qwen_broker_required",
        )
        files = sorted((ROOT / "app/src/main/res").glob("values*/strings.xml"))
        self.assertEqual(len(files), 14, "Expected the base resource and all 13 localized resource files.")
        for path in files:
            with self.subTest(locale=path.parent.name):
                available = {item.attrib.get("name") for item in ET.parse(path).getroot().findall("string")}
                missing = [name for name in names if name not in available]
                self.assertEqual(missing, [], f"Missing provider strings in {path}")


if __name__ == "__main__":
    unittest.main()
