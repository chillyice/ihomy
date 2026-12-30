import XCTest
@testable import Ihomy

final class ItemPlanContractTests: XCTestCase {
    func testRoomTranslationTracksSharedNormalAndReleasesStuckVertices() throws {
        let a = ItemGeometry.template(400,300)
        let b = ItemGeometry.template(300,120).map { CGPoint(x: $0.x+400,y: $0.y) }
        let c = ItemGeometry.template(300,180).map { CGPoint(x: $0.x+400,y: $0.y+120) }
        let motion = ItemRoomMove(id: 1, rooms: [1:a,2:Array(b.reversed()),3:c,4:a])
        XCTAssertEqual(motion.gaps(CGPoint(x:-20,y:0)).count,2)
        let gap = motion.gaps(CGPoint(x:-20,y:140))
        XCTAssertEqual(gap.count,1)
        XCTAssertEqual(try XCTUnwrap(gap.first).width,20,accuracy:0.001)
        XCTAssertTrue(motion.gaps(CGPoint(x:-20,y:300)).isEmpty)
        XCTAssertTrue(motion.gaps(CGPoint(x:20,y:0)).isEmpty)
        XCTAssertTrue(motion.gaps(CGPoint(x:0,y:30)).isEmpty)
        XCTAssertEqual(motion.offset(CGPoint(x:9,y:0),radius:12).x,0,accuracy:0.001)
        XCTAssertEqual(motion.offset(CGPoint(x:16,y:0),radius:12).x,0,accuracy:0.001)
        XCTAssertEqual(motion.offset(CGPoint(x:19,y:0),radius:12).x,19,accuracy:0.001)
        XCTAssertEqual(motion.offset(CGPoint(x:4,y:0),radius:0).x,4,accuracy:0.001)
    }

    func testSceneSearchUsesVisibleFloorAndClearsUnknownMarkerIDs() throws {
        let json = #"{"houseId":3,"houseName":"家","floor":0,"rooms":[{"id":7,"name":"书房"}],"furnitures":[{"id":6,"roomId":7,"name":"玄关柜"}],"items":[{"id":1,"name":"钥匙扣","roomId":7},{"id":42,"name":"钥匙","aliases":"HOME","furnitureId":6,"position":"第二格"}]}"#
        let plan = try JSONDecoder().decode(ItemFloorPlanResponse.self, from: Data(json.utf8))
        XCTAssertEqual(plan.sceneItems("钥匙").map(\.id), [42,1])
        XCTAssertEqual(plan.sceneItems("书房").map(\.id), [1,42])
        XCTAssertEqual(plan.sceneItems("home").first?.path, "家 › 0F › 书房 › 玄关柜 › 第二格")
        XCTAssertTrue(plan.sceneItems("其他楼层").isEmpty)
        let lamp = #"{"id":9007199254740993,"roomId":7,"anchorVersion":2,"name":"灯名","domain":"light","state":"on","available":true}"#
        let device = try JSONDecoder().decode(ItemPlanDevice.self, from: Data(lamp.utf8))
        let projection = ItemSceneProjection(plan, focus: nil, outlines: [:])
        let data = projection.frameData([device], night: false, pins: true, focus: device.id, room: 8)
        XCTAssertTrue(data.contains("\"focus\":\"9007199254740993\""))
        XCTAssertFalse(data.contains("\"room\":\"8\""))
        XCTAssertFalse(data.contains("灯名"))
    }

    func testSketchUsesTheSameReversedDragAndCameraLimits() {
        var camera = ItemSceneOrbit().moved(CGSize(width: 88, height: -32))
        XCTAssertEqual(camera.spin, -38.72, accuracy: 1e-6)
        XCTAssertEqual(camera.elevation, 59.22, accuracy: 1e-6)
        XCTAssertEqual(camera.moved(CGSize(width: 0, height: -500)).elevation, 24)
        XCTAssertEqual(camera.moved(CGSize(width: 0, height: 500)).elevation, 90)
        XCTAssertEqual(camera.moved(magnification: 0.1).zoom, 0.48)
        XCTAssertEqual(camera.moved(magnification: 9).zoom, 5)
        camera.apply("flat")
        XCTAssertEqual(camera.elevation, 90)
        XCTAssertEqual(camera.spin, 0)
        camera.apply("flat")
        XCTAssertEqual(camera.elevation, 48)
        camera.locate(CGPoint(x: 144, y: 120))
        XCTAssertEqual(camera.zoom, 1.46)
        XCTAssertEqual(camera.elevation, 58)
        camera.apply("reset")
        XCTAssertEqual(camera, ItemSceneOrbit())
    }

    func testSketchProjectsValidDevicePointsInsideTheSameRoomOnly() throws {
        let bounds = CGRect(x: 80, y: 32, width: 400, height: 300)
        let rooms: RoomOutlines = [42: ItemGeometry.corners(bounds)]
        let camera = ItemSceneOrbit().moved(CGSize(width: 88, height: -32))
        let frame = ItemSceneFrame(camera, size: CGSize(width: 320, height: 580),
                                   bounds: bounds, scale: 100)
        let input = #"{"id":2,"anchorVersion":1,"name":"台灯","domain":"light","roomId":42,"x":0.5,"y":0.5,"height":0.32}"#
        func device(_ input: String) throws -> ItemPlanDevice {
            try JSONDecoder().decode(ItemPlanDevice.self, from: Data(input.utf8))
        }
        let lamp = try device(input)
        let point = try XCTUnwrap(frame.device(lamp, in: rooms))
        XCTAssertEqual(point.x, 160, accuracy: 1e-6)
        XCTAssertEqual(point.y, 290, accuracy: 1e-6)
        XCTAssertNil(frame.device(lamp, in: [:]))
        XCTAssertNil(frame.device(try device(input.replacingOccurrences(of: "0.5", with: "1.1")), in: rooms))
        let concave = [CGPoint(x: 80,y: 32), CGPoint(x: 480,y: 32), CGPoint(x: 480,y: 82),
                       CGPoint(x: 120,y: 82), CGPoint(x: 120,y: 332), CGPoint(x: 80,y: 332)]
        XCTAssertNil(frame.device(lamp, in: [42: concave]))
        for vertex in ItemGeometry.corners(bounds) {
            let at = frame.screen(vertex)
            XCTAssertTrue(CGRect(x: 0, y: 0, width: 320, height: 580).contains(at))
        }
    }

    func testSceneConfirmationUsesCurrentPermissionsAndVersions() throws {
        let wire = """
        {"link":"live","stamp":"abcd","planVersion":3,"control":true,"manage":false,
          "devices":[{"id":7,"anchorVersion":2,"name":"书桌","domain":"light","available":true,
          "controllable":true,"state":"on","stateMicros":98}],
          "scenes":[{"id":9,"name":"阅读","ids":[7],"anchorVersions":{"7":2}}]}
        """
        func decode(_ source: String) throws -> PlanDeviceList {
            try JSONDecoder().decode(PlanDeviceList.self,from: Data(source.utf8))
        }
        let current = try decode(wire)
        let run = ItemPlanAction(rows: current.devices, scene: try XCTUnwrap(current.scenes.first))
        XCTAssertTrue(run.valid(current))
        XCTAssertTrue(ItemPlanAction(rows: current.devices,turnOn: true).valid(current))
        XCTAssertFalse(run.valid(try decode(wire.replacingOccurrences(of: "live", with: "offline"))))
        XCTAssertFalse(run.valid(try decode(wire.replacingOccurrences(of: ":true", with: ":false"))))
        XCTAssertFalse(run.valid(try decode(wire.replacingOccurrences(of: ":2", with: ":3"))))
        var stale = try decode(wire.replacingOccurrences(of: ":98", with: ":97"))
        stale.devices[0].state = "off"
        stale.preserveState(current)
        XCTAssertEqual(stale.devices.first?.state, "on")
        stale.devices.removeAll()
        stale.preserveState(current)
        XCTAssertFalse(run.valid(stale))
        XCTAssertTrue(stale.devices.isEmpty)
    }

    func testFixedOuterEdgeAdjustsOnlyRoomsSharingTheMovingWall() throws {
        func rect(_ x: CGFloat,_ y: CGFloat,_ w: CGFloat,_ h: CGFloat) -> [CGPoint] {
            ItemGeometry.corners(CGRect(x: x, y: y, width: w, height: h))
        }
        let rooms: RoomOutlines = [
            1: rect(0,340,540,350), 2: rect(540,340,400,350), 3: rect(540,0,400,340)
        ]
        let frame = try XCTUnwrap(ItemRectangle(rooms, id: 2, scale: 100))
        XCTAssertTrue(frame.fixedRight)
        let next = frame.size(4.2, 3.5, scale: 100, right: true, bottom: true)
        let edit = ItemGeometry.edit(rooms, id: 2, after: next, normalOnly: true)
        XCTAssertTrue(edit.valid)
        XCTAssertEqual(Set(edit.changes.keys), [1,2])
        XCTAssertEqual(ItemGeometry.area(try XCTUnwrap(edit.changes[2])) / 10000, 14.70, accuracy: 1e-6)
        XCTAssertEqual(ItemGeometry.area(try XCTUnwrap(edit.changes[1])) / 10000, 18.20, accuracy: 1e-6)
        XCTAssertEqual(ItemGeometry.polyBBox(next).maxX, 940)
    }

    func testOpeningsRespectTheWallAndCalibratedScale() {
        let room = ItemGeometry.template(400, 300)
        let door = ItemPlanOpening(edge: 0, type: "door", offset: 2, width: 1, sill: 0, height: 2.1, swing: -1)
        var finish = ItemRoomFinish(floor: "wood", height: 2.7, openings: [door], review: nil)
        XCTAssertTrue(finish.valid(room, 100))
        XCTAssertFalse(finish.valid(room, 150))
        finish.height = 1.5
        XCTAssertFalse(finish.valid(room, 100))
        finish.height = 2.7
        finish.openings.append(door)
        XCTAssertFalse(finish.valid(room, 100))
    }

    func testLabelsLeaveSpaceForConfirmedDoorsOnEitherSideOfTheWall() throws {
        let room = ItemGeometry.template(400, 300)
        let door = ItemPlanOpening(edge: 0, type: "door", offset: 1.5, width: 1, sill: 0, height: 2.1, swing: -1)
        var finish = ItemRoomFinish(floor: "wood", height: nil, openings: [door], review: nil)
        XCTAssertEqual(finish.doorFrames(room, 100), [CGRect(x: 150, y: -100, width: 100, height: 100)])
        finish.openings[0].swing = 1
        let reserved = finish.doorFrames(room, 100)
        XCTAssertEqual(reserved, [CGRect(x: 150, y: 0, width: 100, height: 100)])
        let point = try XCTUnwrap(ItemGeometry.roomTitle(room, avoiding: reserved, size: CGSize(width: 86, height: 110)))
        XCTAssertFalse(reserved[0].intersects(CGRect(x: point.x-43, y: point.y-55, width: 86, height: 110)))
        XCTAssertTrue(finish.doorFrames(room, 200).isEmpty)
        finish.review = true
        XCTAssertTrue(finish.doorFrames(room, 100).isEmpty)
    }

    func testProjectionUsesExactIdentifiersAndNeverSharesNamesOrDeviceStatesWhileFinding() throws {
        let id: Int64 = 9007199254740993
        let decoder = JSONDecoder()
        let input = #"{"houseId":3,"floor":0,"rooms":[{"id":9007199254740993,"name":"房间名"}],"furnitures":[{"id":3,"roomId":9007199254740993,"name":"柜子名","type":"衣柜","rotation":90,"x":10,"y":40,"w":60,"h":120}],"items":[{"id":42,"name":"物品名","furnitureId":3,"relX":0,"relY":1,"markSource":"MANUAL"}]}"#
        let plan = try decoder.decode(ItemFloorPlanResponse.self, from: Data(input.utf8))
        let rooms: RoomOutlines = [id: ItemGeometry.template(400,300)]
        let result = ItemSceneProjection(plan, focus: 42, outlines: rooms)
        XCTAssertEqual(result.target?.point, CGPoint(x: 10, y: 160))
        XCTAssertEqual(result.target?.room, id)
        XCTAssertEqual(result.target?.cabinet, 3)
        XCTAssertEqual(result.target?.level, "point")
        XCTAssertNil(ItemSceneProjection(plan, focus: 43, outlines: rooms).target)
        XCTAssertTrue(result.model.contains("\"9007199254740993\""))
        XCTAssertTrue(result.model.contains("\"rotation\":90"))
        XCTAssertFalse(result.model.contains("名"))
        let lamp = #"{"id":17,"anchorVersion":2,"name":"灯名","domain":"light","state":"on","available":true,"attributes":{"brightness":128}}"#
        let device = try decoder.decode(ItemPlanDevice.self, from: Data(lamp.utf8))
        let normal = ItemSceneProjection(plan, focus: nil, outlines: rooms).frameData([device], night: true)
        XCTAssertTrue(normal.contains("brightness"))
        XCTAssertFalse(normal.contains("灯名"))
        let found = result.frameData([device], night: true)
        XCTAssertTrue(found.contains("\"devices\":[]"))
        XCTAssertTrue(found.contains("\"level\":\"point\""))
        XCTAssertTrue(found.contains("\"x\":10"))
        XCTAssertTrue(found.contains("\"y\":160"))
        XCTAssertFalse(found.contains("名"))
    }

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
        let rooms = try JSONDecoder().decode([ItemRoom].self, from: Data(#"[{"id":7,"name":"门厅","familyId":42,"floor":0}]"#.utf8))
        let extra = try JSONDecoder().decode([ItemFurniture].self, from: Data(
            #"[{"id":12,"name":"玄关柜","familyId":42,"roomId":7},{"id":13,"familyId":42,"roomId":9}]"#.utf8))
        let choices = ItemDestinationChoice.choices([],rooms,cabinets + extra,owner: 42,family: 43)
        XCTAssertEqual(choices.map(\.id), ["r7","f10","f12"])
        XCTAssertTrue(choices[1].title.hasSuffix(" · #10"))
        XCTAssertTrue(choices[2].title.hasSuffix(" · #12"))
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

    func testTwoWallDistancesAndStackingOnlyCountOccupiedAreaInCurrentRoom() throws {
        let rect = CGRect(x: 40, y: 20, width: 120, height: 60)
        let walls = ItemGeometry.nearbyFurnitureWalls(rect, ItemGeometry.template(400, 300, cutW: 140, cutH: 130))
        XCTAssertEqual(walls.map(\.side), ["上","左"])
        XCTAssertEqual(walls.map(\.distance), [20, 40])
        let source = """
          [{"id":5,"roomId":1,"x":40,"y":20,"w":120,"h":60},
           {"id":6,"roomId":1,"type":"地毯","x":0,"y":0,"w":120,"h":60},
           {"id":7,"roomId":2,"x":0,"y":0,"w":120,"h":60},
           {"id":8,"roomId":1,"x":160,"y":0,"w":120,"h":60},
           {"id":9,"roomId":1,"x":159,"y":0,"w":120,"h":60},
           {"id":10,"roomId":1,"y":0,"w":120,"h":60}]
          """
        let rows = try JSONDecoder().decode([ItemFurniture].self, from: Data(source.utf8))
        XCTAssertEqual(ItemGeometry.furnitureOverlaps(rect,room: 1,type: "书桌",id: 5,in: rows).map(\.id),[9])
        XCTAssertTrue(ItemGeometry.furnitureOverlaps(rect,room: 1,type: "地毯",id: 5,in: rows).isEmpty)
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

    func testPartialChoiceKeepsTwoEndsOfLongWall() throws {
        let path = ItemGeometry.resizeWall(study, 0, pixels: 420, fixedEnd: false)
        let top = bedroom.map { CGPoint(x: $0.x, y: $0.y/2) }
        let bottom = top.map { CGPoint(x: $0.x, y: $0.y+160) }
        let rooms: RoomOutlines = [1: study, 2: top, 3: bottom]
        let joined = ItemGeometry.edit(rooms, id: 1, after: path, connectSections: true)
        XCTAssertTrue(joined.valid && joined.overlaps.isEmpty)
        XCTAssertEqual(joined.changes.count, 3)
        XCTAssertEqual(try XCTUnwrap(joined.changes[3]?.first).x, 420, accuracy: 0.001)
        let longer = bedroom.map { CGPoint(x: $0.x, y: $0.y*2-160) }
        let stepped = ItemGeometry.edit([1: study, 2: longer], id: 1, after: path, connectSections: true)
        let result = try XCTUnwrap(stepped.changes[2])
        XCTAssertTrue(stepped.valid && stepped.overlaps.isEmpty)
        XCTAssertEqual(result.count, 8)
        XCTAssertTrue(longer.allSatisfy { result.contains($0) })
        XCTAssertEqual(ItemGeometry.area(result), 288000, accuracy: 0.01)
        XCTAssertEqual(top[0].x, 360)
        XCTAssertEqual(ItemGeometry.edit(rooms, id: 1, after: path, isolated: true, connectSections: true).changes.count, 1)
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
