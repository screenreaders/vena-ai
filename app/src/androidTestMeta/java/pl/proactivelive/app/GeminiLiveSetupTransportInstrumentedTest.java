package pl.proactivelive.app;

import static org.junit.Assert.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.OkHttpClient;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.tls.HandshakeCertificates;
import okhttp3.tls.HeldCertificate;
import okio.ByteString;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class GeminiLiveSetupTransportInstrumentedTest {
    @Test public void setupThenGreetingAreSentInOrderWithExactInstruction() throws Exception {
        runCase("Exact system instruction", true);
    }

    @Test public void disabledInstructionDoesNotInventInstruction() throws Exception {
        runCase("", false);
    }

    @Test public void setupDiagnosticUsesQueryKeyWithoutAuthHeader() throws Exception {
        HeldCertificate certificate = new HeldCertificate.Builder()
                .commonName("localhost")
                .addSubjectAlternativeName("localhost")
                .addSubjectAlternativeName("127.0.0.1")
                .build();
        HandshakeCertificates serverCertificates = new HandshakeCertificates.Builder()
                .heldCertificate(certificate)
                .build();
        HandshakeCertificates clientCertificates = new HandshakeCertificates.Builder()
                .addTrustedCertificate(certificate.certificate())
                .build();
        MockWebServer server = new MockWebServer();
        server.useHttps(serverCertificates.sslSocketFactory(), false);
        server.enqueue(new MockResponse().withWebSocketUpgrade(new WebSocketListener() {
            @Override public void onMessage(WebSocket socket, String message) {
                socket.send("{\"setupComplete\":{}}");
            }
        }));
        server.start();
        try {
            GeminiLive.DiagnosticResult result = GeminiLive.setupDiagnostic(
                    new OkHttpClient.Builder()
                            .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager())
                            .build(),
                    server.url("/live"), List.of("synthetic_key"), 5, TimeUnit.SECONDS);
            assertEquals(GeminiLive.DiagnosticResult.SETUP_COMPLETE, result);
            RecordedRequest upgrade = server.takeRequest(5, TimeUnit.SECONDS);
            assertNotNull("diagnostic WebSocket upgrade was not received", upgrade);
            assertEquals("diagnostic must use the documented BidiGenerateContent query key",
                    "synthetic_key", upgrade.getRequestUrl().queryParameter("key"));
            assertNull("diagnostic must not send the key in an unsupported header",
                    upgrade.getHeader("x-goog-api-key"));
        } finally {
            server.shutdown();
        }
    }

    @Test public void setupDiagnosticAcceptsBinaryJsonSetupComplete() throws Exception {
        HeldCertificate certificate = new HeldCertificate.Builder()
                .commonName("localhost")
                .addSubjectAlternativeName("localhost")
                .addSubjectAlternativeName("127.0.0.1")
                .build();
        HandshakeCertificates serverCertificates = new HandshakeCertificates.Builder()
                .heldCertificate(certificate)
                .build();
        HandshakeCertificates clientCertificates = new HandshakeCertificates.Builder()
                .addTrustedCertificate(certificate.certificate())
                .build();
        MockWebServer server = new MockWebServer();
        server.useHttps(serverCertificates.sslSocketFactory(), false);
        server.enqueue(new MockResponse().withWebSocketUpgrade(new WebSocketListener() {
            @Override public void onMessage(WebSocket socket, String message) {
                try {
                    socket.send(ByteString.encodeUtf8(
                            new JSONObject().put("setupComplete", new JSONObject()).toString()));
                } catch (org.json.JSONException ignored) { }
            }
        }));
        server.start();
        try {
            GeminiLive.DiagnosticResult result = GeminiLive.setupDiagnostic(
                    new OkHttpClient.Builder()
                            .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager())
                            .build(),
                    server.url("/live"), List.of("synthetic_key"), 5, TimeUnit.SECONDS);
            assertEquals(GeminiLive.DiagnosticResult.SETUP_COMPLETE, result);
        } finally {
            server.shutdown();
        }
    }

    private static void runCase(String instruction, boolean enabled) throws Exception {
        HeldCertificate certificate = new HeldCertificate.Builder()
                .commonName("localhost")
                .addSubjectAlternativeName("localhost")
                .addSubjectAlternativeName("127.0.0.1")
                .build();
        HandshakeCertificates serverCertificates = new HandshakeCertificates.Builder()
                .heldCertificate(certificate)
                .build();
        HandshakeCertificates clientCertificates = new HandshakeCertificates.Builder()
                .addTrustedCertificate(certificate.certificate())
                .build();
        MockWebServer server = new MockWebServer();
        server.useHttps(serverCertificates.sslSocketFactory(), false);
        server.start();
        BlockingQueue<String> outboundFrames = new LinkedBlockingQueue<>();
        byte[] expectedPcm = new byte[] {0, 1, -2, 0x55, -1, 0x7f};
        String encodedPcm = android.util.Base64.encodeToString(expectedPcm, android.util.Base64.NO_WRAP);
        BlockingQueue<String> callbacks = new LinkedBlockingQueue<>();
        BlockingQueue<byte[]> audioCallbacks = new LinkedBlockingQueue<>();
        server.enqueue(new MockResponse().withWebSocketUpgrade(new WebSocketListener() {
            @Override public void onMessage(WebSocket socket, String message) {
                outboundFrames.offer(message);
                try {
                    JSONObject outbound = new JSONObject(message);
                    if (outbound.has("setup")) socket.send("{\"setupComplete\":{}}");
                    if (outbound.has("clientContent")) {
                        socket.send("{\"serverContent\":{\"modelTurn\":{\"parts\":[{\"inlineData\":{\"mimeType\":\"audio/pcm;rate=24000\",\"data\":\"" + encodedPcm + "\"}}]},\"outputTranscription\":{\"text\":\"synthetic response\"},\"turnComplete\":true}}");
                    }
                } catch (Exception ignored) { }
            }
        }));
        AtomicInteger ended = new AtomicInteger();
        GeminiLive.Listener listener = new GeminiLive.Listener() {
            @Override public void onConnected() { }
            @Override public void onReconnecting() { }
            @Override public void onAudio(byte[] pcm) { audioCallbacks.offer(pcm); callbacks.offer("audio"); }
            @Override public boolean canEndByVoice() { return false; }
            @Override public void onInterrupted() { }
            @Override public void onTranscript(boolean gemini, String text) { callbacks.offer("transcript:" + gemini + ":" + text); }
            @Override public void onTurnComplete() { callbacks.offer("turnComplete"); }
            @Override public String onLightRequested(boolean enabled) { return null; }
            @Override public void onCaptureRequested(boolean screenshot, String name, boolean userNamed,
                    java.util.function.Consumer<CallPhoto.Result> complete) { }
            @Override public void onEnded(int status) { ended.set(status); }
        };
        GeminiLive live = new GeminiLive(instruction, "Hello", "", List.of(), listener,
                new OkHttpClient.Builder()
                        .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager())
                        .build(), server.url("/live"));
        try {
            live.start("synthetic_key");
            RecordedRequest upgrade = server.takeRequest(5, TimeUnit.SECONDS);
            assertNotNull("WebSocket upgrade was not received; ended status=" + ended.get(), upgrade);
            assertEquals("BidiGenerateContent API key must use the documented query parameter",
                    "synthetic_key", upgrade.getRequestUrl().queryParameter("key"));
            assertNull("BidiGenerateContent must not send the key in an unsupported header",
                    upgrade.getHeader("x-goog-api-key"));
            String setupFrame = outboundFrames.poll(5, TimeUnit.SECONDS);
            assertNotNull("setup frame was not sent after WebSocket upgrade; ended status=" + ended.get(), setupFrame);
            JSONObject setupEnvelope = new JSONObject(setupFrame);
            assertTrue("setup frame did not carry setup", setupEnvelope.has("setup"));
            JSONObject setup = setupEnvelope.getJSONObject("setup");
            assertEquals("models/gemini-4-live", setup.getString("model"));
            assertEquals("the selected model and caller expect a single AUDIO modality",
                    1, setup.getJSONObject("generationConfig").getJSONArray("responseModalities").length());
            assertEquals("AUDIO", setup.getJSONObject("generationConfig").getJSONArray("responseModalities").getString(0));
            String greetingFrame = outboundFrames.poll(5, TimeUnit.SECONDS);
            assertNotNull("greeting/clientContent was not sent after setupComplete", greetingFrame);
            JSONObject contentFrame = new JSONObject(greetingFrame);
            assertTrue("expected clientContent after setupComplete", contentFrame.has("clientContent"));
            JSONObject content = contentFrame.getJSONObject("clientContent");
            assertEquals("Hello", content.getJSONArray("turns").getJSONObject(0)
                    .getJSONArray("parts").getJSONObject(0).getString("text"));
            String text = setupEnvelope.getJSONObject("setup").getJSONObject("systemInstruction").getJSONArray("parts")
                    .getJSONObject(0).getString("text");
            assertTrue(enabled ? "enabled instruction missing from final setup payload"
                            : "disabled user instruction was not omitted",
                    enabled ? text.startsWith(instruction + "\n\n") : text.startsWith("\n\n"));
            assertTrue("built-in safety instructions must remain in setup", text.contains("Call end_call immediately only when the current user"));
            assertEquals(0, ended.get());
            byte[] receivedPcm = audioCallbacks.poll(5, TimeUnit.SECONDS);
            assertNotNull("production listener did not receive modelTurn inlineData audio", receivedPcm);
            assertArrayEquals("listener PCM must preserve decoded inlineData bytes", expectedPcm, receivedPcm);
            assertEquals("transcript:true:synthetic response", callbacks.poll(5, TimeUnit.SECONDS));
            assertEquals("audio", callbacks.poll(5, TimeUnit.SECONDS));
            assertEquals("turnComplete", callbacks.poll(5, TimeUnit.SECONDS));
        } finally {
            live.close();
            server.shutdown();
        }
    }

}
