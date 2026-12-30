from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]


def source(relative_path: str) -> str:
    return (ROOT / relative_path).read_text(encoding="utf-8")


def section(text: str, start: str, end: str) -> str:
    start_at = text.index(start)
    end_at = text.index(end, start_at)
    return text[start_at:end_at]


class SharedProviderReadinessCallPathTests(unittest.TestCase):
    def test_ios_settings_do_not_require_qwen_runtime_fields_to_save(self):
        model = source("Apple/Sources/App/AppModel.swift")
        save = section(model, "func saveSettings(", "func startMetaRegistration() async")
        self.assertIn("LiveProviderCatalog.normalizedSelection", save)
        self.assertNotIn("Provider/model mismatch.", save)
        self.assertNotIn("newSettings.qwenRegion", save)
        self.assertNotIn("newSettings.qwenWorkspace", save)
        start = section(model, "func startConversation(", "func endConversation() async")
        self.assertIn("hasRegion:", start)
        self.assertIn("hasWorkspace:", start)

    def test_gemini_catalog_refresh_does_not_replace_another_provider_model(self):
        model = source("Apple/Sources/App/AppModel.swift")
        refresh = section(model, "private func applyLiveModels(", "func refreshLiveModels()")
        self.assertIn("settings.liveProviderID == LiveProviderCatalog.geminiProviderID", refresh)

    def test_ios_default_provider_and_model_are_first_in_the_models_applet(self):
        ios = source("Apple/Sources/App/RootView.swift")
        model_section = ios.index('Section(L("settings.models_section"))')
        api_section = ios.index('Section(L("settings.api_section"))')
        self.assertLess(model_section, api_section)
        self.assertIn('.accessibilityIdentifier("settings.live-provider")', ios[model_section:api_section])
        self.assertIn('.accessibilityIdentifier("settings.live-model")', ios[model_section:api_section])

    def test_android_preflights_before_requesting_permissions(self):
        activity = source("app/src/main/java/pl/proactivelive/app/MainActivity.java")
        request = section(
            activity,
            "private void requestCall(HistoryStore.Conversation conversation)",
            "private void requestOnce(",
        )
        self.assertIn("liveProviderReadinessStatus(selectedLiveModel)", request)
        self.assertLess(request.index("liveProviderReadinessStatus"), request.index("requestPermissions("))

    def test_android_rechecks_shared_readiness_before_starting_transport(self):
        activity = source("app/src/main/java/pl/proactivelive/app/MainActivity.java")
        start = section(activity, "private void startCall(", "private boolean hasPermission(")
        self.assertIn("liveProviderReadinessStatus(liveModelId)", start)
        self.assertLess(start.index("liveProviderReadinessStatus"), start.index("callService.begin("))
        self.assertIn("LiveProviderCatalogNative.startStatus", activity)

    def test_ios_preflights_before_media_permissions_and_transport(self):
        model = source("Apple/Sources/App/AppModel.swift")
        start = section(model, "func startConversation(", "func endConversation() async")
        self.assertIn("LiveProviderCatalog.startStatus(", start)
        self.assertLess(start.index("LiveProviderCatalog.startStatus("), start.index("requestRecordPermission()"))
        self.assertLess(start.index("LiveProviderCatalog.startStatus("), start.index("transport.connect("))

    def test_ios_provider_readiness_codes_are_explicitly_mapped_from_c_enum(self):
        catalog = source("Apple/Sources/App/LiveProviderCatalog.swift")
        model = source("Apple/Sources/App/AppModel.swift")
        statuses = {
            "startReadyStatus": "VENA_LIVE_START_READY",
            "startApiKeyRequiredStatus": "VENA_LIVE_START_API_KEY_REQUIRED",
            "startRegionRequiredStatus": "VENA_LIVE_START_REGION_REQUIRED",
            "startWorkspaceRequiredStatus": "VENA_LIVE_START_WORKSPACE_REQUIRED",
            "startBrokerRequiredStatus": "VENA_LIVE_START_BROKER_REQUIRED",
        }
        for swift_name, c_case in statuses.items():
            self.assertIn(f"static let {swift_name} = Int32({c_case}.rawValue)", catalog)
            self.assertIn(f"LiveProviderCatalog.{swift_name}", model)

    def test_both_settings_screens_resolve_provider_models_from_shared_catalog(self):
        android = source("app/src/main/java/pl/proactivelive/app/MainActivity.java")
        ios = source("Apple/Sources/App/RootView.swift")
        self.assertIn("LiveProviderCatalogNative.all()", android)
        self.assertIn("saveFixedLiveProviderSelection", android)
        self.assertIn("QWEN_REGION_PREFERENCE", android)
        self.assertIn("QWEN_WORKSPACE_PREFERENCE", android)
        self.assertIn("LiveProviderCatalog.providers", ios)
        self.assertIn("draft.liveModelName = provider.fixedModelID", ios)

    def test_both_platform_bindings_delegate_policy_to_the_same_c_function(self):
        java = source("app/src/main/java/pl/proactivelive/app/LiveProviderCatalogNative.java")
        jni = source("app/src/main/cpp/vena_live_provider_jni.c")
        swift = source("Apple/Sources/App/LiveProviderCatalog.swift")
        self.assertIn("return checkStart(providerId, modelUtf8", java)
        self.assertIn("vena_live_provider_check_start", jni)
        self.assertIn("vena_live_provider_check_start", swift)

    def test_same_fixture_is_wired_into_c_android_and_ios_tests(self):
        fixture = "core/live/tests/provider_start_readiness_cases.csv"
        c_test = source("core/live/tests/test_live_provider_catalog.c")
        gradle = source("app/build.gradle")
        apple_project = source("Apple/project.yml")
        self.assertIn(fixture, c_test)
        self.assertIn(fixture, gradle)
        self.assertIn("../" + fixture, apple_project)

    def test_swift_provider_enum_cases_are_explicitly_converted_to_int32(self):
        paths = [
            "Apple/Sources/App/LiveProviderCatalog.swift",
            "Apple/Sources/App/AppModel.swift",
            "Apple/Sources/App/RootView.swift",
            "Apple/Sources/Core/AppSettings.swift",
            "Apple/Tests/GeminiLiveModelCatalogTests.swift",
        ]
        tokens = [
            "VENA_LIVE_PROVIDER_INVALID",
            "VENA_LIVE_PROVIDER_GEMINI",
            "VENA_LIVE_PROVIDER_OPENAI",
            "VENA_LIVE_PROVIDER_QWEN",
        ]
        for path in paths:
            text = source(path)
            for token in tokens:
                self.assertEqual(
                    text.count(token),
                    text.count(f"Int32({token}.rawValue)"),
                    f"{path} must explicitly convert {token} to Int32",
                )

    def test_android_and_ios_route_gpt_live_through_their_live_transports(self):
        activity = source("app/src/main/java/pl/proactivelive/app/MainActivity.java")
        android_call = source("app/src/main/java/pl/proactivelive/app/ActiveCall.java")
        ios_model = source("Apple/Sources/App/AppModel.swift")
        ios_transport = source("Apple/Sources/Services/LiveCallTransport.swift")
        self.assertIn("LiveProviderCatalogNative.providerForModel(liveModelId)", activity)
        self.assertIn("liveProviderReadinessStatus(liveModelId)", activity)
        self.assertIn("new OpenAiLiveTransport(context", android_call)
        self.assertIn("liveTransport.start()", android_call)
        self.assertIn("private let transport = LiveCallTransport()", ios_model)
        self.assertIn("private let openAIKeyStore = OpenAIAPIKeyStore()", ios_model)
        self.assertIn("configuration.modelName ==", ios_transport)
        self.assertIn("gpt-live-1.2", ios_transport)
        self.assertIn("OpenAiLiveTransport(apiKey:", ios_transport)


if __name__ == "__main__":
    unittest.main()
