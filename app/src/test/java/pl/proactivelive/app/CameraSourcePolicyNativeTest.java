package pl.proactivelive.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.Test;

public final class CameraSourcePolicyNativeTest {
    @Test
    public void sharedSourceAndRetryFixtureUsesNativeCore() throws IOException {
        String fixturePath = System.getProperty("vena.live.cameraSourceCaseFile");
        assertNotNull("missing shared camera policy fixture property", fixturePath);
        List<String> rows = Files.readAllLines(Path.of(fixturePath), StandardCharsets.UTF_8);
        assertEquals("case_id,kind,automatic,connection_known,meta_available,stream_unavailable,retry_failures,expected",
                rows.get(0));

        int cases = 0;
        for (String row : rows.subList(1, rows.size())) {
            if (row.isBlank()) continue;
            String[] fields = row.split(",", -1);
            assertEquals("malformed case row: " + row, 8, fields.length);
            int expected = Integer.parseInt(fields[7]);
            switch (fields[1]) {
                case "source" -> assertEquals(
                        fields[0], expected,
                        CameraSourcePolicyNative.preferredSourceCode(
                                Integer.parseInt(fields[2]),
                                Integer.parseInt(fields[3]),
                                Integer.parseInt(fields[4]),
                                Integer.parseInt(fields[5])));
                case "retry" -> assertEquals(
                        fields[0], expected,
                        CameraSourcePolicyNative.retryDelayMs(Long.parseUnsignedLong(fields[6])));
                default -> fail("unknown case kind in " + row);
            }
            cases++;
        }
        assertEquals("fixture case count changed", 19, cases);
    }

    @Test
    public void sharedFrameFreshnessFixtureUsesNativeCore() throws IOException {
        assertEquals(3_000_000_000L, CameraSourcePolicy.maximumFrameAgeNanoseconds());
        String fixturePath = System.getProperty("vena.live.cameraFrameFreshnessCaseFile");
        assertNotNull("missing shared camera freshness fixture property", fixturePath);
        List<String> rows = Files.readAllLines(Path.of(fixturePath), StandardCharsets.UTF_8);
        assertEquals("case_id,frame_uptime_ns,now_uptime_ns,max_age_ns,expected", rows.get(0));

        int cases = 0;
        for (String row : rows.subList(1, rows.size())) {
            if (row.isBlank()) continue;
            String[] fields = row.split(",", -1);
            assertEquals("malformed case row: " + row, 5, fields.length);
            boolean expected = Integer.parseInt(fields[4]) != 0;
            assertEquals(fields[0], expected,
                    CameraSourcePolicyNative.frameIsFresh(
                            Long.parseLong(fields[1]),
                            Long.parseLong(fields[2]),
                            Long.parseLong(fields[3])));
            cases++;
        }
        assertEquals("fixture case count changed", 12, cases);
    }
}
