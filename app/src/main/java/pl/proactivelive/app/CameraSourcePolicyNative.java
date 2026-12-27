package pl.proactivelive.app;

final class CameraSourcePolicyNative {
    static {
        System.loadLibrary("vena_archive");
    }

    private CameraSourcePolicyNative() {}

    static int preferredSourceCode(
            int automaticSelectionEnabled,
            int connectionStateKnown,
            int metaAvailable,
            int streamUnavailable) {
        return nativePreferredSource(
                automaticSelectionEnabled,
                connectionStateKnown,
                metaAvailable,
                streamUnavailable);
    }

    static int retryDelayMs(long consecutiveFailures) {
        return nativeRetryDelayMs(consecutiveFailures);
    }

    static boolean frameIsFresh(long receivedUptimeNs, long nowUptimeNs, long maximumAgeNs) {
        return nativeFrameIsFresh(receivedUptimeNs, nowUptimeNs, maximumAgeNs);
    }

    static long frameMaximumAgeNs() {
        return nativeFrameMaximumAgeNs();
    }

    private static native int nativePreferredSource(
            int automaticSelectionEnabled,
            int connectionStateKnown,
            int metaAvailable,
            int streamUnavailable);

    private static native int nativeRetryDelayMs(long consecutiveFailures);

    private static native boolean nativeFrameIsFresh(
            long receivedUptimeNs,
            long nowUptimeNs,
            long maximumAgeNs);

    private static native long nativeFrameMaximumAgeNs();
}
