import Foundation
import VenaLiveCore

enum SettingsAppletDestination: Hashable {
    case speech, models, shortcuts, integrations, help, diagnostics, changes, about
}

struct SettingsApplet: Identifiable, Hashable {
    let id: Int32
    let titleKey: String
    let symbol: String
    let destination: SettingsAppletDestination
}

enum SettingsAppletCatalog {
    static let applets: [SettingsApplet] = {
        let destinations: [Int32: (String, String, SettingsAppletDestination)] = [
            1: ("settings.speech_section", "speaker.wave.2", .speech),
            2: ("settings.models_section", "sparkles", .models),
            3: ("settings.shortcuts_section", "hand.tap", .shortcuts),
            4: ("settings.integrations_section", "rectangle.3.group", .integrations),
            5: ("home.help", "questionmark.circle", .help),
            6: ("home.diagnostics", "stethoscope", .diagnostics),
            7: ("home.whats_new", "sparkles.rectangle.stack", .changes),
            8: ("settings.about_section", "info.circle", .about)
        ]
        let count = vena_settings_applet_count()
        return (0..<count).compactMap { index in
            let id = vena_settings_applet_id_at(index)
            guard let target = destinations[id] else { return nil }
            return SettingsApplet(id: id, titleKey: target.0, symbol: target.1, destination: target.2)
        }
    }()

    static func appletID(forItem id: Int32) -> Int32 {
        vena_settings_applet_for_item(id)
    }

    static func appletID(forKey key: String) -> Int32 {
        let bytes = Array(key.utf8)
        return bytes.withUnsafeBufferPointer { buffer in
            vena_settings_applet_for_key(buffer.baseAddress, buffer.count)
        }
    }
}
