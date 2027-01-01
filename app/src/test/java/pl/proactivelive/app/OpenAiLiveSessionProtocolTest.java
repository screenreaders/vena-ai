package pl.proactivelive.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import okhttp3.Request;
import okio.Buffer;

public final class OpenAiLiveSessionProtocolTest {
    private static final String TEST_KEY = "synthetic-test-key-not-a-credential";
    private static final String OFFER = "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\n";

    @Test
    public void requestUsesLiveSessionsJsonWebrtcEnvelope() throws Exception {
        JSONObject session = new JSONObject().put("model", "gpt-live-1.2");

        Request request = OpenAiLiveSessionProtocol.makeRequest(TEST_KEY, session, OFFER);

        assertEquals("https://api.openai.com/v1/live/sessions", request.url().toString());
        assertEquals("POST", request.method());
        assertEquals("Bearer " + TEST_KEY, request.header("Authorization"));
        assertEquals("application/json", request.header("Content-Type"));
        Buffer buffer = new Buffer();
        request.body().writeTo(buffer);
        String body = buffer.readUtf8();
        JSONObject root = new JSONObject(body);
        assertEquals("gpt-live-1.2", root.getJSONObject("session").getString("model"));
        assertEquals("webrtc", root.getJSONObject("transport").getString("type"));
        assertEquals(OFFER, root.getJSONObject("transport").getString("sdp"));
        assertFalse(body.contains(TEST_KEY));
    }

    @Test
    public void keyNormalizationRejectsEveryWhitespaceBoundary() {
        assertEquals("synthetic-api-key", OpenAIAPIKeyStore.normalize("synthetic-api-key"));
        assertThrows(IllegalArgumentException.class, () -> OpenAIAPIKeyStore.normalize(null));
        assertThrows(IllegalArgumentException.class, () -> OpenAIAPIKeyStore.normalize("  "));
        assertThrows(IllegalArgumentException.class, () -> OpenAIAPIKeyStore.normalize("synthetic-api-key\n"));
        assertThrows(IllegalArgumentException.class, () -> OpenAIAPIKeyStore.normalize(" synthetic-api-key"));
    }

    @Test
    public void diagnosticCodesExposeOnlyBoundedTechnicalCategories() {
        assertEquals("HTTP_401", OpenAiLiveTransport.diagnosticCode(
                new IllegalStateException("OpenAI Live request failed with HTTP 401")));
        assertEquals("PROVIDER_INVALID_MODEL", OpenAiLiveTransport.diagnosticCode(
                new IllegalStateException("OpenAI Live reported an error code: invalid_model")));
        assertEquals("MODEL_RESPONSE_TIMEOUT", OpenAiLiveTransport.diagnosticCode(
                new java.io.IOException("MODEL_RESPONSE_TIMEOUT")));
        assertEquals("TRANSPORT_ERROR", OpenAiLiveTransport.diagnosticCode(
                new java.io.IOException("secret URL and key should not be surfaced")));
    }

    @Test
    public void diagnosticPromptUsesSpokenCommentaryAppend() throws Exception {
        JSONObject event = OpenAiLiveSessionProtocol.diagnosticPromptEvent();

        assertEquals("session.commentary.append", event.getString("type"));
        assertFalse(event.getString("event_id").isBlank());
        assertTrue(event.isNull("delegation_id"));
        assertEquals("Immediately say exactly: GPT-Live OK.", event.getString("content"));
    }

    @Test
    public void answerRequiresCreatedStatusAndTransportSdp() throws Exception {
        String response = new JSONObject()
                .put("transport", new JSONObject().put("type", "webrtc").put("sdp", "v=0\r\nanswer"))
                .toString();

        assertEquals("v=0\r\nanswer", OpenAiLiveSessionProtocol.answerSdp(201, response));
        assertThrows(IllegalStateException.class, () -> OpenAiLiveSessionProtocol.answerSdp(200, response));
        assertThrows(IllegalStateException.class, () -> OpenAiLiveSessionProtocol.answerSdp(201,
                "{\"transport\":{\"type\":\"webrtc\",\"sdp\":\"invalid\"}}"));
        assertThrows(IllegalStateException.class, () -> OpenAiLiveSessionProtocol.answerSdp(201,
                "{\"transport\":{\"type\":\"other\",\"sdp\":\"v=0\"}}"));
    }

    @Test
    public void sessionContainsOpenAiHistoryGreetingAndToolConfiguration() throws Exception {
        List<HistoryStore.Entry> history = new ArrayList<>();
        for (int index = 0; index < 25; index++) {
            history.add(new HistoryStore.Entry(index, index % 2 == 1, "turn-" + index));
        }

        JSONObject session = OpenAiLiveSessionProtocol.makeSession(
                "instruction", "greeting", "marin", history, true);

        assertEquals("gpt-live-1.2", session.getString("model"));
        assertEquals("instruction", session.getString("instructions"));
        JSONArray input = session.getJSONArray("input");
        assertEquals(25, input.length());
        assertEquals("turn-1", input.getJSONObject(0).getJSONArray("content")
                .getJSONObject(0).getString("text"));
        assertEquals("assistant", input.getJSONObject(0).getString("role"));
        assertEquals("greeting", input.getJSONObject(24).getJSONArray("content")
                .getJSONObject(0).getString("text"));
        assertEquals("marin", session.getJSONObject("audio").getJSONObject("output").getString("voice"));
        JSONArray tools = session.getJSONObject("delegation").getJSONObject("responses").getJSONArray("tools");
        assertTrue(hasTool(tools, "end_call"));
        assertTrue(hasTool(tools, "take_photo"));
        assertTrue(hasTool(tools, "set_device_light"));
        assertFalse(session.getJSONObject("delegation").getJSONObject("responses")
                .getBoolean("parallel_tool_calls"));
    }

    @Test
    public void sessionOmitsLightToolWhenPhoneFlashIsUnavailable() throws Exception {
        JSONObject session = OpenAiLiveSessionProtocol.makeSession(
                "instruction", "", "marin", List.of(), false);
        JSONArray tools = session.getJSONObject("delegation").getJSONObject("responses").getJSONArray("tools");
        assertFalse(hasTool(tools, "set_device_light"));
    }

    @Test
    public void textAndToolResponsesUseResponsesDataChannelEvents() throws Exception {
        List<JSONObject> textEvents = OpenAiLiveSessionProtocol.userTextEvents("Cześć");
        assertEquals("response.item.create", textEvents.get(0).getString("type"));
        assertEquals("user", textEvents.get(0).getJSONObject("item").getString("role"));
        assertEquals("input_text", textEvents.get(0).getJSONObject("item").getJSONArray("content")
                .getJSONObject(0).getString("type"));
        assertEquals("response.create", textEvents.get(1).getString("type"));

        List<JSONObject> toolEvents = OpenAiLiveSessionProtocol.toolOutputEvents(
                "call-7", new JSONObject().put("saved", true));
        assertEquals("response.item.create", toolEvents.get(0).getString("type"));
        JSONObject output = toolEvents.get(0).getJSONObject("item");
        assertEquals("function_call_output", output.getString("type"));
        assertEquals("call-7", output.getString("call_id"));
        assertTrue(output.getString("output").contains("\"saved\":true"));
        assertEquals("response.create", toolEvents.get(1).getString("type"));
    }

    private static boolean hasTool(JSONArray tools, String expected) {
        for (int index = 0; index < tools.length(); index++) {
            if (expected.equals(tools.optJSONObject(index).optString("name"))) return true;
        }
        return false;
    }
}
