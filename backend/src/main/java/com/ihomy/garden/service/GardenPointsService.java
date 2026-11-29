package com.ihomy.garden.service;

import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.garden.GardenConst;
import com.ihomy.garden.entity.GardenLog;
import com.ihomy.garden.entity.GardenMember;
import com.ihomy.garden.entity.GardenWallet;
import com.ihomy.garden.mapper.GardenLogMapper;
import com.ihomy.garden.mapper.GardenStatMapper;
import com.ihomy.garden.mapper.GardenWalletMapper;
import com.ihomy.garden.core.Ulid;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.ihomy.service.PointsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 园币兑积分(玩法稿 §12.3):<b>10 园币 = 1 积分</b>,个人日封顶 20 分、家庭日封顶 40 分
 * (家长可调 1–100,读世界 settings 的三个键;不写则是默认值)。
 *
 * <p>为什么单向(园币 → 积分)且要封顶:积分是 ihomy 的通用货币,能换全家用的东西;
 * 园币只是本游戏内部结算。反向兑换会把游戏内产出直接变成家庭通用货币,绕开 ihomy 的积分规则。
 * 所以这里只开「攒够园币 · 换成积分」这一条出口,并把日封顶做在服务端(不是前端拦)。
 *
 * <p>幂等:走统一重放(契约 §0/§11.4)——先占 {@code garden_log.op_id}(action=EXCHANGE),
 * 重试同键原样回放首次回执(含当时的分值/扣币),不会二次扣币也不会二次发分。
 * 「今天已兑多少」= 当天 EXCHANGE 行回执快照里的 points 求和,零新表零新列。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GardenPointsService {

    private final GardenWalletMapper walletMapper;
    private final GardenStatMapper statMapper;
    private final GardenLogMapper logMapper;
    private final GardenGrowthService growth;
    private final GardenOpLedger ledger;
    private final PointsService pointsService;

    /**
     * 兑换:请求体可给 points(要换几分)或 coins(要花多少园币,须是 10 的倍数),二选一。
     *
     * @param pointsIn 要换的积分(null = 用 coinsIn 反推)
     * @param coinsIn  要花的园币(null = 用 pointsIn 算)
     */
    @Transactional
    public Map<String, Object> exchange(Long familyId, GardenMember me, Integer pointsIn, Integer coinsIn,
                                        String opIdIn) {
        Map<String, Object> caps = caps(familyId, me);
        int coinsPerPoint = (Integer) caps.get("coinsPerPoint");
        int personalCap = (Integer) caps.get("personalDaily");
        int familyCap = (Integer) caps.get("familyDaily");

        Integer points;
        if (pointsIn != null && pointsIn > 0) {
            if (coinsIn != null && coinsIn != pointsIn * coinsPerPoint) {
                throw new BizException(ResultCode.BAD_REQUEST, "要换的积分与要花的园币对不上");
            }
            points = pointsIn;
        } else if (coinsIn != null && coinsIn > 0) {
            if (coinsIn % coinsPerPoint != 0) {
                throw new BizException(ResultCode.BAD_REQUEST,
                        "园币要按 " + coinsPerPoint + " 的整数倍换,1 积分 = " + coinsPerPoint + " 园币");
            }
            points = coinsIn / coinsPerPoint;
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "要换多少积分,得说清楚");
        }
        int coins = points * coinsPerPoint;

        String opId = Ulid.orNext(opIdIn);
        GardenLog claimed = ledger.claim(familyId, me.getPlayerUid(), opId, "EXCHANGE", null, null, null);
        if (claimed != null) {
            ledger.requireSameAction(claimed, "EXCHANGE");
            Map<String, Object> identity = new LinkedHashMap<>();
            identity.put("points", points);
            identity.put("coinsSpent", coins);
            Map<String, Object> live = new LinkedHashMap<>();
            live.put("walletCoins", coinsOf(familyId, me.getPlayerUid()));
            live.putAll(usage(familyId, me));
            live.put("pointsBalance", pointsBalance(me));
            return ledger.replayReceipt(claimed, identity, live);
        }

        // 日封顶:个人 / 家庭两道,都按「今天已兑 + 本次」判;封顶是硬闸,不静默截断
        int personalUsed = (Integer) caps.get("personalUsedToday");
        int familyUsed = (Integer) caps.get("familyUsedToday");
        if (personalUsed + points > personalCap) {
            throw new BizException(ResultCode.CONFLICT,
                    "今天最多换 " + personalCap + " 分,你已换 " + personalUsed + " 分,这次只想换 " + points + " 分");
        }
        if (familyUsed + points > familyCap) {
            throw new BizException(ResultCode.CONFLICT,
                    "全家今天最多换 " + familyCap + " 分,已换 " + familyUsed + " 分,这次想换 " + points + " 分");
        }
        if (me.getSysUserId() == null) {
            throw new BizException(ResultCode.CONFLICT, "这个成员还没绑定账号,积分没处发");
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        // 先扣园币(余额不足 → 1008 带差额),再发积分;同一事务,发分失败会一起回滚
        walletMapper.insertIgnore(familyId, me.getPlayerUid());
        if (walletMapper.deduct(familyId, me.getPlayerUid(), coins) == 0) {
            GardenWallet wallet = walletMapper.selectOne(new LambdaQueryWrapper<GardenWallet>()
                    .eq(GardenWallet::getFamilyId, familyId)
                    .eq(GardenWallet::getPlayerUid, me.getPlayerUid()));
            long balance = wallet == null ? 0 : wallet.getCoins();
            throw new BizException(ResultCode.INSUFFICIENT_POINTS,
                    "园币不够,还差 " + Math.max(0, coins - balance) + " 枚");
        }
        int pointsBefore = pointsBalance(me);
        pointsService.addRecord(me.getSysUserId(), familyId, "GARDEN", points,
                "家圃时光:园币 " + coins + " 换积分 " + points);
        int pointsAfter = pointsBefore + points;
        statMapper.addPointsOut(familyId, today, points);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("points", points);
        out.put("coinsSpent", coins);
        out.put("coinsPerPoint", coinsPerPoint);
        out.put("pointsBefore", pointsBefore);
        out.put("pointsAfter", pointsAfter);
        // 今日已兑 = 兑换前用量 + 本次(不能回读:本笔的 result_json 要等 complete 才落库,
        // 早读会把这一笔漏掉,回执里显示「刚换了 5 分,今日已兑 0」)
        out.put("personalUsedToday", personalUsed + points);
        out.put("familyUsedToday", familyUsed + points);
        out.put("walletCoins", coinsOf(familyId, me.getPlayerUid()));
        out.put("alreadyDone", false);
        ledger.complete(familyId, opId, GardenOpLedger.clip(
                "把 " + coins + " 园币换成了 " + points + " 积分"), out);
        log.info("[garden] exchange family={} player={} coins={} points={} opId={}",
                familyId, me.getPlayerUid(), coins, points, opId);
        return out;
    }

    /**
     * 兑换口径与今日用量(全景 / 兑换回执共用):rate / 两个封顶 / 今日已兑(个人 + 家庭)。
     * 三个数值都可被世界 settings 覆盖(玩家在设置里调),不写则是 10 : 1、20 / 40。
     */
    public Map<String, Object> caps(Long familyId, GardenMember me) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("coinsPerPoint", intSetting(familyId, GardenConst.SETTINGS_EXCHANGE_RATE_KEY,
                GardenConst.COINS_PER_POINT_DEFAULT));
        out.put("personalDaily", intSetting(familyId, GardenConst.SETTINGS_EXCHANGE_PERSONAL_KEY,
                GardenConst.EXCHANGE_PERSONAL_DAILY_DEFAULT));
        out.put("familyDaily", intSetting(familyId, GardenConst.SETTINGS_EXCHANGE_FAMILY_KEY,
                GardenConst.EXCHANGE_FAMILY_DAILY_DEFAULT));
        out.put("pointsBalance", pointsBalance(me));
        out.putAll(usage(familyId, me));
        return out;
    }

    /** 今日已兑(个人 / 家庭):读当天 EXCHANGE 行回执快照里的 points */
    private Map<String, Object> usage(Long familyId, GardenMember me) {
        LocalDateTime since = LocalDate.now().atStartOfDay();
        int personal = logMapper.sumExchangePoints(familyId, me.getPlayerUid(), since);
        int family = logMapper.sumExchangePoints(familyId, null, since);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("personalUsedToday", personal);
        out.put("familyUsedToday", family);
        return out;
    }

    private int intSetting(Long familyId, String key, int fallback) {
        Integer v = growth.intFixture(familyId, key);
        return v == null || v < 0 ? fallback : v;
    }

    private int pointsBalance(GardenMember me) {
        return me.getSysUserId() == null ? 0 : pointsService.balance(me.getSysUserId());
    }

    private long coinsOf(Long familyId, String playerUid) {
        GardenWallet wallet = walletMapper.selectOne(new LambdaQueryWrapper<GardenWallet>()
                .eq(GardenWallet::getFamilyId, familyId)
                .eq(GardenWallet::getPlayerUid, playerUid));
        return wallet == null || wallet.getCoins() == null ? 0 : wallet.getCoins();
    }
}
