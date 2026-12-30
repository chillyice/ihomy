package top.ihomy.app.nativeclient.features.item

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ItemPlanContractTest {
    @Test fun sceneEventsKeepOrderingAndExactIdsOutsideOfSpokenTitles() {
        val batch = """["ready/0","device/9007199254740993","room/5","device/9007199254740993","fault/0"]"""
        assertEquals(
            listOf("ready" to 0L,"device" to 9007199254740993L,"room" to 5L,"device" to 9007199254740993L,"fault" to 0L),
            planSceneEvents(batch),
        )
        val invalid = """["control/4","room/0","ready/1","device/-1","room/001","device/9223372036854775808","fault/+0","room/2/3"]"""
        assertTrue(planSceneEvents(invalid).isEmpty())
        assertTrue(planSceneEvents("null").isEmpty())
        assertTrue(planSceneEvents("已选择设备").isEmpty())
    }

    @Test fun sketchUsesReversedDragAndStopsAtCameraLimits() {
        val camera = PlanSceneOrbit().drag(88f,-32f)
        assertEquals(-38.72f,camera.spin,.001f)
        assertEquals(59.22f,camera.elevation,.001f)
        assertEquals(24f,camera.drag(0f,-500f).elevation,0f)
        assertEquals(90f,camera.drag(0f,500f).elevation,0f)
        assertEquals(.48f,camera.drag(0f,0f,.1f).zoom,0f)
        assertEquals(5f,camera.drag(0f,0f,8f).zoom,0f)
        val top = camera.applyAction("flat")
        assertEquals(90f,top.elevation,0f)
        assertEquals(0f,top.spin,0f)
        val aimed = top.applyAction("flat").locate(Pt(144f,120f))
        assertEquals(1.46f,aimed.zoom,0f)
        assertEquals(58f,aimed.elevation,0f)
        assertEquals(PlanSceneOrbit(),aimed.applyAction("reset"))
        assertEquals(camera.spin,camera.applyAction("left").applyAction("right").spin,.001f)
    }

    @Test fun sketchRejectsUnboundOutsideAndOffscreenDeviceMarkers() {
        val box = BBox(80f,32f,480f,332f)
        val rooms = mapOf(42L to listOf(Pt(80f,32f),Pt(480f,32f),Pt(480f,332f),Pt(80f,332f)))
        val camera = PlanSceneOrbit().drag(88f,-32f)
        val frame = PlanSceneFrame(camera,320f,580f,box,100.0,1f)
        val lamp = PlanDevice(2,1,"台灯","light",roomId=42L,x=.5,y=.5,height=.32)
        val point = requireNotNull(frame.marker(lamp,rooms))
        assertEquals(160f,point.x,.001f)
        assertEquals(290f,point.y,.001f)
        assertNull(frame.marker(lamp,emptyMap()))
        assertNull(frame.marker(lamp.copy(x=1.1),rooms))
        assertNull(frame.marker(lamp.copy(roomId=null),rooms))
        val notch = listOf(Pt(80f,32f),Pt(480f,32f),Pt(480f,82f),Pt(120f,82f),Pt(120f,332f),Pt(80f,332f))
        assertNull(frame.marker(lamp,mapOf(42L to notch)))
        val close = PlanSceneFrame(camera.copy(zoom=5f),320f,580f,box,100.0,1f)
        assertNull(close.marker(lamp.copy(x=1.0,y=1.0),rooms))
    }

    @Test fun roomMovementMeasuresSharedNormalAndReleasesAStickySnap() {
        val a = roomTemplate(400f,300f)
        val b = roomTemplate(310f,120f).map { Pt(it.x+400,it.y) }.reversed()
        val c = roomTemplate(310f,180f).map { Pt(it.x+400,it.y+120) }
        val moving = PlanRoomMove(1,mapOf(1L to a,2L to b,3L to c,4L to a))
        assertEquals(2,moving.gaps(Pt(-20f,0f)).size)
        assertEquals(20f,moving.gaps(Pt(-20f,140f)).single().width,0.001f)
        assertTrue(moving.gaps(Pt(0f,30f)).isEmpty())
        assertTrue(moving.gaps(Pt(-20f,300f)).isEmpty())
        assertTrue(moving.gaps(Pt(20f,0f)).isEmpty())
        assertEquals(0f,moving.offset(Pt(9f,0f),12f).x,0.001f)
        assertEquals(0f,moving.offset(Pt(16f,0f),12f).x,0.001f)
        assertEquals(19f,moving.offset(Pt(19f,0f),12f).x,0.001f)
        assertEquals(4f,moving.offset(Pt(4f,0f),0f).x,0.001f)
    }

    @Test fun sceneSearchUsesCurrentFloorAndNeverExposesUnmatchedMarkerIds() {
        val plan = FloorPlanData(houseId = 3, houseName = "家", floor = 0, rooms = listOf(Room(id = 7, name = "书房")),
            furnitures = listOf(Furniture(id = 6, roomId = 7, name = "玄关柜")),
            items = listOf(FloorItem(id = 1,name = "钥匙扣",roomId = 7),
                FloorItem(id = 42,name = "钥匙",aliases = "HOME",furnitureId = 6,position = "第二格")))
        assertEquals(listOf(42L,1L), plan.sceneItems("钥匙").map { it.item.id })
        assertEquals(listOf(1L,42L), plan.sceneItems("书房").map { it.item.id })
        assertEquals("家 › 0F › 书房 › 玄关柜 › 第二格", plan.sceneItems("home").single().path)
        assertTrue(plan.sceneItems("其他楼层").isEmpty())
        val at = PlanAnchor(Pt(1f, 2f), "point", 7, 6)
        assertEquals("手动标点", at.precision)
        assertEquals("定位到家具", at.copy(level = "furniture").precision)
        assertEquals("定位到房间", at.copy(level = "room", furniture = null).precision)
        val d = PlanDevice(9007199254740993L,0,"灯名","light",7,available=true,state="on")
        val data = sceneState(listOf(d),null,false,true,d.id,8)
        assertTrue(data.contains("\"focus\":\"9007199254740993\""))
        assertFalse(data.contains("\"room\":\"8\"") || data.contains("灯名"))
    }

    @Test fun groupNeedsTheSameVisibleAnchorsAndRefusesLateStates() {
        val lamp = PlanDevice(id = 9, name = "灯", domain = "light", roomId = 7, anchorVersion = 2,
            available = true, controllable = true, state = "on", stateMicros = 100)
        val rows = listOf(lamp, lamp.copy(id = 10))
        val scene = PlanScene(8, "阅读", listOf(9L, 10L), mapOf("9" to 2L, "10" to 2L))
        val view = PlanDevices(link = "live", devices = rows, control = true, scenes = listOf(scene))
        val action = PlanDeviceAction(rows,scene)
        assertTrue(action.valid(view))
        assertTrue(PlanDeviceAction(rows,turnOn = true).valid(view))
        assertFalse(action.valid(view.copy(devices = listOf(lamp))))
        assertFalse(action.valid(view.copy(control = false)))
        assertFalse(action.valid(view.copy(link = "offline")))
        assertFalse(action.valid(view.copy(devices = rows.map { it.copy(anchorVersion = 3) })))
        val stale = view.copy(devices = listOf(lamp.copy(stateMicros = 99, state = "off")))
        assertEquals("on",stale.preservingNewer(view).devices.single().state)
        assertTrue(stale.copy(devices = emptyList()).preservingNewer(view).devices.isEmpty())
    }

    @Test fun roomWidthFollowsOnlyTheNormalOfTheSharedWall() {
        fun rect(x: Float,y: Float,w: Float,h: Float) = roomTemplate(w,h).map { Pt(it.x+x,it.y+y) }
        val rooms = mapOf(1L to rect(0f,340f,540f,350f),2L to rect(540f,340f,400f,350f),
            3L to rect(540f,0f,400f,340f))
        val frame = requireNotNull(roomRectangle(rooms,2,100f))
        assertTrue(frame.fixedRight)
        val change = planChange(rooms,2,frame.size(4.2f,3.5f,100f,true,true),normalOnly=true)
        assertTrue(change.valid)
        assertEquals(setOf(1L,2L),change.changes.keys)
        assertEquals(14.7f,polyArea(change.changes.getValue(2))/10000,.001f)
        assertEquals(18.2f,polyArea(change.changes.getValue(1))/10000,.001f)
    }

    @Test fun aFullTurnPreservesTheCentreAndProjectionContainsNoPersonalData() {
        val room = Room(id = 9007199254740993L,name = "房名不进入脚本", geometry = polyToJson(roomTemplate(400f,300f)))
        val f = Furniture(id = 3, roomId = room.id, name = "家具名称", type = "衣柜",x = 10.0,y = 40.0,w = 120.0,h = 60.0,rotation = 0)
        var r = f
        repeat(4) { r = turnFurniture(r) }
        assertEquals(f,r)
        val raw = FloorPlanData(rooms = listOf(room),furnitures = listOf(f), items = listOf(FloorItem(id=42,name="物品名称"))).sceneGeometry()
        assertTrue(raw.contains("\"9007199254740993\""))
        assertFalse(raw.contains("房名") || raw.contains("名称"))
        val device = PlanDevice(22,0,"设备名称","light",room.id,available=true,state="on")
        assertFalse(sceneState(listOf(device),null,false).contains("设备名称"))
        val light = sceneState(listOf(device),PlanAnchor(Pt(0f,0f),"point",room.id),true)
        assertEquals(0,itemJson.parseToJsonElement(light).jsonObject.getValue("devices").jsonArray.size)
    }

    @Test fun openingsAreBoundToARealWallAndRespectTheCalibratedScale() {
        val poly = roomTemplate(400f,300f)
        val door = PlanOpening(0,"door",2.0,1.0,0.0,2.1,1)
        val design = PlanRoomFinish("wood",2.7,listOf(door))
        assertTrue(design.valid(poly,100.0))
        assertFalse(design.valid(poly,150.0))
        assertFalse(design.copy(openings=listOf(door,door)).valid(poly,100.0))
        assertFalse(design.copy(height=1.5).valid(poly,100.0))
    }

    @Test fun roomLabelsReserveOnlyConfirmedDoorSwings() {
        val shape = roomTemplate(400f, 300f)
        val door = PlanOpening(0, "door", 1.5, 1.0, 0.0, 2.1, 1)
        val finish = PlanRoomFinish("wood", 2.7, listOf(door, door.copy(type = "window")))
        val block = finish.doorBlocks(shape, 100f).single()
        assertEquals(150f, block.fx(), .001f)
        assertEquals(0f, block.fy(), .001f)
        assertEquals(100f, block.fw(), .001f)
        val reverse = finish.copy(openings = listOf(door.copy(swing = -1)))
        assertEquals(-100f, reverse.doorBlocks(shape, 100f).single().fy(), .001f)
        assertTrue(finish.copy(review = true).doorBlocks(shape, 100f).isEmpty())
        assertTrue(finish.doorBlocks(shape, 200f).isEmpty())
        val center = requireNotNull(captionPoint(shape, listOf(block), 86f, 110f))
        assertTrue(center.y - 55f >= 100f || center.x + 43f <= 150f || center.x - 43f >= 250f)
    }

    @Test fun changingAndClearingPinsReplaysOnlyManualCoordinatesWithFreshVersions() {
        val key = FloorItem(id = 8, furnitureId = 9, markSource = "MANUAL", relX = 0.0, relY = 1.0, locationVersion = 2)
        val a = FloorPlanData(houseId = 7, floor = 0, items = listOf(key), planVersion = 12)
        val changed = key.copy(relX = .5, relY = .5, note = "新备注", locationVersion = 3)
        val b = a.copy(items = listOf(changed), planVersion = 13)
        val step = ItemPinStep.from(a, b, 8)!!
        fun move(change: ItemPinStep, data: FloorPlanData, redo: Boolean) =
            change.payload(data, redo)!!.getValue("items").jsonArray.single().jsonObject
        val undo = move(step, b, false)
        assertEquals(setOf("id", "expectedLocationVersion", "markSource", "relX", "relY"), undo.keys)
        assertEquals(0.0, undo.getValue("relX").jsonPrimitive.double, 0.0)
        assertEquals(1.0, undo.getValue("relY").jsonPrimitive.double, 0.0)
        val redo = move(step, b.copy(items = listOf(key.copy(locationVersion = 4))), true)
        assertEquals(4L, redo.getValue("expectedLocationVersion").jsonPrimitive.long)
        assertEquals(.5, redo.getValue("relX").jsonPrimitive.double, 0.0)
        val cleared = changed.copy(relX = null, relY = null, markSource = "NONE", locationVersion = 4)
        val c = b.copy(items = listOf(cleared), planVersion = 14)
        val clear = ItemPinStep.from(b, c, 8)!!
        assertEquals("MANUAL", move(clear, c, false).getValue("markSource").jsonPrimitive.content)
        assertEquals("NONE", move(clear, b, true).getValue("markSource").jsonPrimitive.content)
    }

    @Test fun missingMovedOrConcurrentMarksNeverEnterOrOverwriteHistory() {
        val first = FloorItem(id = 7, roomId = 8, locationVersion = 1, relX = .5, relY = .5)
        val a = FloorPlanData(houseId = 5, planVersion = 7, items = listOf(first))
        val mark = first.copy(markSource = "MANUAL", locationVersion = 2)
        val b = a.copy(planVersion = 8, items = listOf(mark))
        val step = ItemPinStep.from(a, b, 7)!!
        assertNull(step.before)
        assertNull(ItemPinStep.from(a, b.copy(houseId = 8), 7))
        assertNull(ItemPinStep.from(a, b.copy(planVersion = 9), 7))
        assertNull(ItemPinStep.from(a, b.copy(items = listOf(mark.copy(locationVersion = 3))), 7))
        assertNull(ItemPinStep.from(a, b.copy(items = listOf(mark.copy(roomId = 9))), 7))
        assertNull(step.payload(b.copy(items = emptyList()), false))
        assertNull(step.payload(b.copy(items = listOf(mark.copy(relY = .1))), false))
        assertNull(step.payload(b.copy(items = listOf(mark.copy(furnitureId = 11))), false))
    }

    @Test fun directoryCanSeparateSameNamesAndDisplayGroundAndBasementLevels() {
        val a = House(9007199254740992L, name = "松风家")
        val b = House(9007199254740993L, name = "竹庭家")
        val rooms = listOf(
            Room(id = 1, houseId = a.id, floor = 0, name = "书房"),
            Room(id = 2, houseId = b.id, floor = -1, name = "书房"),
        )
        val houses = listOf(a, b).associateBy { it.id }
        val names = rooms.associate { it.id to roomDirectoryPath(it, houses) }
        val entries = rooms.map { r ->
            furnitureDirectoryEntry(Furniture(id = r.id, name = "书桌", type = "桌子", roomId = r.id), names)
        }
        assertEquals("松风家 › 0F › 书房 · 桌子", entries[0].path)
        assertEquals(2L, entries.single { it.matches(" -1f ") }.value.id)
        assertEquals(2L, entries.single { it.matches("竹庭") }.value.id)
        assertTrue(entries.all { it.matches("书桌") })
        assertEquals("松风家 › 0F", roomDirectoryPath(rooms.first(), houses, false))
    }

    @Test fun libraryAndMissingRoomAreNeverReportedAsAnExistingRoom() {
        val f = Furniture(id = 3, name = "书桌", note = "Office")
        assertTrue(furnitureDirectoryEntry(f, emptyMap()).matches("家具库"))
        assertTrue(furnitureDirectoryEntry(f, emptyMap()).matches(" office "))
        assertEquals("房间待核对", furnitureDirectoryEntry(f.copy(roomId = 4L), emptyMap()).path)
    }

    @Test fun quantityKeepsAllEightIntegerPlacesAndRejectsRoundingOrExponents() {
        for (q in listOf("", "0", "1.20", ".5", "99999999.99")) assertTrue(q, validItemQuantity(q))
        for (q in listOf("-1", "1e-1", "0.001", "100000000", "99999999.999", "NaN", ".")) {
            assertFalse(q, validItemQuantity(q))
        }
        assertEquals("99999999.99", itemQuantityText(99999999.99))
        assertEquals("1", itemQuantityText(1.0))
        assertEquals("", itemQuantityText(null))
    }

    @Test fun questionsDoNotTurnIntoMovesAndExplicitClearingDiffersFromBatchDefaults() {
        assertEquals("find", voiceIntentOf("钥匙放哪里了？"))
        assertEquals("find", voiceIntentOf("找一下备用钥匙"))
        assertEquals("put", voiceIntentOf("把钥匙放入玄关柜"))
        val old = ItemRow(id = 7L, roomId = 1L, position = "第一层", locationVersion = 3L)
        assertFalse("clearPosition" in locationChange(old, 1, 5))
        assertTrue(locationChange(old, 1, 5, "")["clearPosition"]!!.jsonPrimitive.boolean)
        assertFalse("position" in locationChange(old, 1, 5, "第一层"))
        val review = itemJson.decodeFromString<AiPutResponse>(
            """{"requiresConfirmation":true,"plan":{"name":"钥匙","furnitureId":7},"matches":[]}"""
        )
        assertTrue(review.requiresConfirmation)
        assertEquals(7L, review.plan?.furnitureId)
    }

    @Test fun onlyAnExplicitTransferSurvivesItsOwnLevelChange() {
        val ordinary = FpPlacement(furniture = desk)
        val transfer = ordinary.copy(destination = 3L to 0)
        assertNull(ordinary.onLevelChange(3, 0))
        assertSame(transfer, transfer.onLevelChange(3, 0))
        assertNull(transfer.onLevelChange(4, 0))
        assertNull(transfer.onLevelChange(3, -1))
        assertNull(transfer.onLevelChange(null, 0))
    }

    @Test fun levelViewSurvivesReturnButNeverLeaksToAnotherPlanOrSize() {
        val views = FloorPlanViews()
        val bounds = BBox(0f, 0f, 360f, 320f)
        val moved = FloorPlanViewport(1.8f, 25f, 40f)
        fun save() = views.save("1:0", 720, 800, bounds, moved)
        save()
        assertNull(views.lookup("2:0", 720, 800, bounds))
        assertNull(views.lookup("1:-1", 720, 800, bounds))
        assertNull(views.lookup("1:0", 720, 382, bounds))
        assertEquals(moved, views.lookup("1:0", 720, 800, bounds))
        assertEquals(moved, views.lookup("1:0", 720, 800, bounds))
        views.forget("1:0")
        assertNull(views.lookup("1:0", 720, 800, bounds))
        save()
        assertNull(views.lookup("1:0", 800, 720, bounds))
        save()
        assertNull(views.lookup("1:0", 720, 800, null))
    }

    private val a = roomTemplate(360f, 320f)
    private val b = roomTemplate(480f, 320f).map { Pt(360f+it.x,it.y) }
    private val homes = mapOf(1L to a, 2L to b)
    private val study = Room(id = 1, houseId = 9, name = "书房", geometry = polyToJson(a))
    private val desk = Furniture(id = 5, roomId = 1, x = 0.0, y = 0.0, w = 120.0, h = 60.0)

    @Test fun snapChoicesDeduplicateSharedEndpointsButPreserveBothWallsForEditing() {
        val bedroom = study.copy(id = 2L, name = "卧室", geometry = polyToJson(b))
        val rooms = listOf(study, bedroom)
        val corner = Pt(355f, 4f)
        assertEquals(1, nearPlanTargets(corner, rooms, homes, 18f, false).size)
        val edges = nearPlanTargets(Pt(352f, 110f), rooms, homes, 18f, true)
        assertEquals(listOf(1L, 2L), edges.map { it.roomId })
        assertTrue(edges.none { it.vertex })
        val spaced = homes + (2L to b.map { Pt(it.x + 26f, it.y) })
        val midway = Pt(373f, 110f)
        assertEquals(2, nearPlanTargets(midway, rooms, spaced, 18f, false).size)
        assertTrue(nearPlanTargets(midway, rooms, spaced, 12f, false).isEmpty())
    }

    @Test fun preciseCornerAndSegmentControlsPreserveAlignment() {
        val p = roomTemplate(400f,300f)
        assertEquals(listOf(Pt(0f,20f), Pt(420f,20f), Pt(420f,300f), Pt(0f,300f)),
            moveCorner(p,1,Pt(420f,20f)))
        assertEquals(p[2], moveCorner(p,1,Pt(420f,20f),false)[2])
        assertEquals(1f, segmentVector(2f,60.0).x,.001f)
        assertEquals(-1f, segmentVector(1f,270.0).y,.001f)
        assertNull(badWall(p.toMutableList().apply { add(1,Pt(200f,0f)) },true))
    }

    @Test fun overlappingRoomsAreChoicesNotAFirstMatch() {
        val another = study.copy(id = 2, name = "卧室")
        val rooms = listOf(study,another)
        assertEquals(2, placementRooms(rooms, Pt(120f,140f)).size)
        assertTrue(placementRooms(rooms, Pt(420f,140f)).isEmpty())
    }

    @Test fun preservePhysicalSizesAndFitWallWithoutEnteringNotch() {
        val stored = desk.copy(roomId = null, x = null, y = null)
        assertEquals(180f to 90f, furnitureDimensions(stored,null,150.0,150.0))
        assertEquals(80f to 40f, furnitureDimensions(desk,null,150.0,100.0))
        val room = roomTemplate(400f,300f,140f,130f,"NE")
        val draft = desk.copy(x=40.0,y=20.0)
        val snap = nearestFurnitureWall(draft, room)!!
        assertEquals(20f,snap.distance,.001f)
        assertEquals(0f,snap.box.fy(),.001f)
        assertTrue(fitFurniture(snap.box,room))
        assertNull(nearestFurnitureWall(draft.copy(w=401.0),room))
    }

    @Test fun wallDistancesAndOverlapIgnoreRugsSelfOtherRoomsAndTouchingEdges() {
        val draft = desk.copy(x=40.0,y=20.0)
        val room = roomTemplate(400f,300f,140f,130f,"NE")
        val walls = nearbyFurnitureWalls(draft,room)
        assertEquals(listOf("上","左"),walls.map { it.side })
        assertEquals(listOf(20f,40f),walls.map { it.distance })
        val rows = listOf(draft, desk.copy(id=6, type="地毯"), desk.copy(id=7, roomId=2),
            desk.copy(id=8, x=160.0), desk.copy(id=9,x=159.0), desk.copy(id=10,x=null))
        assertEquals(listOf(9L),furnitureOverlaps(draft,rows).map { it.id })
        assertTrue(furnitureOverlaps(draft.copy(type="地毯"),rows).isEmpty())
    }

    @Test fun roomCaptionsAvoidTheMissingCornerAndOccupiedSpace() {
        val poly = roomTemplate(400f,300f,240f,170f,"NE")
        val table = desk.copy(x=40.0,y=20.0)
        val label = requireNotNull(captionPoint(poly,listOf(table),80f,62f))
        assertTrue(containsPoint(poly,label))
        assertTrue(label.y >= 111 || label.x >= 200)
        assertNull(captionPoint(poly,listOf(table),240f,190f))
        assertEquals("主卧…", fitCaption("主卧靠左",60f,20f))
        assertEquals("储物", fitCaption("储物",50f,20f))
    }

    @Test fun allNotchesHaveSameAreaAndRejectMissingCorner() {
        for (corner in listOf("NW","NE","SW","SE")) {
            val poly = roomTemplate(4f,3f,1f,1.5f,corner)
            assertNull(badWall(poly, true))
            assertEquals(10.5f, polyArea(poly), .00001f)
            val cut = Pt(if (corner.endsWith('W')) .5f else 3.5f, if (corner.startsWith('S')) 2.5f else .5f)
            assertFalse(containsPoint(poly,cut))
            assertNull(relativePin(cut.x / 4.0, cut.y / 3.0, poly, polyBBox(poly)))
        }
        assertTrue(roomTemplate(4f, 3f, 4f, 1f).isEmpty())
    }

    @Test fun selfCrossingIsReversibleBeforeSaving() {
        val s = RoomSketch()
        listOf(Pt(0f,0f),Pt(4f,4f),Pt(4f,0f),Pt(0f,4f)).forEach(s::add)
        assertEquals(2,s.invalid)
        s.step(false)
        assertNull(s.invalid)
        s.step(true)
        assertNotNull(s.invalid)
        s.step(false)
        s.add(Pt(1f,0f))
        assertTrue(s.redo.isEmpty())
        assertNull(s.invalid)
    }

    @Test fun partialWallsRequireSeparateChoiceAndPreserveUnsharedSegments() {
        val after = resizeWall(a, 0, 420f)
        val top = b.map { Pt(it.x, it.y/2) }
        val bottom = top.map { Pt(it.x, it.y+160) }
        val rooms = mapOf(1L to a, 2L to top, 3L to bottom)
        val joined = planChange(rooms, 1, after, connectSections = true)
        assertTrue(joined.valid && joined.overlaps.isEmpty())
        assertEquals(3,joined.changes.size)
        assertEquals(420f,joined.changes.getValue(3L)[0].x,.001f)
        val longer = b.map { Pt(it.x,it.y*2-160f) }
        val stepped = planChange(mapOf(1L to a,2L to longer),1L,after,connectSections = true)
        assertTrue(stepped.valid && stepped.overlaps.isEmpty())
        assertEquals(8,stepped.changes.getValue(2L).size)
        assertTrue(longer.all { it in stepped.changes.getValue(2L) })
        assertEquals(288000f,polyArea(stepped.changes.getValue(2L)),.01f)
        assertEquals(360f,top[0].x,.001f)
        assertEquals(setOf(1L),planChange(rooms,1L,after,isolated = true,connectSections = true).changes.keys)
    }

    @Test fun exactLengthsFollowOnlyACompleteWall() {
        val after = resizeWall(a, 0, 420f)
        val change = planChange(homes, 1L, after)
        assertTrue(change.valid)
        assertTrue(change.review.isEmpty())
        assertTrue(change.overlaps.isEmpty())
        assertEquals(2,change.changes.size)
        change.changes.values.forEach { assertEquals(13.44f,polyArea(it)/10000f,.0001f) }
        assertEquals(after[1],change.changes.getValue(2L)[0])
        assertEquals(after[2],change.changes.getValue(2L)[3])
        assertEquals(a[1],resizeWall(a,0,420f,true)[1])
        assertEquals(-60f,resizeWall(a,0,420f,true)[0].x,.001f)
        val partial = planChange(mapOf(1L to a, 2L to b.map { Pt(it.x, it.y/2) }),1L,after)
        assertEquals(setOf(1L),partial.changes.keys)
        assertEquals(setOf(2L),partial.review)
        val ambiguous = planChange(homes + (3L to b),1L,after)
        assertEquals(setOf(1L),ambiguous.changes.keys)
        assertEquals(setOf(2L,3L),ambiguous.review)
        assertEquals(4.123f,planMetres("4.123")!!,.0001f)
        assertNull(planMetres("4.1234"))
        assertEquals(12.345f, planMetres("1234.5", centimetres = true)!!, .0001f)
        assertNull(planMetres("100001", centimetres = true))
    }

    @Test fun aCornerTouchAloneDoesNotLinkRooms() {
        val separate = b.map { Pt(it.x, it.y + 320f) }
        val result = planChange(mapOf(1L to a,2L to separate),1L,resizeWall(a,0,400f))
        assertEquals(setOf(1L), result.changes.keys)
        assertFalse(interiorOverlap(a,b))
        assertTrue(interiorOverlap(a,a))
    }

    @Test fun unplacedOrOutsideIsNotAnExactHit() {
        assertTrue(fitFurniture(desk,a))
        assertFalse(fitFurniture(desk.copy(x = -1.0),a))
        assertFalse(desk.copy(h = 0.0).placed())
        val key = FloorItem(furnitureId = 5L,roomId = 1L,markSource = "MANUAL",relX = 0.0,relY = 0.0)
        fun locate(item: FloorItem = key, f: Furniture = desk) = itemAnchor(item,listOf(f),listOf(study))
        assertEquals(Pt(0f,0f),locate()?.point)
        assertEquals("point",locate()?.level)
        assertEquals("point",locate(key.copy(relX=.5,relY=.5))?.level)
        assertEquals("furniture",locate(key.copy(markSource=null,relX=.5,relY=.5))?.level)
        assertEquals("furniture",locate(key.copy(relX=null))?.level)
        assertEquals("room",locate(f=desk.copy(x=355.0))?.level)
        assertNull(locate(f=desk.copy(roomId=null)))
    }

    @Test fun highlightedNameAndMarkerLeaveSpaceForTheCabinet() {
        val above = pinTitleY(930f,870f,966f,26f,24f,1700f)
        assertTrue(above + 12 < 870)
        val below = pinTitleY(40f,10f,96f,26f,24f,1700f)
        assertTrue(below - 12 > 96)
        assertEquals(14f, requireNotNull(cabinetCaptionY(96f,20f,listOf(60f),26f)), .01f)
        assertNull(cabinetCaptionY(50f,20f,listOf(25f),26f))
        assertEquals("家庭家…",fitCaption("家庭家具柜子",80f,20f))
    }

    @Test fun shareChangesKeepExplicitEmptySelectionAndOpeningVersion() {
        val payload = HouseSharePayload(emptyList()).itemFields().withVersion(7, mapOf(7L to 12L), "request")
        assertTrue(payload.getValue("familyIds").jsonArray.isEmpty())
        assertEquals(12L, payload.getValue("expectedPlanVersion").jsonPrimitive.long)
        assertEquals(12L, payload.getValue("expectedPlanVersions").jsonObject.getValue("7").jsonPrimitive.long)
    }

    @Test fun selectOnlyAffectedHouseVersions() {
        val catalog = (1L..500L).associateWith { it * 2 }
        assertEquals(mapOf(7L to 14L, 498L to 996L),catalog.forHomes(498L,setOf(7L)))
        assertTrue(catalog.forHomes(null).isEmpty())
    }

    @Test fun focusAndPinClustersStayInsideOneAnchor() {
        val l = roomTemplate(400f, 300f, 260f, 190f, "NE")
        assertTrue(pointStrictlyInside(roomFocusPoint(l), l))
        val first = PlanPin(FloorItem(id = 1, furnitureId = 3), Pt(20f, 50f))
        val second = PlanPin(FloorItem(id = 2, furnitureId = 3), Pt(30f, 52f))
        val other = PlanPin(FloorItem(id = 3, furnitureId = 4), Pt(30f, 51f))
        val pins = listOf(other, second, first)
        assertEquals(listOf(2, 1), nearbyPins(pins, 24f).map { it.size })
        assertEquals(3, nearbyPins(pins, 8f).size)
        assertEquals(first.point, nearbyPins(pins, 24f).first().first().point)
        assertTrue(roomIntersections(homes).isEmpty())
        assertEquals(setOf(1L, 3L), roomIntersections(homes + (3L to a)))
    }

    @Test fun batchTargetsAndTidyListRespectOwnership() {
        val other = study.copy(familyId = 99L)
        val options = itemTargets(emptyList(), listOf(other), listOf(desk), 2L)
        assertEquals(listOf(null,-1L,5L), options.map { it.key })
        assertTrue(options.first().accepts(2L))
        assertTrue(options.none { it.accepts(99L) && it.accepts(2L) })
        assertTrue(options.last().accepts(99L))
        val duplicates = itemTargets(emptyList(), listOf(study), listOf(desk,desk.copy(id = 6L),desk.copy(id = 7L,roomId = 501L)),2L)
        assertEquals(4,duplicates.size)
        assertTrue(duplicates[2].title.endsWith("#5"))
        assertTrue(duplicates[3].title.endsWith("#6"))
        val row = ItemRow(id = 7L, furnitureId = 5L, checkMark = true)
        assertTrue(row.tidyReasons(setOf(5L), emptySet()).isEmpty())
        assertEquals(listOf("家具未摆放", "标点待核对"), row.tidyReasons(setOf(5L),setOf(7L)))
    }

    @Test fun patchSendsOnlyTheChangedFields() {
        val seed = ItemFormSeed(id=13,name="钥匙",furnitureId=5,roomId=1,aliases="备用",quantity=2.0,
            relX=.125,relY=1.0,markSource="MANUAL",locationVersion=4,visibility="PRIVATE")
        val note = seed.patch(seed.copy(note="挂有蓝绳"))
        assertEquals(setOf("note","expectedLocationVersion"),note.keys)
        val move = seed.patch(seed.copy(furnitureId=null,roomId=2,markSource="NONE",relX=null,relY=null))
        assertTrue(move["replaceAnchor"]!!.jsonPrimitive.boolean)
        assertFalse("furnitureId" in move)
        assertEquals("NONE",move["markSource"]!!.jsonPrimitive.content)
    }

    @Test fun finderKeepsTextMatchesAboveMapsAndGroupsById() {
        val first = ItemRow(id = 9, name = "钥匙", position = "左边")
        val key = ItemRow(id = 8, name = "钥匙盒", houseId = 12, floor = 0, roomId = 3,
            canMap = 1, roomName = "储物间", houseName = "松风家", locationLevel = "room")
        val next = key.copy(id = 10, houseId = 15, roomId = 6)
        val alias = key.copy(id = 6, name = "门卡", aliases = "卡， 钥匙")
        val items = listOf(key, key, alias, next, first).orderItems("钥匙", 15)
        assertEquals(listOf(9L, 6L, 10L, 8L), items.map { it.id })
        val scopes = itemScopes(items)
        assertEquals(2, scopes.count { it.label == "松风家 › 0F › 储物间" })
        assertEquals(listOf(next), items.filter(scopes.first { it.roomId == 6L }::contains))
        assertEquals(listOf(first), items.filter(scopes.first { it.houseId == null }::contains))
    }

    @Test fun decodesBothContractsWithoutLosingZeroFloorOrLongIds() {
        val row = itemJson.decodeFromString<ItemRow>(
            """{"id":9007199254740993,"house_id":7,"floor":0,"room_id":1,"location_level":"point","mark_source":"MANUAL","rel_x":0,"rel_y":0.5,"location_version":4,"can_map":1,"can_edit":1,"outside":false,"check_mark":false}"""
        )
        assertTrue(row.onMap())
        assertEquals(9007199254740993L,row.id)
        assertFalse(row.copy(locationLevel = "unknown").onMap())
        val plan = itemJson.decodeFromString<FloorPlanData>(
            """{"houseId":7,"floor":-1,"planVersion":5,"capabilities":["ITEM_REQUEST_V1"],"items":[{"id":3,"markSource":"MANUAL","relX":0,"relY":0,"locationVersion":1}]}"""
        )
        assertEquals(-1,plan.floor)
        assertEquals(0.0,plan.items.first().relX)
        assertEquals(5L,plan.planVersion)
        val payload = locationChange(row,null,5L).withVersion(7,mapOf(7L to 5L,8L to 9L),"sample")
        assertEquals(5L,payload["expectedPlanVersion"]!!.jsonPrimitive.long)
        assertEquals(9L,payload["expectedPlanVersions"]!!.jsonObject["8"]!!.jsonPrimitive.long)
        assertEquals("NONE",payload["markSource"]!!.jsonPrimitive.content)
    }
}
