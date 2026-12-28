package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.common.Result;
import com.ihomy.dto.FloorPlanGeometryDTO;
import com.ihomy.dto.FloorPlanReshapeDTO;
import com.ihomy.dto.FurnitureDTO;
import com.ihomy.dto.HouseDTO;
import com.ihomy.dto.HouseShareDTO;
import com.ihomy.dto.ItemAiDTO;
import com.ihomy.dto.ItemBatchDTO;
import com.ihomy.dto.ItemDTO;
import com.ihomy.dto.ItemLevelDTO;
import com.ihomy.dto.ItemLocationDTO;
import com.ihomy.dto.ItemWriteDTO;
import com.ihomy.service.ItemWriteService;
import com.ihomy.dto.ItemTakeDTO;
import com.ihomy.dto.RoomDTO;
import com.ihomy.entity.Furniture;
import com.ihomy.entity.House;
import com.ihomy.entity.Item;
import com.ihomy.entity.Room;
import com.ihomy.service.HouseShareService;
import com.ihomy.service.ItemAiService;
import com.ihomy.service.ItemService;
import com.ihomy.service.access.ViewerScope;
import com.ihomy.service.access.ViewerScopeResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 物品定位接口(V5.0,1期):房子/房间/家具/物品 CRUD + 跨级搜索。
 * 仅登录即可用(家庭内共享);房子可协作共享给另一个家庭,读写判定在 ItemService/HouseShareService。
 */
@Tag(name = "物品定位")
@RestController
@RequestMapping("/item")
@RequiredArgsConstructor
public class ItemController {

    private final ItemService itemService;
    private final ItemWriteService writes;
    private final ItemAiService itemAiService;
    private final HouseShareService houseShareService;
    private final ViewerScopeResolver viewerScopeResolver;

    private ViewerScope viewer() {
        return viewerScopeResolver.resolve();
    }

    @Operation(summary = "上传户型底图或物品照片")
    @OperationLog(module = "ITEM", operationType = "CREATE", description = "上传户型或物品图片", saveArgs = false)
    @PostMapping("/media")
    public Result<Map<String, String>> media(@RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        return Result.success(Map.of("url", writes.uploadImage(viewer(), file)));
    }

    // ---------- 房子 ----------

    @Operation(summary = "房子列表(本家 + 共享给我家的)")
    @GetMapping("/house/list")
    public Result<List<House>> houseList() {
        return Result.success(itemService.houseList(viewer()));
    }

    @Operation(summary = "新增房子")
    @OperationLog(module = "ITEM", operationType = "CREATE", description = "新增房子")
    @PostMapping("/house")
    public Result<House> houseCreate(@Valid @RequestBody HouseDTO dto) {
        return Result.success((House) writes.apply(viewer(),"HOUSE_NEW",null,dto));
    }

    @Operation(summary = "编辑房子")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "编辑房子")
    @PutMapping("/house/{id}")
    public Result<Void> houseUpdate(@PathVariable Long id, @Valid @RequestBody HouseDTO dto) {
        writes.apply(viewer(),"HOUSE_EDIT",id,dto);
        return Result.success();
    }

    @Operation(summary = "删除房子")
    @OperationLog(module = "ITEM", operationType = "DELETE", description = "删除房子")
    @DeleteMapping("/house/{id}")
    public Result<Void> houseDelete(@PathVariable Long id, @Valid @RequestBody(required = false) HouseDTO dto) {
        writes.apply(viewer(),"HOUSE_DELETE",id,dto);
        return Result.success();
    }

    // ---------- 房子协作共享 ----------

    @Operation(summary = "房子的共享清单")
    @GetMapping("/house/{id}/shares")
    public Result<List<Map<String, Object>>> houseShares(@PathVariable Long id) {
        houseShareService.requireOwn(id, viewer());
        return Result.success(houseShareService.listShares(id));
    }

    @Operation(summary = "设置房子的共享家庭(全量替换)")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "设置房子共享")
    @PutMapping("/house/{id}/shares")
    public Result<Void> houseSharesSave(@PathVariable Long id, @Valid @RequestBody HouseShareDTO dto) {
        writes.apply(viewer(), "HOUSE_SHARES", id, dto);
        return Result.success();
    }

    @Operation(summary = "撤销某家庭的房子共享")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "撤销房子共享")
    @DeleteMapping("/house/{id}/shares/{familyId}")
    public Result<Void> houseShareRevoke(@PathVariable Long id, @PathVariable Long familyId) {
        houseShareService.revokeShare(id, familyId, viewer());
        return Result.success();
    }

    // ---------- 房间 ----------

    @Operation(summary = "房间列表")
    @GetMapping("/room/list")
    public Result<List<Room>> roomList(@RequestParam(required = false) Long houseId) {
        return Result.success(itemService.roomList(viewer(), houseId));
    }

    @Operation(summary = "新增房间")
    @OperationLog(module = "ITEM", operationType = "CREATE", description = "新增房间")
    @PostMapping("/room")
    public Result<Room> roomCreate(@Valid @RequestBody RoomDTO dto) {
        return Result.success((Room) writes.apply(viewer(),"ROOM_NEW",null,dto));
    }

    @Operation(summary = "编辑房间")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "编辑房间")
    @PutMapping("/room/{id}")
    public Result<Void> roomUpdate(@PathVariable Long id, @Valid @RequestBody RoomDTO dto) {
        writes.apply(viewer(),"ROOM_EDIT",id,dto);
        return Result.success();
    }

    @Operation(summary = "删除房间")
    @OperationLog(module = "ITEM", operationType = "DELETE", description = "删除房间")
    @DeleteMapping("/room/{id}")
    public Result<Void> roomDelete(@PathVariable Long id) {
        writes.apply(viewer(),"ROOM_DELETE",id,null);
        return Result.success();
    }

    // ---------- 家具 ----------

    @Operation(summary = "家具列表")
    @GetMapping("/furniture/list")
    public Result<List<Furniture>> furnitureList(@RequestParam(required = false) Long roomId) {
        return Result.success(itemService.furnitureList(viewer(), roomId));
    }

    @Operation(summary = "家庭默认冰箱(无则创建)")
    @GetMapping("/furniture/default-fridge")
    public Result<Furniture> furnitureDefaultFridge() {
        return Result.success(itemService.getDefaultFridge(viewer()));
    }

    @Operation(summary = "新增家具")
    @OperationLog(module = "ITEM", operationType = "CREATE", description = "新增家具")
    @PostMapping("/furniture")
    public Result<Furniture> furnitureCreate(@Valid @RequestBody FurnitureDTO dto) {
        return Result.success((Furniture) writes.apply(viewer(),"FURNITURE_NEW",null,dto));
    }

    @Operation(summary = "编辑家具")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "编辑家具")
    @PutMapping("/furniture/{id}")
    public Result<Void> furnitureUpdate(@PathVariable Long id, @Valid @RequestBody FurnitureDTO dto) {
        writes.apply(viewer(),"FURNITURE_EDIT",id,dto);
        return Result.success();
    }

    @Operation(summary = "删除家具")
    @OperationLog(module = "ITEM", operationType = "DELETE", description = "删除家具")
    @DeleteMapping("/furniture/{id}")
    public Result<Void> furnitureDelete(@PathVariable Long id) {
        writes.apply(viewer(),"FURNITURE_DELETE",id,null);
        return Result.success();
    }

    @Operation(summary = "家具移入家具库(画板移除,物品归属不变)")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "家具移入家具库(画板移除)")
    @PutMapping("/furniture/{id}/unplace")
    public Result<Void> furnitureUnplace(@PathVariable Long id) {
        writes.apply(viewer(),"LIBRARY",id,null);
        return Result.success();
    }

    // ---------- 物品 ----------

    @Operation(summary = "物品列表/搜索")
    @GetMapping("/list")
    public Result<List<Map<String, Object>>> itemList(@RequestParam(required = false) String keyword,
                                                       @RequestParam(required = false) Long roomId,
                                                       @RequestParam(required = false) Long furnitureId,
                                                       @RequestParam(required = false) String type,
                                                       @RequestParam(required = false) Integer limit,
                                                       @RequestParam(required = false) Long itemId) {
        return Result.success(itemService.itemList(viewer(), keyword, roomId, furnitureId, type, limit, itemId));
    }

    @Operation(summary = "新增物品")
    @OperationLog(module = "ITEM", operationType = "CREATE", description = "新增物品")
    @PostMapping
    public Result<Item> itemCreate(@Valid @RequestBody ItemDTO dto) {
        return Result.success((Item) writes.apply(viewer(),"ITEM_NEW",null,dto));
    }

    @Operation(summary = "编辑物品")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "编辑物品")
    @PutMapping("/{id}")
    public Result<Void> itemUpdate(@PathVariable Long id, @Valid @RequestBody ItemDTO dto) {
        writes.apply(viewer(),"ITEM_EDIT",id,dto);
        return Result.success();
    }

    @Operation(summary = "删除物品")
    @OperationLog(module = "ITEM", operationType = "DELETE", description = "删除物品")
    @DeleteMapping("/{id}")
    public Result<Void> itemDelete(@PathVariable Long id, @Valid @RequestBody(required = false) ItemDTO dto) {
        writes.apply(viewer(),"ITEM_DELETE",id,dto);
        return Result.success();
    }

    @Operation(summary = "取出食材")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "取出食材")
    @PostMapping("/{id}/take")
    public Result<Void> itemTake(@PathVariable Long id, @Valid @RequestBody ItemTakeDTO dto) {
        writes.apply(viewer(),"TAKE",id,dto);
        return Result.success();
    }

    @Operation(summary = "批量设置物品所属家具")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "批量设置物品所属家具")
    @PutMapping("/batch/furniture")
    public Result<Void> itemBatchAssignFurniture(@RequestBody ItemBatchDTO dto) {
        writes.apply(viewer(),"BATCH",null,dto);
        return Result.success();
    }

    // ---------- 户型图(2期) ----------

    @Operation(summary = "户型图数据(房子元信息+房间+家具+物品)")
    @GetMapping("/floor-plan")
    public Result<Map<String, Object>> floorPlan(@RequestParam Long houseId,
                                                 @RequestParam(required = false) Integer floor) {
        return Result.success(writes.plan(viewer(), houseId, floor));
    }

    @Operation(summary = "保存楼层配置(底图/比例尺)")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "保存楼层配置(底图/比例尺)")
    @PutMapping("/house/{id}/floor-plans")
    public Result<Void> houseFloorPlans(@PathVariable Long id, @Valid @RequestBody HouseDTO dto) {
        writes.apply(viewer(),"CONFIG",id,dto);
        return Result.success();
    }

    @Operation(summary = "一次保存同层房间和家具的位置与尺寸")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "调整户型图房间和家具")
    @PutMapping("/floor-plan/geometry")
    public Result<Void> floorPlanGeometry(@Valid @RequestBody FloorPlanGeometryDTO dto) {
        writes.apply(viewer(),"GEOMETRY",null,dto);
        return Result.success();
    }

    @Operation(summary = "裁剪或粘合房间并迁移关联位置")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "裁剪或粘合户型图房间")
    @PutMapping("/floor-plan/reshape")
    public Result<Void> reshapeFloorPlan(@Valid @RequestBody FloorPlanReshapeDTO dto) {
        writes.apply(viewer(),"RESHAPE",null,dto);
        return Result.success();
    }

    @Operation(summary = "保存房间几何")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "保存房间几何")
    @PutMapping("/room/{id}/geometry")
    public Result<Void> roomGeometry(@PathVariable Long id, @Valid @RequestBody RoomDTO dto) {
        writes.apply(viewer(),"DRAW",id,dto);
        return Result.success();
    }

    @Operation(summary = "保存家具几何")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "保存家具几何")
    @PutMapping("/furniture/{id}/geometry")
    public Result<Void> furnitureGeometry(@PathVariable Long id, @Valid @RequestBody FurnitureDTO dto) {
        writes.apply(viewer(),"PLACE",id,dto);
        return Result.success();
    }

    @Operation(summary = "保存物品相对坐标")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "保存物品相对坐标")
    @PutMapping("/{id}/place")
    public Result<Void> itemPlace(@PathVariable Long id, @Valid @RequestBody ItemDTO dto) {
        writes.apply(viewer(),"PIN",id,dto);
        return Result.success();
    }

    @Operation(summary = "核对楼层、拆并或清图的影响范围")
    @PostMapping("/floor-plan/preview")
    public Result<Map<String,Object>> preview(@Valid @RequestBody ItemLevelDTO dto) {
        return Result.success(writes.preview(viewer(),dto));
    }

    @Operation(summary = "整体调整楼层或更新当前层图纸设置")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "调整楼层和户型底图")
    @PutMapping("/house/{id}/levels")
    public Result<Void> levels(@PathVariable Long id, @Valid @RequestBody ItemLevelDTO dto) {
        writes.apply(viewer(),"LEVELS",id,dto);
        return Result.success();
    }

    @Operation(summary = "摆放家具、移回家具库或删除")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "调整家具摆放和归属")
    @PutMapping("/furniture/{id}/placement")
    public Result<Void> placement(@PathVariable Long id,@Valid @RequestBody FurnitureDTO dto) {
        writes.apply(viewer(),"PLACEMENT",id,dto);
        return Result.success();
    }

    @Operation(summary = "修改一件或一批物品的位置")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "调整物品位置和标点")
    @PutMapping("/locations")
    public Result<Void> locations(@Valid @RequestBody ItemLocationDTO dto) {
        writes.apply(viewer(),"LOCATIONS",null,dto);
        return Result.success();
    }

    @Operation(summary = "核对本人操作的保存结果")
    @GetMapping("/operations/{id}")
    public Result<Map<String,Object>> operationResult(@PathVariable String id) {
        return Result.success(writes.status(viewer(),id));
    }

    @Operation(summary = "撤销本人最近一次房间拆并")
    @OperationLog(module = "ITEM", operationType = "UPDATE", description = "撤销户型房间拆分或合并")
    @PostMapping("/operations/{id}/undo")
    public Result<Void> undo(@PathVariable String id,@Valid @RequestBody ItemWriteDTO dto) {
        writes.undo(viewer(),id,dto);
        return Result.success();
    }

    // ---------- AI 语义 ----------

    @Operation(summary = "AI 找物(自然语言搜索)")
    @OperationLog(module = "ITEM", operationType = "QUERY", description = "AI 找物")
    @PostMapping("/ai/find")
    public Result<Map<String, Object>> aiFind(@RequestBody ItemAiDTO dto) {
        return Result.success(itemAiService.find(viewer(), dto.getQuery()));
    }

    @Operation(summary = "解析收纳位置与同名候选，不写入")
    @PostMapping("/ai/put-preview")
    public Result<Map<String,Object>> previewPut(@Valid @RequestBody ItemAiDTO dto) {
        return Result.success(itemAiService.put(viewer(),dto.getText()));
    }

    @Deprecated
    @Operation(summary = "旧版自动登记已关闭，请升级后核对位置")
    @PostMapping("/ai/put")
    public Result<Map<String,Object>> aiPut(@RequestBody ItemAiDTO dto) {
        throw new com.ihomy.common.BizException(com.ihomy.common.ResultCode.CONFLICT, "请升级后核对物品与放置位置");
    }
}
