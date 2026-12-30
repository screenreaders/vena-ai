package pl.proactivelive.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public final class LiveProviderDeviceProbeTest {
    @Test
    public void savedOpenAiKeyAuthenticatesReadOnlyLiveModelCatalogRequest() throws Exception {
        OpenAIAPIKeyStore store = new OpenAIAPIKeyStore(
                InstrumentationRegistry.getInstrumentation().getTargetContext());
        String key = store.read();
        assertNotNull("No saved OpenAI API key", key);

        Request request = new Request.Builder()
                .url("https://api.openai.com/v1/models")
                .header("Authorization", "Bearer " + key)
                .get()
                .build();
        key = null;
        OkHttpClient client = new OkHttpClient.Builder()
                .callTimeout(20, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build();
        try (Response response = client.newCall(request).execute()) {
            assertEquals("OpenAI catalog request was not accepted", 200, response.code());
            assertNotNull("OpenAI returned no catalog body", response.body());
            JSONObject catalog = new JSONObject(response.body().string());
            JSONArray models = catalog.optJSONArray("data");
            assertNotNull("OpenAI catalog response had no data array", models);
        }
    }

    @Test
    public void savedOpenAiKeyCreatesLiveSessionAndProducesSpokenDiagnosticReply() throws Exception {
        String optIn = InstrumentationRegistry.getArguments().getString("allow_paid_openai_live", "false");
        Assume.assumeTrue("Requires allow_paid_openai_live=true; this creates a billable GPT-Live session.",
                Boolean.parseBoolean(optIn));
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assume.assumeTrue("No saved OpenAI API key", new OpenAIAPIKeyStore(context).read() != null);

        CountDownLatch connected = new CountDownLatch(1);
        CountDownLatch replyReceived = new CountDownLatch(1);
        AtomicReference<String> failureCode = new AtomicReference<>();
        StringBuilder transcript = new StringBuilder();
        OpenAiLiveTransport transport = new OpenAiLiveTransport(context,
                "For this automated check, answer only with the exact words GPT-Live OK.",
                "This is an automated connection check. Reply with exactly: GPT-Live OK.",
                "marin", Collections.emptyList(), false, new OpenAiLiveTransport.Listener() {
                    @Override public void onConnected() { connected.countDown(); }
                    @Override public void onTranscript(boolean fromModel, String text) {
                        if (!fromModel || text == null || text.isBlank()) return;
                        synchronized (transcript) {
                            transcript.append(text);
                            if (transcript.toString().toUpperCase(java.util.Locale.ROOT).contains("GPT-LIVE OK")) {
                                replyReceived.countDown();
                            }
                        }
                    }
                    @Override public void onTurnComplete() { }
                    @Override public void onToolRequested(OpenAiLiveTransport.ToolCall tool) { }
                    @Override public void onEnded(int status) { }
                    @Override public void onFailure(Throwable error) {
                        failureCode.set(OpenAiLiveTransport.diagnosticCode(error));
                        connected.countDown();
                        replyReceived.countDown();
                    }
                });
        try {
            transport.start();
            assertTrue("GPT-Live session did not start; code=" + failureCode.get()
                    + ", stage=" + transport.diagnosticStage(), connected.await(60, TimeUnit.SECONDS));
            assertTrue("GPT-Live session failed before the diagnostic reply; code=" + failureCode.get(),
                    failureCode.get() == null);
            AtomicReference<Boolean> sent = new AtomicReference<>(false);
            InstrumentationRegistry.getInstrumentation().runOnMainSync(
                    () -> sent.set(transport.requestDiagnosticReply()));
            assertTrue("GPT-Live diagnostic request could not be sent", sent.get());
            assertTrue("GPT-Live did not produce the diagnostic reply; code=" + failureCode.get(),
                    replyReceived.await(45, TimeUnit.SECONDS));
            synchronized (transcript) {
                assertTrue("GPT-Live reply did not contain the expected marker",
                        transcript.toString().toUpperCase(java.util.Locale.ROOT).contains("GPT-LIVE OK"));
            }
        } finally {
            transport.close();
        }
    }

    @Test
    public void connectedMetaGlassesDeliverAndStopDiagnosticCameraFrame() throws Exception {
        WearablesIntegration integration = WearablesIntegrationFactory.create(
                InstrumentationRegistry.getInstrumentation().getTargetContext());
        assertTrue("Meta Wearables SDK initialization failed", integration.initialize());
        CountDownLatch completed = new CountDownLatch(1);
        AtomicReference<WearablesIntegration.DiagnosticResult> result = new AtomicReference<>();
        integration.runConnectionDiagnostic(CameraFrameQuality.LOW, value -> {
            result.set(value);
            completed.countDown();
        });
        assertTrue("Meta connection diagnostic did not complete", completed.await(35, TimeUnit.SECONDS));
        String trace = integration.lastConnectionDiagnosticTrace();
        assertEquals("Meta camera-frame diagnostic result; trace=" + trace,
                WearablesIntegration.DiagnosticResult.CAMERA_STREAM_OK, result.get());
        assertEquals("Meta diagnostic did not reach a terminal state", "complete",
                integration.lastConnectionDiagnosticStateCode());
    }
}