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
    public long seq;
    public long readyAt;
    public long bossKills;
    public List<Report> reports = new ArrayList<>();

    public record Wave(String monster, boolean boss, HomesteadDuel.Outcome result) {}
    public record Report(String region, String target, long sequence, long at, boolean won, List<Wave> waves,
                         Map<String,Long> loot, String gear, long coins, long xp, Map<String,Long> professionXp) {
        public Report {
            professionXp = professionXp == null ? Map.of() : Map.copyOf(professionXp);
        }

        public Report(String region, String target, long sequence, long at, boolean won, List<Wave> waves,
                      Map<String,Long> loot, String gear, long coins, long xp) {
            this(region, target, sequence, at, won, waves, loot, gear, coins, xp, Map.of());
        }
    }
    // Persisted tuples are append-only. The public JSON mapper retains the named record fields.
    @JsonFormat(shape = JsonFormat.Shape.ARRAY)
    @JsonPropertyOrder({"region", "target", "sequence", "at", "won", "waves", "loot", "gear", "coins", "xp", "professionXp"})
    private interface StoredReport {}

    @JsonFormat(shape = JsonFormat.Shape.ARRAY)
    @JsonPropertyOrder({"monster", "boss", "result"})
    private interface StoredWave {}

    @JsonFormat(shape = JsonFormat.Shape.ARRAY)
    @JsonPropertyOrder({"won", "hp", "damage", "swings", "hits", "crits", "meals", "turns", "attackType", "damageTaken"})
    private interface StoredOutcome {}

    private record Journal(HomesteadVitals vitals, long seq, long readyAt, long bossKills, List<Report> history,
                           @JsonInclude(JsonInclude.Include.NON_NULL) JsonNode reports) {}

    public static HomesteadCampaign read(String json) {
        HomesteadCampaign campaign = new HomesteadCampaign();
        if (json == null || json.isBlank()) return campaign;
        Journal stored = STORAGE.readValue(json, Journal.class);
        if (stored == null) return campaign;
        campaign.vitals = stored.vitals();
        campaign.seq = stored.seq();
        campaign.readyAt = stored.readyAt();
        campaign.bossKills = stored.bossKills();
        List<Report> recent = stored.history();
        if (recent == null && stored.reports() != null && !stored.reports().isNull()) {
            recent = LEGACY.convertValue(stored.reports(), REPORTS);
        }
        if (recent != null) campaign.reports.addAll(recent.subList(0, Math.min(REPORT_LIMIT, recent.size())));
        return campaign;
    }

    public String write() {
        return STORAGE.writeValueAsString(new Journal(vitals, seq, readyAt, bossKills, reports, null));
    }

    public void record(Report report) {
        reports.addFirst(report);
        if (reports.size() > REPORT_LIMIT) reports.removeLast();
    }
    public void rest(long max, long now) {
        vitals = vitals == null ? HomesteadVitals.full(max,now) : vitals.rest(max,now);
    }
}
