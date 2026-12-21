package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.common.BizException;
import com.ihomy.common.Result;
import com.ihomy.common.ResultCode;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.HomesteadDevService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 瓦舍炊烟调试接口(/api/game/homestead/dev/*):只在 app.dev-tools-enabled=true 的测试环境可用。
 * 生产基线该开关为 false,关闭时统一按 404 处理。每次写操作回全量存档,前端沿用正常写操作的回填逻辑。
 */
@Tag(name = "瓦舍炊烟调试")
@RestController
@RequestMapping("/game/homestead/dev")
@RequiredArgsConstructor
public class HomesteadDevController {

    private final HomesteadDevService devService;
    private final SecurityHelper securityHelper;

    private LoginUser current() {
        LoginUser user = securityHelper.current();
        if (user == null || user.getUserId() == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return user;
    }

    @Operation(summary = "[测试] 设置材料数量")
    @OperationLog(module = "GAME", operationType = "UPDATE", description = "调试设置材料数量")
    @PostMapping("/item")
    public Result<Map<String, Object>> item(@RequestParam String itemCode, @RequestParam long qty) {
        LoginUser user = current();
        return Result.success(devService.setItem(user.getUserId(), user.getFamilyId(), itemCode, qty));
    }

    @Operation(summary = "[测试] 设置钱包、追加渡贝或恢复行舟次数")
    @OperationLog(module = "GAME", operationType = "UPDATE", description = "调试设置钱包")
    @PostMapping("/wallet")
    public Result<Map<String, Object>> wallet(@RequestParam(required = false) Long coins,
                                              @RequestParam(required = false) Long explorePoints,
                                              @RequestParam(required = false) Integer addShells,
                                              @RequestParam(defaultValue = "false") boolean resetVoyage) {
        LoginUser user = current();
        return Result.success(devService.setWallet(user.getUserId(), user.getFamilyId(), coins, explorePoints, addShells, resetVoyage));
    }

    @Operation(summary = "[测试] 设置技能等级与经验")
    @OperationLog(module = "GAME", operationType = "UPDATE", description = "调试设置技能等级")
    @PostMapping("/skill")
    public Result<Map<String, Object>> skill(@RequestParam String skillCode,
                                             @RequestParam(required = false) Integer level,
                                             @RequestParam(required = false) Long xp) {
        LoginUser user = current();
        return Result.success(devService.setSkill(user.getUserId(), user.getFamilyId(), skillCode, level, xp));
    }

    @Operation(summary = "[测试] 设置工具阶数 / 强化 / 磨损")
    @OperationLog(module = "GAME", operationType = "UPDATE", description = "调试设置工具")
    @PostMapping("/tool")
    public Result<Map<String, Object>> tool(@RequestParam String toolCode,
                                            @RequestParam(required = false) Integer tier,
                                            @RequestParam(required = false) Integer enhance,
                                            @RequestParam(required = false) Integer wear) {
        LoginUser user = current();
        return Result.success(devService.setTool(user.getUserId(), user.getFamilyId(), toolCode, tier, enhance, wear));
    }

    @Operation(summary = "[测试] 发放一件装备")
    @OperationLog(module = "GAME", operationType = "UPDATE", description = "调试发放装备")
    @PostMapping("/gear")
    public Result<Map<String, Object>> gear(@RequestParam String gearCode,
                                            @RequestParam(required = false) String quality,
                                            @RequestParam(required = false) Integer enhance) {
        LoginUser user = current();
        return Result.success(devService.grantGear(user.getUserId(), user.getFamilyId(), gearCode, quality, enhance));
    }

    @Operation(summary = "[测试] 初始化存档(清空为初始玩家)")
    @OperationLog(module = "GAME", operationType = "DELETE", description = "调试初始化小院存档")
    @PostMapping("/reset")
    public Result<Map<String, Object>> reset() {
        LoginUser user = current();
        return Result.success(devService.reset(user.getUserId(), user.getFamilyId()));
    }
}
