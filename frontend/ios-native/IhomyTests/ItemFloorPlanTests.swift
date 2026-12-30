import Foundation
import XCTest
@testable import Ihomy

final class ItemFloorPlanTests: XCTestCase {
    func testSceneEventsOnlyAcceptExpectedSelectionsAndExactIDs() {
        let batch = ["ready/0", "device/9007199254740993", "room/5", "device/9007199254740993", "fault/0"]
        XCTAssertEqual(batch.compactMap(ItemSceneEvent.init), [
            .ready, .pick("device", 9007199254740993), .pick("room", 5), .pick("device", 9007199254740993), .fault
        ])
        for text in ["control/4", "room/0", "ready/1", "device/-1", "room/001", "device/9223372036854775808",
                     "fault/+0", "room/2/3", "已选择设备"] {
            XCTAssertNil(ItemSceneEvent(text))
        }
    }

    @MainActor
    private func makeStore() throws -> ItemStore {
        let suite = "ihomy.item.test.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage(), theme: ThemeStore(defaults: defaults))
        defaults.removePersistentDomain(forName: suite)
        env.session.accessToken = makeTestToken(expOffset: 7200)
        env.session.state = .authenticated
        let store = ItemStore(env: env)
        let decoder = JSONDecoder()
        store.houses = try decoder.decode([ItemHouse].self, from: Data(#"[{"id":1},{"id":2}]"#.utf8))
        store.allRooms = try decoder.decode([ItemRoom].self, from: Data(
            #"[{"id":11,"houseId":1,"floor":1},{"id":22,"houseId":2,"floor":-1},{"id":23,"houseId":2,"floor":-2}]"#.utf8
        ))
        store.currentHouseId = 1
        return store
    }

    @MainActor
    func testHouseChangeRequestsOnlyTheDefaultFloorAndFailedSwitchCanRetry() async throws {
        defer { StubURLProtocol.handler = nil }
        let store = try makeStore()
        let loaded = expectation(description: "只请求新房子的默认楼层")
        loaded.assertForOverFulfill = true
        StubURLProtocol.handler = { request in
            let url = try XCTUnwrap(request.url)
            XCTAssertEqual(url.path, "/api/item/floor-plan")
            let query = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
            XCTAssertEqual(query.first { $0.name == "houseId" }?.value, "2")
            XCTAssertEqual(query.first { $0.name == "floor" }?.value, "-1")
            loaded.fulfill()
            return stubJSON(#"{"code":0,"data":{"houseId":2,"floor":-1,"rooms":[{"id":22,"floor":-1,"geometry":"[{\"x\":0,\"y\":0},{\"x\":2,\"y\":0},{\"x\":2,\"y\":2}]"}],"items":[{"id":51,"furnitureId":10},{"id":52,"roomId":22}]}}"#)
        }
        await store.selectHouse(2)
        await fulfillment(of: [loaded], timeout: 3)
        XCTAssertEqual(store.floors, [-1, -2])
        XCTAssertTrue(store.floorReady)
        XCTAssertEqual(store.floorPlan?.safeRooms.first?.id, 22)
        XCTAssertTrue(store.visibleFloorItems.isEmpty)
        store.selectedFurnitureId = 10
        XCTAssertEqual(store.visibleFloorItems.map(\.id), [51])
        store.selectedFurnitureId = nil
        store.focusedItemId = 52
        XCTAssertEqual(store.visibleFloorItems.map(\.id), [52])
        store.clearSearch()
        XCTAssertTrue(store.visibleFloorItems.isEmpty)
        store.pendingPresetType = "DESK"
        StubURLProtocol.handler = { _ in stubJSON(#"{"code":500,"message":"QA unavailable"}"#) }
        try await reviewFloorSwitch(store, confirm: false)
        XCTAssertEqual(store.currentFloor, -1)
        XCTAssertEqual(store.pendingPresetType, "DESK")
        XCTAssertTrue(store.floorReady)
        try await reviewFloorSwitch(store, confirm: true)
        XCTAssertFalse(store.floorReady)
        XCTAssertFalse(store.floorLoading)
        XCTAssertNotNil(store.floorError)
        XCTAssertNil(store.floorPlan)
        XCTAssertNil(store.pendingPresetType)

        StubURLProtocol.handler = { _ in
            stubJSON(#"{"code":0,"data":{"houseId":2,"floor":-2,"rooms":[{"id":23,"floor":-2}]}}"#)
        }
        let retried = await store.loadFloorPlan()
        XCTAssertTrue(retried)
        XCTAssertTrue(store.floorReady)
        XCTAssertNil(store.floorError)
        XCTAssertEqual(store.floorPlan?.safeRooms.first?.id, 23)
    }

    @MainActor
    func testHouseGrantReadFailureAndUnlistedGrantAreNotAnEmptySelection() async throws {
        defer { StubURLProtocol.handler = nil }
        let store = try makeStore()
        store.houses[0].planVersion = 7
        StubURLProtocol.handler = { request in
            if request.url?.path == "/api/auth/families" {
                return stubJSON(#"{"code":0,"data":[{"familyId":2,"name":"甲"}]}"#)
            }
            return stubJSON(#"{"code":0,"data":[{"familyId":2},{"familyId":3}]}"#)
        }
        let loaded = await store.openHouseShare(houseId: 1)
        XCTAssertTrue(loaded.loaded)
        XCTAssertNil(loaded.errorText)
        XCTAssertEqual(loaded.version, 7)
        XCTAssertEqual(loaded.checked, Set([2]))
        XCTAssertEqual(loaded.original.map(\.familyId), [2,3])
        StubURLProtocol.handler = { _ in stubJSON(#"{"code":500,"message":"QA unavailable"}"#) }
        let failed = await store.openHouseShare(houseId: 1)
        XCTAssertTrue(failed.loaded)
        XCTAssertNotNil(failed.errorText)
        XCTAssertTrue(failed.candidates.isEmpty)
    }

    #if DEBUG && targetEnvironment(simulator)
    @MainActor
    func testSceneFixtureProjectsSameManualPointBeforeAndAfterReturningFromMap() throws {
        let store = try makeStore()
        try store.loadMapFixture(scene: true)
        let plan = try XCTUnwrap(store.floorPlan)
        let result = try XCTUnwrap(plan.sceneItems("KEY").first)
        XCTAssertEqual(result.id, 19)
        XCTAssertEqual(result.path, "1F › 厨房 › 测试餐柜 › 第二格")
        let scene = ItemSceneProjection(plan, focus: result.id, outlines: store.outlines)
        XCTAssertEqual(scene.description, "备用钥匙 › 厨房 › 测试餐柜 › 第二格 › 手动标点")
        let point = try XCTUnwrap(scene.target?.point)
        XCTAssertEqual(point.x, 171.4, accuracy: 0.001)
        XCTAssertEqual(point.y, 123.8, accuracy: 0.001)
        store.focusedItemId = result.id
        let reopened = ItemSceneProjection(plan, focus: store.focusedItemId, outlines: store.outlines)
        XCTAssertEqual(reopened.description, scene.description)
        XCTAssertEqual(reopened.target?.point, point)
    }
    #endif

    @MainActor
    func testInventoryDoesNotGrantWriteAccessToABootingSessionWithAToken() throws {
        let store = try makeStore()
        let row = #"{"id":11,"can_edit":1,"check_mark":true}"#
        store.items = [try JSONDecoder().decode(ItemRow.self, from: Data(row.utf8))]
        store.env.session.state = .booting
        store.selectMode = true
        store.togglePick(11)
        store.tidyFilter = .mark
        XCTAssertTrue(store.selectedIds.isEmpty)
        XCTAssertTrue(store.itemDirectory.rows.isEmpty)
    }

    @MainActor
    func testMapOpenedFromInventoryKeepsFilterSelectionAndRowAfterReturn() async throws {
        let store = try makeStore()
        let rows = #"""
            [
                {"id":10,"room_id":11,"house_id":1,"floor":1,"location_level":"room","can_map":1,"can_edit":1,"check_mark":true},
                {"id":11,"room_id":11,"house_id":1,"floor":1,"location_level":"room","can_map":1,"can_edit":1},
                {"id":12,"room_id":11,"house_id":1,"floor":1,"location_level":"room","can_map":1,"can_edit":1,"check_mark":true}
            ]
            """#
        store.items = try JSONDecoder().decode([ItemRow].self, from: Data(rows.utf8))
        store.listMode = true
        store.selectMode = true
        store.togglePick(11)
        store.tidyFilter = .mark
        StubURLProtocol.handler = { _ in
            stubJSON(#"{"code":0,"data":{"houseId":1,"floor":1,"rooms":[{"id":11,"floor":1}],"items":[{"id":10,"roomId":11},{"id":12,"roomId":11}]}}"#)
        }
        defer { StubURLProtocol.handler = nil }
        await store.locateItem(store.items[0])
        XCTAssertTrue(store.returnToList)
        XCTAssertFalse(store.listMode)
        XCTAssertEqual(store.mapMatches.map(\.id), [10, 12])
        XCTAssertEqual(store.focusedItemId, 10)
        await store.stepHit(1)
        XCTAssertEqual(store.focusedItemId, 12)
        store.backToList()
        XCTAssertTrue(store.listMode)
        XCTAssertEqual(store.listAnchor, 12)
        XCTAssertEqual(store.selectedIds, [11])
        XCTAssertEqual(store.itemDirectory.hidden, 1)
        StubURLProtocol.handler = { _ in stubJSON(#"{"code":500,"message":"QA unavailable"}"#) }
        await store.locateItem(store.items[0])
        XCTAssertTrue(store.listMode)
        XCTAssertFalse(store.returnToList)
        XCTAssertEqual(store.listAnchor, 10)
        XCTAssertEqual(store.tidyFilter, .mark)
    }

    @MainActor
    func testCancelledConfirmationCannotCloseTheNextDraftQuestion() async throws {
        let store = try makeStore()
        let pending = Task { @MainActor in await store.ask("放弃草稿", "旧操作") }
        for _ in 0..<100 where store.question == nil { try await Task.sleep(for: .milliseconds(10)) }
        let oldId = try XCTUnwrap(store.question?.id)
        pending.cancel()
        for _ in 0..<100 where store.question != nil { try await Task.sleep(for: .milliseconds(10)) }
        XCTAssertNil(store.question)
        store.answer(false, id: oldId)
        let accepted = await pending.value
        XCTAssertFalse(accepted)

        let next = Task { @MainActor in await store.ask("确认位置", "新操作") }
        for _ in 0..<100 where store.question == nil { try await Task.sleep(for: .milliseconds(10)) }
        let newId = try XCTUnwrap(store.question?.id)
        store.answer(false, id: oldId)
        XCTAssertEqual(store.question?.id, newId)
        store.answer(true, id: newId)
        let resolved = await next.value
        XCTAssertTrue(resolved)
    }

    @MainActor
    private func reviewFloorSwitch(_ store: ItemStore, confirm: Bool) async throws {
        let task = Task { @MainActor in await store.switchFloor(-2) }
        for _ in 0..<100 {
            if let question = store.question {
                XCTAssertEqual(store.currentFloor, -1)
                store.answer(confirm, id: question.id)
                await task.value
                return
            }
            try await Task.sleep(for: .milliseconds(20))
        }
        task.cancel()
        XCTFail("换层前没有询问是否放弃未摆放的家具")
    }

    func testMinimapTapCentersTheSamePointAtEveryZoomAndClampsLetterboxing() throws {
        for room in [CGRect(x: -310, y: 120, width: 820, height: 95),
                     CGRect(x: 70, y: -90, width: 95, height: 620)] {
            let size = CGSize(width: 366, height: 540)
            let map = try XCTUnwrap(ItemMinimapLayout(bounds: room, viewport: size, editing: false))
            let target = CGPoint(x: room.minX + 30, y: room.maxY - 5)
            for scale: CGFloat in [0.08, 1, 2.4, 12] {
                let offset = map.centeredOffset(at: map.point(target), viewScale: scale)
                let screen = ItemGeometry.screen(target, scale: scale, offset: offset)
                XCTAssertEqual(screen.x, size.width / 2, accuracy: 0.001)
                XCTAssertEqual(screen.y, size.height / 2, accuracy: 0.001)
                let corner = map.centeredOffset(at: .zero, viewScale: scale)
                XCTAssertEqual(corner.x, size.width / 2 - room.minX * scale, accuracy: 0.001)
                XCTAssertEqual(corner.y, size.height / 2 - room.minY * scale, accuracy: 0.001)
            }
        }
    }

    func testMinimapStaysClearOfControlsAfterDragFoldAndResize() throws {
        let room = CGRect(x: 20, y: 40, width: 500, height: 250)
        for size in [CGSize(width: 296, height: 312), CGSize(width: 366, height: 596),
                     CGSize(width: 902, height: 580), CGSize(width: 692, height: 192)] {
            for editing in [false, true] {
                let map = try XCTUnwrap(ItemMinimapLayout(bounds: room, viewport: size, editing: editing))
                let zoom = CGRect(x: 10, y: 10, width: editing ? 180 : 136, height: 48)
                let bottom = CGRect(x: 0, y: size.height - 70, width: size.width, height: 70)
                for folded in [true, false] {
                    let panel = map.panelSize(folded: folded)
                    let initial = map.origin(nil, folded: folded)
                    XCTAssertEqual(initial.x + panel.width, size.width - 10, accuracy: 0.001)
                    XCTAssertEqual(initial.y, 10)
                    for saved in [initial, .zero, CGPoint(x: -200, y: 74), CGPoint(x: 1340, y: 880)] {
                        let frame = CGRect(origin: map.origin(saved, folded: folded), size: panel)
                        XCTAssertTrue(CGRect(origin: .zero, size: size).contains(frame))
                        XCTAssertFalse(frame.intersects(zoom))
                        XCTAssertFalse(frame.intersects(bottom))
                    }
                }
            }
        }
        XCTAssertNil(ItemMinimapLayout(bounds: room, viewport: CGSize(width: 210, height: 110), editing: true))
        XCTAssertNil(ItemMinimapLayout(bounds: .zero, viewport: CGSize(width: 320, height: 490), editing: false))
    }

    func testFirstFitUsesEightyFivePercentOnPhoneAndTablet() {
        let room = CGRect(x: -30, y: 120, width: 420, height: 310)
        for size in [CGSize(width: 350, height: 650), CGSize(width: 900, height: 530)] {
            let fit = ItemGeometry.fitTransform(content: room, viewSize: size)
            let coverage = max(room.width * fit.scale / size.width, room.height * fit.scale / size.height)
            XCTAssertEqual(coverage, 0.85, accuracy: 0.001)
            XCTAssertEqual(room.midX * fit.scale + fit.offset.x, size.width * 0.5, accuracy: 0.001)
            XCTAssertEqual(room.midY * fit.scale + fit.offset.y, size.height * 0.5, accuracy: 0.001)
        }
    }

    @MainActor
    func testOldFloorCannotBecomeVisibleAfterSelectionChanges() async throws {
        defer { StubURLProtocol.handler = nil }
        let store = try makeStore()
        let started = expectation(description: "等待一楼")
        let resume = DispatchSemaphore(value: 0)
        StubURLProtocol.handler = { _ in
            started.fulfill()
            _ = resume.wait(timeout: .now() + 4)
            return stubJSON(#"{"code":0,"data":{"houseId":1,"floor":1,"rooms":[{"id":11}]}}"#)
        }
        let request = Task { await store.loadFloorPlan() }
        await fulfillment(of: [started], timeout: 3)
        store.currentHouseId = 2
        store.currentFloor = -1
        resume.signal()
        let accepted = await request.value
        XCTAssertFalse(accepted)
        XCTAssertFalse(store.floorReady)
        XCTAssertNil(store.floorPlan)
        XCTAssertNil(store.floorError)
        XCTAssertFalse(store.floorLoading)
    }
}
