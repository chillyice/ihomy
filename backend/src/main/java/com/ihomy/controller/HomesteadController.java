package com.ihomy.controller;

import com.ihomy.common.BizException;
import com.ihomy.common.Result;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.HomesteadActionDTO;
import com.ihomy.dto.HomesteadBattleQueueDTO;
import com.ihomy.dto.HomesteadBuildingDTO;
import com.ihomy.dto.HomesteadBuildingInvestDTO;
import com.ihomy.dto.HomesteadBuildingWorkerDTO;
import com.ihomy.dto.HomesteadCarryDTO;
import com.ihomy.dto.HomesteadCombatDTO;
import com.ihomy.dto.HomesteadConsumeDTO;
import com.ihomy.dto.HomesteadConvertDTO;
import com.ihomy.dto.HomesteadExpeditionDTO;
import com.ihomy.dto.HomesteadGearDTO;
import com.ihomy.dto.HomesteadGearAscendDTO;
import com.ihomy.dto.HomesteadGearMergeDTO;
import com.ihomy.dto.HomesteadGearEnhanceDTO;
import com.ihomy.dto.HomesteadGearIdDTO;
import com.ihomy.dto.HomesteadGearLockDTO;
import com.ihomy.dto.HomesteadGemDTO;
import com.ihomy.dto.HomesteadLoadoutDTO;
import com.ihomy.dto.HomesteadQuestBlockCombatDTO;
import com.ihomy.dto.HomesteadQuestBlockDTO;
import com.ihomy.dto.HomesteadQuestExchangeDTO;
import com.ihomy.dto.HomesteadQuestSlotDTO;
import com.ihomy.dto.HomesteadQueueMoveDTO;
import com.ihomy.dto.HomesteadQueuePlanDTO;
import com.ihomy.dto.HomesteadQueueRemoveDTO;
import com.ihomy.dto.HomesteadQueueTimesDTO;
import com.ihomy.dto.HomesteadRepairDTO;
import com.ihomy.dto.HomesteadRiverDTO;
import com.ihomy.dto.HomesteadTrailDTO;
import com.ihomy.dto.HomesteadWildDTO;
import com.ihomy.dto.HomesteadSellDTO;
import com.ihomy.dto.HomesteadSetCrownDTO;
import com.ihomy.dto.HomesteadBazaarDTO;
import com.ihomy.dto.HomesteadShopDTO;
import com.ihomy.dto.HomesteadStarRouteDTO;
import com.ihomy.dto.HomesteadToolDTO;
import com.ihomy.dto.HomesteadToolEnhanceDTO;
import com.ihomy.dto.HomesteadWearDTO;
import com.ihomy.homestead.core.HomesteadCarryRules;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.HomesteadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 小院慢生活接口:读状态(顺带离线结算)、内容表、切动作、收工、卖物品、工具制造/升阶、
 * 装备打造/强化/穿戴/分解/锁定/重铸/一键最优、换装预设、探险派遣、积分兑换、场地升级、吃料理、
 * 任务板接取/领奖/放弃/刷新/屏蔽、庭院访客、凭证兑换、家庭榜。
 * 登录即可,无新权限码;写操作都是游戏内高频交互,与其它小游戏的奖励端点口径一致不记操作日志。
 * 写操作支持 Idempotency-Key 请求头(前端每次点击生成一个),重放不会二次入账。
 */
@Tag(name = "瓦舍炊烟")
@RestController
@RequestMapping("/game/homestead")
@RequiredArgsConstructor
public class HomesteadController {

    private final HomesteadService homesteadService;
    private final SecurityHelper securityHelper;

    /** 调试面板开关(仅测试环境的 external.yml 打开;生产基线 false) */
    @Value("${app.dev-tools-enabled:false}")
    private boolean devToolsEnabled;

    private LoginUser current() {
        LoginUser user = securityHelper.current();
        if (user == null || user.getUserId() == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return user;
    }

    @Operation(summary = "读取存档(先结算离线收益)")
    @GetMapping("/state")
    public Result<Map<String, Object>> state() {
        LoginUser user = current();
        return Result.success(homesteadService.state(user.getUserId(), user.getFamilyId()));
    }

    @Operation(summary = "读取内容表(蓝本 / 区域 / 商店 / 品质词缀套装)")
    @GetMapping("/content")
    public Result<Map<String, Object>> content() {
        current();
        Map<String, Object> out = homesteadService.contentView();
        // 前端据此决定是否显示调试面板入口
        out.put("devTools", devToolsEnabled);
        return Result.success(out);
    }

    @Operation(summary = "开始做某个动作(可指定做几次)")
    @PostMapping({"/action", "/action/start"})
    public Result<Map<String, Object>> action(@RequestBody @Valid HomesteadActionDTO dto,
                                              @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.startAction(
                user.getUserId(), user.getFamilyId(), dto.getActionCode(), dto.getTimes(), dto.getLoadoutIndex(), opId));
    }

    @Operation(summary = "把动作排到队列尾")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "动作排队")
    @PostMapping("/queue")
    public Result<Map<String, Object>> queue(@RequestBody @Valid HomesteadActionDTO dto,
                                             @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.enqueueAction(
                user.getUserId(), user.getFamilyId(), dto.getActionCode(), dto.getTimes(), dto.getLoadoutIndex(),
                Boolean.TRUE.equals(dto.getCheckSupply()), opId));
    }

    @Operation(summary = "按备料顺序一次排入多项工作")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "安排备料和制作")
    @PostMapping("/queue/plan")
    public Result<Map<String, Object>> queuePlan(@RequestBody @Valid HomesteadQueuePlanDTO dto,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.enqueuePlan(user.getUserId(), user.getFamilyId(), dto, opId));
    }

    @Operation(summary = "安排战斗，支持立即开战或排队")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "战斗排队")
    @PostMapping("/queue/battle")
    public Result<Map<String, Object>> queueBattle(@RequestBody @Valid HomesteadBattleQueueDTO dto,
                                                   @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.enqueueBattle(
                user.getUserId(), user.getFamilyId(), dto.getRegionCode(), dto.getMonster(),
                dto.getDifficulty(), dto.getLoadoutIndex(), dto.getTimes(), dto.isImmediate(), opId));
    }

    @Operation(summary = "调整动作队列顺序(挪到第 0 格 = 立即执行)")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "调整工作队列")
    @PostMapping("/queue/move")
    public Result<Map<String, Object>> moveQueue(@RequestBody @Valid HomesteadQueueMoveDTO dto,
                                                 @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.moveQueue(
                user.getUserId(), user.getFamilyId(), dto.getFrom(), dto.getTo(), dto.getEntryId(), opId));
    }

    @Operation(summary = "从动作队列里删掉某一格(删队头即取消正在做的那件)")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "DELETE", description = "删除队列里的工作")
    @PostMapping("/queue/remove")
    public Result<Map<String, Object>> removeQueue(@RequestBody @Valid HomesteadQueueRemoveDTO dto,
                                                   @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.removeQueue(
                user.getUserId(), user.getFamilyId(), dto.getIndex(), dto.getEntryId(), opId));
    }

    @Operation(summary = "修改队列中工作的剩余次数，0 表示一直做")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "修改剩余工作次数")
    @PostMapping("/queue/times")
    public Result<Map<String, Object>> queueTimes(@RequestBody @Valid HomesteadQueueTimesDTO dto,
                                                  @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.changeQueueTimes(
                user.getUserId(), user.getFamilyId(), dto.index(), dto.entryId(), dto.remaining(), opId));
    }

    @Operation(summary = "扩容动作队列(一次加一格)")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "扩容动作队列")
    @PostMapping("/queue/expand")
    public Result<Map<String, Object>> expandQueue(@RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.expandQueue(user.getUserId(), user.getFamilyId(), opId));
    }

    @Operation(summary = "查看动作耗时、产出和加成来源")
    @GetMapping("/action/preview")
    public Result<Map<String, Object>> actionPreview(@RequestParam String code,
                                                     @RequestParam(required = false) Integer loadoutIndex) {
        return Result.success(homesteadService.actionPreview(current().getUserId(), code, loadoutIndex));
    }

    @Operation(summary = "挑战怪物、地区或深处副本")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "出战副本")
    @PostMapping("/dungeon")
    public Result<Map<String,Object>> dungeon(@RequestParam String region, @RequestParam(required=false) String monster,
                                               @RequestParam long expected,
                                               @RequestParam(defaultValue="NORMAL") String difficulty,
                                               @RequestParam(required=false) Integer loadoutIndex,
                                               @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        var user = current();
        return Result.success(homesteadService.challenge(
                user.getUserId(), user.getFamilyId(), region, monster, expected, difficulty, loadoutIndex, opId));
    }

    @Operation(summary = "领取服务完成回执")
    @PostMapping("/service/ack")
    public Result<Map<String, Object>> ackService(@RequestParam(required = false) String id) {
        LoginUser user = current();
        return Result.success(homesteadService.ackService(user.getUserId(), user.getFamilyId(), id));
    }

    @Operation(summary = "用加急券立刻完成服务中正在做的那一件")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "服务加急")
    @PostMapping("/service/rush")
    public Result<Map<String, Object>> rushService(@RequestParam String kind,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.rushService(user.getUserId(), user.getFamilyId(), kind, opId));
    }

    @Operation(summary = "领取对局回放日志(播放完清空)")
    @PostMapping("/battle/ack")
    public Result<Map<String, Object>> ackBattle(@RequestParam(required = false) String id) {
        LoginUser user = current();
        return Result.success(homesteadService.ackBattle(user.getUserId(), user.getFamilyId(), id));
    }

    @Operation(summary = "雇佣一门技能的学徒(需要先解锁学堂;可挑档位)")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "雇佣学徒")
    @PostMapping("/apprentice/hire")
    public Result<Map<String, Object>> hireApprentice(@RequestParam String skill,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Integer tier,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.hireApprentice(user.getUserId(), user.getFamilyId(), skill, action, tier, opId));
    }

    @Operation(summary = "收取剩余产出并解雇学徒")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "解雇学徒")
    @PostMapping("/apprentice/dismiss")
    public Result<Map<String, Object>> dismissApprentice(@RequestParam String skill,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.dismissApprentice(user.getUserId(), user.getFamilyId(), skill, opId));
    }

    @Operation(summary = "收取学徒攒下的产出")
    @PostMapping("/apprentice/collect")
    public Result<Map<String, Object>> collectApprentice(@RequestParam String skill,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.collectApprentice(user.getUserId(), user.getFamilyId(), skill, opId));
    }

    @Operation(summary = "收取所有学徒攒下的产出")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "收取全部学徒产出")
    @PostMapping("/apprentice/collect-all")
    public Result<Map<String, Object>> collectAllApprentices(
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.collectAllApprentices(user.getUserId(), user.getFamilyId(), opId));
    }

    @Operation(summary = "设置学徒的工作目标(采集/加工/宝石/换物/换钱/强化)")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "设置学徒工作目标")
    @PostMapping("/apprentice/assign")
    public Result<Map<String, Object>> assignApprentice(@RequestParam String skill, @RequestParam String action,
            @RequestParam(required = false) Integer targetLevel,
            @RequestParam(required = false) Boolean charm,
            @RequestParam(required = false) Integer minProtectLevel,
            @RequestParam(required = false) String protect,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.assignApprentice(user.getUserId(), user.getFamilyId(), skill, action,
                targetLevel, charm, minProtectLevel, protect, opId));
    }

    @Operation(summary = "升级学徒的一条升级线")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "升级学徒")
    @PostMapping("/apprentice/upgrade")
    public Result<Map<String, Object>> upgradeApprentice(@RequestParam String skill, @RequestParam String track,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.upgradeApprentice(user.getUserId(), user.getFamilyId(), skill, track, opId));
    }

    @Operation(summary = "把学徒绑定到流水线")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "学徒绑定流水线")
    @PostMapping("/apprentice/pipeline/assign")
    public Result<Map<String, Object>> assignApprenticePipeline(@RequestParam String skill,
            @RequestParam Long pipelineId,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.assignApprenticePipeline(user.getUserId(), user.getFamilyId(), skill,
                pipelineId, opId));
    }

    @Operation(summary = "保存或更新一条学徒流水线")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "保存学徒流水线")
    @PostMapping("/apprentice/pipeline/save")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> savePipeline(@RequestBody Map<String, Object> body,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        Long id = body.get("id") instanceof Number number ? number.longValue() : null;
        String name = body.get("name") == null ? null : String.valueOf(body.get("name"));
        List<Map<String, Object>> steps = body.get("steps") instanceof List<?> list
                ? (List<Map<String, Object>>) list : null;
        return Result.success(homesteadService.savePipeline(user.getUserId(), user.getFamilyId(), id, name, steps, opId));
    }

    @Operation(summary = "删除一条学徒流水线")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "删除学徒流水线")
    @PostMapping("/apprentice/pipeline/delete")
    public Result<Map<String, Object>> deletePipeline(@RequestParam Long id,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.deletePipeline(user.getUserId(), user.getFamilyId(), id, opId));
    }

    @Operation(summary = "扩充流水线数量")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "扩充学徒流水线")
    @PostMapping("/apprentice/pipeline/expand")
    public Result<Map<String, Object>> expandPipeline(
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.expandPipeline(user.getUserId(), user.getFamilyId(), opId));
    }

    @Operation(summary = "领取本周某门技能的周常奖励(经验 + 任务水晶 + 稀有引子)")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "领取技能周常")
    @PostMapping("/weekly/claim")
    public Result<Map<String, Object>> claimWeekly(@RequestParam String skill,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.claimWeekly(user.getUserId(), user.getFamilyId(), skill, opId));
    }

    @Operation(summary = "保存主动技能栏顺序与触发条件")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "调整战斗技能栏")
    @PostMapping("/combat/skills")
    public Result<Map<String, Object>> saveCombatSkills(@RequestBody @Valid HomesteadCombatDTO dto,
                                                        @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.saveCombatSlots(
                user.getUserId(), user.getFamilyId(), dto.getSchool(), dto.getSlots(), dto.getTriggers(), opId));
    }

    @Operation(summary = "用技能书学一个主动技能")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "学习战斗技能")
    @PostMapping("/combat/learn/{code}")
    public Result<Map<String, Object>> learnCombatSkill(@PathVariable String code,
                                                        @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.learnCombatSkill(user.getUserId(), user.getFamilyId(), code, opId));
    }

    @Operation(summary = "收工回到空闲")
    @PostMapping("/stop")
    public Result<Map<String, Object>> stop(@RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.stop(user.getUserId(), user.getFamilyId(), opId));
    }

    @Operation(summary = "卖出背包物品")
    @PostMapping("/sell")
    public Result<Map<String, Object>> sell(@RequestBody @Valid HomesteadSellDTO dto,
                                            @RequestHeader(value = "Idempotency-Key", required = false) String opId,
                                            @RequestParam(defaultValue = "false") boolean queued) {
        LoginUser user = current();
        return Result.success(homesteadService.sell(
                user.getUserId(), user.getFamilyId(), dto.getItemCode(), dto.getQty(), dto.getMode(), queued, opId));
    }

    @Operation(summary = "用服务特产兑换同阶材料")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "兑换同阶材料")
    @PostMapping("/service-find/redeem")
    public Result<Map<String, Object>> redeemFind(@RequestParam String token, @RequestParam String target,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId,
            @RequestParam(defaultValue = "false") boolean queued) {
        LoginUser user = current();
        return Result.success(homesteadService.redeemFind(
                user.getUserId(), user.getFamilyId(), token, target, queued, opId));
    }

    @Operation(summary = "用背包物品换取同阶物品")
    @PostMapping("/conversion")
    public Result<Map<String, Object>> convert(@RequestBody @Valid HomesteadConvertDTO dto,
                                               @RequestHeader(value = "Idempotency-Key", required = false) String opId,
                                               @RequestParam(defaultValue = "false") boolean queued) {
        LoginUser user = current();
        return Result.success(homesteadService.convert(
                user.getUserId(), user.getFamilyId(), dto.getItemCode(), dto.getTargetItemCode(), dto.getQty(), queued, opId));
    }

    @Operation(summary = "查看山海奇境、流派搭配、战利与图样")
    @GetMapping("/wild")
    public Result<Map<String, Object>> wild() {
        LoginUser user = current();
        return Result.success(homesteadService.wild(user.getUserId(), user.getFamilyId()));
    }

    @Operation(summary = "选择奇境支路出战、备食盒或炼成战利品")
    @PostMapping("/wild")
    public Result<Map<String, Object>> visitWild(@RequestBody @Valid HomesteadWildDTO dto,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.visitWild(user.getUserId(), user.getFamilyId(), dto, opId));
    }

    @Operation(summary = "查看巡山手札、战前备物和战后研习")
    @GetMapping("/trail")
    public Result<Map<String, Object>> trail() {
        LoginUser user = current();
        return Result.success(homesteadService.trail(user.getUserId(), user.getFamilyId()));
    }

    @Operation(summary = "巡山交付、制作或携带战备、研习战法")
    @PostMapping("/trail")
    public Result<Map<String, Object>> visitTrail(@RequestBody @Valid HomesteadTrailDTO dto,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.visitTrail(user.getUserId(), user.getFamilyId(), dto, opId));
    }

    @Operation(summary = "查看百工渡的河街、行舟、船队与印记")
    @GetMapping("/river")
    public Result<Map<String, Object>> river() {
        LoginUser user = current();
        return Result.success(homesteadService.river(user.getUserId(), user.getFamilyId()));
    }

    @Operation(summary = "在百工渡修缮、行舟、交货或启用印记")
    @PostMapping("/river")
    public Result<Map<String, Object>> visitRiver(@RequestBody @Valid HomesteadRiverDTO dto,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.visitRiver(user.getUserId(), user.getFamilyId(), dto, opId));
    }

    @Operation(summary = "用观测记录解读一条星图路线")
    @PostMapping("/stargazing/read")
    public Result<Map<String, Object>> readStars(@RequestBody @Valid HomesteadStarRouteDTO dto,
                                                 @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.readStars(user.getUserId(), user.getFamilyId(), dto.route(), opId));
    }

    @Operation(summary = "携带星图派遣探险")
    @PostMapping("/stargazing/visit")
    public Result<Map<String, Object>> visitStars(@RequestBody @Valid HomesteadStarRouteDTO dto,
                                                  @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.visitStars(user.getUserId(), user.getFamilyId(), dto.route(), opId));
    }

    @Operation(summary = "制造、升级工具或同阶换料")
    @PostMapping("/tool")
    public Result<Map<String, Object>> craftTool(@RequestBody @Valid HomesteadToolDTO dto,
                                                 @RequestHeader(value = "Idempotency-Key", required = false) String opId,
                                                 @RequestParam(defaultValue = "false") boolean queued) {
        LoginUser user = current();
        return Result.success(homesteadService.craftTool(
                user.getUserId(), user.getFamilyId(), dto.getToolCode(), dto.getExpectedTier(), dto.isUseFind(),
                dto.getSelections(), dto.isReplace(), queued, opId));
    }

    @Operation(summary = "研习下一档装备工艺")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "研习装备工艺")
    @PostMapping("/gear/progression")
    public Result<Map<String, Object>> researchGear(@RequestParam int tier,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.researchGear(user.getUserId(), user.getFamilyId(), tier, opId));
    }

    @Operation(summary = "打造装备(产出实例)")
    @PostMapping("/gear")
    public Result<Map<String, Object>> craftGear(@RequestBody @Valid HomesteadGearDTO dto,
                                                 @RequestHeader(value = "Idempotency-Key", required = false) String opId,
                                                 @RequestParam(defaultValue = "false") boolean queued) {
        LoginUser user = current();
        return Result.success(homesteadService.craftGear(
                user.getUserId(), user.getFamilyId(), dto.getGearCode(), dto.isUseFind(), dto.getQty(),
                dto.getFeedIds(), dto.getSelections(), queued, opId));
    }

    @GetMapping("/blueprints")
    public Result<Map<String, Object>> blueprints() {
        LoginUser user = current();
        return Result.success(homesteadService.blueprints(user.getUserId(), user.getFamilyId()));
    }

    @PostMapping("/gear/quote")
    public Result<Map<String, Object>> quoteGear(@RequestBody @Valid HomesteadGearDTO dto) {
        LoginUser user = current();
        return Result.success(homesteadService.quoteCraft(user.getUserId(), user.getFamilyId(),
                dto.getGearCode(), false, dto.isUseFind(), dto.getSelections()));
    }

    @PostMapping("/tool/quote")
    public Result<Map<String, Object>> quoteTool(@RequestBody @Valid HomesteadToolDTO dto) {
        LoginUser user = current();
        return Result.success(homesteadService.quoteCraft(user.getUserId(), user.getFamilyId(),
                dto.getToolCode(), true, dto.isUseFind(), dto.getSelections(), dto.isReplace()));
    }

    @Operation(summary = "强化装备(概率,失败归零)")
    @PostMapping("/gear/enhance")
    public Result<Map<String, Object>> enhanceGear(@RequestBody @Valid HomesteadGearEnhanceDTO dto,
                                                   @RequestHeader(value = "Idempotency-Key", required = false) String opId,
                                                   @RequestParam(defaultValue = "false") boolean queued) {
        LoginUser user = current();
        return Result.success(homesteadService.enhanceGear(
                user.getUserId(), user.getFamilyId(), dto.getGearId(), dto.charmOrFalse(), dto.getMinProtectLevel(),
                dto.getProtect() == null ? List.of() : dto.getProtect().amounts(), queued, opId));
    }

    @Operation(summary = "强化工具(概率,失败归零)")
    @PostMapping("/tool/enhance")
    public Result<Map<String, Object>> enhanceTool(@RequestBody @Valid HomesteadToolEnhanceDTO dto,
                                                   @RequestHeader(value = "Idempotency-Key", required = false) String opId,
                                                   @RequestParam(defaultValue = "false") boolean queued) {
        LoginUser user = current();
        return Result.success(homesteadService.enhanceTool(
                user.getUserId(), user.getFamilyId(), dto.getSkill(), dto.charmOrFalse(), dto.getMinProtectLevel(),
                dto.getProtect() == null ? List.of() : dto.getProtect().amounts(), queued, opId));
    }

    @Operation(summary = "修复磨损掉的强化等级")
    @PostMapping("/enhance/repair")
    public Result<Map<String, Object>> repairEnhance(@RequestBody @Valid HomesteadRepairDTO dto,
                                                     @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.repairEnhance(
                user.getUserId(), user.getFamilyId(), dto.getOwnerType(), dto.getOwnerId(), opId));
    }

    @Operation(summary = "升品/升阶(普通装备带垫子合成高一档,任务装备不用垫子)")
    @PostMapping("/gear/ascend")
    public Result<Map<String, Object>> ascendGear(@RequestBody @Valid HomesteadGearAscendDTO dto,
                                                  @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.ascendGear(
                user.getUserId(), user.getFamilyId(), dto.getGearId(), dto.getMaterialIds(), opId));
    }

    @Operation(summary = "合并同格的主材版与特产版(产物为第三件独立蓝本)")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "合并材质装备")
    @PostMapping("/gear/merge")
    public Result<Map<String, Object>> mergeGear(@RequestBody @Valid HomesteadGearMergeDTO dto,
                                                 @RequestHeader(value = "Idempotency-Key", required = false) String opId,
                                                 @RequestParam(defaultValue = "false") boolean queued) {
        LoginUser user = current();
        return Result.success(homesteadService.mergeGear(
                user.getUserId(), user.getFamilyId(), dto.getGearId(), dto.getWithGearId(),
                dto.getBlueprintCode(), queued, opId));
    }

    @PostMapping("/gear/stance")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "切换装备工艺姿态")
    public Result<Map<String, Object>> gearStance(@RequestBody @Valid com.ihomy.dto.HomesteadGearStanceDTO dto,
                                                 @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.gearStance(
                user.getUserId(), user.getFamilyId(), dto.gearId(), dto.stance(), opId));
    }

    @Operation(summary = "分解装备换材料")
    @PostMapping("/gear/dismantle")
    public Result<Map<String, Object>> dismantleGear(@RequestBody @Valid HomesteadGearIdDTO dto,
                                                     @RequestHeader(value = "Idempotency-Key", required = false) String opId,
                                                     @RequestParam(defaultValue = "false") boolean queued) {
        LoginUser user = current();
        return Result.success(homesteadService.dismantleGear(
                user.getUserId(), user.getFamilyId(), dto.getGearId(), queued, opId));
    }

    @Operation(summary = "卖出装备换铜板")
    @PostMapping("/gear/sell")
    public Result<Map<String, Object>> sellGear(@RequestBody @Valid HomesteadGearIdDTO dto,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.sellGear(
                user.getUserId(), user.getFamilyId(), dto.getGearId(), opId));
    }

    @Operation(summary = "合成宝石(工作,按件读条)")
    @PostMapping("/gear/gem/craft")
    public Result<Map<String, Object>> craftGem(@RequestBody @Valid HomesteadGemDTO dto,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String opId,
                                                @RequestParam(defaultValue = "false") boolean queued) {
        LoginUser user = current();
        return Result.success(homesteadService.craftGem(user.getUserId(), user.getFamilyId(),
                dto.getGemCode(), dto.getQty(), queued, opId));
    }

    @Operation(summary = "镶嵌宝石")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "镶嵌宝石")
    @PostMapping("/gear/gem")
    public Result<Map<String, Object>> socketGem(@RequestBody @Valid HomesteadGemDTO dto,
                                                 @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.socketGem(user.getUserId(), user.getFamilyId(),
                dto.getGearId(), dto.getGemCode(), dto.slotOrZero(), opId));
    }

    @Operation(summary = "取下宝石")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "取下宝石")
    @PostMapping("/gear/gem/remove")
    public Result<Map<String, Object>> removeGem(@RequestBody @Valid HomesteadGemDTO dto,
                                                 @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.removeGem(user.getUserId(), user.getFamilyId(),
                dto.getGearId(), dto.slotOrZero(), opId));
    }

    @Operation(summary = "锁定或解锁装备")
    @PostMapping("/gear/lock")
    public Result<Map<String, Object>> lockGear(@RequestBody @Valid HomesteadGearLockDTO dto,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.lockGear(
                user.getUserId(), user.getFamilyId(), dto.getGearId(), dto.lockedOrFalse(), opId));
    }

    @Operation(summary = "重铸装备词缀")
    @PostMapping("/gear/reroll")
    public Result<Map<String, Object>> rerollGear(@RequestBody @Valid HomesteadGearIdDTO dto,
                                                  @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.rerollGear(
                user.getUserId(), user.getFamilyId(), dto.getGearId(), opId));
    }

    @Operation(summary = "洗练装备三维(重掷属性分配与战力档)")
    @PostMapping("/gear/refine")
    public Result<Map<String, Object>> refineGear(@RequestBody @Valid HomesteadGearIdDTO dto,
                                                  @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.refineGear(
                user.getUserId(), user.getFamilyId(), dto.getGearId(), opId));
    }

    @Operation(summary = "工具加冕(满阶一次性,提速与耐磨)")
    @PostMapping("/tool/crown")
    public Result<Map<String, Object>> crownTool(@RequestBody @Valid HomesteadToolDTO dto,
                                                 @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.crownTool(
                user.getUserId(), user.getFamilyId(), dto.getToolCode(), opId));
    }

    @Operation(summary = "套装加冕(穿够九件一次性,档位与效果提升)")
    @PostMapping("/gear/set/crown")
    public Result<Map<String, Object>> crownSet(@RequestBody @Valid HomesteadSetCrownDTO dto,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.crownSet(
                user.getUserId(), user.getFamilyId(), dto.getSetCode(), opId));
    }

    @Operation(summary = "预览自动配装及各项收益变化")
    @GetMapping("/gear/auto/preview")
    public Result<Map<String, Object>> previewAutoWear(@RequestParam String focus,
                                                      @RequestParam(required = false) String skill) {
        return Result.success(homesteadService.previewAutoWear(current().getUserId(), focus, skill));
    }

    @Operation(summary = "确认自动配装(按手艺或综合搭配)")
    @PostMapping("/gear/auto")
    public Result<Map<String, Object>> autoWear(@RequestParam(value = "focus", required = false) String focus,
                                                @RequestParam(required = false) String skill,
                                                @RequestParam(required = false) String expected,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.autoWear(
                user.getUserId(), user.getFamilyId(), focus, skill, expected, opId));
    }

    @Operation(summary = "穿上或脱下装备/工具")
    @PostMapping("/wear")
    public Result<Map<String, Object>> wear(@RequestBody @Valid HomesteadWearDTO dto,
                                            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.wear(
                user.getUserId(), user.getFamilyId(), dto.getSlotCode(), dto.getGearId(), dto.getToolCode(), opId));
    }

    @Operation(summary = "试穿装备，比较同一部位换装前后的工作和战斗属性")
    @GetMapping("/wear/preview")
    public Result<Map<String, Object>> previewWear(@RequestParam Long gearId, @RequestParam String slotCode) {
        return Result.success(homesteadService.previewWear(current().getUserId(), gearId, slotCode));
    }

    @Operation(summary = "试穿工具，比较同一部位换工具前后的工作和战斗属性")
    @GetMapping("/wear/preview-tool")
    public Result<Map<String, Object>> previewWearTool(@RequestParam String toolCode, @RequestParam String slotCode) {
        return Result.success(homesteadService.previewWearTool(current().getUserId(), toolCode, slotCode));
    }

    @Operation(summary = "选择主攻手")
    @PostMapping("/wear/active")
    public Result<Map<String, Object>> activeHand(@RequestParam String slot,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.selectHand(user.getUserId(), user.getFamilyId(), slot, opId));
    }

    @Operation(summary = "全部属性快照(装备/词条/套装/工具/副手/料理/行囊/加冕/场地全折进去)")
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats(@RequestParam(required = false) String skill) {
        LoginUser user = current();
        return Result.success(homesteadService.statSheet(user.getUserId(), user.getFamilyId(), skill));
    }

    @Operation(summary = "保存当前穿戴为配装")
    @PostMapping("/loadout")
    public Result<Map<String, Object>> saveLoadout(@RequestBody @Valid HomesteadLoadoutDTO dto,
                                                   @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.saveLoadout(
                user.getUserId(), user.getFamilyId(), dto.indexOrOne(), dto.getName(), opId));
    }

    @Operation(summary = "比较已存配装，区分整套换装及开工出战时保留空位")
    @GetMapping("/loadout/preview")
    public Result<Map<String, Object>> previewLoadout(@RequestParam int index,
                                                      @RequestParam(defaultValue = "false") boolean keepMissing) {
        return Result.success(homesteadService.previewLoadout(current().getUserId(), index, keepMissing));
    }

    @Operation(summary = "应用配装")
    @PostMapping("/loadout/apply")
    public Result<Map<String, Object>> applyLoadout(@RequestBody @Valid HomesteadLoadoutDTO dto,
                                                    @RequestParam(required = false) String expected,
                                                    @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.applyLoadout(
                user.getUserId(), user.getFamilyId(), dto.indexOrOne(), expected, opId));
    }

    @Operation(summary = "新建配装(存下当前穿戴,第 3 套起收铜板)")
    @PostMapping("/loadout/create")
    public Result<Map<String, Object>> createLoadout(@RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.createLoadout(user.getUserId(), user.getFamilyId(), opId));
    }

    @Operation(summary = "派遣一趟探险")
    @PostMapping("/expedition/start")
    public Result<Map<String, Object>> startExpedition(@RequestBody @Valid HomesteadExpeditionDTO dto,
                                                       @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.startExpedition(
                user.getUserId(), user.getFamilyId(), dto.getRegionCode(), dto.getFieldItem(), opId));
    }

    @Operation(summary = "积分兑换宝箱或物品")
    @PostMapping("/shop/exchange")
    public Result<Map<String, Object>> exchange(@RequestBody @Valid HomesteadShopDTO dto,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.exchange(
                user.getUserId(), user.getFamilyId(), dto.getShopCode(), dto.qtyOrOne(), opId));
    }

    @Operation(summary = "大集买入每日货品")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "大集买入")
    @PostMapping("/bazaar/buy")
    public Result<Map<String, Object>> buyBazaar(@RequestBody @Valid HomesteadBazaarDTO dto,
                                                 @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.buyBazaar(
                user.getUserId(), user.getFamilyId(), dto.getOfferCode(), dto.qtyOrOne(), opId));
    }

    @Operation(summary = "建造或升级场地")
    @PostMapping("/building")
    public Result<Map<String, Object>> upgradeBuilding(@RequestBody @Valid HomesteadBuildingDTO dto,
                                                       @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.upgradeBuilding(
                user.getUserId(), user.getFamilyId(), dto.getBuildingCode(), dto.getExpectedLevel(), dto.isUseFind(), opId));
    }

    @Operation(summary = "雇佣工人加速场地施工")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "雇佣施工工人")
    @PostMapping("/building/worker")
    public Result<Map<String, Object>> hireWorker(@RequestBody @Valid HomesteadBuildingWorkerDTO dto,
                                                  @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.hireWorker(
                user.getUserId(), user.getFamilyId(), dto.getBuildingCode(), dto.getExpectedLevel(), dto.getFoodItem(), opId));
    }

    @Operation(summary = "投入素材加速场地施工")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "投入素材加速施工")
    @PostMapping("/building/invest")
    public Result<Map<String, Object>> investBuilding(@RequestBody @Valid HomesteadBuildingInvestDTO dto,
                                                      @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        java.util.Map<String, Long> items = new java.util.LinkedHashMap<>();
        if (dto.getItems() != null) {
            for (HomesteadBuildingInvestDTO.Stack stack : dto.getItems()) {
                if (stack.getItem() != null && stack.getQty() != null) {
                    items.merge(stack.getItem(), stack.getQty(), Long::sum);
                }
            }
        }
        return Result.success(homesteadService.investBuilding(
                user.getUserId(), user.getFamilyId(), dto.getBuildingCode(), dto.getExpectedLevel(), items, opId));
    }

    @Operation(summary = "整理随身行囊(食盒/水囊)")
    @PutMapping("/carry")
    public Result<Map<String, Object>> carry(@RequestBody @Valid HomesteadCarryDTO dto,
                                             @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        List<HomesteadCarryRules.Slot> slots = new ArrayList<>();
        if (dto.getSlots() != null) {
            for (HomesteadCarryDTO.Slot slot : dto.getSlots()) {
                slots.add(new HomesteadCarryRules.Slot(
                        slot.getSlot() == null ? 0 : slot.getSlot(),
                        slot.getCode(),
                        slot.getQty() == null ? 0L : slot.getQty()));
            }
        }
        return Result.success(homesteadService.putCarry(
                user.getUserId(), user.getFamilyId(), dto.getBag(), slots, opId));
    }

    @Operation(summary = "吃料理换限时加成")
    @PostMapping("/consume")
    public Result<Map<String, Object>> consume(@RequestBody @Valid HomesteadConsumeDTO dto,
                                               @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.consume(
                user.getUserId(), user.getFamilyId(), dto.getItemCode(), dto.qtyOrOne(),
                dto.fromCarry(), opId));
    }

    @Operation(summary = "领取采集发现")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "领取采集发现")
    @PostMapping("/gather/discoveries/claim")
    public Result<Map<String, Object>> claimGatheringDiscoveries(
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.claimGatheringDiscoveries(user.getUserId(), user.getFamilyId(), opId));
    }

    @Operation(summary = "接取一格任务")
    @PostMapping("/quest/accept")
    public Result<Map<String, Object>> acceptQuest(@RequestBody @Valid HomesteadQuestSlotDTO dto,
                                                   @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.acceptQuest(
                user.getUserId(), user.getFamilyId(), dto.getSlot(), opId));
    }

    @Operation(summary = "领取任务奖励")
    @PostMapping("/quest/claim")
    public Result<Map<String, Object>> claimQuest(@RequestBody @Valid HomesteadQuestSlotDTO dto,
                                                  @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.claimQuest(
                user.getUserId(), user.getFamilyId(), dto.getSlot(), opId));
    }

    @Operation(summary = "放弃已接的任务")
    @PostMapping("/quest/abandon")
    public Result<Map<String, Object>> abandonQuest(@RequestBody @Valid HomesteadQuestSlotDTO dto,
                                                    @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.abandonQuest(
                user.getUserId(), user.getFamilyId(), dto.getSlot(), opId));
    }

    @Operation(summary = "删除一条还没接的任务")
    @PostMapping("/quest/delete")
    public Result<Map<String, Object>> deleteQuest(@RequestBody @Valid HomesteadQuestSlotDTO dto,
                                                   @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.deleteQuest(
                user.getUserId(), user.getFamilyId(), dto.getSlot(), opId));
    }

    @Operation(summary = "花铜板刷新一条任务内容")
    @PostMapping("/quest/refresh")
    public Result<Map<String, Object>> refreshQuest(@RequestBody @Valid HomesteadQuestSlotDTO dto,
                                                    @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.refreshQuest(
                user.getUserId(), user.getFamilyId(), dto.getSlot(), opId));
    }

    @Operation(summary = "设置或清空一个技能屏蔽槽")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "设置任务屏蔽槽")
    @PostMapping("/quest/block")
    public Result<Map<String, Object>> blockQuest(@RequestBody @Valid HomesteadQuestBlockDTO dto,
                                                  @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.setQuestBlockSlot(
                user.getUserId(), user.getFamilyId(), dto.getSlot(), dto.getSkillCode(), opId));
    }

    @Operation(summary = "开关讨伐委托屏蔽")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "切换讨伐屏蔽")
    @PostMapping("/quest/block-combat")
    public Result<Map<String, Object>> blockCombat(@RequestBody @Valid HomesteadQuestBlockCombatDTO dto,
                                                   @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.setQuestCombatBlock(
                user.getUserId(), user.getFamilyId(), Boolean.TRUE.equals(dto.getBlocked()), opId));
    }

    @Operation(summary = "领取任务福袋")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "领取任务福袋")
    @PostMapping("/quest/gift")
    public Result<Map<String,Object>> questGift(@RequestParam long expected,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        var user = current();
        return Result.success(homesteadService.openQuestGift(user.getUserId(), user.getFamilyId(), expected, opId));
    }

    @Operation(summary = "升级任务板")
    @com.ihomy.annotation.OperationLog(module = "GAME", operationType = "UPDATE", description = "升级任务板")
    @PostMapping("/quest/upgrade")
    public Result<Map<String,Object>> questUpgrade(@RequestParam String code, @RequestParam int expected,
            @RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        var user = current();
        return Result.success(homesteadService.upgradeQuest(user.getUserId(), user.getFamilyId(), code, expected, opId));
    }

    @Operation(summary = "领取今天的庭院访客赠礼")
    @PostMapping("/quest/visitor")
    public Result<Map<String, Object>> claimVisitor(@RequestHeader(value = "Idempotency-Key", required = false) String opId) {
        LoginUser user = current();
        return Result.success(homesteadService.claimVisitor(
                user.getUserId(), user.getFamilyId(), opId));
    }

    @Operation(summary = "任务凭证兑换所")
    @PostMapping("/quest/exchange")
    public Result<Map<String, Object>> exchangeQuest(@RequestBody @Valid HomesteadQuestExchangeDTO dto,
                                                     @RequestHeader(value = "Idempotency-Key", required = false) String opId,
                                                     @RequestParam(defaultValue = "false") boolean queued) {
        LoginUser user = current();
        return Result.success(homesteadService.exchangeQuest(
                user.getUserId(), user.getFamilyId(), dto.getCode(), queued, opId));
    }

    @Operation(summary = "家庭小院指数榜")
    @GetMapping("/ranking")
    public Result<Map<String, Object>> ranking() {
        LoginUser user = current();
        return Result.success(homesteadService.ranking(user.getFamilyId(), user.getUserId()));
    }
}
