import Foundation
import VenaLiveCore

struct LiveProvider: Identifiable, Equatable {
    let id: Int32
    let key: String
    let name: String
    let fixedModelID: String
    let capabilities: UInt32
    let requiredFields: UInt32
}

struct LiveProviderSelection: Equatable {
    let providerID: Int32
    let modelID: String
}

enum LiveProviderCatalog {
    static let invalidProviderID: Int32 = Int32(VENA_LIVE_PROVIDER_INVALID.rawValue)
    static let geminiProviderID: Int32 = Int32(VENA_LIVE_PROVIDER_GEMINI.rawValue)
    static let openAIProviderID: Int32 = Int32(VENA_LIVE_PROVIDER_OPENAI.rawValue)
    static let qwenProviderID: Int32 = Int32(VENA_LIVE_PROVIDER_QWEN.rawValue)
    static let startReadyStatus = Int32(VENA_LIVE_START_READY.rawValue)
    static let startApiKeyRequiredStatus = Int32(VENA_LIVE_START_API_KEY_REQUIRED.rawValue)
    static let startRegionRequiredStatus = Int32(VENA_LIVE_START_REGION_REQUIRED.rawValue)
    static let startWorkspaceRequiredStatus = Int32(VENA_LIVE_START_WORKSPACE_REQUIRED.rawValue)
    static let startBrokerRequiredStatus = Int32(VENA_LIVE_START_BROKER_REQUIRED.rawValue)

    static let providers: [LiveProvider] = {
        (0..<vena_live_provider_count()).compactMap { index in
            let id = vena_live_provider_id_at(index)
            var descriptor = vena_live_provider_descriptor()
            guard id != invalidProviderID, vena_live_provider_get(id, &descriptor) == 1,
                  let key = descriptor.provider_key, let name = descriptor.display_name,
                  let model = descriptor.fixed_model_id else { return nil }
            return LiveProvider(id: id, key: String(cString: key), name: String(cString: name),
                                fixedModelID: String(cString: model), capabilities: descriptor.capabilities,
                                requiredFields: descriptor.required_fields)
        }
    }()

    static func providerID(for model: String) -> Int32 {
        let bytes = Array(model.utf8)
        return bytes.withUnsafeBufferPointer { vena_live_provider_for_model($0.baseAddress, $0.count) }
    }

    static func supports(providerID: Int32, model: String) -> Bool {
        let bytes = Array(model.utf8)
        return bytes.withUnsafeBufferPointer {
            vena_live_provider_model_supported(providerID, $0.baseAddress, $0.count) == 1
        }
    }

    static func normalizedSelection(providerID: Int32, model: String) -> LiveProviderSelection {
        if let selectedProvider = providers.first(where: { $0.id == providerID }) {
            if supports(providerID: selectedProvider.id, model: model) {
                return LiveProviderSelection(providerID: selectedProvider.id, modelID: model)
            }
            let fallbackModel = selectedProvider.fixedModelID.isEmpty
                ? "gemini-4-live"
                : selectedProvider.fixedModelID
            return LiveProviderSelection(providerID: selectedProvider.id, modelID: fallbackModel)
        }

        let inferredProvider = LiveProviderCatalog.providerID(for: model)
        if inferredProvider != invalidProviderID {
            return LiveProviderSelection(providerID: inferredProvider, modelID: model)
        }
        return LiveProviderSelection(providerID: geminiProviderID, modelID: "gemini-4-live")
    }

    static func startStatus(providerID: Int32, modelUTF8: [UInt8], hasAPIKey: Bool,
                                hasBroker: Bool, hasRegion: Bool, hasWorkspace: Bool) -> Int32 {
        var facts: UInt32 = 0
        if hasAPIKey { facts |= UInt32(VENA_LIVE_RUNTIME_HAS_API_KEY) }
        if hasBroker { facts |= UInt32(VENA_LIVE_RUNTIME_HAS_BROKER) }
        if hasRegion { facts |= UInt32(VENA_LIVE_RUNTIME_HAS_REGION) }
        if hasWorkspace { facts |= UInt32(VENA_LIVE_RUNTIME_HAS_WORKSPACE) }
        return modelUTF8.withUnsafeBufferPointer {
            vena_live_provider_check_start(providerID, $0.baseAddress, $0.count, facts)
        }
    }
}
