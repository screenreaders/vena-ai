import Foundation
import VenaLiveCore

enum CameraSourcePolicy {
    enum Source: Equatable, Sendable {
        case waiting
        case phone
        case meta
    }

    static func canReuseActiveMetaCamera(
        activeQuality: CameraFrameQuality?,
        requestedQuality: CameraFrameQuality
    ) -> Bool {
        activeQuality == requestedQuality
    }

    static func preferredSource(
        automaticSelectionEnabled: Bool,
        connectionStateKnown: Bool,
        glassesConnected: Bool,
        metaCameraUnavailableForCurrentConnection: Bool = false
    ) -> Source {
        let source = preferredSourceCode(
            automaticSelectionEnabled ? 1 : 0,
            connectionStateKnown ? 1 : 0,
            glassesConnected ? 1 : 0,
            metaCameraUnavailableForCurrentConnection ? 1 : 0
        )
        if source == Int32(VENA_CAMERA_SOURCE_META.rawValue) { return .meta }
        if source == Int32(VENA_CAMERA_SOURCE_PHONE.rawValue) { return .phone }
        return .waiting
    }

    static func preferredSourceCode(
        _ automaticSelectionEnabled: Int32,
        _ connectionStateKnown: Int32,
        _ metaAvailable: Int32,
        _ streamUnavailable: Int32
    ) -> Int32 {
        vena_camera_source_preferred(
            automaticSelectionEnabled,
            connectionStateKnown,
            metaAvailable,
            streamUnavailable
        )
    }

    static func retryDelayMilliseconds(failures: UInt32) -> UInt32 {
        vena_camera_retry_delay_ms(failures)
    }

    static func frameIsFresh(receivedUptimeNanoseconds: Int64, nowUptimeNanoseconds: Int64) -> Bool {
        frameIsFresh(
            receivedUptimeNanoseconds: receivedUptimeNanoseconds,
            nowUptimeNanoseconds: nowUptimeNanoseconds,
            maximumAgeNanoseconds: vena_camera_frame_max_age_ns()
        )
    }

    static func frameIsFresh(
        receivedUptimeNanoseconds: Int64,
        nowUptimeNanoseconds: Int64,
        maximumAgeNanoseconds: Int64
    ) -> Bool {
        vena_camera_frame_is_fresh(
            receivedUptimeNanoseconds,
            nowUptimeNanoseconds,
            maximumAgeNanoseconds
        ) != 0
    }
}
