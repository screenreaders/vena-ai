#include <jni.h>
#include <stdint.h>

#include "vena_camera_source_policy.h"

JNIEXPORT jint JNICALL
Java_pl_proactivelive_app_CameraSourcePolicyNative_nativePreferredSource(
        JNIEnv *env,
        jclass type,
        jint automatic_selection_enabled,
        jint connection_state_known,
        jint meta_available,
        jint stream_unavailable) {
    (void)env;
    (void)type;
    return (jint)vena_camera_source_preferred(
            (int32_t)automatic_selection_enabled,
            (int32_t)connection_state_known,
            (int32_t)meta_available,
            (int32_t)stream_unavailable);
}

JNIEXPORT jint JNICALL
Java_pl_proactivelive_app_CameraSourcePolicyNative_nativeRetryDelayMs(
        JNIEnv *env,
        jclass type,
        jlong consecutive_failures) {
    (void)env;
    (void)type;
    if (consecutive_failures < 0) return 0;
    if ((uint64_t)consecutive_failures > UINT32_MAX) consecutive_failures = UINT32_MAX;
    return (jint)vena_camera_retry_delay_ms((uint32_t)consecutive_failures);
}

JNIEXPORT jboolean JNICALL
Java_pl_proactivelive_app_CameraSourcePolicyNative_nativeFrameIsFresh(
        JNIEnv *env,
        jclass type,
        jlong frame_received_uptime_ns,
        jlong now_uptime_ns,
        jlong maximum_age_ns) {
    (void)env;
    (void)type;
    return vena_camera_frame_is_fresh(
            (int64_t)frame_received_uptime_ns,
            (int64_t)now_uptime_ns,
            (int64_t)maximum_age_ns) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_pl_proactivelive_app_CameraSourcePolicyNative_nativeFrameMaximumAgeNs(
        JNIEnv *env,
        jclass type) {
    (void)env;
    (void)type;
    return (jlong)VENA_CAMERA_FRAME_MAX_AGE_NS;
}
