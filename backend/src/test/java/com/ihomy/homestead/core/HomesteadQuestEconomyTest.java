package com.ihomy.homestead.core;

import com.ihomy.homestead.content.ActionDef;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.QuestDef;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Fourteen days of real generated offers. Immediate completion and full task equipment give a
 * generous upper estimate for each simulated account. Delivery goods are charged at sale value. */
class HomesteadQuestEconomyTest {
    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final QuestDef.QuestsFile QUESTS = CONTENT.questContent();
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 30);
    private static final int HOURS = 14 * 24;
    private static final int REWARD_BP = QuestBoard.rewardBp(QUESTS, 3);
    private static final List<QuestDef.Exchange> PACKS = QUESTS.exchange().stream()
            .filter(entry -> QuestDef.KIND_PACK.equals(entry.kind())).toList();

    @Test
    void actualOffersAndAllThreeChestPoolsStayUnderTwelvePercentAcrossFortnight() {
        var pools = new HashSet<String>();
        for (int level : List.of(1, 50, 150)) {
            var skills = new HashMap<String, Integer>();
            CONTENT.skills().forEach(skill -> skills.put(skill.code(), level));
            var sites = new HashMap<String, Integer>();
            CONTENT.buildings().forEach(building -> sites.put(building.code(), level == 1 ? 0 : 10));
            var access = new QuestAccess(CONTENT, skills, sites, HomesteadDuel.Loadout.UNARMED, a -> 0);
            for (int hours : QUESTS.board().spawnSteps()) {
                double worst = 0;
                long minTokens = Long.MAX_VALUE, maxTokens = 0, maxGifts = 0, maxCrystals = 0;
                for (int user = 1; user <= 16; user++) {
                    var ledger = simulate(user, access, hours, level == 1 ? 0 : 10, pools);
                    assertEquals(HOURS / hours, ledger.spawned);
                    assertEquals(ledger.tokensEarned - ledger.tokensSpent, ledger.tokens);
                    assertEquals(ledger.questTokens - ledger.gifts * 50, ledger.points);
                    assertTrue(ledger.tokens >= 0 && ledger.points >= 0 && ledger.points < 50);
                    assertTrue(ledger.workValue > 0);
                    double percent = 100.0 * ledger.profit / ledger.workValue;
                    assertTrue(percent <= 12, "level=" + level + " interval=" + hours + " seed=" + user + " share=" + percent);
                    worst = Math.max(worst, percent);
                    minTokens = Math.min(minTokens, ledger.tokensEarned);
                    maxTokens = Math.max(maxTokens, ledger.tokensEarned);
                    maxGifts = Math.max(maxGifts, ledger.gifts);
                    maxCrystals = Math.max(maxCrystals, ledger.crystals);
                }
                System.out.printf(java.util.Locale.ROOT,
                        "[quest-14d] level=%d hours=%d offers=%d accounts=16 maxProfit=%.2f%% tokens=%d..%d maxGifts=%d maxCrystals=%d%n",
                        level, hours, HOURS / hours, worst, minTokens, maxTokens, maxGifts, maxCrystals);
            }
        }
        assertEquals(Set.of("COMMON", "FINE", "RARE"), pools);
    }

    private static class Ledger {
        long spawned, tokens, questTokens, tokensEarned, tokensSpent, points, gifts, crystals, profit, workValue;
        final Map<String,Integer> purchases = new HashMap<>();
    }

    private Ledger simulate(int user, QuestAccess access, int hours, int deskLevel, Set<String> pools) {
        var ledger = new Ledger();
        long last = QuestBoard.spawnEpochOf(MONDAY, 0, hours) - 1;
        for (int hour = 0; hour < HOURS; hour++) {
            var date = MONDAY.plusDays(hour / 24);
            long epoch = QuestBoard.spawnEpochOf(date, hour % 24, hours);
            if (epoch <= last) continue;
            last = epoch;
            ledger.spawned++;
            // An empty board always reuses slot zero. New offers start with nonce zero.
            var quest = QuestBoard.generate(CONTENT, QUESTS, user, epoch, 0, 0, access, false, deskLevel);
            assertNotNull(quest);
            ActionDef action = CONTENT.action(quest.action());
            long net = Math.max(0, QuestBoard.netValue(CONTENT, action));
            ledger.workValue += net * hours * 3600 / action.seconds();
            ledger.profit += QuestBoard.claimCoins(quest, REWARD_BP);
            if (QuestDef.TYPE_DELIVER.equals(quest.type())) {
                ledger.profit -= (long) CONTENT.sellPrice(quest.item()) * quest.target();
            }
            for (var item : QuestBoard.questRewards(quest)) {
                ledger.profit += (long) CONTENT.sellPrice(item.item()) * item.qty();
                if (QuestDef.TASK_CRYSTAL.equals(item.item())) ledger.crystals += item.qty();
            }
            ledger.tokens += quest.tokens();
            ledger.tokensEarned += quest.tokens();
            ledger.questTokens += quest.tokens();
            ledger.points += quest.tokens();
            if (ledger.points >= 50) {
                var gift = QuestBoard.gift(user, ledger.gifts, QUESTS.giftPool());
                assertEquals(gift, QuestBoard.gift(user, ledger.gifts, QUESTS.giftPool()));
                ledger.points -= 50;
                ledger.gifts++;
                ledger.tokensEarned += gift.tokens();
                ledger.tokens += gift.tokens();
                ledger.crystals += gift.crystals();
                ledger.profit += gift.coins() + CONTENT.sellPrice(gift.item());
            }
            buyPacks(ledger, user, QuestBoard.weekKey(date), pools);
        }
        return ledger;
    }

    /** Rotate through the three real offers. Saturate weekly quotas when the wallet allows.
     * Each chest is valued at the sale price of the actual deterministic draw. */
    private void buyPacks(Ledger ledger, long user, String week, Set<String> pools) {
        for (int offset = 0; offset < PACKS.size(); offset++) {
            var pack = PACKS.get((int) ((ledger.spawned + offset) % PACKS.size()));
            String key = week + pack.code();
            int used = ledger.purchases.getOrDefault(key, 0);
            var pool = QuestBoard.questPool(CONTENT, pack.pool());
            while (used < pack.week() && ledger.tokens >= pack.tokens()) {
                var items = QuestBoard.openPack(pack, pool, user, used, week);
                ledger.tokensSpent += pack.tokens();
                ledger.tokens -= pack.tokens();
                ledger.crystals += items.get(QuestDef.TASK_CRYSTAL);
                items.forEach((code, qty) -> ledger.profit += qty * CONTENT.sellPrice(code));
                pools.add(pack.pool());
                ledger.purchases.put(key, ++used);
            }
        }
    }
}
