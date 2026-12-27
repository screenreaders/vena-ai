package pl.proactivelive.app;

/** Selects a camera source from the current wearable connection state. */
public final class CameraSourcePolicy {
    public enum Source {
        WAITING,
        PHONE,
        META
    }

    private CameraSourcePolicy() {}

    public static Source preferredSource(
            boolean automaticSelectionEnabled,
            boolean connectionStateKnown,
            boolean glassesConnected) {
        return preferredSource(automaticSelectionEnabled, connectionStateKnown, glassesConnected, false);
    }

    public static Source preferredSource(
            boolean automaticSelectionEnabled,
            boolean connectionStateKnown,
            boolean glassesConnected,
            boolean streamUnavailable) {
        int source = CameraSourcePolicyNative.preferredSourceCode(
                automaticSelectionEnabled ? 1 : 0,
                connectionStateKnown ? 1 : 0,
                glassesConnected ? 1 : 0,
                streamUnavailable ? 1 : 0);
        return switch (source) {
            case 1 -> Source.PHONE;
            case 2 -> Source.META;
            default -> Source.WAITING;
        };
    }

    public static int retryDelayMilliseconds(int failures) {
        return CameraSourcePolicyNative.retryDelayMs(failures);
    }

    public static boolean frameIsFresh(long receivedUptimeNs, long nowUptimeNs, long maximumAgeNs) {
        return CameraSourcePolicyNative.frameIsFresh(receivedUptimeNs, nowUptimeNs, maximumAgeNs);
    }

    public static long maximumFrameAgeNanoseconds() {
        return CameraSourcePolicyNative.frameMaximumAgeNs();
    }
}
