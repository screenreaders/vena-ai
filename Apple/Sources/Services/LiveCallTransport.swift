import Foundation

@MainActor
final class LiveCallTransport {
    private enum Backend { case none, gemini, openAI }

    private let gemini = GeminiLiveTransport()
    private var openAI: OpenAiLiveTransport?
    private var backend = Backend.none
    private var geminiEventTask: Task<Void, Never>?
    private var continuation: AsyncThrowingStream<GeminiLiveTransport.Event, Error>.Continuation?
    private var streamFinished = false

    func eventStream() async -> AsyncThrowingStream<GeminiLiveTransport.Event, Error> {
        AsyncThrowingStream { continuation in
            self.continuation = continuation
            self.streamFinished = false
            continuation.onTermination = { [weak self] _ in
                Task { @MainActor in await self?.close() }
            }
        }
    }

    func connect(apiKeys: [String], configuration: GeminiLiveConfiguration) async throws {
        if configuration.modelName == "gpt-live-1.2" {
            guard let key = apiKeys.first, !key.isEmpty else { throw OpenAiLiveError.missingAPIKey }
            backend = .openAI
            let transport = OpenAiLiveTransport(apiKey: key, configuration: configuration) { [weak self] result in
                guard let self, !self.streamFinished else { return }
                switch result {
                case let .success(event):
                    self.continuation?.yield(event)
                    if case .ended = event { self.finishStream(emitEnded: false) }
                case let .failure(error):
                    self.finishStream(emitEnded: false, error: error)
                }
            }
            openAI = transport
            try transport.start()
        } else {
            backend = .gemini
            let geminiEvents = await gemini.eventStream()
            geminiEventTask = Task { [weak self] in
                do {
                    for try await event in geminiEvents {
                        guard let self, !self.streamFinished else { return }
                        self.continuation?.yield(event)
                        if case .ended = event {
                            self.finishStream(emitEnded: false)
                            return
                        }
                    }
                } catch {
                    self?.finishStream(emitEnded: false, error: error)
                }
            }
            try await gemini.connect(apiKeys: apiKeys, configuration: configuration)
        }
    }

    func currentAPIKeyIndex() async -> Int {
        switch backend {
        case .openAI: return 0
        case .gemini: return await gemini.currentAPIKeyIndex()
        case .none: return 0
        }
    }
    func sendAudio(_ data: Data) async {
        switch backend {
        case .openAI: openAI?.sendAudio(data)
        case .gemini: await gemini.sendAudio(data)
        case .none: break
        }
    }
    func finishAudioStream() async throws {
        switch backend {
        case .openAI:
            guard let openAI else { throw OpenAiLiveError.disconnected }
            try await openAI.finishAudioStream()
        case .gemini: try await gemini.finishAudioStream()
        case .none: throw OpenAiLiveError.disconnected
        }
    }
    func sendText(_ text: String) async throws {
        switch backend {
        case .openAI:
            guard let openAI else { throw OpenAiLiveError.disconnected }
            try await openAI.sendText(text)
        case .gemini: try await gemini.sendText(text)
        case .none: throw OpenAiLiveError.disconnected
        }
    }
    func sendVideo(_ data: Data) async {
        let timestamp = Int64(ProcessInfo.processInfo.systemUptime * 1_000_000_000)
        await sendVideo(data, receivedUptimeNanoseconds: timestamp)
    }
    func sendVideo(_ data: Data, receivedUptimeNanoseconds: Int64) async {
        switch backend {
        case .openAI: openAI?.sendVideo(data, receivedUptimeNanoseconds: receivedUptimeNanoseconds)
        case .gemini: await gemini.sendVideo(data, receivedUptimeNanoseconds: receivedUptimeNanoseconds)
        case .none: break
        }
    }
    func sendToolResponse(id: String, name: String, response: [String: Any]) async throws {
        switch backend {
        case .openAI:
            guard let openAI else { throw OpenAiLiveError.disconnected }
            try await openAI.sendToolResponse(id: id, name: name, response: response)
        case .gemini: try await gemini.sendToolResponse(id: id, name: name, response: response)
        case .none: throw OpenAiLiveError.disconnected
        }
    }
    func close() async {
        switch backend {
        case .openAI:
            await openAI?.close()
            self.openAI = nil
            finishStream(emitEnded: true)
        case .gemini:
            await gemini.close()
            finishStream(emitEnded: true)
        case .none:
            finishStream(emitEnded: false)
        }
        geminiEventTask = nil
    }

    private func finishStream(emitEnded: Bool, error: Error? = nil) {
        guard !streamFinished else { return }
        streamFinished = true
        if emitEnded { continuation?.yield(.ended) }
        if let error {
            continuation?.finish(throwing: error)
        } else {
            continuation?.finish()
        }
        continuation = nil
    }
}
