package com.ihomy.homestead.core;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Bounded save data. The serial is retained even after an old report drops out. */
public final class HomesteadCampaign {
    private static final int REPORT_LIMIT = 20;
    private static final JsonMapper STORAGE = JsonMapper.builder()
            .addMixIn(Report.class, StoredReport.class)
            .addMixIn(Wave.class, StoredWave.class)
            .addMixIn(HomesteadDuel.Outcome.class, StoredOutcome.class)
            .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build();
    private static final JsonMapper LEGACY = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
    private static final TypeReference<List<Report>> REPORTS = new TypeReference<>() {};

    public HomesteadVitals vitals;
    /** 上一波结算余蓝，供工作栏显示。每波仍按当前配装的法力上限起手。 */
    public Long lastMp;
    public Earnings earnings;
    // Fractional skill practice persists across rounds and queue changes.
    public Map<String,Integer> practice = new java.util.LinkedHashMap<>();

    /** One aggregate per current/last ordinary queue entry, independent of the history ring. */
    public static final class Earnings {
        public String entryId, region, target, difficulty;
        public long firstAt, lastSequence = -1, rounds, wins, waves, xp, coins, lostFees, durationMs;
        public Map<String,Long> loot = new java.util.LinkedHashMap<>(), consumed = new java.util.LinkedHashMap<>(),
                professionXp = new java.util.LinkedHashMap<>(), skillXp = new java.util.LinkedHashMap<>();
        public List<String> blueprints = new ArrayList<>();

        private static void add(Map<String,Long> dest, Map<String,Long> amounts) {
            if (amounts != null) amounts.forEach((code,n) -> dest.merge(code,n,Long::sum));
        }
    }

    public void credit(String entryId, Report report, int fee, Map<String,Long> practiceXp) {
        if (earnings != null && earnings.lastSequence >= report.sequence()) return;
        if (earnings == null || !entryId.equals(earnings.entryId)) {
            earnings = new Earnings();
            earnings.entryId = entryId;
            earnings.firstAt = report.at();
            earnings.region = report.region();
            earnings.target = report.target();
            earnings.difficulty = report.difficulty();
        }
        var e = earnings;
        e.lastSequence = report.sequence();
        e.rounds++;
        if (report.won()) e.wins++;
        else e.lostFees += fee;
        e.waves += report.waves().stream().filter(w -> w.result().won()).count();
        e.durationMs += report.durationMs();
        e.coins += report.coins();
        e.xp += report.xp();
        Earnings.add(e.loot,report.loot());
        Earnings.add(e.consumed,report.consumed());
        Earnings.add(e.professionXp,report.professionXp());
        Earnings.add(e.skillXp,practiceXp);
        for (String code : report.blueprints()) if (!e.blueprints.contains(code)) e.blueprints.add(code);
    }

    public long seq;
    public long readyAt;
    public long healReadyAt;
    public long bossKills;
    public List<Report> reports = new ArrayList<>();

    public record TrailUse(String skill, int rank, int left, boolean resonance, boolean triggered, boolean recovered) {}
    public record WildUse(String style, int links, boolean meal, boolean ward, boolean scout, int enemyTriggers, int styleTriggers) {}
    public record Wave(String monster, boolean boss, HomesteadDuel.Outcome result, TrailUse supply, WildUse wild) {
        public Wave(String monster, boolean boss, HomesteadDuel.Outcome result, TrailUse supply) {
            this(monster, boss, result, supply, null);
        }
        public Wave(String monster, boolean boss, HomesteadDuel.Outcome result) {
            this(monster, boss, result, null);
        }
    }
    public record Report(String region, String target, long sequence, long at, boolean won, List<Wave> waves,
                         Map<String,Long> loot, String gear, long coins, long xp, Map<String,Long> professionXp,
                         String difficulty, Integer loadoutApplied, Map<String,Long> consumed, List<String> blueprints) {
        @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
        public long durationMs() {
            return waves == null ? 0 : waves.stream().mapToLong(wave -> wave.result().durationMs()).sum();
        }

        public Report {
            professionXp = professionXp == null ? Map.of() : Map.copyOf(professionXp);
            difficulty = difficulty == null ? "NORMAL" : difficulty;
            consumed = consumed == null ? Map.of() : Map.copyOf(consumed);
            blueprints = blueprints == null ? List.of() : List.copyOf(blueprints);
        }

        public Report(String region, String target, long sequence, long at, boolean won, List<Wave> waves,
                      Map<String,Long> loot, String gear, long coins, long xp, Map<String,Long> professionXp,
                      String difficulty, Integer loadoutApplied, Map<String,Long> consumed) {
            this(region, target, sequence, at, won, waves, loot, gear, coins, xp, professionXp, difficulty, loadoutApplied, consumed, List.of());
        }

        public Report(String region, String target, long sequence, long at, boolean won, List<Wave> waves,
                      Map<String,Long> loot, String gear, long coins, long xp, Map<String,Long> professionXp) {
            this(region, target, sequence, at, won, waves, loot, gear, coins, xp, professionXp, "NORMAL", null, Map.of());
        }

        public Report(String region, String target, long sequence, long at, boolean won, List<Wave> waves,
                      Map<String,Long> loot, String gear, long coins, long xp) {
            this(region, target, sequence, at, won, waves, loot, gear, coins, xp, Map.of());
        }
    }
    // Persisted tuples are append-only. The public JSON mapper retains the named record fields.
    @JsonFormat(shape = JsonFormat.Shape.ARRAY)
    @JsonPropertyOrder({"region", "target", "sequence", "at", "won", "waves", "loot", "gear", "coins", "xp", "professionXp", "difficulty", "loadoutApplied"})
    private interface StoredReport {
        @com.fasterxml.jackson.annotation.JsonIgnore long durationMs();
    }

    @JsonFormat(shape = JsonFormat.Shape.ARRAY)
    @JsonPropertyOrder({"monster", "boss", "result", "supply", "wild"})
    private interface StoredWave {}

    @JsonFormat(shape = JsonFormat.Shape.ARRAY)
    @JsonPropertyOrder({"won", "hp", "damage", "swings", "hits", "crits", "meals", "turns", "attackType", "damageTaken", "durationMs"})
    private interface StoredOutcome {}

    private record Journal(HomesteadVitals vitals, long seq, long readyAt, long healReadyAt, long bossKills, List<Report> history,
                           @JsonInclude(JsonInclude.Include.NON_NULL) JsonNode reports, @JsonInclude(JsonInclude.Include.NON_NULL) Long lastMp,
                           @JsonInclude(JsonInclude.Include.NON_NULL) Earnings earnings,
                           @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<String,Integer> practice) {}

    public static HomesteadCampaign read(String json) {
        HomesteadCampaign campaign = new HomesteadCampaign();
        if (json == null || json.isBlank()) return campaign;
        Journal stored = STORAGE.readValue(json, Journal.class);
        if (stored == null) return campaign;
        campaign.vitals = stored.vitals();
        campaign.lastMp = stored.lastMp();
        campaign.earnings = stored.earnings();
        if (stored.practice() != null) campaign.practice.putAll(stored.practice());
        campaign.seq = stored.seq();
        campaign.readyAt = stored.readyAt();
        campaign.healReadyAt = stored.healReadyAt();
        campaign.bossKills = stored.bossKills();
        List<Report> recent = stored.history();
        if (recent == null && stored.reports() != null && !stored.reports().isNull()) {
            recent = LEGACY.convertValue(stored.reports(), REPORTS);
        }
        if (recent != null) campaign.reports.addAll(recent.subList(0, Math.min(REPORT_LIMIT, recent.size())));
        return campaign;
    }

    public String write() {
        return STORAGE.writeValueAsString(new Journal(vitals, seq, readyAt, healReadyAt, bossKills, reports, null, lastMp, earnings, practice));
    }

    public void record(Report report) {
        reports.addFirst(report);
        if (reports.size() > REPORT_LIMIT) reports.removeLast();
    }
    public void rest(long max, long now) {
        vitals = vitals == null ? HomesteadVitals.full(max,now) : vitals.rest(max,now);
    }
}
