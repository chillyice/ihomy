package com.ihomy.garden.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.ihomy.common.BizException;
import com.ihomy.common.ResultCode;
import com.ihomy.garden.entity.GardenLog;
import com.ihomy.garden.mapper.GardenLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 幂等台账(契约 §0 / §11.4「先占键、再结算」)。
 *
 * <p>为什么不是「先结算、末尾插流水」:那样同键重放只能靠撞唯一键报 409,而且首笔恰好耗尽余额/库存时
 * 重放会被余额/库存校验先行拦下(返回 1008/409),客户端拿不到原回执。现在的顺序是:
 *
 * <ol>
 *   <li>{@link #claim} 先把 op_id 插进 garden_log(uk_op_id 即幂等锁);</li>
 *   <li>首次 → 返回 null,调用方继续结算,收尾 {@link #complete} 把回执快照写回该行;</li>
 *   <li>重放 → INSERT 撞唯一键,加锁回读已提交行(当前读,能看到并发方刚提交的行),
 *       调用方用 {@link #replayReceipt} 原样回放快照 + {@code alreadyDone:true},一律跳过结算;</li>
 *   <li>首次业务失败 → 事务回滚连带删掉占位行,客户端用同一个键重试仍按首次处理。</li>
 * </ol>
 *
 * <p>并发同键双跑:后到者阻塞在唯一索引上,直到先到者提交(或回滚)——
 * 提交则后到者拿到唯一键冲突走重放;回滚则后到者直接插成功,自己成为首次。业务只结算一次。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GardenOpLedger {

    /** 回执快照列宽(garden_log.result_json),超长不存快照(回放退化为状态回执) */
    private static final int RESULT_JSON_MAX = 1000;

    private final GardenLogMapper logMapper;
    private final ObjectMapper objectMapper;

    /**
     * 抢占 op_id。
     *
     * @return {@code null} = 本事务首次执行,调用方继续结算;
     * 非 null = 该键已成功落账,返回原流水行,调用方必须走重放回执、不得再结算
     */
    public GardenLog claim(Long familyId, String actorUid, String opId, String action,
                           Long plotId, String cropCode, String message) {
        GardenLog row = new GardenLog();
        row.setFamilyId(familyId);
        row.setActorUid(actorUid);
        row.setOpId(opId);
        row.setLamport(0L);
        row.setOrigin("IHOMY");
        row.setAction(action);
        row.setCropCode(cropCode);
        row.setPlotId(plotId);
        row.setMessage(message);
        try {
            logMapper.insert(row);
            return null;
        } catch (DataIntegrityViolationException e) {
            GardenLog prev = logMapper.selectForUpdate(familyId, opId);
            if (prev == null) {
                // 唯一冲突却没有可见行:只可能是别的事务刚回滚后的竞态,交给客户端重试
                throw new BizException(ResultCode.CONFLICT, "这个动作刚被处理过,请刷新查看");
            }
            log.info("[garden] op replay family={} opId={} action={}", familyId, opId, prev.getAction());
            return prev;
        }
    }

    /** 首次结算收尾:写系统文案 + 回执快照(快照超长或序列化失败则只写文案) */
    public void complete(Long familyId, String opId, String detail, Map<String, Object> result) {
        String json = null;
        if (result != null) {
            try {
                String s = objectMapper.writeValueAsString(result);
                if (s.length() <= RESULT_JSON_MAX) {
                    json = s;
                }
            } catch (Exception e) {
                log.warn("[garden] 回执快照序列化失败 opId={}", opId);
            }
        }
        logMapper.completeOp(familyId, opId, detail, json);
    }

    /** 重放:键必须属于同一个动作,否则是客户端串键 */
    public void requireSameAction(GardenLog prev, String action) {
        if (prev != null && !action.equals(prev.getAction())) {
            throw new BizException(ResultCode.BAD_REQUEST, "这个操作编号已被别的动作用掉了");
        }
    }

    /** 解析首次回执快照;老流水(本轮之前的行)没有快照 → null */
    @SuppressWarnings("unchecked")
    public Map<String, Object> snapshotOf(GardenLog prev) {
        if (prev == null || prev.getResultJson() == null || prev.getResultJson().isBlank()) {
            return null;
        }
        try {
            Object v = objectMapper.readValue(prev.getResultJson(), Map.class);
            return v instanceof Map ? new LinkedHashMap<>((Map<String, Object>) v) : null;
        } catch (Exception e) {
            log.warn("[garden] 回执快照解析失败 opId={}", prev.getOpId());
            return null;
        }
    }

    /**
     * 重放回执:快照字段原样回放(金额/单号/数量都取首次那一次),再补 {@code alreadyDone:true}
     * 与**当前**实时字段(walletCoins / inventoryUsed / inventoryCap)——重试可能发生在若干次其他动作之后,
     * 客户端要的是「现在」的钱包与仓位。
     */
    public Map<String, Object> replayReceipt(GardenLog prev, Map<String, Object> liveState) {
        return replayReceipt(prev, null, liveState);
    }

    /**
     * 重放回执(带兜底身份字段):有快照时身份字段一律以快照为准——重试请求体可能已被客户端改过,
     * 回执必须描述「首次那一次」;只有老流水没有快照时才用 id 字段兜底。
     */
    public Map<String, Object> replayReceipt(GardenLog prev, Map<String, Object> identity,
                                             Map<String, Object> liveState) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> snapshot = snapshotOf(prev);
        if (snapshot != null) {
            out.putAll(snapshot);
        } else if (identity != null) {
            out.putAll(identity);
        }
        if (liveState != null) {
            out.putAll(liveState);
        }
        out.put("alreadyDone", true);
        return out;
    }

    /** 收尾用:把 detail 顺手截断到列宽(200) */
    public static String clip(String detail) {
        if (detail == null) {
            return null;
        }
        return detail.length() > 200 ? detail.substring(0, 200) : detail;
    }

    /** 供实现类构造更新条件(按 family + op 定位唯一行) */
    public LambdaUpdateWrapper<GardenLog> byOp(Long familyId, String opId) {
        return new LambdaUpdateWrapper<GardenLog>()
                .eq(GardenLog::getFamilyId, familyId)
                .eq(GardenLog::getOpId, opId);
    }
}
