#include "vena_camera_source_policy.h"

#include <errno.h>
#include <inttypes.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

int main(int argc, char **argv) {
    FILE *fixture;
    char line[256];
    size_t cases = 0;

    if (argc != 2) {
        fprintf(stderr, "usage: %s CASES.csv\n", argv[0]);
        return 2;
    }
    fixture = fopen(argv[1], "r");
    if (fixture == NULL) {
        perror("open camera source policy corpus");
        return 2;
    }
    if (fgets(line, sizeof(line), fixture) == NULL
            || strcmp(line, "case_id,kind,automatic,connection_known,meta_available,stream_unavailable,retry_failures,expected\n") != 0) {
        fprintf(stderr, "invalid camera source policy corpus header\n");
        fclose(fixture);
        return 2;
    }
    while (fgets(line, sizeof(line), fixture) != NULL) {
        char id[64];
        char kind[16];
        int automatic;
        int connection_known;
        int meta_available;
        int stream_unavailable;
        uint32_t retry_failures;
        uint32_t expected;
        uint32_t actual;
        int fields;

        line[strcspn(line, "\r\n")] = '\0';
        if (line[0] == '\0') continue;
        fields = sscanf(line, "%63[^,],%15[^,],%d,%d,%d,%d,%u,%u",
                id, kind, &automatic, &connection_known, &meta_available,
                &stream_unavailable, &retry_failures, &expected);
        if (fields != 8) {
            fprintf(stderr, "invalid camera source case at line %zu\n", cases + 2);
            fclose(fixture);
            return 2;
        }
        if (strcmp(kind, "source") == 0) {
            actual = (uint32_t)vena_camera_source_preferred(
                    automatic, connection_known, meta_available, stream_unavailable);
        } else if (strcmp(kind, "retry") == 0) {
            actual = vena_camera_retry_delay_ms(retry_failures);
        } else {
            fprintf(stderr, "invalid camera source case kind at line %zu\n", cases + 2);
            fclose(fixture);
            return 2;
        }
        if (actual != expected) {
            fprintf(stderr, "FAIL %s: expected %" PRIu32 ", got %" PRIu32 "\n",
                    id, expected, actual);
            fclose(fixture);
            return 1;
        }
        printf("PASS %s\n", id);
        cases++;
    }
    fclose(fixture);
    printf("SUMMARY %zu camera source policy cases passed\n", cases);
    return cases == 19 ? 0 : 2;
}
