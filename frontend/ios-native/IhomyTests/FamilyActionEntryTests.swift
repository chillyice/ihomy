import Foundation
import UserNotifications
import XCTest
@testable import Ihomy

/// 帐号和响应均来自内存。禁止这些测试写入家庭、创建系统通知或触发真实同步。
final class FamilyActionEntryTests: XCTestCase {
    @MainActor private func environment() async throws -> AppEnvironment {
        let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage())
        let raw = #"{"id":9712001,"familyId":719,"role":"MEMBER"}"#
        env.session.user = try JSONDecoder().decode(AuthUser.self, from: Data(raw.utf8))
        env.session.state = .authenticated
        env.session.accessToken = makeTestToken(expOffset: 3600)
        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.url?.path, "/api/store/agreement")
            let body = #"[{"title":"测试","paragraphs":["正文"]}]"#
            let agreement = #"{"version":"1","edition":"1","sections":{"zh-CN":\#(body),"en":\#(body)}}"#
            return stubJSON(#"{"code":0,"data":{"userId":9712001,"accepted":true,"policy":{"agreement":\#(agreement)}}}"#)
        }
        await env.session.accountGate.reload(in: env)
        XCTAssertEqual(env.session.accountGate.phase, .ready)
        return env
    }

    @MainActor func testGuardDoesNotAffectOrdinaryRequests() async throws {
        defer { StubURLProtocol.handler = nil }
        let env = try await environment()
        var open = true
        let actions = try FamilyActions(env) {
            guard open else { throw CancellationError() }
        }
        let guarded = actions.api
        open = false
        StubURLProtocol.handler = { _ in
            XCTFail("手表已断开，不能发出请求")
            return stubJSON(#"{"code":0,"data":[]}"#)
        }
        do {
            let _: [FamilyShoppingItem] = try await guarded.get("/wish/list")
            XCTFail("授权失效")
        } catch is CancellationError {}
        StubURLProtocol.handler = { _ in stubJSON(#"{"code":0,"data":[]}"#) }
        let list: [FamilyShoppingItem] = try await env.api.get("/wish/list")
        XCTAssertTrue(list.isEmpty)
        env.session.accountGate.reset()
        XCTAssertThrowsError(try FamilyActions(env))
    }

    @MainActor func testReminderRejectsRescheduledAndSharedItems() async throws {
        defer { StubURLProtocol.handler = nil }
        let env = try await environment()
        let actions = try FamilyActions(env)
        let day = IhomyDate.string(Date())
        let key = "TASK:1:" + day
        let good = #"{"id":1,"kind":"TASK","title":"示例事项","date":"\#(day)","time":"07:30","key":"\#(key)"}"#
        let shared = #"{"id":2,"kind":"REMINDER","date":"\#(day)","shared":true,"key":"REMINDER:2:\#(day)"}"#
        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.url?.path, "/api/schedule/occurrences")
            XCTAssertEqual(request.httpMethod, "GET")
            return stubJSON(#"{"code":0,"data":{"items":[\#(good),\#(good),\#(shared)],"truncated":false}}"#)
        }
        let entries = try await actions.today()
        XCTAssertEqual(entries.count, 1)
        let local = try XCTUnwrap(entries.first.flatMap(LocalOccurrence.init))
        let notice = local.notification(scope: actions.scope)
        XCTAssertEqual(notice.content.categoryIdentifier, ReminderNotice.category)
        XCTAssertFalse(notice.content.title.contains("示例事项"))
        XCTAssertFalse(notice.content.body.contains("示例事项"))
        XCTAssertFalse(NotificationRouter.acceptsLocal(notice.content.userInfo, category: ReminderNotice.category,
                                                      activeScope: "720:9712001"))
        do {
            try await actions.complete(key, expectedTitle: "示例事项", expectedStart: .allDay)
            XCTFail("时间变化后不能按旧页面确认")
        } catch FamilyActions.Failure.outdated {}
        env.session.user = nil
        XCTAssertThrowsError(try actions.verify())
    }

    @MainActor func testShoppingDoesNotDuplicateOrFallback() async throws {
        defer { StubURLProtocol.handler = nil }
        let env = try await environment()
        let actions = try FamilyActions(env)
        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.httpMethod, "GET")
            XCTAssertEqual(request.url?.path, "/api/wish/list")
            let row = #"{"id":5,"title":"米","status":"PENDING","visibility":"FAMILY","category":"购物清单","familyId":719}"#
            return stubJSON(#"{"code":0,"data":[\#(row)]}"#)
        }
        let created = try await actions.add(" 米 ")
        XCTAssertFalse(created)
        StubURLProtocol.handler = { request in
            XCTAssertEqual(request.httpMethod, "PUT")
            XCTAssertEqual(request.url?.path, "/api/wish/5/purchase")
            return stubJSON(#"{"code":404,"message":"未找到"}"#, status: 404)
        }
        do {
            try await actions.purchase(id: 5, title: "米")
            XCTFail("旧服务不能退回普通编辑")
        } catch {}
    }

    func testSuspendedPhotoQueueRejectsLateCompletions() throws {
        let id = UUID()
        var queue = PhotoBackupQueue()
        queue.enabled = true
        queue.transfers[id] = "one"
        // 老队列编码时没有可选暂停字段。
        let restored = try JSONDecoder().decode(PhotoBackupQueue.self, from: JSONEncoder().encode(queue))
        XCTAssertNil(restored.suspended)
        queue.suspended = true
        queue.recover(active: [])
        queue.finish(id, result: .success(false))
        let paused = try JSONDecoder().decode(PhotoBackupQueue.self, from: JSONEncoder().encode(queue))
        XCTAssertEqual(paused.suspended, true)
        XCTAssertEqual(paused.pending, ["one"])
        XCTAssertTrue(paused.completed.isEmpty)
        XCTAssertTrue(paused.transfers.isEmpty)
    }
}
