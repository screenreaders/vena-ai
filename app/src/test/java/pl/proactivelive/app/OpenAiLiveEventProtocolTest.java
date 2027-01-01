package pl.proactivelive.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

public final class OpenAiLiveEventProtocolTest {
    @Test
    public void sessionLifecycleEventsAreRecognized() throws Exception {
        OpenAiLiveEventProtocol protocol = new OpenAiLiveEventProtocol();

        List<OpenAiLiveEventProtocol.Action> started = protocol.accept(
                new JSONObject().put("type", "session.started"));
        List<OpenAiLiveEventProtocol.Action> closed = protocol.accept(
                new JSONObject().put("type", "session.closed"));

        assertEquals(OpenAiLiveEventProtocol.Kind.SESSION_STARTED, started.get(0).kind());
        assertEquals(OpenAiLiveEventProtocol.Kind.SESSION_CLOSED, closed.get(0).kind());
    }

    @Test
    public void transcriptDeltasPreserveSpeakerAndText() throws Exception {
        OpenAiLiveEventProtocol protocol = new OpenAiLiveEventProtocol();

        OpenAiLiveEventProtocol.Action user = protocol.accept(
                new JSONObject().put("type", "session.input_transcript.delta").put("delta", "Pytanie"))
                .get(0);
        OpenAiLiveEventProtocol.Action assistant = protocol.accept(
                new JSONObject().put("type", "session.output_transcript.delta").put("delta", "Odpowiedź"))
                .get(0);

        assertEquals(OpenAiLiveEventProtocol.Kind.TRANSCRIPT, user.kind());
        assertFalse(user.fromModel());
        assertEquals("Pytanie", user.text());
        assertTrue(assistant.fromModel());
        assertEquals("Odpowiedź", assistant.text());
    }

    @Test
    public void providerErrorKeepsOnlyAValidatedCodeAndNotProviderMessage() throws Exception {
        OpenAiLiveEventProtocol protocol = new OpenAiLiveEventProtocol();
        JSONObject error = new JSONObject().put("code", "invalid_model")
                .put("message", "This must never be shown in diagnostics.");

        OpenAiLiveEventProtocol.Action action = protocol.accept(
                new JSONObject().put("type", "error").put("error", error)).get(0);

        assertEquals(OpenAiLiveEventProtocol.Kind.FAILURE, action.kind());
        assertEquals("OpenAI Live reported an error code: invalid_model", action.text());
        assertFalse(action.text().contains("must never"));
    }

    @Test
    public void functionCallWaitsForCompletedResponseAndIsDeliveredOnce() throws Exception {
        OpenAiLiveEventProtocol protocol = new OpenAiLiveEventProtocol();
        JSONObject toolItem = new JSONObject().put("type", "function_call")
                .put("call_id", "call-7").put("name", "take_photo")
                .put("arguments", "{\"source\":\"camera\"}");
        JSONObject call = new JSONObject().put("type", "response.event").put("delegation_id", "delegation-2")
                .put("event", new JSONObject().put("type", "response.output_item.done").put("item", toolItem));
        JSONObject completed = new JSONObject().put("type", "response.event").put("delegation_id", "delegation-2")
                .put("event", new JSONObject().put("type", "response.completed"));

        assertTrue(protocol.accept(call).isEmpty());
        assertTrue(protocol.accept(call).isEmpty());
        List<OpenAiLiveEventProtocol.Action> actions = protocol.accept(completed);
        assertEquals(1, actions.size());
        OpenAiLiveEventProtocol.Action action = actions.get(0);
        assertEquals(OpenAiLiveEventProtocol.Kind.TOOL_REQUESTED, action.kind());
        assertEquals("delegation-2", action.delegationId());
        assertEquals("call-7", action.callId());
        assertEquals("take_photo", action.name());
        assertEquals("camera", action.arguments().getString("source"));
        assertEquals(OpenAiLiveEventProtocol.Kind.TURN_COMPLETE,
                protocol.accept(completed).get(0).kind());
    }

    @Test
    public void functionOutputResumesTheDelegationBeforeTurnComplete() throws Exception {
        OpenAiLiveEventProtocol protocol = new OpenAiLiveEventProtocol();
        String delegationId = "delegation-cycle";
        String callId = "call-cycle";
        JSONObject toolItem = new JSONObject().put("type", "function_call")
                .put("call_id", callId).put("name", "take_photo")
                .put("arguments", "{\"source\":\"camera\"}");
        JSONObject call = new JSONObject().put("type", "response.event").put("delegation_id", delegationId)
                .put("event", new JSONObject().put("type", "response.output_item.done").put("item", toolItem));
        JSONObject completed = new JSONObject().put("type", "response.event").put("delegation_id", delegationId)
                .put("event", new JSONObject().put("type", "response.completed"));

        assertTrue(protocol.accept(call).isEmpty());
        OpenAiLiveEventProtocol.Action requested = protocol.accept(completed).get(0);
        assertEquals(OpenAiLiveEventProtocol.Kind.TOOL_REQUESTED, requested.kind());
        assertEquals(callId, requested.callId());

        List<JSONObject> outputEvents = OpenAiLiveSessionProtocol.toolOutputEvents(
                requested.callId(), new JSONObject().put("success", true));
        assertEquals("response.item.create", outputEvents.get(0).getString("type"));
        JSONObject output = outputEvents.get(0).getJSONObject("item");
        assertEquals("function_call_output", output.getString("type"));
        assertEquals(callId, output.getString("call_id"));
        assertEquals("response.create", outputEvents.get(1).getString("type"));

        List<OpenAiLiveEventProtocol.Action> finalActions = protocol.accept(completed);
        assertEquals(1, finalActions.size());
        assertEquals(OpenAiLiveEventProtocol.Kind.TURN_COMPLETE, finalActions.get(0).kind());
    }
}
