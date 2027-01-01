from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app/src/main/java/pl/proactivelive/app"


class AndroidGptLiveContractTests(unittest.TestCase):
    def assert_has(self, source, fragment, label):
        self.assertTrue(fragment in source, f"{label}: missing {fragment!r}")

    def test_selected_openai_model_routes_to_gpt_live_transport(self):
        main = (APP / "MainActivity.java").read_text(encoding="utf-8")
        service = (APP / "CallService.java").read_text(encoding="utf-8")
        active = (APP / "ActiveCall.java").read_text(encoding="utf-8")
        transport = (APP / "OpenAiLiveTransport.java").read_text(encoding="utf-8")
        self.assert_has(main, "OpenAiLiveTransport.MODEL_ID.equals(modelId)", "model selection")
        self.assert_has(service, "new ActiveCall(this,", "call service")
        self.assert_has(active, "new OpenAiLiveTransport", "active call transport")
        self.assert_has(active, "liveTransport.start()", "active call start")
        self.assert_has(active, "liveTransport.sendText(message)", "typed text routing")
        self.assert_has(active, "liveTransport.sendVideo", "video routing")
        self.assert_has(active, "liveTransport.setListener(this)", "transport callbacks")
        self.assert_has(transport, "setMicrophoneEnabled", "microphone control")
        self.assert_has(transport, "new DataChannel.Buffer", "data channel events")
        openai_branch = active.split("if (OPENAI_LIVE_MODEL_ID.equals(liveModelId)) {", 1)[1].split("} else {", 1)[0]
        self.assert_has(openai_branch, "new OpenAiLiveTransport", "OpenAI branch")
        self.assertNotIn("new GeminiLive", openai_branch)

    def test_openai_light_tool_is_gated_by_available_phone_flash(self):
        active = (APP / "ActiveCall.java").read_text(encoding="utf-8")
        flashlight = (APP / "PhoneFlashlight.java").read_text(encoding="utf-8")
        self.assertIn("cameraAllowed && flashlight.hasFlash()", active)
        self.assertIn("boolean hasFlash()", flashlight)
        self.assertIn("return cameraId != null;", flashlight)

    def test_openai_key_is_separate_and_not_validated_as_gemini(self):
        key_store = APP / "OpenAIAPIKeyStore.java"
        self.assertTrue(key_store.exists(), "OpenAI requires a distinct secure key store")
        source = key_store.read_text(encoding="utf-8")
        transport = (APP / "OpenAiLiveTransport.java").read_text(encoding="utf-8")
        self.assert_has(source, "AndroidKeyStore", "OpenAI key store")
        self.assert_has(transport, "new OpenAIAPIKeyStore", "transport key store")
        self.assertNotIn("GeminiAPIKeyFileParser", source)

    def test_transport_uses_session_wrapper_and_sdp_answer(self):
        transport = (APP / "OpenAiLiveTransport.java").read_text(encoding="utf-8")
        protocol = (APP / "OpenAiLiveSessionProtocol.java").read_text(encoding="utf-8")
        self.assert_has(transport, 'https://api.openai.com/v1/live/sessions', "official endpoint")
        self.assert_has(protocol, '"session"', "session wrapper")
        self.assert_has(protocol, '"transport"', "transport wrapper")
        self.assert_has(protocol, '"sdp"', "SDP offer")
        self.assert_has(protocol, "statusCode != 201", "strict success status")
        self.assert_has(protocol, "transport.optString(\"sdp\"", "SDP answer")
        self.assertNotIn("/v1/realtime/calls", protocol)
        self.assertNotIn("GeminiAPIKeyFileParser", transport)


if __name__ == "__main__":
    unittest.main()
