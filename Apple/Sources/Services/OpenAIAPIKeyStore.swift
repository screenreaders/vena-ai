import Foundation
import Security

enum OpenAIAPIKeyStoreError: LocalizedError {
    case invalidKey
    case keychain(Int32)

    var errorDescription: String? {
        switch self {
        case .invalidKey: "OpenAI API key must be nonempty and contain no whitespace."
        case .keychain(_): "Could not access the OpenAI API key in Keychain."
        }
    }
}

struct OpenAIAPIKeyStore: Sendable {
    private let service = "pl.proactivelive.app.openai"
    private let account = "openai-project-api-key"

    func read() throws -> String? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var result: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess, let data = result as? Data,
              let key = String(data: data, encoding: .utf8), !key.isEmpty else {
            throw OpenAIAPIKeyStoreError.keychain(status)
        }
        return key
    }

    func save(_ key: String) throws {
        let normalized = try Self.normalize(key)
        let identity: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account
        ]
        let attributes: [String: Any] = [
            kSecValueData as String: Data(normalized.utf8),
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        ]
        let status = SecItemUpdate(identity as CFDictionary, attributes as CFDictionary)
        if status == errSecItemNotFound {
            var item = identity
            attributes.forEach { item[$0.key] = $0.value }
            let addStatus = SecItemAdd(item as CFDictionary, nil)
            guard addStatus == errSecSuccess else { throw OpenAIAPIKeyStoreError.keychain(addStatus) }
        } else if status != errSecSuccess { throw OpenAIAPIKeyStoreError.keychain(status) }
    }

    static func normalize(_ value: String) throws -> String {
        let normalized = value.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !normalized.isEmpty, !normalized.contains(where: \.isWhitespace) else {
            throw OpenAIAPIKeyStoreError.invalidKey
        }
        return normalized
    }
}
