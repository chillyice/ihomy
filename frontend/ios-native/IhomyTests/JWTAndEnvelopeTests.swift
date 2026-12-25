import Foundation
import XCTest
@testable import Ihomy

final class JWTAndEnvelopeTests: XCTestCase {
    private func makeToken(_ payloadJSON: String) -> String {
        func encode(_ text: String) -> String {
            Data(text.utf8).base64EncodedString()
                .replacingOccurrences(of: "=", with: "")
                .replacingOccurrences(of: "+", with: "-")
                .replacingOccurrences(of: "/", with: "_")
        }
        return "\(encode(#"{"alg":"HS256","typ":"JWT"}"#)).\(encode(payloadJSON)).sig"
    }

    func testExpiredTokenDetected() {
        let token = makeToken(#"{"exp":1000000000}"#)
        XCTAssertTrue(JWT.isExpired(token))
    }

    func testValidTokenNotExpired() {
        let future = Int(Date().timeIntervalSince1970) + 3600
        let token = makeToken("{\"exp\":\(future)}")
        XCTAssertFalse(JWT.isExpired(token))
    }

    func testMalformedTokenIsTreatedAsUnknown() {
        XCTAssertFalse(JWT.isExpired("not-a-jwt"))
        XCTAssertNil(JWT.payload("onlyonepart"))
    }

    func testExpirySkewHonored() {
        let near = Int(Date().timeIntervalSince1970) + 10
        let token = makeToken("{\"exp\":\(near)}")
        XCTAssertTrue(JWT.isExpired(token, skew: 30))
        XCTAssertFalse(JWT.isExpired(token, skew: 0))
    }

    func testDecodeSuccessEnvelope() throws {
        let data = Data(#"{"code":0,"message":"ok","data":{"captchaId":"c1","image":"data:image/png;base64,AA=="}}"#.utf8)
        let envelope = try JSONDecoder().decode(APIEnvelope<CaptchaResponse>.self, from: data)
        XCTAssertEqual(envelope.code, 0)
        XCTAssertEqual(envelope.data?.captchaId, "c1")
    }

    func testDecodeFailureEnvelope() throws {
        let data = Data(#"{"code":401,"message":"请先登录","data":null}"#.utf8)
        let envelope = try JSONDecoder().decode(APIEnvelope<CaptchaResponse>.self, from: data)
        XCTAssertEqual(envelope.code, 401)
        XCTAssertEqual(envelope.message, "请先登录")
        XCTAssertNil(envelope.data)
    }

    func testUserDisplayFields() {
        let user = AuthUser(
            id: 1,
            username: "owner",
            nickname: nil,
            avatar: nil,
            role: "OWNER",
            familyId: 7,
            presenceStatus: nil,
            mustChangePassword: nil,
            isOps: nil,
            permissions: nil,
            bookLevel: nil
        )
        XCTAssertEqual(user.displayName, "owner")
        XCTAssertEqual(user.roleDisplayName, "家长")
    }
}

final class HTTPClientTests: XCTestCase {
    override func tearDown() {
        StubURLProtocol.handler = nil
        super.tearDown()
    }

    func testVoidEndpointAcceptsNullData() async throws {
        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.url?.path, "/api/auth/logout")
            return stubJSON(#"{"code":0,"message":"ok","data":null}"#)
        }
        try await makeStubHTTPClient().postVoid("/auth/logout", body: LogoutRequest(refreshToken: "refresh"))
    }

    func testBusinessErrorPropagates() async {
        StubURLProtocol.handler = { _ in stubJSON(#"{"code":401,"message":"请先登录","data":null}"#) }
        do {
            let _: CaptchaResponse = try await makeStubHTTPClient().get("/auth/captcha")
            XCTFail("应抛出业务错误")
        } catch let error as APIError {
            XCTAssertTrue(error.isUnauthorized)
            XCTAssertEqual(error.localizedDescription, "请先登录")
        } catch {
            XCTFail("错误类型不符: \(error)")
        }
    }

    func testHTTPErrorWithoutEnvelope() async {
        StubURLProtocol.handler = { _ in StubURLProtocol.Stub(status: 502, body: Data("Bad Gateway".utf8)) }
        do {
            let _: CaptchaResponse = try await makeStubHTTPClient().get("/auth/captcha")
            XCTFail("应抛出 HTTP 错误")
        } catch let error as APIError {
            XCTAssertEqual(error, .http(status: 502, message: "Bad Gateway"))
        } catch {
            XCTFail("错误类型不符: \(error)")
        }
    }

    func testMissingDataThrowsEmptyData() async {
        StubURLProtocol.handler = { _ in stubJSON(#"{"code":0,"message":"ok","data":null}"#) }
        do {
            let _: CaptchaResponse = try await makeStubHTTPClient().get("/auth/captcha")
            XCTFail("应抛出 emptyData")
        } catch let error as APIError {
            XCTAssertEqual(error, .emptyData)
        } catch {
            XCTFail("错误类型不符: \(error)")
        }
    }
}
