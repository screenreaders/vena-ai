from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]

class SwiftBraceSyntaxContractTests(unittest.TestCase):
    def test_app_settings_initializer_is_closed_before_decoder_initializer(self):
        source = (ROOT / "Apple/Sources/Core/AppSettings.swift").read_text(encoding="utf-8")
        init_start = source.index("    init() {")
        decoder_start = source.index("    init(from decoder: Decoder) throws {")
        self.assertIn("\n    }\n\n    init(from decoder:", source[init_start:])

    def test_root_view_iOS_conditional_is_balanced_in_each_branch(self):
        source = (ROOT / "Apple/Sources/App/RootView.swift").read_text(encoding="utf-8")
        start = source.index("#if os(iOS)\n            if isMetaVariant")
        end = source.index("\n        }\n        .onAppear", start)
        body_branch = source[start:end]
        self.assertIn("            }\n#else\n            standardNavigation\n#endif", body_branch)

    def test_speech_settings_if_is_closed_inside_iOS_branch(self):
        source = (ROOT / "Apple/Sources/App/RootView.swift").read_text(encoding="utf-8")
        start = source.index("#if os(iOS)\n            if isSettingsSectionVisible(appletID: 1)")
        end = source.index("\n#endif", start) + len("\n#endif")
        section = source[start:end]
        self.assertRegex(section, r"            }\s*\n#endif")
        self.assertNotIn("#endif\n            }", section)

    def test_settings_models_section_and_applet_condition_have_balanced_braces(self):
        source = (ROOT / "Apple/Sources/App/RootView.swift").read_text(encoding="utf-8")
        settings = source[source.index("private struct SettingsView"):]
        start = settings.index("            if isSettingsSectionVisible(appletID: 2) {")
        end = settings.index('            Section(L("settings.api_section"))', start)
        section = settings[start:end]
        outer_closures = sum(line == "            }" for line in section.splitlines())
        self.assertEqual(outer_closures, 2)
