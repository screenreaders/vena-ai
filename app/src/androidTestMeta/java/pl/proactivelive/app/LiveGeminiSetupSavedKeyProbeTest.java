package pl.proactivelive.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class LiveGeminiSetupSavedKeyProbeTest {
    @Test
    public void savedPrimaryKeyCompletesSetupHandshakeWithoutSendingUserContent() throws Exception {
        ApiKeyStore store = new ApiKeyStore(
                InstrumentationRegistry.getInstrumentation().getTargetContext());
        String primaryKey = store.read();
        assertNotNull("No saved Gemini API key", primaryKey);

        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build();
        GeminiLive.DiagnosticResult result = GeminiLive.setupDiagnostic(
                client, GeminiLive.diagnosticEndpoint(), List.of(primaryKey), 15, TimeUnit.SECONDS);
        assertEquals("Gemini did not acknowledge the setup handshake",
                GeminiLive.DiagnosticResult.SETUP_COMPLETE, result);
    }

    @Test
    public void productionLiveTransportCompletesSavedKeySetupWithoutSendingUserContent() throws Exception {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String primaryKey = new ApiKeyStore(context).read();
        assertNotNull("No saved Gemini API key", primaryKey);
        CountDownLatch connected = new CountDownLatch(1);
        AtomicReference<String> ended = new AtomicReference<>("NOT_ENDED");
        GeminiLive live = new GeminiLive("", "", "", List.of(), new GeminiLive.Listener() {
            @Override public void onConnected() { connected.countDown(); }
            @Override public void onReconnecting() { }
            @Override public void onAudio(byte[] pcm) { }
            @Override public boolean canEndByVoice() { return false; }
            @Override public void onInterrupted() { }
            @Override public void onTranscript(boolean gemini, String text) { }
            @Override public void onTurnComplete() { }
            @Override public String onLightRequested(boolean enabled) { return ""; }
            @Override public void onCaptureRequested(boolean screenshot, String name, boolean userNamed,
                    java.util.function.Consumer<CallPhoto.Result> complete) { }
            @Override public void onEnded(int status) { ended.set("ENDED_" + status); }
        });
        try {
            live.start(List.of(primaryKey));
            assertTrue("Production Gemini transport did not complete setup; status=" + ended.get(),
                    connected.await(30, TimeUnit.SECONDS));
        } finally {
            live.close();
        }
    }

    @Test
    public void savedPrimaryKeyValidatesAgainstGeminiLiveModelCatalog() throws Exception {
        ApiKeyStore store = new ApiKeyStore(
                InstrumentationRegistry.getInstrumentation().getTargetContext());
        String primaryKey = store.read();
        assertNotNull("No saved Gemini API key", primaryKey);
        GeminiAPIKeyValidator validator = new GeminiAPIKeyValidator(
                new OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build(),
                okhttp3.HttpUrl.get("https://generativelanguage.googleapis.com/v1beta/models"));
        validator.validateAll(List.of(primaryKey));
    }

    @Test
    public void minimalBidiSetupReportsServerOutcome() throws Exception {
        String primaryKey = new ApiKeyStore(
                InstrumentationRegistry.getInstrumentation().getTargetContext()).read();
        assertNotNull("No saved Gemini API key", primaryKey);
        CountDownLatch completed = new CountDownLatch(1);
        AtomicReference<String> outcome = new AtomicReference<>("TIMEOUT");
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build();
        Request request = new Request.Builder()
                .url(GeminiLive.diagnosticEndpoint().newBuilder().setQueryParameter("key", primaryKey).build())
                .build();
        WebSocket socket = client.newWebSocket(request, new WebSocketListener() {
            @Override public void onOpen(WebSocket webSocket, Response response) {
                outcome.set("OPEN");
                webSocket.send("{\"setup\":{\"model\":\"models/gemini-4-live\","
                        + "\"generationConfig\":{\"responseModalities\":[\"AUDIO\"]}}}");
            }
            @Override public void onMessage(WebSocket webSocket, String message) {
                try {
                    JSONObject json = new JSONObject(message);
                    if (json.has("setupComplete")) outcome.set("SETUP_COMPLETE");
                    else if (json.has("error")) outcome.set("ERROR_FRAME");
                    else outcome.set("OTHER_FRAME");
                } catch (org.json.JSONException error) {
                    outcome.set("NON_JSON_FRAME");
                }
                completed.countDown();
            }
            @Override public void onMessage(WebSocket webSocket, okio.ByteString message) {
                onMessage(webSocket, message.utf8());
            }
            @Override public void onFailure(WebSocket webSocket, Throwable error, Response response) {
                outcome.set(response == null ? "FAILURE_WITHOUT_HTTP_RESPONSE"
                        : "FAILURE_HTTP_" + response.code());
                completed.countDown();
            }
            @Override public void onClosed(WebSocket webSocket, int code, String reason) {
                outcome.set("CLOSED_" + code);
                completed.countDown();
            }
        });
        completed.await(20, TimeUnit.SECONDS);
        socket.cancel();
        assertEquals("Unexpected server result for minimal setup", "SETUP_COMPLETE", outcome.get());
    }
}
