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

enum LiveProviderCatalog {
    static let providers: [LiveProvider] = {
        (0..<vena_live_provider_count()).compactMap { index in
            let id = vena_live_provider_id_at(index)
            var descriptor = vena_live_provider_descriptor()
            guard id != VENA_LIVE_PROVIDER_INVALID, vena_live_provider_get(id, &descriptor) == 1,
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
