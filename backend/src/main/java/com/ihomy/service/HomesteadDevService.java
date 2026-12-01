package com.ihomy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.entity.HomesteadGear;
import com.ihomy.entity.HomesteadItem;
import com.ihomy.entity.HomesteadPlayer;
import com.ihomy.entity.HomesteadSkill;
import com.ihomy.entity.HomesteadTool;
import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.RarityDef;
import com.ihomy.homestead.content.ToolDef;
import com.ihomy.homestead.core.HomesteadLoot;
import com.ihomy.homestead.core.HomesteadWorkHand;
import com.ihomy.mapper.HomesteadGearMapper;
import com.ihomy.mapper.HomesteadItemMapper;
import com.ihomy.mapper.HomesteadPlayerMapper;
import com.ihomy.mapper.HomesteadSkillMapper;
import com.ihomy.mapper.HomesteadToolMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * 瓦舍炊烟调试工具(仅测试/开发环境):直接改材料、钱包、技能、工具与装备,绕过正常产出链。
 * 开关 app.dev-tools-enabled 在生产基线为 false;关闭时所有入口按 404 处理,不暴露测试后门。
 * 每次写入后重新结算并回全量存档,前端与正常写操作共用同一套回填逻辑。
 */
@Service
@RequiredArgsConstructor
public class HomesteadDevService {

    /** 探险点上限(与 HomesteadService 的积分上限同口径,防极端值溢出) */
    private static final long MAX_EXPLORE_POINTS = 100_000_000L;

    private final HomesteadService homesteadService;
    private final HomesteadContent content;
    private final HomesteadPlayerMapper playerMapper;
    private final HomesteadItemMapper itemMapper;
    private final HomesteadSkillMapper skillMapper;
    private final HomesteadToolMapper toolMapper;
    private final HomesteadGearMapper gearMapper;

    @Value("${app.dev-tools-enabled:false}")
    private boolean enabled;

    /** 设置背包物品数量(0 = 清空;行按「见过即保留」的口径,不删行) */
    @Transactional
    public Map<String, Object> setItem(Long userId, Long familyId, String itemCode, long qty) {
        requireEnabled();
        if (content.item(itemCode) == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个物品");
        }
        long target = Math.clamp(qty, 0L, HomesteadConst.MAX_ITEM_QTY);
        ensureSave(userId, familyId);
        HomesteadItem row = itemRow(userId, itemCode);
        if (row == null) {
            if (target > 0) {
                HomesteadItem fresh = new HomesteadItem();
                fresh.setUserId(userId);
                fresh.setItemCode(itemCode);
                fresh.setQty(target);
                itemMapper.insert(fresh);
            }
        } else if (!Long.valueOf(target).equals(row.getQty())) {
            row.setQty(target);
            itemMapper.updateById(row);
        }
        return homesteadService.state(userId, familyId);
    }

    /** 设置铜板 / 探险点(任一为 null 表示不改) */
    @Transactional
    public Map<String, Object> setWallet(Long userId, Long familyId, Long coins, Long explorePoints) {
        requireEnabled();
        if (coins == null && explorePoints == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "至少填一项");
        }
        ensureSave(userId, familyId);
        LambdaUpdateWrapper<HomesteadPlayer> update = new LambdaUpdateWrapper<HomesteadPlayer>()
                .eq(HomesteadPlayer::getUserId, userId);
        if (coins != null) {
            update.set(HomesteadPlayer::getCoins, Math.max(0L, coins));
        }
        if (explorePoints != null) {
            update.set(HomesteadPlayer::getExplorePoints, Math.clamp(explorePoints, 0L, MAX_EXPLORE_POINTS));
        }
        playerMapper.update(null, update);
        return homesteadService.state(userId, familyId);
    }

    /** 设置技能等级与当前级内经验(满级时经验固定 0) */
    @Transactional
    public Map<String, Object> setSkill(Long userId, Long familyId, String skillCode, Integer level, Long xp) {
        requireEnabled();
        if (content.skills().stream().noneMatch(def -> def.code().equals(skillCode))) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这门技能");
        }
        ensureSave(userId, familyId);
        int maxLevel = content.maxLevel();
        int targetLevel = Math.clamp(level == null ? 1 : level, 1, maxLevel);
        long targetXp = 0L;
        if (targetLevel < maxLevel) {
            long cap = content.xpForNextLevel(targetLevel);
            targetXp = Math.clamp(xp == null ? 0L : xp, 0L, Math.max(0L, cap - 1));
        }
        HomesteadSkill row = skillRow(userId, skillCode);
        if (row == null) {
            HomesteadSkill fresh = new HomesteadSkill();
            fresh.setUserId(userId);
            fresh.setSkillCode(skillCode);
            fresh.setLevel(targetLevel);
            fresh.setXp(targetXp);
            skillMapper.insert(fresh);
        } else {
            row.setLevel(targetLevel);
            row.setXp(targetXp);
            skillMapper.updateById(row);
        }
        return homesteadService.state(userId, familyId);
    }

    /** 设置工具阶数 / 强化 / 磨损(副手工具 OFF_* 的「阶」即制造进度 0–3) */
    @Transactional
    public Map<String, Object> setTool(Long userId, Long familyId, String toolCode,
                                       Integer tier, Integer enhance, Integer wear) {
        requireEnabled();
        HomesteadWorkHand hand = HomesteadWorkHand.find(toolCode);
        ToolDef tool = content.tool(toolCode);
        if (hand == null && tool == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这件工具");
        }
        int maxTier = hand == null ? HomesteadConst.MAX_TOOL_TIER : HomesteadWorkHand.LEVELS.size();
        int targetTier = Math.clamp(tier == null ? 0 : tier, 0, maxTier);
        int targetEnhance = Math.clamp(enhance == null ? 0 : enhance, 0, HomesteadConst.MAX_GEAR_TIER);
        int targetWear = Math.max(0, wear == null ? 0 : wear);
        ensureSave(userId, familyId);
        HomesteadTool row = toolRow(userId, toolCode);
        if (row == null) {
            HomesteadTool fresh = new HomesteadTool();
            fresh.setUserId(userId);
            fresh.setToolCode(toolCode);
            fresh.setTier(targetTier);
            fresh.setEnhance(targetEnhance);
            fresh.setWear(targetWear);
            fresh.setWornLevel(0);
            fresh.setCrowned(0);
            toolMapper.insert(fresh);
        } else {
            row.setTier(targetTier);
            row.setEnhance(targetEnhance);
            row.setWear(targetWear);
            row.setWornLevel(0);
            toolMapper.updateById(row);
        }
        return homesteadService.state(userId, familyId);
    }

    /** 发一件装备进存档(品质可选，词缀按品质现掷，强化上限同内容表) */
    @Transactional
    public Map<String, Object> grantGear(Long userId, Long familyId, String gearCode,
                                         String quality, Integer enhance) {
        requireEnabled();
        EquipmentDef def = content.gear(gearCode);
        if (def == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这件装备");
        }
        String targetQuality = quality == null || quality.isBlank() ? HomesteadConst.QUALITY_COMMON : quality;
        RarityDef rarity = content.rarity(targetQuality);
        if (rarity == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "没有这个品质");
        }
        int targetEnhance = Math.clamp(enhance == null ? 0 : enhance, 0, HomesteadConst.MAX_GEAR_TIER);
        ensureSave(userId, familyId);
        HomesteadGear row = new HomesteadGear();
        row.setUserId(userId);
        row.setGearCode(gearCode);
        row.setQuality(targetQuality);
        // 调试发放用纳秒时间参与掷点:每次发放换一组词缀,方便对比数值;正常掉落仍走引擎的确定性掷点
        long seed = System.nanoTime() ^ ((long) gearCode.hashCode() << 20) ^ userId;
        row.setAffixes(HomesteadLoot.formatAffixes(HomesteadLoot.affixes(content, targetQuality, seed)));
        row.setEnhance(targetEnhance);
        row.setWear(0);
        row.setWornLevel(0);
        row.setLocked(0);
        row.setRerollSeq(0);
        row.setRefine("");
        gearMapper.insert(row);
        return homesteadService.state(userId, familyId);
    }

    /** 测试开关关闭时与普通资源不存在一致 */
    private void requireEnabled() {
        if (!enabled) {
            throw new BizException(ResultCode.NOT_FOUND);
        }
    }

    /** 首次访问建号并补齐技能/工具/穿戴等行,后续读写都落在同一份存档上 */
    private void ensureSave(Long userId, Long familyId) {
        homesteadService.state(userId, familyId);
    }

    private HomesteadItem itemRow(Long userId, String itemCode) {
        return itemMapper.selectOne(new LambdaQueryWrapper<HomesteadItem>()
                .eq(HomesteadItem::getUserId, userId)
                .eq(HomesteadItem::getItemCode, itemCode));
    }

    private HomesteadSkill skillRow(Long userId, String skillCode) {
        return skillMapper.selectOne(new LambdaQueryWrapper<HomesteadSkill>()
                .eq(HomesteadSkill::getUserId, userId)
                .eq(HomesteadSkill::getSkillCode, skillCode));
    }

    private HomesteadTool toolRow(Long userId, String toolCode) {
        return toolMapper.selectOne(new LambdaQueryWrapper<HomesteadTool>()
                .eq(HomesteadTool::getUserId, userId)
                .eq(HomesteadTool::getToolCode, toolCode));
    }
}
