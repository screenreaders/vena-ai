package pl.proactivelive.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class LiveProviderCatalogNativeTest {
    @Test
    public void exportedStatusValuesMatchSharedCContract() {
        assertEquals(1, LiveProviderCatalogNative.START_READY);
        assertEquals(2, LiveProviderCatalogNative.START_INVALID_PROVIDER);
        assertEquals(3, LiveProviderCatalogNative.START_MODEL_MISMATCH);
        assertEquals(4, LiveProviderCatalogNative.START_API_KEY_REQUIRED);
        assertEquals(5, LiveProviderCatalogNative.START_BROKER_REQUIRED);
        assertEquals(6, LiveProviderCatalogNative.START_REGION_REQUIRED);
        assertEquals(7, LiveProviderCatalogNative.START_WORKSPACE_REQUIRED);
    }

    @Test
    public void readinessMatchesSharedCanonicalCasesThroughProductionJni() throws Exception {
        String fixturePath = System.getProperty("vena.live.providerReadinessCaseFile");
        assertNotNull("shared provider readiness fixture path", fixturePath);
        List<String> lines = Files.readAllLines(Path.of(fixturePath), StandardCharsets.UTF_8);
        assertEquals("case_id,provider,model_hex,facts,expected", lines.get(0));
        assertEquals(13, lines.size());
        List<String> caseIds = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) {
            String[] fields = line.split(",", -1);
            assertEquals(5, fields.length);
            caseIds.add(fields[0]);
            int providerId = Integer.parseInt(fields[1]);
            byte[] model = decodeHex(fields[2]);
            int facts = Integer.parseInt(fields[3]);
            int expected = Integer.parseInt(fields[4]);
            int actual = LiveProviderCatalogNative.startStatus(providerId, model,
                    (facts & 1) != 0, (facts & 2) != 0, (facts & 4) != 0, (facts & 8) != 0);
            assertEquals(fields[0], expected, actual);
        }
        assertEquals(List.of("GEMINI_NO_KEY", "GEMINI_READY", "OPENAI_NO_KEY", "OPENAI_READY",
                "QWEN_NO_BROKER", "QWEN_NO_REGION", "QWEN_NO_WORKSPACE", "QWEN_READY", "INVALID_PROVIDER",
                "MODEL_MISMATCH", "EMBEDDED_NUL", "EMPTY_MODEL"), caseIds);
    }

    private static byte[] decodeHex(String value) {
        if (value.equals("-")) return new byte[0];
        if ((value.length() & 1) != 0) throw new IllegalArgumentException("odd hex length");
        byte[] bytes = new byte[value.length() / 2];
        for (int index = 0; index < bytes.length; index++) {
            int offset = index * 2;
            bytes[index] = (byte) Integer.parseInt(value.substring(offset, offset + 2), 16);
        }
        return bytes;
    }
}
