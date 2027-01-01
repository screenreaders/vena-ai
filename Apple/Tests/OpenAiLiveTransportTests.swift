import Foundation
import XCTest
#if canImport(ProactiviewMeta)
@testable import ProactiviewMeta
#elseif canImport(Proactiview)
@testable import Proactiview
#endif

final class OpenAiLiveTransportTests: XCTestCase {
    func testSessionRequestUsesJsonEnvelopeAndAuthorizationHeaderOnly() throws {
        let key = "synthetic-openai-key"
        let session: [String: Any] = ["model": "gpt-live-1.2"]
        let request = try OpenAiLiveSessionProtocol.makeRequest(apiKey: key, session: session, sdp: "v=0\r\n")
        XCTAssertEqual(request.url?.absoluteString, "https://api.openai.com/v1/live/sessions")
        XCTAssertEqual(request.httpMethod, "POST")
        XCTAssertEqual(request.value(forHTTPHeaderField: "Authorization"), "Bearer \(key)")
        XCTAssertEqual(request.value(forHTTPHeaderField: "Content-Type"), "application/json")
        XCTAssertFalse(request.url?.absoluteString.contains(key) ?? true)
        let payload = try XCTUnwrap(request.httpBody)
        let root = try XCTUnwrap(JSONSerialization.jsonObject(with: payload) as? [String: Any])
        let sentSession = try XCTUnwrap(root["session"] as? [String: Any])
        let transport = try XCTUnwrap(root["transport"] as? [String: Any])
        XCTAssertEqual(sentSession["model"] as? String, "gpt-live-1.2")
        XCTAssertEqual(transport["type"] as? String, "webrtc")
        XCTAssertEqual(transport["sdp"] as? String, "v=0\r\n")
    }

    func testParsesSessionJsonSdpAnswerAndRejectsMalformedPayload() throws {
        let answer = "v=0\r\na=answer\r\n"
        let payload = try JSONSerialization.data(withJSONObject: [
            "session": ["id": "live_test"],
            "transport": ["type": "webrtc", "sdp": answer]
        ])
        XCTAssertEqual(try OpenAiLiveSessionProtocol.answer(from: payload), answer)
        XCTAssertThrowsError(try OpenAiLiveSessionProtocol.answer(from: Data("{}".utf8)))
    }

    func testOpenAIKeyNormalizationRejectsEmptyAndWhitespace() throws {
        XCTAssertEqual(try OpenAIAPIKeyStore.normalize("  synthetic-key  "), "synthetic-key")
        XCTAssertThrowsError(try OpenAIAPIKeyStore.normalize("  \n "))
        XCTAssertThrowsError(try OpenAIAPIKeyStore.normalize("bad key"))
        XCTAssertThrowsError(try OpenAIAPIKeyStore.normalize("bad\nkey"))
    }

    func testTypedTextUsesResponsesInputAndRequestsAReply() throws {
        let events = OpenAiLiveEventProtocol.userTextEvents("Find the blue folder")
        XCTAssertEqual(events.count, 2)
        XCTAssertEqual(events[0]["type"] as? String, "response.item.create")
        let item = try XCTUnwrap(events[0]["item"] as? [String: Any])
        XCTAssertEqual(item["type"] as? String, "message")
        XCTAssertEqual(item["role"] as? String, "user")
        let content = try XCTUnwrap(item["content"] as? [[String: Any]])
        XCTAssertEqual(content.first?["type"] as? String, "input_text")
        XCTAssertEqual(content.first?["text"] as? String, "Find the blue folder")
        XCTAssertEqual(events[1]["type"] as? String, "response.create")
    }

    func testDelegatedFunctionArgumentsReachLocalTools() throws {
        let tool = try XCTUnwrap(OpenAiLiveEventProtocol.toolCall(from: [
            "type": "function_call",
            "call_id": "call-light",
            "name": "set_device_light",
            "arguments": #"{"enabled":true}"#
        ]))
        XCTAssertEqual(tool.id, "call-light")
        XCTAssertEqual(tool.name, "set_device_light")
        XCTAssertEqual(tool.enabled, true)
    }

    func testMalformedDelegatedFunctionArgumentsAreRejected() {
        XCTAssertNil(OpenAiLiveEventProtocol.toolCall(from: [
            "type": "function_call",
            "call_id": "call-light",
            "name": "set_device_light",
            "arguments": "not-json"
        ]))
    }

    func testHttpErrorDescriptionDoesNotEchoResponseOrKey() {
        let secret = "synthetic-private-value"
        let message = OpenAiLiveError.httpStatus(401).errorDescription ?? ""
        XCTAssertFalse(message.contains(secret))
        XCTAssertEqual(message, "OpenAI Live request failed with HTTP 401.")
    }
}
