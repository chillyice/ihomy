package com.ihomy.garden.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.garden.GardenConst;
import com.ihomy.garden.content.AchievementFile;
import com.ihomy.garden.content.GardenContent;
import com.ihomy.garden.core.Ulid;
import com.ihomy.garden.entity.GardenLog;
import com.ihomy.garden.entity.GardenMember;
import com.ihomy.garden.entity.GardenStat;
import com.ihomy.garden.mapper.GardenInventoryMapper;
import com.ihomy.garden.mapper.GardenLogMapper;
import com.ihomy.garden.mapper.GardenStatMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 成就墙与常客里程碑(玩法稿 §15.4 / §4.4)。
 *
 * <p><b>判定不落新表</b>:18 条成就的达成状态全部来自 {@link GardenGrowthService#oneTime}(快照 / 图鉴 /
 * 成员 / 地块 / 日志推导);「获得日期」靠首次达成时写一条 {@code garden_log} 标记行
 * (action=ACHIEVE,crop_code=成就码)——日志清理只删 WATER/SUN/FERTILIZE/GIFT,标记行天然豁免。
 * 标记行的 op_id 是确定性合成的(family + 成就码),并发两次读到同一成就也只落一条(uk_op_id 兜底)。
 *
 * <p><b>成就只记账不发点</b>:技能点仍走 oneTime 的 18 点一次性奖励,同一批码,不重复发——
 * 面板上「已得 12/18」与技能页的 oneTimePoints 是同一件事的两个视图。
 *
 * <p><b>里程碑</b>:累计照料天数(有过照料记录的日期数,断签不清零)达标即可领,只给物不给点;
 * 每档只能领一次(action=MILESTONE 标记行 + 统一重放)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GardenAchievementService {

    public static final String ACTION_ACHIEVE = "ACHIEVE";
    public static final String ACTION_MILESTONE = "MILESTONE";

    private final GardenGrowthService growth;
    private final GardenContent content;
    private final GardenStatMapper statMapper;
    private final GardenLogMapper logMapper;
    private final GardenInventoryMapper inventoryMapper;
    private final GardenOpLedger ledger;

    /** GET /garden/achievements:18 条成就(分组 + 获得日期)+ 里程碑(进度 / 可领 / 已领) */
    public Map<String, Object> view(Long familyId, String actorUid) {
        AchievementFile file = content.achievements();
        Map<String, Boolean> oneTime = growth.oneTime(familyId);
        // 首次达成的成就落标记行(读时补写,确定性 op_id 去重)
        if (file != null && file.achievements() != null) {
            for (AchievementFile.Achievement a : file.achievements()) {
                if (Boolean.TRUE.equals(oneTime.get(a.code()))) {
                    markAchieved(familyId, actorUid, a.code(), a.name());
                }
            }
        }
        Map<String, LocalDateTime> dates = achieveDates(familyId);
        List<Map<String, Object>> achievements = new ArrayList<>();
        int achieved = 0;
        if (file != null && file.achievements() != null) {
            for (AchievementFile.Achievement a : file.achievements()) {
                boolean got = Boolean.TRUE.equals(oneTime.get(a.code()));
                if (got) {
                    achieved++;
                }
                Map<String, Object> av = new LinkedHashMap<>();
                av.put("code", a.code());
                av.put("group", a.group());
                av.put("name", a.name());
                av.put("target", a.target());
                av.put("achieved", got);
                av.put("achievedAt", dates.get(a.code()));
                achievements.add(av);
            }
        }
        int careDays = careDays(familyId);
        Map<String, LocalDateTime> claimed = milestoneDates(familyId);
        List<Map<String, Object>> milestones = new ArrayList<>();
        if (file != null && file.milestones() != null) {
            for (AchievementFile.Milestone m : file.milestones()) {
                Map<String, Object> mv = new LinkedHashMap<>();
                mv.put("code", m.code());
                mv.put("days", m.days());
                mv.put("name", m.name());
                mv.put("rewardText", m.rewardText());
                AchievementFile.Reward reward = m.reward();
                if (reward != null) {
                    Map<String, Object> rv = new LinkedHashMap<>();
                    rv.put("kind", reward.kind());
                    rv.put("crop", reward.crop());
                    rv.put("item", reward.item());
                    rv.put("name", reward.name());
                    mv.put("reward", rv);
                }
                boolean isClaimed = claimed.containsKey(m.code());
                mv.put("claimable", careDays >= m.days() && !isClaimed);
                mv.put("claimed", isClaimed);
                mv.put("claimedAt", claimed.get(m.code()));
                milestones.add(mv);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("achievedCount", achieved);
        out.put("totalCount", achievements.size());
        out.put("achievements", achievements);
        out.put("careDays", careDays);
        out.put("milestones", milestones);
        return out;
    }

    /** POST /garden/milestones/{code}/claim:累计照料天数达标即可领,只给物不给点 */
    @Transactional
    public Map<String, Object> claimMilestone(Long familyId, GardenMember me, String code, String opIdIn) {
        AchievementFile file = content.achievements();
        AchievementFile.Milestone m = file == null ? null : file.milestone(code);
        if (m == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个里程碑");
        }
        int days = careDays(familyId);
        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, ACTION_MILESTONE, null, m.code(), m.name());
        if (claimed != null) {
            ledger.requireSameAction(claimed, ACTION_MILESTONE);
            Map<String, Object> identity = new LinkedHashMap<>();
            identity.put("code", m.code());
            identity.put("name", m.name());
            identity.put("days", m.days());
            Map<String, Object> live = new LinkedHashMap<>();
            live.put("daysSoFar", days);
            live.put("inventoryUsed", inventoryMapper.sumQty(familyId));
            return ledger.replayReceipt(claimed, identity, live);
        }
        if (days < m.days()) {
            throw new BizException(ResultCode.CONFLICT,
                    "还没到:要照料满 " + m.days() + " 天,现在是 " + days + " 天");
        }
        // 只允许领一次:同一档的历史标记行(本笔占位行之外)存在即拒
        long already = logMapper.selectCount(new LambdaQueryWrapper<GardenLog>()
                .eq(GardenLog::getFamilyId, familyId)
                .eq(GardenLog::getAction, ACTION_MILESTONE)
                .eq(GardenLog::getCropCode, m.code())
                .ne(GardenLog::getOpId, opId));
        if (already > 0) {
            throw new BizException(ResultCode.CONFLICT, "这个里程碑已经领过了");
        }

        Map<String, Object> rewardView = new LinkedHashMap<>();
        AchievementFile.Reward reward = m.reward();
        if (reward != null && "SEED".equals(reward.kind()) && reward.crop() != null) {
            String item = GardenConst.seedItemCode(reward.crop());
            inventoryMapper.upsertAdd(familyId, item, GardenConst.ITEM_TYPE_CONSUMABLE, 1);
            rewardView.put("kind", "SEED");
            rewardView.put("item", item);
            rewardView.put("qty", 1);
            rewardView.put("name", reward.name() == null ? item : reward.name());
        } else if (reward != null && reward.item() != null) {
            inventoryMapper.upsertAdd(familyId, reward.item(), "ORNAMENT", 1);
            rewardView.put("kind", reward.kind());
            rewardView.put("item", reward.item());
            rewardView.put("qty", 1);
            rewardView.put("name", reward.name());
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", m.code());
        out.put("name", m.name());
        out.put("days", m.days());
        out.put("daysSoFar", days);
        out.put("reward", rewardView);
        out.put("inventoryUsed", inventoryMapper.sumQty(familyId));
        out.put("alreadyDone", false);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                "领了「" + m.name() + "」的" + m.rewardText()), out);
        log.info("[garden] milestone family={} code={} days={} opId={}", familyId, m.code(), days, opId);
        return out;
    }

    /** 累计照料天数:有过照料记录的日期数(断签不清零;不看连续段) */
    public int careDays(Long familyId) {
        return statMapper.selectList(new LambdaQueryWrapper<GardenStat>()
                .eq(GardenStat::getFamilyId, familyId)
                .gt(GardenStat::getCareCnt, 0)).size();
    }

    // ---------- 内部 ----------

    private void markAchieved(Long familyId, String actorUid, String code, String name) {
        String opId = GardenConst.synthOpId('H', familyId, code);
        GardenLog prev = ledger.claim(familyId, actorUid == null ? "SYSTEM" : actorUid, opId,
                ACTION_ACHIEVE, null, code, name);
        if (prev == null) {
            log.info("[garden] achievement first family={} code={}", familyId, code);
        }
    }

    private Map<String, LocalDateTime> achieveDates(Long familyId) {
        Map<String, LocalDateTime> out = new LinkedHashMap<>();
        for (GardenLog row : logMapper.selectList(new LambdaQueryWrapper<GardenLog>()
                .eq(GardenLog::getFamilyId, familyId)
                .eq(GardenLog::getAction, ACTION_ACHIEVE)
                .orderByAsc(GardenLog::getCreatedAt))) {
            if (row.getCropCode() != null) {
                out.putIfAbsent(row.getCropCode(), row.getCreatedAt());
            }
        }
        return out;
    }

    private Map<String, LocalDateTime> milestoneDates(Long familyId) {
        Map<String, LocalDateTime> out = new LinkedHashMap<>();
        for (GardenLog row : logMapper.selectList(new LambdaQueryWrapper<GardenLog>()
                .eq(GardenLog::getFamilyId, familyId)
                .eq(GardenLog::getAction, ACTION_MILESTONE)
                .orderByAsc(GardenLog::getCreatedAt))) {
            if (row.getCropCode() != null) {
                out.putIfAbsent(row.getCropCode(), row.getCreatedAt());
            }
        }
        return out;
    }
}
