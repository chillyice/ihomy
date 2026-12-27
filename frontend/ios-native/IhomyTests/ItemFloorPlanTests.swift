import Foundation
import XCTest
@testable import Ihomy

final class ItemFloorPlanTests: XCTestCase {
    @MainActor
    private func makeStore() throws -> ItemStore {
        let suite = "ihomy.item.test.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        let env = AppEnvironment(http: makeStubHTTPClient(), storage: MemorySessionStorage(), theme: ThemeStore(defaults: defaults))
        defaults.removePersistentDomain(forName: suite)
        env.session.accessToken = makeTestToken(expOffset: 7200)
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
        await store.switchFloor(-2)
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
