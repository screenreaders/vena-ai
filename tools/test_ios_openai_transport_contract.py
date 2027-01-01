import subprocess
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


class OpenAILiveTransportContractTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.app = (ROOT / "Apple/Sources/App/AppModel.swift").read_text()
        cls.call_transport = (ROOT / "Apple/Sources/Services/LiveCallTransport.swift").read_text()
        cls.transport = (ROOT / "Apple/Sources/Services/OpenAiLiveTransport.swift").read_text()
        cls.key_store = (ROOT / "Apple/Sources/Services/OpenAIAPIKeyStore.swift").read_text()
        cls.view = (ROOT / "Apple/Sources/App/RootView.swift").read_text()

    def test_openai_live_transport_is_wired_to_ios_call_path(self):
        self.assertIn("LiveCallTransport()", self.app)
        self.assertIn("OpenAiLiveTransport", self.call_transport)

    def test_uses_gpt_live_json_session_endpoint_and_sdp_response(self):
        self.assertIn("https://api.openai.com/v1/live/sessions", self.transport)
        self.assertNotIn("/v1/realtime/calls", self.transport)
        self.assertIn('"session": session', self.transport)
        self.assertIn('"transport": ["type": "webrtc", "sdp": sdp]', self.transport)
        self.assertIn("JSONSerialization.jsonObject(with: data)", self.transport)
        self.assertIn('transport["sdp"] as? String', self.transport)
        self.assertIn("http.statusCode == 201", self.transport)
        self.assertNotIn("multipart/form-data", self.transport)
        native_tests = (ROOT / "Apple/Tests/OpenAiLiveTransportTests.swift").read_text()
        self.assertIn("testSessionRequestUsesJsonEnvelopeAndAuthorizationHeaderOnly", native_tests)
        self.assertIn("testParsesSessionJsonSdpAnswerAndRejectsMalformedPayload", native_tests)
        self.assertIn("testHttpErrorDescriptionDoesNotEchoResponseOrKey", native_tests)
        self.assertIn("testOpenAIKeyNormalizationRejectsEmptyAndWhitespace", native_tests)

    def test_authorization_and_error_redaction(self):
        self.assertIn('request.setValue("Bearer \\(apiKey)", forHTTPHeaderField: "Authorization")', self.transport)
        self.assertNotIn(".queryItems", self.transport)
        self.assertIn('case let .httpStatus(status): "OpenAI Live request failed with HTTP \\(status)."', self.transport)
        self.assertNotIn("localizedDescription", self.transport)

    def test_typed_text_is_submitted_to_responses_and_requested_for_reply(self):
        self.assertIn("OpenAiLiveEventProtocol.userTextEvents(text)", self.transport)
        self.assertNotIn('"type": "session.thinking.append"', self.transport)
        native_tests = (ROOT / "Apple/Tests/OpenAiLiveTransportTests.swift").read_text()
        self.assertIn("testTypedTextUsesResponsesInputAndRequestsAReply", native_tests)

    def test_delegated_function_arguments_reach_local_tool_execution(self):
        protocol = (ROOT / "Apple/Sources/Services/OpenAiLiveTransport.swift").read_text()
        self.assertIn("OpenAiLiveEventProtocol.toolCall(from: item)", protocol)
        self.assertIn('target: arguments["target"] as? String', protocol)
        self.assertIn('enabled: arguments["enabled"] as? Bool', protocol)

    def test_openai_does_not_start_or_close_the_gemini_transport(self):
        source = (ROOT / "Apple/Sources/Services/LiveCallTransport.swift").read_text()
        event_stream = source.split("func eventStream() async", 1)[1].split("func connect(", 1)[0]
        self.assertNotIn("gemini.eventStream()", event_stream)
        close = source.split("func close() async", 1)[1]
        openai_close = close.split("case .openAI:", 1)[1].split("case .gemini:", 1)[0]
        self.assertIn("await openAI?.close()", openai_close)
        self.assertNotIn("gemini.close()", openai_close)
        self.assertIn("private enum Backend { case none, gemini, openAI }", source)
        self.assertIn("backend = .openAI", source)
        self.assertIn("backend = .gemini", source)

    def test_error_completion_marks_stream_finished_without_ended_event(self):
        self.assertIn("self.finishStream(emitEnded: false, error: error)", self.call_transport)
        self.assertIn("self?.finishStream(emitEnded: false, error: error)", self.call_transport)

    def test_native_close_waits_for_session_finalization_or_timeout(self):
        self.assertIn("func close() async", self.transport)
        self.assertIn('case "session.closed":', self.transport)
        self.assertIn("finishClose()", self.transport)
        self.assertIn("await openAI?.close()", self.call_transport)
        self.assertIn("await gemini.close()", self.call_transport)

    def test_openai_key_has_provider_scoped_keychain_and_custom_validation(self):
        self.assertIn('pl.proactivelive.app.openai', self.key_store)
        self.assertIn('openai-project-api-key', self.key_store)
        self.assertIn("OpenAIAPIKeyStore()", self.app)
        self.assertIn("openAIKeyStore.read().map", self.app)
        self.assertIn("openAIKeyStore.save(key)", self.app)
        self.assertNotIn("GeminiAPIKeyFileParser", self.key_store)
        self.assertIn('settings.openai-api-key', self.view)
        self.assertIn('saveOpenAIAPIKey(openAIAPIKey)', self.view)

    def test_ios_bundles_the_local_webrtc_media_resource(self):
        project = (ROOT / "Apple/project.yml").read_text()
        resource = ROOT / "Apple/Resources/OpenAiMedia.html"
        self.assertTrue(resource.exists())
        ios = project.split("Proactiview-iOS-Meta:", 1)[1].split("Proactiview-macOS:", 1)[0]
        self.assertIn("Resources/OpenAiMedia.html", ios)

    def test_openai_media_waits_for_session_closed_before_cleanup(self):
        media = (ROOT / "Apple/Resources/OpenAiMedia.html").read_text()
        harness = r'''
const fs = require('fs');
const vm = require('vm');
const html = fs.readFileSync(0, 'utf8');
const start = html.indexOf('<script>');
const end = html.lastIndexOf('</script>');
const source = start >= 0 && end > start ? html.slice(start + 8, end) : null;
if (!source) throw new Error('Could not extract OpenAI media script');
let receive;
let peer;
let sessionMessages = [];
let hostMessages = [];
let microphoneStopped = false;
let audioClosed = false;
const channel = {
  readyState: 'open',
  send(value) { sessionMessages.push(JSON.parse(value)); },
  close() { this.readyState = 'closed'; }
};
class FakeAudioContext {
  constructor() { this.state = 'running'; this.audioWorklet = { addModule: async () => {} }; }
  async resume() {}
  async close() { this.state = 'closed'; audioClosed = true; }
  createMediaStreamDestination() {
    const track = { stop() { microphoneStopped = true; } };
    return { stream: { getAudioTracks: () => [track], getTracks: () => [track] } };
  }
  createGain() { return { connect() {} }; }
}
class FakePeerConnection {
  constructor() { peer = this; this.iceGatheringState = 'complete'; this.connectionState = 'new'; }
  createDataChannel() { return channel; }
  addTrack() { return {}; }
  async createOffer() { return { type: 'offer', sdp: 'v=0\\r\\n' }; }
  async setLocalDescription(offer) { this.localDescription = offer; }
  async setRemoteDescription() {}
  close() { this.connectionState = 'closed'; }
}
globalThis.chrome = { webview: {
  postMessage(message) { hostMessages.push(message); },
  addEventListener(_type, listener) { receive = listener; }
} };
globalThis.AudioContext = FakeAudioContext;
globalThis.RTCPeerConnection = FakePeerConnection;
globalThis.RTCRtpSender = { getCapabilities: () => ({ codecs: [] }) };
vm.runInThisContext(source);
(async () => {
  if (!receive) throw new Error('WebView message listener was not installed');
  await receive({ data: { kind: 'open' } });
  await new Promise(resolve => setImmediate(resolve));
  if (!channel.onmessage) throw new Error('Data channel listener was not installed: ' + JSON.stringify(hostMessages));
  channel.onmessage({ data: JSON.stringify({ type: 'session.started' }) });
  await receive({ data: { kind: 'close' } });
  if (peer.connectionState === 'closed') throw new Error('Peer closed before session.closed');
  if (!sessionMessages.some(event => event.type === 'session.close')) throw new Error('session.close not sent');
  channel.onmessage({ data: JSON.stringify({ type: 'session.closed', usage: { seconds: 4 } }) });
  if (peer.connectionState !== 'closed' || !microphoneStopped || !audioClosed) {
    throw new Error('Media cleanup did not occur after session.closed');
  }
  if (!hostMessages.some(message => message.kind === 'event' && message.event?.type === 'session.closed')) {
    throw new Error('session.closed was not delivered to native transport');
  }
})().catch(error => { console.error(error.stack || error); process.exitCode = 1; });
'''
        completed = subprocess.run(["node", "-e", harness], input=media, text=True, capture_output=True, check=False)
        self.assertEqual(completed.returncode, 0, completed.stderr or completed.stdout)


if __name__ == "__main__":
    unittest.main()