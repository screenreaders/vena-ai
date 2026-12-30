#include "include/vena_camera_source_policy.h"

int32_t vena_camera_source_preferred(
    int32_t automatic_selection_enabled,
    int32_t connection_state_known,
    int32_t meta_available,
    int32_t stream_unavailable) {
    if ((automatic_selection_enabled != 0 && automatic_selection_enabled != 1)
            || (connection_state_known != 0 && connection_state_known != 1)
            || (meta_available != 0 && meta_available != 1)
            || (stream_unavailable != 0 && stream_unavailable != 1)) {
        return VENA_CAMERA_SOURCE_WAITING;
    }
    if (!automatic_selection_enabled) return VENA_CAMERA_SOURCE_PHONE;
    if (!connection_state_known) return VENA_CAMERA_SOURCE_WAITING;
    if (!meta_available || stream_unavailable) return VENA_CAMERA_SOURCE_PHONE;
    return VENA_CAMERA_SOURCE_META;
}

uint32_t vena_camera_retry_delay_ms(uint32_t consecutive_failures) {
    static const uint32_t delays_ms[] = {0, 1000, 2000, 4000, 8000, 15000, 30000};
    const uint32_t last_index = (uint32_t)(sizeof(delays_ms) / sizeof(delays_ms[0]) - 1U);
    const uint32_t index = consecutive_failures < last_index ? consecutive_failures : last_index;
    return delays_ms[index];
}

int64_t vena_camera_frame_max_age_ns(void) {
    return VENA_CAMERA_FRAME_MAX_AGE_NS;
}

int32_t vena_camera_frame_is_fresh(
    int64_t frame_received_uptime_ns,
    int64_t now_uptime_ns,
    int64_t maximum_age_ns) {
    uint64_t age_ns;
    if (frame_received_uptime_ns < 0 || now_uptime_ns < 0 || maximum_age_ns < 0
            || frame_received_uptime_ns > now_uptime_ns) {
        return 0;
    }
    age_ns = (uint64_t)now_uptime_ns - (uint64_t)frame_received_uptime_ns;
    return age_ns <= (uint64_t)maximum_age_ns;
}
