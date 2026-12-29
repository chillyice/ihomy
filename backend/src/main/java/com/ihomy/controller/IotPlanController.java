package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.annotation.RequirePermission;
import com.ihomy.common.Result;
import com.ihomy.dto.IotAnchorDTO;
import com.ihomy.dto.IotPlanCommandDTO;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.IotPlanService;
import com.ihomy.service.access.ViewerScopeResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;

import java.util.List;
import java.util.Map;

@Tag(name = "户型图设备联动")
@RestController
@RequestMapping("/iot/plan")
@RequiredArgsConstructor
public class IotPlanController {
    private static final RequestAttributeSecurityContextRepository WATCH_CONTEXT =
            new RequestAttributeSecurityContextRepository();
    private final IotPlanService plans;
    private final SecurityHelper security;
    private final ViewerScopeResolver viewers;

    @Operation(summary = "本家户型的可见设备、状态与场景")
    @GetMapping
    public Result<Map<String,Object>> snapshot(@RequestParam long houseId, @RequestParam int floor) {
        return Result.success(plans.snapshot(viewers.resolve(), houseId, floor,
                security.hasPermission("storage:manage"), security.hasPermission("iot:control")));
    }

    @Operation(summary = "订阅当前设备视图的失效通知")
    @GetMapping("/watch")
    public DeferredResult<Result<Boolean>> watch(@RequestParam long houseId, @RequestParam int floor,
                                                 @RequestParam String stamp,
                                                 HttpServletRequest request, HttpServletResponse response) {
        var signal = plans.watch(viewers.resolve(), houseId, floor, stamp, security.hasPermission("storage:manage"),
                security.hasPermission("iot:control"));
        // Spring 会在另一个线程二次分派异步响应。只在本次请求中保留认证，不创建会话。
        WATCH_CONTEXT.saveContext(SecurityContextHolder.getContext(), request, response);
        return signal;
    }

    @Operation(summary = "确认或移除设备挂点")
    @OperationLog(module = "IOT", operationType = "UPDATE", description = "更新户型图中的设备位置", saveArgs = false)
    @RequirePermission("storage:manage")
    @PutMapping("/{id}/anchor")
    public Result<Void> anchor(@PathVariable long id, @Valid @RequestBody IotAnchorDTO dto) {
        plans.bind(viewers.resolve(), id, dto);
        return Result.success();
    }

    @Operation(summary = "按挂点和当前户型版本控制设备")
    @OperationLog(module = "IOT", operationType = "UPDATE", description = "从户型图控制设备", saveArgs = false)
    @RequirePermission("iot:control")
    @PostMapping("/{id}/command")
    public Result<Map<String,Object>> command(@PathVariable long id, @Valid @RequestBody IotPlanCommandDTO dto) {
        return Result.success(plans.command(viewers.resolve(), id, dto));
    }

    @Operation(summary = "向 HA 单独核对状态，不重发命令")
    @RequirePermission("iot:control")
    @PostMapping("/{id}/verify")
    public Result<Map<String,Object>> verify(@PathVariable long id, @Valid @RequestBody IotPlanCommandDTO dto) {
        return Result.success(plans.verify(viewers.resolve(), id, dto));
    }

    public record SceneCall(@NotNull @Positive Long houseId, @NotNull Integer floor,
                            @NotNull @PositiveOrZero Long expectedPlanVersion,
                            @NotEmpty @Size(max = 32) List<@Positive @NotNull Long> ids,
                            @NotEmpty @Size(max = 32) Map<@NotNull @Positive Long, @NotNull @PositiveOrZero Long> anchorVersions) {}

    @Operation(summary = "按已核对的设备清单调用家庭场景")
    @OperationLog(module = "IOT", operationType = "UPDATE", description = "从户型图执行家庭场景", saveArgs = false)
    @RequirePermission("iot:control")
    @PostMapping("/{id}/scene")
    public Result<Map<String,Object>> scene(@PathVariable long id, @Valid @RequestBody SceneCall dto) {
        return Result.success(plans.scene(viewers.resolve(), id, dto.houseId(), dto.floor(), dto.ids(), dto.expectedPlanVersion(), dto.anchorVersions()));
    }
}
