#!/usr/bin/env python3
"""Host source contracts for iOS applet navigation wiring."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]


class IOSSettingsAppletsContractTests(unittest.TestCase):
    def test_adapter_reads_shared_catalog_and_routes_settings_destinations(self):
        adapter_path = ROOT / "Apple/Sources/App/SettingsAppletCatalog.swift"
        self.assertTrue(adapter_path.is_file(), "Production applet adapter must exist.")
        adapter = adapter_path.read_text(encoding="utf-8")
        for call in ("vena_settings_applet_count()", "vena_settings_applet_id_at(",
                     "vena_settings_applet_for_item(", "vena_settings_applet_for_key("):
            self.assertIn(call, adapter, "Adapter must call shared catalog function " + call)
        root = (ROOT / "Apple/Sources/App/RootView.swift").read_text(encoding="utf-8")
        settings = root.split("private struct SettingsView: View", 1)[1].split("private struct CallView: View", 1)[0]
        self.assertIn("SettingsAppletCatalog.applets", settings)
        self.assertIn("SettingsAppletDestination", settings)
        self.assertIn("NavigationLink", settings)
        self.assertIn('accessibilityHint', settings)
        self.assertIn('ForEach(SettingsAppletCatalog.applets)', settings)
        self.assertIn('appletDestination(applet.destination)', settings)
        self.assertIn('SettingsAppletCatalog.appletID(forKey:', settings)
        for route in ("speech.language", "models.provider", "shortcuts.shake",
                      "integrations.phone.camera.quality"):
            self.assertIn(f'SettingsAppletCatalog.appletID(forKey: "{route}")', settings)
        self.assertIn('.accessibilityIdentifier("settings.applet.', settings)
        self.assertIn('settingsSaveTask?.cancel()', settings)
        self.assertIn('await model.saveSettings(draft)', settings)
        self.assertIn('Tadeusz Rogowski', settings)
        self.assertNotIn('contact', settings.lower())
        self.assertIn('case .speech:', settings)
        self.assertIn('case .models:', settings)
        self.assertIn('case .shortcuts:', settings)
        self.assertIn('case .integrations:', settings)
        self.assertIn('case .about:', settings)
        for destination, view in (('help', 'HelpView()'), ('diagnostics', 'DiagnosticsView()'),
                                  ('changes', 'SettingsWhatsNewDestination()')):
            self.assertIn('case .' + destination + ':', settings)
            self.assertIn(view, settings)
        self.assertIn('.onChange(of: draft)', settings)
        self.assertIn('await model.saveSettings(newValue)', settings)

    def test_setting_applets_open_populated_filtered_settings_forms(self):
        root = (ROOT / "Apple/Sources/App/RootView.swift").read_text(encoding="utf-8")
        settings = root.split("private struct SettingsView: View", 1)[1].split("private struct CallView: View", 1)[0]
        for destination, applet_id in (("speech", 1), ("models", 2), ("shortcuts", 3),
                                       ("integrations", 4), ("about", 8)):
            self.assertIn(f"case .{destination}: SettingsView(appletID: {applet_id})", settings)
        self.assertIn("isSettingsSectionVisible(appletID:", settings)
        self.assertIn('accessibilityIdentifier("settings.applet.author")', settings)
        self.assertNotIn("SettingsAppletSectionView(title:", settings)

    def test_about_shows_the_correct_author_and_version_without_contact_link(self):
        root = (ROOT / "Apple/Sources/App/RootView.swift").read_text(encoding="utf-8")
        settings = root.split("private struct SettingsView: View", 1)[1].split("private struct CallView: View", 1)[0]
        about = settings.split('Section(L("settings.about_section"))', 1)[1].split(".id(localizationRevision)", 1)[0]
        self.assertIn('Text("Tadeusz Rogowski")', about)
        self.assertIn('Text(L("settings.apple_version"))', about)
        self.assertNotIn("Link(", about)
        self.assertEqual(about.count("Text("), 2)


if __name__ == "__main__":
    unittest.main()
