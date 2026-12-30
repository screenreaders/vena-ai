package pl.proactivelive.app;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Deterministic parser for inbound GPT-Live data-channel events. */
final class OpenAiLiveEventProtocol {
    enum Kind { SESSION_STARTED, SESSION_CLOSED, TRANSCRIPT, TURN_COMPLETE, TOOL_REQUESTED, FAILURE }

    record Action(Kind kind, boolean fromModel, String text, String delegationId,
                  String callId, String name, JSONObject arguments) { }

    private final Map<String, List<Action>> pendingTools = new LinkedHashMap<>();

    synchronized List<Action> accept(JSONObject event) {
        if (event == null) return List.of();
        String type = event.optString("type", "");
        return switch (type) {
            case "session.started" -> List.of(action(Kind.SESSION_STARTED));
            case "session.closed" -> List.of(action(Kind.SESSION_CLOSED));
            case "error" -> failure(event);
            case "session.input_transcript.delta" -> transcript(false, event.optString("delta", ""));
            case "session.output_transcript.delta" -> transcript(true, event.optString("delta", ""));
            case "response.event" -> acceptResponseEvent(event);
            default -> List.of();
        };
    }

    private static List<Action> failure(JSONObject event) {
        JSONObject detail = event.optJSONObject("error");
        String code = detail == null ? "" : detail.optString("code", "");
        String message = code.matches("[A-Za-z0-9_-]{1,64}")
                ? "OpenAI Live reported an error code: " + code
                : "OpenAI Live reported an error";
        return List.of(new Action(Kind.FAILURE, false, message, null, null, null, null));
    }

    private List<Action> acceptResponseEvent(JSONObject envelope) {
        String delegationId = envelope.optString("delegation_id", "");
        JSONObject responseEvent = envelope.optJSONObject("event");
        if (delegationId.isEmpty() || responseEvent == null) return List.of();
        String type = responseEvent.optString("type", "");
        if ("response.output_item.done".equals(type)) {
            JSONObject item = responseEvent.optJSONObject("item");
            if (item == null || !"function_call".equals(item.optString("type"))) return List.of();
            String callId = item.optString("call_id", "");
            String name = item.optString("name", "");
            if (callId.isEmpty() || name.isEmpty()) return List.of();
            try {
                JSONObject arguments = new JSONObject(item.optString("arguments", "{}"));
                Action tool = new Action(Kind.TOOL_REQUESTED, false, null,
                        delegationId, callId, name, arguments);
                List<Action> calls = pendingTools.computeIfAbsent(
                        delegationId, ignored -> new ArrayList<>());
                for (Action pending : calls) {
                    if (callId.equals(pending.callId())) return List.of();
                }
                calls.add(tool);
            } catch (JSONException ignored) { }
            return List.of();
        }
        if ("response.completed".equals(type)) {
            List<Action> calls = pendingTools.remove(delegationId);
            return calls == null || calls.isEmpty()
                    ? List.of(action(Kind.TURN_COMPLETE))
                    : List.copyOf(calls);
        }
        return List.of();
    }

    private static List<Action> transcript(boolean fromModel, String text) {
        return text == null || text.isEmpty() ? List.of()
                : List.of(new Action(Kind.TRANSCRIPT, fromModel, text, null, null, null, null));
    }

    private static Action action(Kind kind) {
        return new Action(kind, false, null, null, null, null, null);
    }
}
