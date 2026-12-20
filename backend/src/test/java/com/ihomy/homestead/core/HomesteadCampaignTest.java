package com.ihomy.homestead.core;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HomesteadCampaignTest {
    private final JsonMapper api = new JsonMapper();

    @Test void roundTripsEveryWaveAndRewardWithoutChangingPublicReports() {
        var campaign = new HomesteadCampaign();
        campaign.vitals = new HomesteadVitals(1200, 1000, 0);
        campaign.healReadyAt = 6000L;
        campaign.readyAt = 2087L;
        campaign.seq = 25;
        campaign.bossKills = 72;
        for (int i = 0; i < 25; i++) {
            var region = HomesteadDungeon.all().get(i % 9);
            var waves = new ArrayList<HomesteadCampaign.Wave>();
            for (List<String> group : HomesteadDungeon.waves(region, i)) {
                int ordinal = waves.size();
                var outcome = new HomesteadDuel.Outcome(true, 1200 - ordinal, 62L + ordinal, 7, 6, 2, 1,
                        15, "CROSSBOW", 23L + ordinal);
                String lead = group.getFirst();
                waves.add(new HomesteadCampaign.Wave(lead, group.contains(region.boss()), outcome));
            }
            campaign.record(new HomesteadCampaign.Report(region.code(), null, i, 1000L + i,
                    true, waves, Map.of("WOLF_FANG", 5L), i % 2 == 0 ? "STEEL_SWORD" : null, 10L, 255L));
        }
        assertEquals(20, campaign.reports.size());
        assertEquals(5L, campaign.reports.getLast().sequence());
        var compact = campaign.write();
        var restored = HomesteadCampaign.read(compact);
        assertEquals(campaign.vitals, restored.vitals);
        assertEquals(campaign.healReadyAt, restored.healReadyAt);
        assertEquals(campaign.readyAt, restored.readyAt);
        assertEquals(campaign.seq, restored.seq);
        assertEquals(campaign.bossKills, restored.bossKills);
        assertEquals(campaign.reports, restored.reports);
        var saved = api.readTree(compact);
        assertTrue(saved.get("vitals").isObject());
        assertEquals(72, saved.get("bossKills").asInt());
        assertTrue(saved.get("history").get(0).isArray());
        var publicJson = api.writeValueAsString(restored);
        var publicWave = api.readTree(publicJson).get("reports").get(0).get("waves").get(0);
        assertTrue(publicWave.get("result").isObject());
        assertEquals("CROSSBOW", publicWave.get("result").get("attackType").asString());
        assertTrue(compact.length() < publicJson.length() / 2);
        assertEquals(campaign.reports, HomesteadCampaign.read(publicJson).reports);
    }

    @Test void reportsCarryConsumedSuppliesAndDefaultsOlderEntriesToEmpty() {
        var used = new HomesteadCampaign.Report("HUNT_1", null, 0, 1L, true, List.of(), Map.of(), null, 0L, 1L,
                Map.of(), "NORMAL", null, Map.of("FIELD_RATION", 2L));
        assertEquals(Map.of("FIELD_RATION", 2L), used.consumed());
        var legacy = new HomesteadCampaign.Report(null, "HUNT_RABBIT", 2L, 998L, true, List.of(), Map.of(), null, 0L, 24L,
                Map.of(), "NORMAL", null, null);
        assertEquals(Map.of(), legacy.consumed(), "旧战报没有消耗字段时按空表处理");
        assertTrue(new HomesteadCampaign.Report(null, "HUNT_RABBIT", 2L, 998L, true, List.of(), Map.of(), null, 0L, 24L)
                .consumed().isEmpty());
    }

    @Test void readsCompactReportsWrittenBeforeProfessionExperience() {
        var old = """
                {"seq":1,"history":[["HUNT_1","HUNT_RABBIT",0,1998,true,[],{},null,0,24]]}
                """;
        var report = HomesteadCampaign.read(old).reports.getFirst();
        assertEquals(24, report.xp());
        assertEquals(Map.of(), report.professionXp());
    }

    @Test void readsOlderNamedJournalAndDefaultsFieldsIntroducedLater() {
        String old = """
                {"seq":3,"reports":[{"target":"HUNT_RABBIT","sequence":2,"at":998,"won":true,
                 "waves":[{"monster":"HUNT_RABBIT","boss":false,"result":{"won":true,"hp":47,"damage":8,
                 "swings":4,"hits":3,"crits":1,"meals":0,"turns":6}}],"loot":{"RABBIT_FUR":2},"xp":24}]}
                """;
        var restored = HomesteadCampaign.read(old);
        assertNull(restored.vitals);
        assertEquals(0, restored.readyAt);
        assertEquals(0, restored.bossKills);
        assertEquals(3, restored.seq);
        var outcome = new HomesteadDuel.Outcome(true, 47, 8, 4, 3, 1, 0, 6, null, 0L);
        var wave = new HomesteadCampaign.Wave("HUNT_RABBIT", false, outcome);
        var report = new HomesteadCampaign.Report(null, "HUNT_RABBIT", 2L, 998L, true, List.of(wave),
                Map.of("RABBIT_FUR", 2L), null, 0L, 24L);
        assertEquals(List.of(report), restored.reports);
        assertEquals(restored.reports, HomesteadCampaign.read(restored.write()).reports);
        assertTrue(HomesteadCampaign.read(null).reports.isEmpty());
        assertTrue(HomesteadCampaign.read("null").reports.isEmpty());
        assertTrue(HomesteadCampaign.read("{}").reports.isEmpty());
    }
}
