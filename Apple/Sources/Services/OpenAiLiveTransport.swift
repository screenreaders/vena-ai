import Foundation
import WebKit

enum OpenAiLiveError: LocalizedError {
    case missingAPIKey
    case invalidResponse
    case disconnected
    case httpStatus(Int)

    var errorDescription: String? {
        switch self {
        case .missingAPIKey: "OpenAI API key is required."
        case .invalidResponse: "OpenAI Live returned an invalid WebRTC response."
        case .disconnected: "OpenAI Live connection ended."
        case let .httpStatus(status): "OpenAI Live request failed with HTTP \(status)."
        }
    }
}

enum OpenAiLiveSessionProtocol {
    static let endpoint = URL(string: "https://api.openai.com/v1/live/sessions")!

    static func makeRequest(apiKey: String, session: [String: Any], sdp: String) throws -> URLRequest {
        var request = URLRequest(url: endpoint, timeoutInterval: 30)
        request.httpMethod = "POST"
        request.setValue("Bearer \(apiKey)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONSerialization.data(withJSONObject: [
            "session": session,
            "transport": ["type": "webrtc", "sdp": sdp]
        ])
        return request
    }

    static func answer(from data: Data) throws -> String {
        guard let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let transport = root["transport"] as? [String: Any],
              transport["type"] as? String == "webrtc",
              let sdp = transport["sdp"] as? String,
              sdp.hasPrefix("v=") else { throw OpenAiLiveError.invalidResponse }
        return sdp
    }
}

enum OpenAiLiveEventProtocol {
    static func userTextEvents(_ text: String) -> [[String: Any]] {
        [
            ["type": "response.item.create", "item": [
                "type": "message", "role": "user",
                "content": [["type": "input_text", "text": text]]
            ]],
            ["type": "response.create"]
        ]
    }

    static func toolCall(from item: [String: Any]) -> GeminiServerMessage.ToolCall? {
        guard item["type"] as? String == "function_call",
              let id = item["call_id"] as? String, !id.isEmpty,
              let name = item["name"] as? String, !name.isEmpty else { return nil }
        var arguments: [String: Any] = [:]
        if let encoded = item["arguments"] as? String {
            guard let data = encoded.data(using: .utf8),
                  let decoded = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                return nil
            }
            arguments = decoded
        } else if item["arguments"] != nil {
            return nil
        }
        return GeminiServerMessage.ToolCall(
            id: id,
            name: name,
            target: arguments["target"] as? String,
            enabled: arguments["enabled"] as? Bool
        )
    }
}

@MainActor
final class OpenAiLiveTransport: NSObject, WKScriptMessageHandler, WKNavigationDelegate {
    typealias Event = GeminiLiveTransport.Event
    private let events: (Result<Event, Error>) -> Void
    private let configuration: GeminiLiveConfiguration
    private var apiKey: String
    private var webView: WKWebView?
    private var timeoutTask: Task<Void, Never>?
    private var closeTimeoutTask: Task<Void, Never>?
    private var closeWaiters: [CheckedContinuation<Void, Never>] = []
    private var closeRequested = false
    private var ready = false
    private var closed = false
    private var audioToken = 0
    private var videoToken = 0
    private var videoPending = false
    private var pendingTools: [String: GeminiServerMessage.ToolCall] = [:]
    private static let localPageURL = URL(string: "https://proactiview.invalid/live-media")!

    init(apiKey: String, configuration: GeminiLiveConfiguration, events: @escaping (Result<Event, Error>) -> Void) {
        self.apiKey = apiKey
        self.configuration = configuration
        self.events = events
    }

    func start() throws {
        guard !apiKey.isEmpty,
              let resource = Bundle.main.url(forResource: "OpenAiMedia", withExtension: "html") else {
            throw OpenAiLiveError.invalidResponse
        }
        let webConfiguration = WKWebViewConfiguration()
        webConfiguration.websiteDataStore = .nonPersistent()
        webConfiguration.mediaTypesRequiringUserActionForPlayback = []
#if os(iOS)
        webConfiguration.allowsInlineMediaPlayback = true
#endif
        webConfiguration.userContentController.add(self, name: "liveMedia")
        let view = WKWebView(frame: .zero, configuration: webConfiguration)
        view.navigationDelegate = self
        webView = view
        view.loadHTMLString(try String(contentsOf: resource, encoding: .utf8), baseURL: Self.localPageURL)
        timeoutTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(30))
            if !Task.isCancelled { self?.fail(OpenAiLiveError.disconnected) }
        }
    }

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        let url = action.request.url
        decisionHandler(action.targetFrame?.isMainFrame == true &&
            (url == Self.localPageURL || url?.absoluteString == "about:blank") ? .allow : .cancel)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { fail(OpenAiLiveError.disconnected) }

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard !closed, message.frameInfo.isMainFrame,
              let value = message.body as? [String: Any], let kind = value["kind"] as? String else { return }
        switch kind {
        case "loaded": post(["kind": "open"])
        case "offer":
            guard let sdp = value["sdp"] as? String else { fail(OpenAiLiveError.invalidResponse); return }
            Task { await exchangeOffer(sdp) }
        case "ready":
            guard !ready else { return }
            ready = true
            timeoutTask?.cancel()
            events(.success(.connected))
        case "audio":
            if ready, let encoded = value["data"] as? String, let data = Data(base64Encoded: encoded) {
                events(.success(.audio(data)))
            }
        case "audio-sent": if ready { events(.success(.mediaSent("audio", 1))) }
        case "event": if let event = value["event"] as? [String: Any] { handle(event) }
        case "failed": fail(OpenAiLiveError.disconnected)
        default: break
        }
    }

    private func exchangeOffer(_ sdp: String) async {
        do {
            let history: [[String: Any]] = configuration.history.suffix(24).compactMap { entry in
                guard !entry.text.isEmpty else { return nil }
                return ["type": "message", "role": entry.gemini ? "assistant" : "user",
                        "content": [["type": entry.gemini ? "output_text" : "input_text",
                                     "text": String(entry.text.prefix(600))]]]
            }
            var tools: [[String: Any]] = [
                Self.tool("end_call", "End the current call only when the user explicitly asks to end it."),
                Self.tool("take_photo", "Save a fresh image from the active camera only when explicitly requested.")
            ]
            if configuration.videoEnabled && configuration.lightControlEnabled {
                tools.append(["type": "function", "name": "set_device_light",
                              "description": "Turn the device light on or off when explicitly requested.",
                              "strict": true,
                              "parameters": ["type": "object", "properties": ["enabled": ["type": "boolean"]],
                                             "required": ["enabled"], "additionalProperties": false]])
            }
            var input = history
            let greeting = configuration.greeting.trimmingCharacters(in: .whitespacesAndNewlines)
            if !greeting.isEmpty {
                input.append(["type": "message", "role": "user",
                              "content": [["type": "input_text", "text": greeting]]])
            }
            let session: [String: Any] = [
                "model": "gpt-live-1.2",
                "input": input,
                "instructions": configuration.instruction,
                "audio": ["output": ["voice": configuration.voiceName.isEmpty ? "marin" : configuration.voiceName]],
                "delegation": ["type": "responses", "responses": [
                    "model": "gpt-6-luna",
                    "instructions": "Be concise for spoken playback. Use local tools only for the current user's explicit spoken request.",
                    "tools": tools,
                    "parallel_tool_calls": false
                ]]
            ]
            let request = try OpenAiLiveSessionProtocol.makeRequest(apiKey: apiKey, session: session, sdp: sdp)
            let (data, response) = try await URLSession.shared.data(for: request)
            guard !Task.isCancelled, !closed else { return }
            guard let http = response as? HTTPURLResponse else { throw OpenAiLiveError.invalidResponse }
            guard http.statusCode == 201 else { throw OpenAiLiveError.httpStatus(http.statusCode) }
            let answer = try OpenAiLiveSessionProtocol.answer(from: data)
            post(["kind": "answer", "sdp": answer])
        } catch { if !Task.isCancelled { fail(error) } }
    }

    private static func tool(_ name: String, _ description: String) -> [String: Any] {
        ["type": "function", "name": name, "description": description, "strict": true,
         "parameters": ["type": "object", "properties": [String: Any](),
                        "required": [String](), "additionalProperties": false]]
    }

    private func handle(_ event: [String: Any]) {
        switch event["type"] as? String {
        case "session.closed":
            events(.success(.ended))
            finishClose()
        case "error":
            let error = event["error"] as? [String: Any]
            let status = error?["status"] as? Int ?? 0
            fail(OpenAiLiveError.httpStatus(status))
        case "session.input_transcript.delta", "session.output_transcript.delta":
            guard let text = event["delta"] as? String, !text.isEmpty else { return }
            if event["type"] as? String == "session.output_transcript.delta" { events(.success(.outputTranscript(text))) }
            else { events(.success(.inputTranscript(text))) }
        case "response.event":
            guard let id = event["delegation_id"] as? String, let response = event["event"] as? [String: Any] else { return }
            if response["type"] as? String == "response.output_item.done",
               let item = response["item"] as? [String: Any],
               let tool = OpenAiLiveEventProtocol.toolCall(from: item) {
                pendingTools[id] = tool
            } else if response["type"] as? String == "response.completed",
                      let tool = pendingTools.removeValue(forKey: id) { events(.success(.toolRequested(tool))) }
        default: break
        }
    }

    func sendAudio(_ data: Data) {
        guard ready, !closeRequested else { return }
        post(["kind": "audio", "token": audioToken, "data": data.base64EncodedString()])
    }

    func finishAudioStream() async throws {}

    func sendVideo(_ data: Data, receivedUptimeNanoseconds: Int64) {
        guard ready, !closeRequested, !videoPending else { return }
        videoPending = true
        post(["kind": "video", "token": videoToken, "data": data.base64EncodedString()]) { [weak self] in self?.videoPending = false }
    }

    func stopVideo() {
        videoToken &+= 1
        videoPending = false
        if ready { post(["kind": "reset-video", "token": videoToken]) }
    }

    func sendText(_ text: String) async throws {
        guard ready, !closeRequested, text.utf8.count <= 1200 else { throw OpenAiLiveError.disconnected }
        for event in OpenAiLiveEventProtocol.userTextEvents(text) {
            sendEvent(event)
        }
    }

    func sendToolResponse(id: String, name: String, response: [String: Any]) async throws {
        guard ready, !closeRequested else { throw OpenAiLiveError.disconnected }
        let output = try JSONSerialization.data(withJSONObject: response)
        sendEvent(["type": "response.item.create", "item": ["type": "function_call_output", "call_id": id,
                                                                "output": String(decoding: output, as: UTF8.self)]])
        sendEvent(["type": "response.create"])
    }

    private func sendEvent(_ value: [String: Any]) {
        var event = value
        event["event_id"] = UUID().uuidString
        post(["kind": "event", "event": event])
    }

    private func post(_ value: [String: Any], completion: (() -> Void)? = nil) {
        guard let view = webView, let data = try? JSONSerialization.data(withJSONObject: value),
              let json = String(data: data, encoding: .utf8) else { completion?(); return }
        view.evaluateJavaScript("window.receiveLiveMedia(" + json + ")") { _, _ in completion?() }
    }

    private func fail(_ error: Error) {
        guard !closed else { return }
        events(.failure(error))
        finishClose()
    }

    func close() async {
        guard !closed else { return }
        guard ready else { finishClose(); return }
        await withCheckedContinuation { continuation in
            closeWaiters.append(continuation)
            guard !closeRequested else { return }
            closeRequested = true
            post(["kind": "close"])
            closeTimeoutTask = Task { [weak self] in
                try? await Task.sleep(for: .seconds(3))
                guard !Task.isCancelled else { return }
                self?.finishClose()
            }
        }
    }

    private func finishClose() {
        guard !closed else { return }
        closed = true
        ready = false
        apiKey = ""
        timeoutTask?.cancel()
        closeTimeoutTask?.cancel()
        if let view = webView {
            post(["kind": "dispose"])
            webView = nil
            view.configuration.userContentController.removeScriptMessageHandler(forName: "liveMedia")
            view.stopLoading()
        }
        let waiters = closeWaiters
        closeWaiters.removeAll()
        waiters.forEach { $0.resume() }
    }
}
