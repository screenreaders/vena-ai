#ifndef VENA_CAMERA_SOURCE_POLICY_H
#define VENA_CAMERA_SOURCE_POLICY_H

#include <stdint.h>

typedef enum vena_camera_source {
    VENA_CAMERA_SOURCE_WAITING = 0,
    VENA_CAMERA_SOURCE_PHONE = 1,
    VENA_CAMERA_SOURCE_META = 2
} vena_camera_source;

int32_t vena_camera_source_preferred(
    int32_t automatic_selection_enabled,
    int32_t connection_state_known,
    int32_t meta_available,
    int32_t stream_unavailable);

uint32_t vena_camera_retry_delay_ms(uint32_t consecutive_failures);

#define VENA_CAMERA_FRAME_MAX_AGE_NS INT64_C(3000000000)

int64_t vena_camera_frame_max_age_ns(void);

int32_t vena_camera_frame_is_fresh(
    int64_t frame_received_uptime_ns,
    int64_t now_uptime_ns,
    int64_t maximum_age_ns);

#endif
