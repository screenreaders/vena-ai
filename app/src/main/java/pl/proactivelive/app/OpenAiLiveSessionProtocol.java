package pl.proactivelive.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.UUID;

import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;

final class OpenAiLiveSessionProtocol {
    static final String ENDPOINT = "https://api.openai.com/v1/live/sessions";
    private static final MediaType JSON = MediaType.get("application/json");

    private OpenAiLiveSessionProtocol() { }

    static Request makeRequest(String apiKey, JSONObject session, String localSdp) {
        String normalizedKey = OpenAIAPIKeyStore.normalize(apiKey);
        if (session == null || localSdp == null || !localSdp.startsWith("v=")) {
            throw new IllegalArgumentException("OpenAI Live session offer is invalid");
        }
        try {
            JSONObject payload = new JSONObject()
                    .put("session", new JSONObject(session.toString()))
                    .put("transport", new JSONObject().put("type", "webrtc").put("sdp", localSdp));
            return new Request.Builder()
                    .url(ENDPOINT)
                    .post(RequestBody.create(payload.toString(), JSON))
                    .header("Authorization", "Bearer " + normalizedKey)
                    .header("Content-Type", "application/json")
                    .build();
        } catch (JSONException error) {
            throw new IllegalArgumentException("OpenAI Live session request is invalid", error);
        }
    }

    private static final int MAX_HISTORY_ENTRIES = 24;
    private static final int MAX_HISTORY_TEXT_CHARS = 600;

    static JSONObject makeSession(String instruction, String greeting, String voice,
            List<HistoryStore.Entry> history, boolean lightControl) throws JSONException {
        JSONArray input = new JSONArray();
        int first = Math.max(0, history.size() - MAX_HISTORY_ENTRIES);
        for (int index = first; index < history.size(); index++) {
            HistoryStore.Entry entry = history.get(index);
            String text = entry.text();
            if (text == null || text.isEmpty()) continue;
            boolean fromModel = entry.gemini();
            JSONObject content = new JSONObject()
                    .put("type", fromModel ? "output_text" : "input_text")
                    .put("text", text.substring(0, Math.min(text.length(), MAX_HISTORY_TEXT_CHARS)));
            input.put(new JSONObject()
                    .put("type", "message")
                    .put("role", fromModel ? "assistant" : "user")
                    .put("content", new JSONArray().put(content)));
        }
        String opening = greeting == null ? "" : greeting.trim();
        if (!opening.isEmpty()) {
            input.put(new JSONObject().put("type", "message").put("role", "user")
                    .put("content", new JSONArray().put(new JSONObject()
                            .put("type", "input_text").put("text", opening))));
        }
        JSONArray tools = new JSONArray()
                .put(tool("end_call", "End the current call only when the user explicitly asks to end it."))
                .put(tool("take_photo", "Save a fresh image from the active camera only when explicitly requested."));
        if (lightControl) {
            tools.put(new JSONObject().put("type", "function").put("name", "set_device_light")
                    .put("description", "Turn the device light on or off when explicitly requested.")
                    .put("strict", true)
                    .put("parameters", new JSONObject().put("type", "object")
                            .put("properties", new JSONObject().put("enabled", new JSONObject().put("type", "boolean")))
                            .put("required", new JSONArray().put("enabled"))
                            .put("additionalProperties", false)));
        }
        JSONObject delegation = new JSONObject().put("type", "responses")
                .put("responses", new JSONObject().put("model", "gpt-6-luna")
                        .put("instructions", "Be concise for spoken playback. Use local tools only for the current user's explicit spoken request.")
                        .put("tools", tools).put("parallel_tool_calls", false));
        String selectedVoice = voice == null || voice.isBlank() ? "marin" : voice;
        return new JSONObject().put("model", OpenAiLiveTransport.MODEL_ID)
                .put("input", input)
                .put("instructions", instruction == null ? "" : instruction)
                .put("audio", new JSONObject().put("output", new JSONObject().put("voice", selectedVoice)))
                .put("delegation", delegation);
    }

    private static JSONObject tool(String name, String description) throws JSONException {
        return new JSONObject().put("type", "function").put("name", name).put("description", description)
                .put("strict", true).put("parameters", new JSONObject().put("type", "object")
                        .put("properties", new JSONObject()).put("required", new JSONArray())
                        .put("additionalProperties", false));
    }

    static JSONObject diagnosticPromptEvent() throws JSONException {
        return new JSONObject().put("type", "session.commentary.append")
                .put("event_id", UUID.randomUUID().toString())
                .put("delegation_id", JSONObject.NULL)
                .put("content", "Immediately say exactly: GPT-Live OK.");
    }

    static List<JSONObject> userTextEvents(String text) throws JSONException {
        if (text == null || text.isEmpty()) throw new IllegalArgumentException("Message text is required");
        return List.of(new JSONObject().put("type", "response.item.create")
                        .put("item", new JSONObject().put("type", "message").put("role", "user")
                                .put("content", new JSONArray().put(new JSONObject()
                                        .put("type", "input_text").put("text", text)))),
                new JSONObject().put("type", "response.create"));
    }

    static List<JSONObject> toolOutputEvents(String callId, JSONObject output) throws JSONException {
        if (callId == null || callId.isEmpty() || output == null) {
            throw new IllegalArgumentException("Tool response is incomplete");
        }
        return List.of(new JSONObject().put("type", "response.item.create")
                        .put("item", new JSONObject().put("type", "function_call_output")
                                .put("call_id", callId).put("output", output.toString())),
                new JSONObject().put("type", "response.create"));
    }

    static String answerSdp(int statusCode, String responseBody) {
        if (statusCode != 201) {
            throw new IllegalStateException("OpenAI Live request failed with HTTP " + statusCode);
        }
        try {
            JSONObject transport = new JSONObject(responseBody).optJSONObject("transport");
            if (transport == null || !"webrtc".equals(transport.optString("type"))) {
                throw new IllegalStateException("OpenAI Live response is invalid");
            }
            String sdp = transport.optString("sdp", "");
            if (!sdp.startsWith("v=") || sdp.length() < 4) {
                throw new IllegalStateException("OpenAI Live response is invalid");
            }
            return sdp;
        } catch (JSONException error) {
            throw new IllegalStateException("OpenAI Live response is invalid", error);
        }
    }
}
