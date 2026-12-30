import XCTest
#if canImport(ProactiviewMeta)
@testable import ProactiviewMeta
#elseif canImport(Proactiview)
@testable import Proactiview
#endif

final class LiveProviderSettingsPersistenceTests: XCTestCase {
    @MainActor
    func testIncompleteQwenSettingsCanBeSavedAndReplacedByOpenAI() async throws {
        let directory = FileManager.default.temporaryDirectory
            .appendingPathComponent("Proactiview-live-provider-settings-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: directory) }

        let store = AppSettingsStore(fileURL: directory.appendingPathComponent("settings.json"))
        let model = AppModel(settingsStore: store)
        guard let qwen = LiveProviderCatalog.providers.first(where: { $0.id == LiveProviderCatalog.qwenProviderID }),
              let openAI = LiveProviderCatalog.providers.first(where: { $0.id == LiveProviderCatalog.openAIProviderID }) else {
            XCTFail("Expected Qwen and OpenAI providers in the shared catalog")
            return
        }

        var qwenSettings = model.settings
        qwenSettings.liveProviderID = qwen.id
        qwenSettings.liveModelName = qwen.fixedModelID
        XCTAssertTrue(qwenSettings.qwenRegion.isEmpty)
        XCTAssertTrue(qwenSettings.qwenWorkspace.isEmpty)

        await model.saveSettings(qwenSettings)
        XCTAssertNil(model.presentedError)
        XCTAssertEqual(model.settings.liveProviderID, qwen.id)
        XCTAssertEqual(model.settings.liveModelName, qwen.fixedModelID)

        var openAISettings = model.settings
        openAISettings.liveProviderID = openAI.id
        openAISettings.liveModelName = openAI.fixedModelID
        await model.saveSettings(openAISettings)
        XCTAssertNil(model.presentedError)

        let persisted = try await store.load()
        XCTAssertEqual(persisted.liveProviderID, openAI.id)
        XCTAssertEqual(persisted.liveModelName, openAI.fixedModelID)
    }
}
