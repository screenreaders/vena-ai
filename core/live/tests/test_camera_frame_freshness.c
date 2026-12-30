#include "vena_camera_source_policy.h"

#include <errno.h>
#include <inttypes.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static int parse_i64(const char *text, int64_t *value) {
    char *end = NULL;
    long long parsed;
    errno = 0;
    parsed = strtoll(text, &end, 10);
    if (errno != 0 || end == text || *end != '\0') return 0;
    *value = (int64_t)parsed;
    return 1;
}

int main(int argc, char **argv) {
    FILE *fixture;
    char line[256];
    size_t cases = 0;

    if (vena_camera_frame_max_age_ns() != VENA_CAMERA_FRAME_MAX_AGE_NS) {
        fprintf(stderr, "camera frame maximum age accessor disagrees with the canonical limit\n");
        return 1;
    }

    if (argc != 2) {
        fprintf(stderr, "usage: %s CASES.csv\n", argv[0]);
        return 2;
    }
    fixture = fopen(argv[1], "r");
    if (fixture == NULL) {
        perror("open camera frame freshness corpus");
        return 2;
    }
    if (fgets(line, sizeof(line), fixture) == NULL
            || strcmp(line, "case_id,frame_uptime_ns,now_uptime_ns,max_age_ns,expected\n") != 0) {
        fprintf(stderr, "invalid camera frame freshness corpus header\n");
        fclose(fixture);
        return 2;
    }
    while (fgets(line, sizeof(line), fixture) != NULL) {
        char id[64];
        char frame_text[32];
        char now_text[32];
        char max_age_text[32];
        int expected;
        int actual;
        int fields;
        int64_t frame_uptime_ns;
        int64_t now_uptime_ns;
        int64_t max_age_ns;

        line[strcspn(line, "\r\n")] = '\0';
        if (line[0] == '\0') continue;
        fields = sscanf(line, "%63[^,],%31[^,],%31[^,],%31[^,],%d",
                id, frame_text, now_text, max_age_text, &expected);
        if (fields != 5 || (expected != 0 && expected != 1)
                || !parse_i64(frame_text, &frame_uptime_ns)
                || !parse_i64(now_text, &now_uptime_ns)
                || !parse_i64(max_age_text, &max_age_ns)) {
            fprintf(stderr, "invalid camera frame freshness case at line %zu\n", cases + 2);
            fclose(fixture);
            return 2;
        }
        actual = vena_camera_frame_is_fresh(frame_uptime_ns, now_uptime_ns, max_age_ns);
        if (actual != expected) {
            fprintf(stderr, "FAIL %s: expected %d, got %d\n", id, expected, actual);
            fclose(fixture);
            return 1;
        }
        printf("PASS %s\n", id);
        cases++;
    }
    fclose(fixture);
    printf("SUMMARY %zu camera frame freshness cases passed\n", cases);
    return cases == 12 ? 0 : 2;
}
