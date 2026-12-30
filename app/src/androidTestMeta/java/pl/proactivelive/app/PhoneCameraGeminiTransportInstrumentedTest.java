package pl.proactivelive.app;

import static org.junit.Assert.*;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.OkHttpClient;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.tls.HandshakeCertificates;
import okhttp3.tls.HeldCertificate;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class PhoneCameraGeminiTransportInstrumentedTest {
    @Test public void rearPhoneCameraFrameReachesGeminiLiveWebSocketFixture() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("CAMERA permission must already be granted for this non-prompting device test",
                PackageManager.PERMISSION_GRANTED, context.checkSelfPermission(Manifest.permission.CAMERA));

        HeldCertificate certificate = new HeldCertificate.Builder()
                .commonName("localhost").addSubjectAlternativeName("localhost")
                .addSubjectAlternativeName("127.0.0.1").build();
        HandshakeCertificates serverCertificates = new HandshakeCertificates.Builder()
                .heldCertificate(certificate).build();
        HandshakeCertificates clientCertificates = new HandshakeCertificates.Builder()
                .addTrustedCertificate(certificate.certificate()).build();
        MockWebServer server = new MockWebServer();
        server.useHttps(serverCertificates.sslSocketFactory(), false);
        CountDownLatch setupReceived = new CountDownLatch(1);
        CountDownLatch videoReceived = new CountDownLatch(1);
        AtomicInteger videoFrames = new AtomicInteger();
        server.enqueue(new MockResponse().withWebSocketUpgrade(new WebSocketListener() {
            @Override public void onMessage(WebSocket socket, String message) {
                try {
                    JSONObject root = new JSONObject(message);
                    if (root.has("setup")) {
                        setupReceived.countDown();
                        socket.send("{\"setupComplete\":{}}");
                    }
                    if (root.has("realtimeInput")
                            && root.getJSONObject("realtimeInput").has("video")) {
                        videoFrames.incrementAndGet();
                        videoReceived.countDown();
                    }
                } catch (Exception ignored) { }
            }
        }));
        server.start();

        CountDownLatch connected = new CountDownLatch(1);
        CountDownLatch cameraStarted = new CountDownLatch(1);
        CountDownLatch cameraFailed = new CountDownLatch(1);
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
            @Override public void onEnded(int status) { }
        }, new OkHttpClient.Builder()
                .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager())
                .build(), server.url("/live"));
        live.start("synthetic_key");
        CameraFeed feed = null;
        int cameraToken = live.replaceCamera();
        try {
            assertTrue("Gemini fixture did not complete setup", connected.await(8, TimeUnit.SECONDS));
            assertTrue("Gemini setup frame was not received", setupReceived.await(2, TimeUnit.SECONDS));
            feed = new CameraFeed(context, false, CameraFrameQuality.LOW,
                    (jpeg, receivedNs) -> live.video(cameraToken, jpeg, receivedNs),
                    cameraStarted::countDown, cameraFailed::countDown, null);
            feed.start();
            boolean sawStart = cameraStarted.await(12, TimeUnit.SECONDS);
            assertFalse("Phone camera reported an error", cameraFailed.getCount() == 0);
            assertTrue("Phone Camera2 did not deliver a first usable frame", sawStart);
            assertTrue("Actual phone-camera frame did not reach Gemini WebSocket fixture",
                    videoReceived.await(5, TimeUnit.SECONDS));
            assertTrue("Expected at least one video frame", videoFrames.get() > 0);
        } finally {
            if (feed != null) feed.close();
            live.close();
            server.shutdown();
        }
    }
}
