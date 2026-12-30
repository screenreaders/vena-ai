#!/usr/bin/env python3
"""Supplemental source contracts for the Meta connection diagnostic UI."""

from pathlib import Path
import xml.etree.ElementTree as ET
import unittest

ROOT = Path(__file__).resolve().parents[1]
ANDROID_ACTIVITY = ROOT / "app/src/main/java/pl/proactivelive/app/MainActivity.java"
ANDROID_INTERFACE = ROOT / "app/src/main/java/pl/proactivelive/app/WearablesIntegration.java"
ANDROID_PL = ROOT / "app/src/main/res/values-pl/strings.xml"
ANDROID_EN = ROOT / "app/src/main/res/values/strings.xml"
IOS_VIEW = ROOT / "Apple/Sources/App/RootView.swift"
IOS_CONTROLLER = ROOT / "Apple/Sources/Services/MetaWearablesController.swift"
IOS_PL = ROOT / "Apple/Resources/pl.lproj/Localizable.strings"
IOS_EN = ROOT / "Apple/Resources/en.lproj/Localizable.strings"


class MetaConnectionDiagnosticContractTests(unittest.TestCase):
    def test_android_registration_button_does_not_claim_to_pair_glasses(self) -> None:
        strings = ANDROID_PL.read_text(encoding="utf-8")
        self.assertTrue(
            'name="meta_glasses_register">Zarejestruj Vena AI w Meta AI<' in strings,
            "Android must label this action as app registration, not pairing.",
        )
        self.assertFalse(
            'name="meta_glasses_register">Połącz okulary' in strings,
            "Android must not claim that opening Meta AI connects glasses.",
        )

    def test_android_unregistration_button_names_the_app_not_glasses(self) -> None:
        polish = ANDROID_PL.read_text(encoding="utf-8")
        english = ANDROID_EN.read_text(encoding="utf-8")
        self.assertTrue(
            'name="meta_glasses_unregister">Wyrejestruj aplikację z Meta AI<' in polish,
            "Android must label the action as app unregistration, not glasses unpairing.",
        )
        self.assertTrue(
            'name="meta_glasses_unregister">Unregister the Proactiview app from Meta AI<' in english,
            "English fallback must identify the app being unregistered.",
        )

    def test_android_settings_expose_the_first_frame_connection_test(self) -> None:
        activity = ANDROID_ACTIVITY.read_text(encoding="utf-8")
        integration = ANDROID_INTERFACE.read_text(encoding="utf-8")
        polish = ANDROID_PL.read_text(encoding="utf-8")
        english = ANDROID_EN.read_text(encoding="utf-8")

        self.assertTrue("runConnectionDiagnostic" in activity, "Android settings must call the diagnostic path.")
        self.assertTrue("runConnectionDiagnostic" in integration, "Android integration must expose diagnostics.")
        self.assertTrue('name="meta_glasses_diagnostic">Testuj połączenie z okularami<' in polish, "Missing Polish Android button label.")
        self.assertTrue("nie wysyła obrazu do Gemini" in polish, "Missing Polish privacy explanation.")
        self.assertTrue('name="meta_glasses_diagnostic">Test glasses connection<' in english, "Missing English Android button label.")
        self.assertTrue("does not send images to Gemini" in english, "Missing English privacy explanation.")

    def test_android_report_contains_ordered_meta_diagnostic_trace_after_run(self) -> None:
        activity = ANDROID_ACTIVITY.read_text(encoding="utf-8")
        interface = ANDROID_INTERFACE.read_text(encoding="utf-8")
        controller = (ROOT / "meta-wearables/src/main/java/pl/screenreaders/metawearables/MetaWearablesController.kt").read_text(encoding="utf-8")
        self.assertIn("lastConnectionDiagnosticTrace()", interface)
        self.assertIn("Meta DAT diagnostic steps: ", activity)
        self.assertIn("lastConnectionDiagnosticTrace()", activity)
        self.assertIn("val diagnosticRun = DiagnosticRunState()", controller)
        self.assertIn("lastDiagnosticRunState = diagnosticRun", controller)
        self.assertIn("diagnosticRun.record(CameraDiagnosticStage.SDK_INITIALIZATION)", controller)
        ordered = [
            "CameraDiagnosticStage.APP_REGISTRATION",
            "CameraDiagnosticStage.DEVICE_MONITORING",
            "CameraDiagnosticStage.DEVICE_CONNECTION",
            "CameraDiagnosticStage.CAMERA_PERMISSION_CHECK",
            "verifyCameraFirstFrame(quality, diagnosticRun)",
        ]
        positions = [controller.index(item, controller.index("fun runConnectionDiagnostic")) for item in ordered]
        self.assertEqual(sorted(positions), positions, "The one-button diagnostic must execute checks in order.")

    def test_android_camera_permission_callback_refreshes_visible_report(self) -> None:
        activity = ANDROID_ACTIVITY.read_text(encoding="utf-8")
        start = activity.index("private void refreshMetaCameraPermissionStatus()")
        end = activity.index("private void renderMetaCameraPermissionStatus", start)
        callback = activity[start:end]

        self.assertRegex(
            callback,
            r"renderMetaCameraPermissionStatus\(granted\);\s*refreshDiagnosticsReportIfVisible\(\);",
        )
        helper_start = activity.index("private void refreshDiagnosticsReportIfVisible()")
        helper_end = activity.index("private void renderMetaCameraPermissionStatus", helper_start)
        helper = activity[helper_start:helper_end]
        self.assertIn("screen == Screen.DIAGNOSTICS", helper)
        self.assertIn("diagnosticsReportView.setText(buildDiagnosticsReport())", helper)

    def test_android_permission_check_failure_is_reported_as_meta_permission_not_nearby_access(self) -> None:
        activity = ANDROID_ACTIVITY.read_text(encoding="utf-8")
        interface = ANDROID_INTERFACE.read_text(encoding="utf-8")
        controller = (ROOT / "meta-wearables/src/main/java/pl/screenreaders/metawearables/MetaWearablesController.kt").read_text(encoding="utf-8")
        policy = (ROOT / "meta-wearables/src/main/java/pl/screenreaders/metawearables/MetaConnectionDiagnosticPolicy.kt").read_text(encoding="utf-8")
        polish = ANDROID_PL.read_text(encoding="utf-8")
        english = ANDROID_EN.read_text(encoding="utf-8")

        self.assertIn("recordPermissionCheckFailure(error)", controller)
        self.assertIn("permissionCheckErrorCode", policy)
        self.assertIn("lastDiagnosticFailureCode()", interface)
        self.assertIn("Meta DAT diagnostic failure code: ", activity)
        self.assertIn("meta_glasses_diagnostic_permission_check_failed", activity)
        self.assertIn('name="meta_glasses_diagnostic_permission_check_failed"', polish)
        self.assertIn('name="meta_glasses_diagnostic_permission_check_failed"', english)
        self.assertIn("stan pozostaje nieznany", polish)
        self.assertIn("it remains unknown", english)

    def test_android_surfaces_glasses_app_update_required_with_meta_ai_action(self) -> None:
        activity = ANDROID_ACTIVITY.read_text(encoding="utf-8")
        integration = ANDROID_INTERFACE.read_text(encoding="utf-8")
        factory = (ROOT / "app/src/meta/java/pl/proactivelive/app/WearablesIntegrationFactory.java").read_text(encoding="utf-8")
        controller = (ROOT / "meta-wearables/src/main/java/pl/screenreaders/metawearables/MetaWearablesController.kt").read_text(encoding="utf-8")
        polish = ANDROID_PL.read_text(encoding="utf-8")
        english = ANDROID_EN.read_text(encoding="utf-8")

        self.assertIn("sessionGlassesAppUpdateRequired", activity)
        self.assertIn("meta_glasses_diagnostic_update_required", activity)
        self.assertIn("openDATGlassesAppUpdate", integration)
        self.assertIn("openDATGlassesAppUpdate", factory)
        self.assertIn("openDATGlassesAppUpdate", controller)
        self.assertIn('name="meta_glasses_diagnostic_update_required"', polish)
        self.assertIn('name="meta_glasses_open_update"', polish)
        self.assertIn('name="meta_glasses_diagnostic_update_required"', english)
        self.assertIn('name="meta_glasses_open_update"', english)
        self.assertIn('name="meta_glasses_update_open_failed"', english)
        controller_update = controller[controller.index("fun openDATGlassesAppUpdate"):controller.index("fun checkCameraPermissionStatus")]
        self.assertIn(".onSuccess { opened = true }", controller_update)
        self.assertRegex(controller_update, r"\n\s+opened\n")
        self.assertNotIn("return true", controller_update)

        locale_files = sorted((ROOT / "app/src/main/res").glob("values*/strings.xml"))
        self.assertEqual(14, len(locale_files), "Expected 14 Android string locale files.")
        for locale_file in locale_files:
            with self.subTest(locale=locale_file.parent.name):
                locale_text = locale_file.read_text(encoding="utf-8")
                for resource in (
                    "meta_glasses_diagnostic_update_required",
                    "meta_glasses_open_update",
                    "meta_glasses_update_opened",
                    "meta_glasses_update_open_failed",
                    "meta_glasses_request_camera_permission",
                ):
                    self.assertIn(
                        f'name="{resource}"',
                        locale_text,
                        f"Missing {resource} in {locale_file.parent.name}.",
                    )

        self.assertIn("Vena nie może potwierdzić", polish)
        self.assertIn("Ustawienia -> Aktualizacje", polish)
        self.assertIn("Vena cannot confirm", english)
        self.assertIn("Settings -> Updates", english)
        self.assertNotIn("Otworzyłem ekran aktualizacji", polish)

    def test_android_manifest_can_resolve_meta_ai_dat_deep_link(self) -> None:
        manifest = ET.parse(ROOT / "app/src/main/AndroidManifest.xml").getroot()
        android = "{http://schemas.android.com/apk/res/android}"
        queries = manifest.find("queries")
        self.assertIsNotNone(queries, "Android package visibility queries must be declared.")
        visible = any(
            intent.find("action") is not None
            and intent.find("action").get(android + "name") == "android.intent.action.VIEW"
            and intent.find("data") is not None
            and intent.find("data").get(android + "scheme") == "fb-viewapp"
            for intent in queries.findall("intent")
        )
        self.assertTrue(
            visible,
            "The app must be able to resolve Meta AI's fb-viewapp DAT deep link before the SDK starts it.",
        )

    def test_android_diagnostics_reopens_update_action_for_previous_update_required_error(self) -> None:
        activity = ANDROID_ACTIVITY.read_text(encoding="utf-8")
        start = activity.index("private void showDiagnostics()")
        end = activity.index("private String diagnosticsGeminiResultText()", start)
        diagnostics_screen = activity[start:end]

        self.assertIn(
            "sessionGlassesAppUpdateRequired(integration)",
            diagnostics_screen,
            "Reopening Diagnostics must inspect the last DAT error instead of hiding its recovery action.",
        )
        self.assertIn(
            "refreshMetaDiagnosticRecoveryAction(integration)",
            diagnostics_screen,
            "The action must be selected from current registration state, not only the old session error.",
        )

    def test_android_meta_dat_uses_sdk_with_registered_app_update_fix(self) -> None:
        build_file = (ROOT / "meta-wearables/build.gradle").read_text(encoding="utf-8")
        self.assertIn("mwdat-core:1.2.0", build_file)
        self.assertIn("mwdat-camera:1.2.0", build_file)

    def test_android_registration_adapter_checks_live_state_before_sdk_call(self) -> None:
        controller = (ROOT / "meta-wearables/src/main/java/pl/screenreaders/metawearables/MetaWearablesController.kt").read_text(encoding="utf-8")
        start = controller.index("fun startRegistration(activity: Activity)")
        end = controller.index("fun openDATGlassesAppUpdate", start)
        registration = controller[start:end]

        guard = "shouldStartRegistration(Wearables.registrationState.value)"
        self.assertIn(guard, registration)
        check = registration.index(guard)
        sdk_call = registration.index("Wearables.startRegistration(activity)")
        self.assertLess(check, sdk_call)

    def test_android_update_recovery_routes_unregistered_app_to_registration(self) -> None:
        activity = ANDROID_ACTIVITY.read_text(encoding="utf-8")
        policy = (ROOT / "app/src/main/java/pl/proactivelive/app/MetaConnectionDiagnosticUiPolicy.java").read_text(encoding="utf-8")

        self.assertTrue("MetaConnectionDiagnosticUiPolicy.recoveryAction" in activity,
                        "Recovery routing must use the registration-aware policy.")
        self.assertTrue("case REGISTER" in activity and "startMetaGlassesRegistration()" in activity,
                        "An unregistered DAT app must enter the existing registration flow.")
        self.assertTrue("case UPDATE" in activity and "openDATGlassesAppUpdate(this)" in activity,
                        "Only the registered route may request the DAT update surface.")
        self.assertTrue("RegistrationState.UNREGISTERED" in policy
                        and "RegistrationState.REGISTERED" in policy,
                        "The source policy must distinguish registration from update.")
        polish_strings = (ROOT / "app/src/main/res/values-pl/strings.xml").read_text(encoding="utf-8")
        self.assertTrue('name="meta_glasses_diagnostic_not_registered">Vena AI' in polish_strings
                        and 'name="meta_glasses_registration_started">W Meta AI' in polish_strings,
                        "The Polish recovery copy must identify Vena AI and direct the user to registration.")

    def test_ios_settings_expose_the_first_frame_connection_test(self) -> None:
        view = IOS_VIEW.read_text(encoding="utf-8")
        controller = IOS_CONTROLLER.read_text(encoding="utf-8")
        polish = IOS_PL.read_text(encoding="utf-8")
        english = IOS_EN.read_text(encoding="utf-8")

        self.assertTrue("runConnectionDiagnostic" in view, "iOS settings must call the diagnostic path.")
        self.assertTrue("runConnectionDiagnostic" in controller, "iOS controller must implement diagnostics.")
        self.assertTrue('"settings.meta_connection_test" = "Testuj połączenie z okularami";' in polish, "Missing Polish iOS button label.")
        self.assertTrue("nie wysyła obrazu do Gemini" in polish, "Missing Polish iOS privacy explanation.")
        self.assertTrue('"settings.meta_connection_test" = "Test glasses connection";' in english, "Missing English iOS button label.")
        self.assertTrue("does not send images to Gemini" in english, "Missing English iOS privacy explanation.")


if __name__ == "__main__":
    unittest.main()
