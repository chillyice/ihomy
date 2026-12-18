package com.ihomy.service;

import com.ihomy.common.BizException;
import com.ihomy.common.HealthMetric;
import com.ihomy.common.HealthSleepAggregator;
import com.ihomy.common.HealthTime;
import com.ihomy.common.HealthWorkout;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.HealthIngestDTO;
import com.ihomy.entity.FamilyHealthSample;
import com.ihomy.entity.FamilyHealthSleep;
import com.ihomy.entity.FamilyHealthSleepStage;
import com.ihomy.entity.FamilyHealthWorkout;
import com.ihomy.mapper.FamilyHealthSampleMapper;
import com.ihomy.mapper.FamilyHealthSleepMapper;
import com.ihomy.mapper.FamilyHealthSleepStageMapper;
import com.ihomy.mapper.FamilyHealthWorkoutMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 健康数据上报管道(唯一写入口):归一 → 校验 → 样本 upsert / 睡眠整窗重算,单事务。
 * 校验顺序固定(计划 §4.2):白名单 → 敏感同意门槛 → 合理范围 → 未来时间 → 时区折算 → 落库。
 * 部分成功:不合法的条目单独拒收,合法条目照常入库。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HealthIngestService {

    private static final int MAX_ITEMS = 2000;
    private static final int MAX_SPAN_DAYS = 31;
    private static final int MAX_DAILY_ROWS = 50000;
    private static final int MAX_REJECT_DETAIL = 20;
    /** 分期批量插入的分片大小 */
    private static final int STAGE_CHUNK = 500;

    private final FamilyHealthSampleMapper sampleMapper;
    private final FamilyHealthSleepMapper sleepMapper;
    private final FamilyHealthSleepStageMapper stageMapper;
    private final FamilyHealthWorkoutMapper workoutMapper;
    private final HealthPrivacyService privacyService;
    private final HealthTokenService tokenService;
    private final AuthGuardService authGuardService;
    private final StringRedisTemplate redis;

    @Transactional
    public Map<String, Object> ingest(HealthIngestDTO dto, Long userId, Long familyId,
                                      Long tokenId, String tokenPrefix, String clientIp) {
        long startMs = System.currentTimeMillis();
        if (familyId == null) throw new BizException(ResultCode.BAD_REQUEST, "当前账号还未加入家庭");

        String provider = dto.getProvider() == null ? "" : dto.getProvider().trim().toUpperCase(Locale.ROOT);
        if (!HealthMetric.PROVIDERS.contains(provider)) {
            throw new BizException(ResultCode.BAD_REQUEST, "没认出这批数据的来源,请照帮助页里的请求体原样发送");
        }
        ZoneOffset offset = HealthTime.parseOffset(dto.getTimezone());
        if (offset == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "时区格式不正确,请使用 +08:00 这样的形式");
        }
        List<HealthIngestDTO.Sample> samples = dto.getSamples() == null ? List.of() : dto.getSamples();
        List<HealthIngestDTO.SleepInterval> sleeps = dto.getSleep() == null ? List.of() : dto.getSleep();
        List<HealthIngestDTO.Workout> workouts = dto.getWorkouts() == null ? List.of() : dto.getWorkouts();
        if (samples.size() + sleeps.size() + workouts.size() > MAX_ITEMS) {
            throw new BizException(ResultCode.BAD_REQUEST, "单次最多上报 2000 条,请分批发送");
        }
        // 令牌限速:每令牌 60 次/小时(快捷指令可能被误配成每分钟跑)
        if (tokenId != null) {
            authGuardService.checkRate("health-ingest-token", "token-" + tokenId, 60, 3600);
        }
        checkSpan(sleeps, offset);

        LocalDateTime futureLimit = LocalDateTime.now().plusMinutes(10);
        boolean consent = privacyService.reproductiveConsent(userId);

        List<FamilyHealthSample> rows = new ArrayList<>();
        List<Map<String, Object>> rejectedDetail = new ArrayList<>();
        int rejected = 0;
        int skipped = 0;
        String firstReason = null;

        for (int i = 0; i < samples.size(); i++) {
            HealthIngestDTO.Sample s = samples.get(i);
            String reason = null;
            HealthMetric.Def def = HealthMetric.find(s.getMetric());
            if (def == null) {
                reason = "未知指标";
            } else if (def.sensitive() && !consent) {
                // 敏感组默认不采:整条跳过,不落库也不弹错(设置页统计里显示「已跳过 N 条」)
                skipped++;
                continue;
            }
            String period = s.getPeriod() == null ? "" : s.getPeriod().trim().toUpperCase(Locale.ROOT);
            if (reason == null) {
                if (HealthMetric.PERIOD_SESSION.equals(def.period())) {
                    reason = "睡眠请用 sleep 区间上报";
                } else if (!def.period().equals(period)) {
                    reason = "周期与指标不匹配";
                }
            }
            Double value = s.getAvg() != null ? s.getAvg() : s.getValue();
            if (reason == null) {
                if (value == null) reason = "缺少数值";
                else if (value < def.min() || value > def.max()) reason = "数值超出合理范围";
            }
            FamilyHealthSample row = reason == null ? buildSample(s, def, period, value, userId, familyId,
                    provider, offset, futureLimit) : null;
            if (row == null) {
                rejected++;
                if (reason == null) reason = "时间格式不正确";
                if (firstReason == null) firstReason = def == null ? reason : def.code() + ": " + reason;
                addDetail(rejectedDetail, i, s.getMetric(), reason);
                continue;
            }
            rows.add(row);
        }

        // 训练记录:一次训练一行;类型归一后按 (user_id, source_app, start_time) 幂等覆盖
        List<FamilyHealthWorkout> workoutRows = new ArrayList<>();
        for (int i = 0; i < workouts.size(); i++) {
            HealthIngestDTO.Workout w = workouts.get(i);
            String reason = null;
            HealthTime.Stamp a = HealthTime.parseStamp(w.getStart(), offset);
            HealthTime.Stamp b = HealthTime.parseStamp(w.getEnd(), offset);
            Double minutes = w.getDurationMin();
            if (a == null || b == null) {
                reason = "时间格式不正确";
            } else if (!b.wall().isAfter(a.wall())) {
                reason = "结束时间必须晚于开始时间";
            } else if (HealthTime.toServerZone(b.wall(), b.offset()).isAfter(futureLimit)) {
                reason = "时间超出允许范围";
            } else {
                // 用毫秒折算:toMinutes() 会把 48 分 30 秒截成 48,和显式传时长的同一条记录对不上
                if (minutes == null) minutes = Duration.between(a.wall(), b.wall()).toMillis() / 60000.0;
                if (minutes <= 0 || minutes > 1440) {
                    reason = "时长超出合理范围";
                } else if (w.getDistanceKm() != null && (w.getDistanceKm() < 0 || w.getDistanceKm() > 1000)) {
                    reason = "距离超出合理范围";
                } else if (w.getEnergyKcal() != null && (w.getEnergyKcal() < 0 || w.getEnergyKcal() > 20000)) {
                    reason = "消耗超出合理范围";
                } else if (w.getAvgHr() != null && (w.getAvgHr() < 20 || w.getAvgHr() > 250)) {
                    reason = "心率超出合理范围";
                }
            }
            if (reason != null) {
                rejected++;
                if (firstReason == null) firstReason = "训练: " + reason;
                addDetail(rejectedDetail, i, "WORKOUT", reason);
                continue;
            }
            FamilyHealthWorkout row = new FamilyHealthWorkout();
            row.setFamilyId(familyId);
            row.setUserId(userId);
            row.setWorkoutType(HealthWorkout.normalize(w.getType()));
            row.setStartTime(HealthTime.toServerZone(a.wall(), a.offset()));
            row.setEndTime(HealthTime.toServerZone(b.wall(), b.offset()));
            row.setDurationMin((int) Math.round(minutes));
            row.setDistanceKm(bd(w.getDistanceKm()));
            row.setEnergyKcal(w.getEnergyKcal() == null ? null
                    : BigDecimal.valueOf(w.getEnergyKcal()).setScale(1, RoundingMode.HALF_UP));
            row.setAvgHr(w.getAvgHr() == null ? null
                    : BigDecimal.valueOf(w.getAvgHr()).setScale(1, RoundingMode.HALF_UP));
            row.setSource(HealthMetric.normalizeSource(w.getSource()));
            row.setSourceApp(sourceApp(w.getSourceApp(), provider));
            row.setProvider(provider);
            workoutRows.add(row);
        }

        // 睡眠:按来源 App 分桶,各自聚合(不同 App 的同晚数据各留一行,展示层取最长一条)
        Map<String, List<HealthSleepAggregator.Interval>> byApp = new LinkedHashMap<>();
        Map<String, String> appSource = new HashMap<>();
        int acceptedIntervals = 0;
        for (int i = 0; i < sleeps.size(); i++) {
            HealthIngestDTO.SleepInterval it = sleeps.get(i);
            HealthTime.Stamp a = HealthTime.parseStamp(it.getStart(), offset);
            HealthTime.Stamp b = HealthTime.parseStamp(it.getEnd(), offset);
            String reason = null;
            if (a == null || b == null) reason = "时间格式不正确";
            else if (HealthSleepAggregator.isZeroLength(a.wall(), b.wall())) {
                // Apple 健康编辑/合并记录后会留下开始=结束的样本,不算用户填错,按跳过处理
                skipped++;
                continue;
            } else if (!b.wall().isAfter(a.wall())) reason = "结束时间必须晚于开始时间";
            else if (HealthTime.toServerZone(b.wall(), b.offset()).isAfter(futureLimit)) reason = "时间超出允许范围";
            if (reason != null) {
                rejected++;
                if (firstReason == null) firstReason = "睡眠: " + reason;
                addDetail(rejectedDetail, i, "SLEEP", reason);
                continue;
            }
            String stage = HealthMetric.normalizeSleepStage(it.getStage());
            String app = sourceApp(it.getSourceApp(), provider);
            byApp.computeIfAbsent(app, k -> new ArrayList<>())
                    .add(new HealthSleepAggregator.Interval(a.wall(), b.wall(), stage));
            appSource.putIfAbsent(app, HealthMetric.normalizeSource(it.getSource()));
            acceptedIntervals++;
        }

        // 睡眠每个来源 App 只聚合一次,额度去重与整窗重算共用同一份结果
        Map<String, List<HealthSleepAggregator.Session>> sleepSessions = new LinkedHashMap<>();
        for (Map.Entry<String, List<HealthSleepAggregator.Interval>> e : byApp.entrySet()) {
            sleepSessions.put(e.getKey(), HealthSleepAggregator.aggregate(e.getValue()));
        }

        // 同一成员的重算串行化:两路上报同时到达时「整窗删 + 重插」会互相踩(计划 §4.4)
        String lockKey = "ihomy:health:lock:" + userId;
        String lockVal = String.valueOf(System.nanoTime());
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lockKey, lockVal, java.time.Duration.ofSeconds(60)))) {
            throw new BizException(ResultCode.TOO_MANY_REQUESTS, "上一次上报还在处理,请稍后重试");
        }
        int duplicated = 0;
        try {
            // 每日额度只统计真正新增的行:重复导入(同唯一键)与睡眠整窗覆盖都不占额度
            int freshRows = countNewSamples(userId, rows) + countNewWorkouts(userId, workoutRows);
            Map<String, List<Long>> sleepOverlaps = new HashMap<>();
            for (Map.Entry<String, List<HealthSleepAggregator.Session>> e : sleepSessions.entrySet()) {
                List<HealthSleepAggregator.Session> sessions = e.getValue();
                if (sessions.isEmpty()) continue;
                LocalDateTime from = sessions.get(0).start();
                LocalDateTime to = sessions.get(0).end();
                for (HealthSleepAggregator.Session sx : sessions) {
                    if (sx.start().isBefore(from)) from = sx.start();
                    if (sx.end().isAfter(to)) to = sx.end();
                }
                List<Long> overlapping = sleepMapper.selectOverlappingIds(userId, e.getKey(),
                        HealthTime.toServerZone(from, offset), HealthTime.toServerZone(to, offset));
                if (overlapping == null) overlapping = List.of();
                sleepOverlaps.put(e.getKey(), overlapping);
                freshRows += Math.max(0, sessions.size() - overlapping.size());
            }
            boolean reserved = reserveDailyCap(userId, freshRows);
            try {
                if (!rows.isEmpty()) sampleMapper.upsertBatch(rows);
                if (!workoutRows.isEmpty()) workoutMapper.upsertBatch(workoutRows);

                for (Map.Entry<String, List<HealthSleepAggregator.Session>> e : sleepSessions.entrySet()) {
                    List<HealthSleepAggregator.Session> sessions = e.getValue();
                    if (sessions.isEmpty()) continue;
                    duplicated += rebuildSleep(userId, familyId, provider, offset,
                            e.getKey(), appSource.get(e.getKey()), sessions, sleepOverlaps.get(e.getKey()));
                }
            } catch (RuntimeException ex) {
                if (reserved) releaseDailyCap(userId, freshRows);
                throw ex;
            }
        } finally {
            // 只释放自己拿到的锁,避免把别人的重算解锁
            if (lockVal.equals(redis.opsForValue().get(lockKey))) redis.delete(lockKey);
        }

        if (tokenId != null) tokenService.markIngest(tokenId);

        int accepted = rows.size() + acceptedIntervals + workoutRows.size();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accepted", accepted);
        result.put("duplicated", duplicated);
        result.put("rejected", rejected);
        result.put("skipped", skipped);
        result.put("rejectedDetail", rejectedDetail);
        result.put("at", LocalDateTime.now());

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("at", result.get("at"));
        summary.put("provider", provider);
        summary.put("accepted", accepted);
        summary.put("duplicated", duplicated);
        summary.put("rejected", rejected);
        summary.put("skipped", skipped);
        summary.put("firstReason", firstReason);
        tokenService.saveLastResult(userId, summary);

        log.info("health ingest uid={} provider={} accepted={} duplicated={} rejected={} skipped={} cost={}ms token={}",
                userId, provider, accepted, duplicated, rejected, skipped,
                System.currentTimeMillis() - startMs, tokenPrefix == null ? "-" : tokenPrefix);
        return result;
    }

    /** 构造一条样本行;不合规返回 null(调用方负责补拒收原因) */
    private FamilyHealthSample buildSample(HealthIngestDTO.Sample s, HealthMetric.Def def, String period,
                                            Double value, Long userId, Long familyId, String provider,
                                            ZoneOffset offset, LocalDateTime futureLimit) {
        FamilyHealthSample row = new FamilyHealthSample();
        row.setFamilyId(familyId);
        row.setUserId(userId);
        row.setMetric(def.code());
        row.setPeriod(def.period());
        row.setUnit(def.unit());
        row.setProvider(provider);
        row.setSource(HealthMetric.normalizeSource(s.getSource()));
        row.setSourceApp(sourceApp(s.getSourceApp(), provider));
        row.setValueNum(bd(value));

        if (HealthMetric.PERIOD_DAY.equals(def.period())) {
            LocalDate date = HealthTime.parseDate(s.getDate());
            if (date == null) return null;
            LocalDateTime start = date.atStartOfDay();
            if (start.isAfter(futureLimit)) return null;
            row.setStartTime(start);
            return row;
        }
        // POINT:优先单点 at;否则 start/end 区段(客户端小时聚合)
        String at = s.getAt() != null ? s.getAt() : (s.getStart() != null && s.getEnd() == null ? s.getStart() : null);
        if (at != null) {
            HealthTime.Stamp st = HealthTime.parseStamp(at, offset);
            if (st == null) return null;
            LocalDateTime start = HealthTime.toServerZone(st.wall(), st.offset());
            if (start.isAfter(futureLimit)) return null;
            row.setStartTime(start);
        } else {
            HealthTime.Stamp a = HealthTime.parseStamp(s.getStart(), offset);
            HealthTime.Stamp b = HealthTime.parseStamp(s.getEnd(), offset);
            if (a == null || b == null) return null;
            LocalDateTime start = HealthTime.toServerZone(a.wall(), a.offset());
            LocalDateTime end = HealthTime.toServerZone(b.wall(), b.offset());
            if (!end.isAfter(start)) return null;
            if (end.isAfter(futureLimit)) return null;
            row.setStartTime(start);
            row.setEndTime(end);
            row.setValueMin(s.getMin() == null ? null : bd(s.getMin()));
            row.setValueMax(s.getMax() == null ? null : bd(s.getMax()));
            row.setSampleCount(s.getCount());
        }
        // 单点也允许带 min/max/count(快捷指令小时聚合会同时给值)
        if (row.getValueMin() == null && s.getMin() != null) row.setValueMin(bd(s.getMin()));
        if (row.getValueMax() == null && s.getMax() != null) row.setValueMax(bd(s.getMax()));
        if (row.getSampleCount() == null && s.getCount() != null) row.setSampleCount(s.getCount());
        return row;
    }

    /**
     * 整窗重算睡眠:删掉与本次区间重叠的旧会话(含分期)再插新会话。
     * 厂商修正历史、同一晚重复上报都走这条路,幂等由「窗口替换」保证。
     *
     * @return 被替换掉的旧会话数(响应里的 duplicated,便于排障「覆盖了几条」)
     */
    private int rebuildSleep(Long userId, Long familyId, String provider, ZoneOffset offset,
                             String sourceApp, String source,
                             List<HealthSleepAggregator.Session> sessions, List<Long> overlapping) {
        if (sessions.isEmpty()) return 0;

        int replaced = 0;
        if (overlapping != null && !overlapping.isEmpty()) {
            stageMapper.deleteBySleepIds(overlapping);
            replaced = sleepMapper.deleteByIds(overlapping);
        }

        LocalDateTime now = LocalDateTime.now();
        for (HealthSleepAggregator.Session sx : sessions) {
            FamilyHealthSleep row = new FamilyHealthSleep();
            row.setFamilyId(familyId);
            row.setUserId(userId);
            row.setSleepDate(sx.sleepDate());
            row.setKind(sx.kind());
            row.setStartTime(HealthTime.toServerZone(sx.start(), offset));
            row.setEndTime(HealthTime.toServerZone(sx.end(), offset));
            row.setTotalMin(sx.totalMin());
            row.setDeepMin(sx.deepMin());
            row.setLightMin(sx.lightMin());
            row.setRemMin(sx.remMin());
            row.setAwakeMin(sx.awakeMin());
            row.setStageLevel(sx.stageLevel());
            row.setSource(source == null ? "OTHER" : source);
            row.setSourceApp(sourceApp);
            row.setProvider(provider);
            row.setComputedAt(now);
            sleepMapper.insert(row);

            List<FamilyHealthSleepStage> stages = new ArrayList<>();
            for (HealthSleepAggregator.Interval it : sx.stages()) {
                FamilyHealthSleepStage st = new FamilyHealthSleepStage();
                st.setFamilyId(familyId);
                st.setUserId(userId);
                st.setSleepId(row.getId());
                st.setStage(it.stage());
                st.setStartTime(HealthTime.toServerZone(it.start(), offset));
                st.setEndTime(HealthTime.toServerZone(it.end(), offset));
                st.setDurationMin((int) Duration.between(it.start(), it.end()).toMinutes());
                stages.add(st);
            }
            for (int i = 0; i < stages.size(); i += STAGE_CHUNK) {
                stageMapper.insertBatch(stages.subList(i, Math.min(i + STAGE_CHUNK, stages.size())));
            }
        }
        return replaced;
    }

    /** 睡眠区间总跨度 ≤ 31 天(防止一次拉一年历史) */
    private void checkSpan(List<HealthIngestDTO.SleepInterval> sleeps, ZoneOffset offset) {
        LocalDateTime min = null, max = null;
        for (HealthIngestDTO.SleepInterval it : sleeps) {
            HealthTime.Stamp a = HealthTime.parseStamp(it.getStart(), offset);
            HealthTime.Stamp b = HealthTime.parseStamp(it.getEnd(), offset);
            if (a == null || b == null) continue;
            if (min == null || a.wall().isBefore(min)) min = a.wall();
            if (max == null || b.wall().isAfter(max)) max = b.wall();
        }
        if (min != null && max != null && Duration.between(min, max).toDays() > MAX_SPAN_DAYS) {
            throw new BizException(ResultCode.BAD_REQUEST, "单次睡眠数据跨度不能超过 31 天,请分段发送");
        }
    }

    /** 本批样本里第一次出现的唯一键数量(批内重复只算一次,库里已有不占额度) */
    private int countNewSamples(Long userId, List<FamilyHealthSample> rows) {
        if (rows.isEmpty()) return 0;
        Map<String, Map<String, Object>> ranges = new LinkedHashMap<>();
        for (FamilyHealthSample row : rows) {
            Map<String, Object> r = ranges.get(row.getMetric());
            if (r == null) {
                r = new LinkedHashMap<>();
                r.put("metric", row.getMetric());
                r.put("from", row.getStartTime());
                r.put("to", row.getStartTime());
                ranges.put(row.getMetric(), r);
            } else {
                if (row.getStartTime().isBefore((LocalDateTime) r.get("from"))) r.put("from", row.getStartTime());
                if (row.getStartTime().isAfter((LocalDateTime) r.get("to"))) r.put("to", row.getStartTime());
            }
        }
        List<FamilyHealthSample> existing = sampleMapper.selectExistingKeys(userId, new ArrayList<>(ranges.values()));
        Set<String> existingKeys = new HashSet<>();
        if (existing != null) {
            for (FamilyHealthSample e : existing) {
                existingKeys.add(sampleKey(e.getMetric(), e.getStartTime(), e.getSourceApp()));
            }
        }
        Set<String> seen = new HashSet<>();
        int fresh = 0;
        for (FamilyHealthSample row : rows) {
            String key = sampleKey(row.getMetric(), row.getStartTime(), row.getSourceApp());
            if (seen.add(key) && !existingKeys.contains(key)) fresh++;
        }
        return fresh;
    }

    /** 本批训练记录里第一次出现且库里没有的唯一键数量 */
    private int countNewWorkouts(Long userId, List<FamilyHealthWorkout> rows) {
        if (rows.isEmpty()) return 0;
        LocalDateTime from = rows.get(0).getStartTime();
        LocalDateTime to = from;
        for (FamilyHealthWorkout row : rows) {
            if (row.getStartTime().isBefore(from)) from = row.getStartTime();
            if (row.getStartTime().isAfter(to)) to = row.getStartTime();
        }
        List<FamilyHealthWorkout> existing = workoutMapper.selectExistingKeys(userId, from, to);
        Set<String> existingKeys = new HashSet<>();
        if (existing != null) {
            for (FamilyHealthWorkout e : existing) existingKeys.add(workoutKey(e.getStartTime(), e.getSourceApp()));
        }
        Set<String> seen = new HashSet<>();
        int fresh = 0;
        for (FamilyHealthWorkout row : rows) {
            String key = workoutKey(row.getStartTime(), row.getSourceApp());
            if (seen.add(key) && !existingKeys.contains(key)) fresh++;
        }
        return fresh;
    }

    private static String sampleKey(String metric, LocalDateTime start, String sourceApp) {
        return metric + '\u0001' + start + '\u0001' + sourceApp;
    }

    private static String workoutKey(LocalDateTime start, String sourceApp) {
        return start + "\u0001" + sourceApp;
    }

    private static String dailyCapKey(Long userId) {
        return "ihomy:health:rows:" + userId + ":" + LocalDate.now();
    }

    /** 每用户每日入库上限(防死循环自动化把库写爆);只对新增行计数 */
    private boolean reserveDailyCap(Long userId, int addRows) {
        if (addRows <= 0) return false;
        String key = dailyCapKey(userId);
        Long n = redis.opsForValue().increment(key, addRows);
        redis.expire(key, Duration.ofDays(2));
        if (n != null && n > MAX_DAILY_ROWS) {
            redis.opsForValue().decrement(key, addRows);
            throw new BizException(ResultCode.TOO_MANY_REQUESTS, "今日健康数据入库量已达上限,请稍后再试");
        }
        return n != null;
    }

    /** 写库失败回滚额度占用,避免把失败请求算进当天的量 */
    private void releaseDailyCap(Long userId, int addRows) {
        if (addRows <= 0) return;
        redis.opsForValue().decrement(dailyCapKey(userId), addRows);
    }

    private void addDetail(List<Map<String, Object>> detail, int index, String metric, String reason) {
        if (detail.size() >= MAX_REJECT_DETAIL) return;
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("index", index);
        item.put("metric", metric);
        item.put("reason", reason);
        detail.add(item);
    }

    private static String sourceApp(String raw, String provider) {
        String s = raw == null ? "" : raw.trim();
        if (!s.isEmpty()) return s.substring(0, Math.min(s.length(), 120));
        return switch (provider) {
            case "HEALTH_CONNECT" -> "HEALTH_CONNECT";
            case "IOS_NATIVE" -> "APPLE_HEALTH";
            default -> "APPLE_HEALTH";
        };
    }

    private static BigDecimal bd(Double v) {
        return v == null ? null : BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP);
    }
}
