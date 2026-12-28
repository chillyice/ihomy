import XCTest
@testable import Ihomy

final class ItemPlanContractTests: XCTestCase {
    func testPinHistoryNeedsTheExactPlanRevisionAfterSave() throws {
        let decoder = JSONDecoder()
        let old = try decoder.decode(
            ItemFloorPlanResponse.self,
            from: Data(#"{"houseId":3,"floor":0,"planVersion":5}"#.utf8))
        var fresh = try decoder.decode(
            ItemFloorPlanResponse.self,
            from: Data(
                #"{"houseId":3,"floor":0,"planVersion":6,"items":[{"id":7,"relX":0,"relY":1,"markSource":"MANUAL"}]}"#.utf8
            ))
        XCTAssertTrue(fresh.follows(old))
        XCTAssertFalse(old.follows(nil))
        XCTAssertEqual(fresh.safeItems.first?.confirmedPin, ItemPoint(x: 0, y: 1))
        var item = try XCTUnwrap(fresh.safeItems.first)
        item.markSource = nil
        XCTAssertNil(item.confirmedPin)
        fresh.planVersion = 7
        XCTAssertFalse(fresh.follows(old))
        fresh.planVersion = .max
        XCTAssertFalse(fresh.follows(fresh))
    }

    func testVoiceQuestionsAndDuplicateTargetsNeedExplicitChoices() throws {
        XCTAssertFalse(ItemRegistration.shouldRegister("备用钥匙放哪里了"))
        XCTAssertFalse(ItemRegistration.shouldRegister("钥匙"))
        XCTAssertTrue(ItemRegistration.shouldRegister("把钥匙放入玄关柜"))
        let reg = try JSONDecoder().decode(
            ItemRegistration.self,
            from: Data(
                #"{"plan":{"name":"钥匙","furnitureId":10},"matches":[],"requiresConfirmation":true}"#.utf8
            ))
        let cabinets = try JSONDecoder().decode(
            [ItemFurniture].self,
            from: Data(
                #"[{"id":10,"name":"玄关柜","familyId":42,"roomId":7},{"id":11,"name":" 玄关柜 ","familyId":43,"roomId":9}]"#.utf8
            ))
        XCTAssertNil(reg.uniqueTarget(rooms: [], furniture: cabinets))
        let target = try XCTUnwrap(reg.uniqueTarget(rooms: [], furniture: [cabinets[0]]))
        XCTAssertEqual(target.furniture, 10)
        XCTAssertEqual(target.room, 7)
        XCTAssertTrue(ItemRegistration.accepts(owner: 42, home: 43, room: nil, furniture: cabinets[0]))
        XCTAssertFalse(ItemRegistration.accepts(owner: 42, home: 43, room: nil, furniture: cabinets[1]))
        XCTAssertFalse(ItemRegistration.accepts(owner: 42, home: 43, room: nil, furniture: nil))
    }

    func testViewportOnlyReturnsToUnchangedDrawingAndScreenSize() {
        let size = CGSize(width: 375, height: 610)
        let bounds = CGRect(x: -10, y: 0, width: 420, height: 320)
        let view = ItemViewport(scale: 1.8, offset: CGPoint(x: 10, y: 40), size: size, bounds: bounds)
        XCTAssertTrue(view.matches(size, bounds: bounds))
        XCTAssertFalse(view.matches(CGSize(width: 610, height: 375), bounds: bounds))
        XCTAssertFalse(view.matches(size, bounds: bounds.offsetBy(dx: 20, dy: 0)))
        XCTAssertFalse(view.matches(size, bounds: nil))
    }

    let study = ItemGeometry.template(360, 320)
    let bedroom = ItemGeometry.template(480, 320).map { CGPoint(x: $0.x + 360, y: $0.y) }

    func testPointGroupsAndRoomTitlesStayClearOfFurniture() throws {
        let pins = [
            ItemMapPin(item: 8, furniture: 2, point: .zero, title: "门匙"),
            ItemMapPin(item: 7, furniture: 2, point: CGPoint(x: 8, y: 5), title: "钥匙"),
            ItemMapPin(item: 9, furniture: 3, point: .zero, title: "车钥匙"),
        ]
        let groups = ItemGeometry.pinGroups(pins, radius: 26)
        XCTAssertEqual(groups.map { $0.map(\.item) }, [[7, 8], [9]])
        let box = CGRect(x: 10, y: 10, width: 80, height: 48)
        let shelf = try XCTUnwrap(ItemGeometry.cabinetTitle(box, avoiding: [CGPoint(x: 50, y: 43)]))
        XCTAssertLessThan(shelf.y, 30)
        XCTAssertEqual(ItemGeometry.caption("家庭玄关柜子", width: 44, font: 11), "家庭玄…")
        let outline = ItemGeometry.corners(CGRect(x: 0, y: 0, width: 100, height: 110))
        let title = try XCTUnwrap(ItemGeometry.roomTitle(outline, avoiding: [box], size: CGSize(width: 60, height: 32)))
        XCTAssertGreaterThanOrEqual(title.y, 74)
        XCTAssertNil(ItemGeometry.roomTitle(outline, avoiding: [box], size: CGSize(width: 200, height: 32)))
    }

    func testFocusInThinLRoomIsInterior() {
        let points = [(0, 0), (300, 0), (300, 10), (10, 10), (10, 400), (0, 400)].map { CGPoint(x: $0.0, y: $0.1) }
        let chosen = ItemGeometry.interiorPoint(points)
        XCTAssertTrue(ItemGeometry.contains(chosen, points))
        XCTAssertFalse(ItemGeometry.onBoundary(chosen, points))
    }

    func testTapSelectionAndSnapResolveAmbiguousWallsDifferently() {
        let rooms: RoomOutlines = [1: study, 2: bedroom]
        let origin = CGPoint(x: 355, y: 4)
        XCTAssertEqual(ItemGeometry.nearTargets(origin, rooms: rooms, radius: 18, selecting: false).count, 1)
        let walls = ItemGeometry.nearTargets(CGPoint(x: 352, y: 110), rooms: rooms, radius: 18, selecting: true)
        XCTAssertEqual(walls.map(\.room), [1, 2])
        XCTAssertTrue(walls.allSatisfy { !$0.vertex })
        let gap: RoomOutlines = [1: study, 2: bedroom.map { CGPoint(x: $0.x + 26, y: $0.y) }]
        let touch = CGPoint(x: 373, y: 110)
        XCTAssertEqual(ItemGeometry.nearTargets(touch, rooms: gap, radius: 18, selecting: false).count, 2)
        XCTAssertTrue(ItemGeometry.nearTargets(touch, rooms: gap, radius: 12, selecting: false).isEmpty)
    }

    func testCornerDistanceAndLimits() {
        let path = ItemGeometry.insertCorner(study, edge: 0, pixels: 124.5)
        XCTAssertEqual(path.count, 5)
        XCTAssertEqual(path[1], CGPoint(x: 124.5, y: 0))
        XCTAssertEqual(ItemGeometry.area(path), ItemGeometry.area(study))
        XCTAssertNil(ItemGeometry.badWall(path))
        for input: CGFloat in [-1, 0, 360, 361, .nan] {
            XCTAssertTrue(ItemGeometry.insertCorner(study, edge: 0, pixels: input).isEmpty)
        }
    }

    func testFurniturePlacementRequiresChoiceAndRetainsMetres() throws {
        func furniture(_ fields: String) throws -> ItemFurniture {
            try JSONDecoder().decode(ItemFurniture.self, from: Data(fields.utf8))
        }
        let hidden = try furniture(#"{"id":42,"x":10,"y":50,"w":120,"h":60}"#)
        let placed = try furniture(#"{"id":42,"roomId":9,"x":0,"y":0,"w":180,"h":90}"#)
        XCTAssertFalse(hidden.hasGeometry)
        XCTAssertNil(hidden.box)
        let size = CGSize(width: 1.2, height: 0.6)
        for f in [nil, hidden, placed] {
            XCTAssertEqual(ItemGeometry.furnitureMetres(f, type: "衣柜", sourceScale: 150), size)
        }
        let overlap: RoomOutlines = [10: study, 9: ItemGeometry.template(150, 160)]
        XCTAssertEqual(ItemGeometry.placementRooms(CGPoint(x: 65, y: 60), in: overlap), [9, 10])
        XCTAssertEqual(ItemGeometry.placementRooms(CGPoint(x: 200, y: 60), in: overlap), [10])
        XCTAssertEqual(ItemGeometry.placementRooms(CGPoint(x: -10, y: 60), in: overlap), [])
        let room = ItemGeometry.template(400, 300, cutW: 100, cutH: 150)
        let rect = CGRect(x: 208, y: 24, width: 80, height: 40)
        let near = try XCTUnwrap(ItemGeometry.nearestFurnitureWall(rect, room))
        XCTAssertEqual(near.distance, 12)
        XCTAssertEqual(near.box.maxX, 300)
        XCTAssertTrue(ItemGeometry.fits(near.box, room))
        XCTAssertFalse(ItemGeometry.fits(rect.offsetBy(dx: 30, dy: 0), room))
    }

    func testNotchesAndExactInput() {
        for (corner, p) in [
            ("NE", CGPoint(x: 350, y: 60)), ("NW", CGPoint(x: 70, y: 60)),
            ("SE", CGPoint(x: 350, y: 180)), ("SW", CGPoint(x: 70, y: 180)),
        ] {
            let path = ItemGeometry.template(400, 300, cutW: 100, cutH: 150, corner: corner)
            XCTAssertNil(ItemGeometry.badWall(path))
            XCTAssertEqual(ItemGeometry.area(path) / 10000, 10.50)
            XCTAssertFalse(ItemGeometry.contains(p, path))
        }
        XCTAssertEqual(ItemGeometry.metres("420", cm: true), 4.2)
        XCTAssertEqual(ItemGeometry.metres("4.123"), 4.123)
        XCTAssertNil(ItemGeometry.metres("4.1234"))
    }

    func testSketchAndCorner() {
        var sketch = ItemSketch()
        for i in [0, 2, 1, 3] { sketch.add(study[i]) }
        XCTAssertNotNil(sketch.invalid)
        sketch.step(false)
        XCTAssertNil(sketch.invalid)
        sketch.step(true)
        XCTAssertNotNil(sketch.invalid)
        sketch.step(false)
        sketch.step(false)
        sketch.step(false)
        study.dropFirst().forEach { sketch.add($0) }
        XCTAssertNil(ItemGeometry.badWall(sketch.points))
        let moved = ItemGeometry.moveCorner(study, index: 1, to: CGPoint(x: 420, y: 40), rightAngle: true)
        XCTAssertEqual(moved[2].x, 420)
        XCTAssertEqual(moved[0].y, 40)
    }

    func testWallAndPartial() throws {
        let path = ItemGeometry.resizeWall(study, 0, pixels: 420, fixedEnd: false)
        let result = ItemGeometry.edit([1: study, 2: bedroom], id: 1, after: path)
        XCTAssertTrue(result.valid)
        XCTAssertTrue(result.overlaps.isEmpty && result.review.isEmpty)
        let adjusted = try XCTUnwrap(result.changes[2])
        XCTAssertEqual(path[1], adjusted[0])
        XCTAssertEqual(path[2], adjusted[3])
        XCTAssertEqual(ItemGeometry.area(path) / 10000, 13.44, accuracy: 0.0001)
        XCTAssertEqual(ItemGeometry.area(adjusted) / 10000, 13.44, accuracy: 0.0001)
        let fixed = ItemGeometry.resizeWall(study, 0, pixels: 420, fixedEnd: true)
        XCTAssertEqual(fixed[1], study[1])
        let half = bedroom.map { CGPoint(x: $0.x, y: $0.y * 0.5) }
        let review = ItemGeometry.edit([1: study, 2: half], id: 1, after: path)
        XCTAssertNil(review.changes[2])
        XCTAssertTrue(review.review.contains(2))
        XCTAssertTrue(review.overlaps.contains(2))
        XCTAssertNil(ItemGeometry.edit([1: study, 2: bedroom], id: 1, after: path, isolated: true).changes[2])
    }

    func testNoFabricatedPins() throws {
        let source = #"{"id":37,"roomId":7,"markSource":"MANUAL","relX":0,"relY":0}"#
        var item = try JSONDecoder().decode(ItemFloorItem.self, from: Data(source.utf8))
        func anchor() -> (point: CGPoint, level: String)? {
            ItemGeometry.anchor(item, rooms: [7: study], furniture: [], boxes: [:])
        }
        XCTAssertEqual(anchor()?.point, .zero)
        XCTAssertEqual(anchor()?.level, "point")
        item.relX = 0.5
        item.relY = 0.5
        XCTAssertEqual(anchor()?.level, "point")
        item.markSource = nil
        XCTAssertEqual(anchor()?.level, "room")
        item.relX = nil
        item.relY = nil
        XCTAssertEqual(anchor()?.level, "room")
        let shape = ItemGeometry.template(400, 300, cutW: 100, cutH: 150)
        XCTAssertNil(ItemGeometry.pin(ItemPoint(x: 0.95, y: 0.2), in: shape))
        XCTAssertTrue(ItemGeometry.fits(CGRect(x: 0, y: 0, width: 100, height: 100), shape))
        XCTAssertFalse(ItemGeometry.fits(CGRect(x: 200, y: 50, width: 150, height: 200), shape))
    }

    func testTidyViewExcludesReadOnlyRowsAndKeepsHiddenSelectionCount() throws {
        let data = #"""
            [
                {"id":9007199254740992,"name":"随身物品","can_edit":1},
                {"id":9007199254740993,"name":"钥匙","can_edit":1,"furniture_id":5,"check_mark":true},
                {"id":30,"name":"只读","can_edit":0,"check_mark":true,"check_anchor":1,"outside":true},
                {"id":31,"name":"书桌上的笔","can_edit":1,"room_id":7,"furniture_id":6,"check_anchor":1,"outside":true},
                {"id":32,"name":"未标点","can_edit":1,"room_id":7}
            ]
            """#
        let rows = try JSONDecoder().decode([ItemRow].self, from: Data(data.utf8))
        let places = #"[{"id":5},{"id":6,"roomId":7,"x":0,"y":0,"w":12,"h":8}]"#
        let furniture = try JSONDecoder().decode([ItemFurniture].self, from: Data(places.utf8))
        func view(_ filter: ItemTidyFilter) -> ItemDirectory {
            ItemDirectory(rows: rows, furniture: furniture, filter: filter, selected: [rows[0].id, rows[1].id]) {
                $0.canEdit == 1
            }
        }
        let all = view(.all)
        XCTAssertEqual(all.rows.count, 5)
        XCTAssertNil(all.reasons[30])
        XCTAssertNil(all.reasons[32])
        XCTAssertEqual(all.reasons[31], [.outside, .anchor])
        XCTAssertEqual(view(.review).rows.count, 3)
        XCTAssertEqual(view(.missing).rows.map(\.id), [9007199254740992])
        XCTAssertEqual(view(.unplaced).rows.map(\.id), [9007199254740993])
        XCTAssertEqual(view(.mark).hidden, 1)
        XCTAssertEqual(view(.outside).hidden, 2)
        XCTAssertEqual(view(.anchor).rows.map(\.id), [31])
    }

    func testFinderRanksWithoutInventingLocations() throws {
        let source = #"""
            [{"id":8,"name":"钥匙盒","floor":0,"house_name":"松风家","room_name":"储物间","house_id":12,"room_id":3},
             {"id":8,"name":"钥匙盒"},
             {"id":9,"name":"钥匙","position":"左边"},
             {"id":10,"name":"钥匙盒","floor":0,"house_name":"松风家","room_name":"储物间","house_id":15,"room_id":6},
             {"id":6,"name":"门卡","aliases":"卡， 钥匙"}]
            """#
        let input = try JSONDecoder().decode([ItemRow].self, from: Data(source.utf8))
        let rows = input.orderedItems(query: "钥匙", houseId: 15)
        XCTAssertEqual(rows.map(\.id), [9, 6, 10, 8])
        let scopes = rows.itemScopes
        XCTAssertEqual(scopes.filter { $0.title == "松风家 › 0F › 储物间" }.count, 2)
        let scope = try XCTUnwrap(scopes.first { $0.room == 6 })
        XCTAssertEqual(rows.filter(scope.contains).map(\.id), [10])
    }

    func testHistoricalMarksAreReferencesUntilConfirmed() throws {
        let shape = [CGPoint(x: 0, y: 0), CGPoint(x: 200, y: 0), CGPoint(x: 0, y: 200)]
        func decode(_ x: Double, _ y: Double, manual: Bool = false) throws -> ItemRow {
            let source =
                #"{"id":21,"name":"钥匙","room_id":7,"location_version":12,"mark_source":\#(manual ? "\"MANUAL\"" : "null"),"rel_x":\#(x),"rel_y":\#(y)}"#
            return try JSONDecoder().decode(ItemRow.self, from: Data(source.utf8))
        }
        let old = try decode(0, 0)
        var draft = ItemDraft(row: old)
        XCTAssertNil(draft.pin)
        XCTAssertNil(ItemGeometry.historical(try decode(0.5, 0.5), in: shape))
        XCTAssertNil(ItemGeometry.historical(try decode(0.8, 0.8), in: shape))
        XCTAssertNil(ItemGeometry.historical(try decode(1.1, 0), in: shape))
        let reference = try XCTUnwrap(ItemGeometry.historical(old, in: shape))
        XCTAssertEqual(ItemGeometry.pin(reference, in: shape), .zero)
        draft.pin = reference
        let patch = try draft.patch(existing: old)
        let fields = try XCTUnwrap(JSONSerialization.jsonObject(with: JSONEncoder().encode(patch)) as? [String: Any])
        XCTAssertEqual(fields["markSource"] as? String, "MANUAL")
        let manual = try decode(0.1, 0.7, manual: true)
        XCTAssertNil(ItemGeometry.historical(manual, in: shape))
        draft = ItemDraft(row: manual)
        draft.select(room: 6, furniture: nil, restoring: manual)
        XCTAssertNil(draft.pin)
        draft.select(room: 7, furniture: nil, restoring: manual)
        XCTAssertEqual(draft.pin?.y, 0.7)
    }

    func testQuantityAndExplicitPositionRemoval() throws {
        let source = #"{"id":21,"name":"钥匙","room_id":7,"location_version":12,"position":"第二层"}"#
        let row = try JSONDecoder().decode(ItemRow.self, from: Data(source.utf8))
        func fields(_ clear: Bool) throws -> [String: Any] {
            let moved = try ItemFields.relocate(row, room: 8, furniture: nil, position: " ", clearIfBlank: clear)
            return try XCTUnwrap(JSONSerialization.jsonObject(with: JSONEncoder().encode(moved)) as? [String: Any])
        }
        XCTAssertNil(try fields(false)["clearPosition"])
        XCTAssertNil(try fields(true)["position"])
        XCTAssertEqual(try fields(true)["clearPosition"] as? Bool, true)
        var draft = ItemDraft(row: row)
        for q in ["0", "0.1", "1.20", "99999999.99"] {
            draft.quantity = q
            XCTAssertNoThrow(try draft.patch(existing: row))
        }
        for q in ["-1", "1e-1", "0.001", "100000000", "99999999.999", "NaN"] {
            draft.quantity = q
            XCTAssertThrowsError(try draft.patch(existing: row))
        }
    }

    func testWireFieldsAndLocationPatch() throws {
        let source =
            #"{"id":9007199254740993,"name":"备用钥匙","house_id":5,"room_id":7,"floor":0,"can_map":1,"can_edit":1,"location_level":"point","mark_source":"MANUAL","rel_x":0,"rel_y":0.5,"location_version":12,"image_url":"key.jpg","visibility":"FAMILY","plan_version":41}"#
        let row = try JSONDecoder().decode(ItemRow.self, from: Data(source.utf8))
        XCTAssertEqual(row.id, 9007199254740993)
        XCTAssertTrue(row.canLocate)
        XCTAssertEqual(row.floor, 0)
        var draft = ItemDraft(row: row)
        draft.note = "更新备注"
        let patch = try draft.patch(existing: row)
        let data = try JSONEncoder().encode(patch)
        let keys = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        XCTAssertEqual(Set(keys.keys), Set(["note", "expectedLocationVersion"]))
        draft.select(room: 6, furniture: nil)
        let moved = try draft.patch(existing: row).versioned("request", house: 5, versions: [5: 41], single: false)
        let obj = try XCTUnwrap(JSONSerialization.jsonObject(with: JSONEncoder().encode(moved)) as? [String: Any])
        XCTAssertEqual(obj["markSource"] as? String, "NONE")
        XCTAssertNil(obj["relX"])
        XCTAssertEqual(obj["expectedPlanVersion"] as? Int, 41)
        XCTAssertEqual((obj["expectedPlanVersions"] as? [String: Int])?["5"], 41)
        XCTAssertEqual(
            ItemFloorPlanDoc(raw: #"{"0":{"scale":152.5},"floorOrder":[0],"unknown":1}"#).config(floor: 0).scale, 152.5)
    }
}
