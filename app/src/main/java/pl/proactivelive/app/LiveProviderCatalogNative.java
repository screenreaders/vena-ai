package pl.proactivelive.app;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** JNI facade for the canonical live-provider catalog in core/live. */
final class LiveProviderCatalogNative {
    static { System.loadLibrary("vena_archive"); }
    static final int START_READY = 1;
    static final int START_INVALID_PROVIDER = 2;
    static final int START_MODEL_MISMATCH = 3;
    static final int START_API_KEY_REQUIRED = 4;
    static final int START_BROKER_REQUIRED = 5;
    static final int START_REGION_REQUIRED = 6;
    static final int START_WORKSPACE_REQUIRED = 7;
    record Provider(int id, String key, String name, String fixedModel, int capabilities, int requiredFields) { }

    private LiveProviderCatalogNative() { }
    private static native int count();
    private static native int idAt(int index);
    private static native String[] descriptor(int id);
    private static native int forModel(byte[] modelUtf8);
    private static native boolean modelSupported(int id, byte[] modelUtf8);
    private static native int checkStart(int providerId, byte[] modelUtf8, boolean hasApiKey,
            boolean hasBroker, boolean hasRegion, boolean hasWorkspace);

    static int providerForModel(String model) {
        return forModel(model == null ? null : model.getBytes(StandardCharsets.UTF_8));
    }

    static boolean supportsModel(int providerId, String model) {
        return model != null && modelSupported(providerId, model.getBytes(StandardCharsets.UTF_8));
    }

    static int startStatus(int providerId, byte[] modelUtf8, boolean hasApiKey,
            boolean hasBroker, boolean hasRegion, boolean hasWorkspace) {
        return checkStart(providerId, modelUtf8, hasApiKey, hasBroker, hasRegion, hasWorkspace);
    }

    static Provider get(int providerId) {
        String[] fields = descriptor(providerId);
        if (fields == null || fields.length != 4) return null;
        String[] metadata = fields[3].split(":", -1);
        if (metadata.length != 2) return null;
        try {
            return new Provider(providerId, fields[0], fields[1], fields[2],
                    Integer.parseUnsignedInt(metadata[0]), Integer.parseUnsignedInt(metadata[1]));
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    static List<Provider> all() {
        List<Provider> providers = new ArrayList<>();
        for (int index = 0; index < count(); index++) {
            Provider provider = get(idAt(index));
            if (provider == null) return List.of();
            providers.add(provider);
        }
        return List.copyOf(providers);
    }
}
