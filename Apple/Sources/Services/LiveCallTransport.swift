import Foundation

@MainActor
final class LiveCallTransport {
    private let gemini = GeminiLiveTransport()
    private var openAI: OpenAiLiveTransport?
    private var continuation: AsyncThrowingStream<GeminiLiveTransport.Event, Error>.Continuation?

    func eventStream() async -> AsyncThrowingStream<GeminiLiveTransport.Event, Error> {
        let geminiEvents = await gemini.eventStream()
        Task { [weak self] in
            do {
                for try await event in geminiEvents { self?.continuation?.yield(event) }
            } catch { self?.continuation?.finish(throwing: error) }
        }
        return AsyncThrowingStream { continuation in
            self.continuation = continuation
            continuation.onTermination = { [weak self] _ in
                Task { @MainActor in await self?.close() }
            }
        }
    }

    func connect(apiKeys: [String], configuration: GeminiLiveConfiguration) async throws {
        if configuration.modelName == "gpt-live-1.2" {
            guard let key = apiKeys.first, !key.isEmpty else { throw OpenAiLiveError.missingAPIKey }
            let transport = OpenAiLiveTransport(apiKey: key, configuration: configuration) { [weak self] result in
                switch result {
                case let .success(event): self?.continuation?.yield(event)
                case let .failure(error):
                    self?.continuation?.finish(throwing: error)
                    self?.continuation = nil
                }
            }
            openAI = transport
            try transport.start()
        } else {
            try await gemini.connect(apiKeys: apiKeys, configuration: configuration)
        }
    }

    func currentAPIKeyIndex() async -> Int { await gemini.currentAPIKeyIndex() }
    func sendAudio(_ data: Data) async {
        if let openAI { openAI.sendAudio(data) } else { await gemini.sendAudio(data) }
    }
    func finishAudioStream() async throws {
        if let openAI { try await openAI.finishAudioStream() } else { try await gemini.finishAudioStream() }
    }
    func sendText(_ text: String) async throws {
        if let openAI { try await openAI.sendText(text) } else { try await gemini.sendText(text) }
    }
    func sendVideo(_ data: Data) async {
        if let openAI { openAI.sendVideo(data, receivedUptimeNanoseconds: Int64(ProcessInfo.processInfo.systemUptime * 1_000_000_000)) }
        else { await gemini.sendVideo(data) }
    }
    func sendVideo(_ data: Data, receivedUptimeNanoseconds: Int64) async {
        if let openAI { openAI.sendVideo(data, receivedUptimeNanoseconds: receivedUptimeNanoseconds) }
        else { await gemini.sendVideo(data, receivedUptimeNanoseconds: receivedUptimeNanoseconds) }
    }
    func sendToolResponse(id: String, name: String, response: [String: Any]) async throws {
        if let openAI { try await openAI.sendToolResponse(id: id, name: name, response: response) }
        else { try await gemini.sendToolResponse(id: id, name: name, response: response) }
    }
    func close() async {
        if let openAI {
            await openAI.close()
            self.openAI = nil
            continuation?.yield(.ended)
            continuation?.finish()
            continuation = nil
            await gemini.close()
        } else { await gemini.close() }
    }
}
