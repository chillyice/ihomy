package com.ihomy.homestead.core;

import com.ihomy.homestead.HomesteadConst;
import com.ihomy.homestead.content.AttackType;
import com.ihomy.homestead.content.HomesteadContent;
import com.ihomy.homestead.content.EquipmentDef;
import com.ihomy.homestead.content.QuestDef;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 任务板口径:同一 (用户, 轮次, 格位, 刷新次数) 重算逐字段一致;
 * 品质带宽随任务台等级抬升;进度与伤害按任务装备加成放大;三件套奖励 +5%;访客赠礼按日期确定性。
 */
class HomesteadQuestBoardTest {

    private static final HomesteadContent CONTENT = new HomesteadContent();
    private static final QuestDef.QuestsFile QUESTS = CONTENT.questContent();
    private static final Map<String, Integer> LEVELS = new HashMap<>();
    private static final Map<String,Integer> BUILDINGS = Map.of();

    static {
        for (var skill : CONTENT.skills()) {
            LEVELS.put(skill.code(), 1);
        }
    }

    private static QuestBoard.Quest generate(long userId, long epoch, int slot, int nonce, int deskLevel) {
        return QuestBoard.generate(CONTENT, QUESTS, userId, epoch, slot, nonce,
                new QuestAccess(CONTENT, LEVELS, BUILDINGS, HomesteadDuel.Loadout.UNARMED, a -> 0), false, deskLevel);
    }

    @Test
    void boardIsByteIdenticalWhenRecomputed() {
        for (int slot = 0; slot < QUESTS.board().maxTasks(); slot++) {
            QuestBoard.Quest first = generate(7L, 20600L, slot, 0, 0);
            QuestBoard.Quest again = generate(7L, 20600L, slot, 0, 0);
            assertEquals(first, again, "同一格重算应逐字段一致:slot=" + slot);
            assertNotNull(first, "低等级也应有可做的委托:slot=" + slot);
        }
    }

    @Test
    void blockedSkillsAreExcludedFromFutureOffers() {
        var levels = new HashMap<>(LEVELS);
        levels.replaceAll((code, level) -> 20);
        var access = new QuestAccess(CONTENT, levels, BUILDINGS, HomesteadDuel.Loadout.UNARMED, a -> 0);
        Set<String> blocked = Set.of("WOOD");
        int matched = 0;
        for (int nonce = 0; nonce < 400; nonce++) {
            var quest = QuestBoard.generate(CONTENT, QUESTS, 7, 20600, 0, nonce, access, blocked, false, 5);
            assertNotNull(quest);
            assertNotEquals("WOOD", quest.targetCode(), "被屏蔽的技能不应再出现在新委托里");
            if ("WOOD".equals(QuestBoard.generate(CONTENT, QUESTS, 7, 20600, 0, nonce, access, false, 5).targetCode())) {
                matched++;
            }
        }
        assertTrue(matched > 0, "原始生成中应能采到 WOOD 委托");
    }

    @Test
    void combatBlockSkipsHuntingOffers() {
        var levels = new HashMap<>(LEVELS);
        levels.replaceAll((code, level) -> 150);
        var gear = new HomesteadDuel.Loadout(AttackType.SLASH, EquipmentDef.Attrs.ZERO,
                HomesteadProfessions.migrate(150, AttackType.SLASH));
        var access = new QuestAccess(CONTENT, levels, BUILDINGS, gear, a -> 0);
        int hunts = 0;
        for (int nonce = 0; nonce < 400; nonce++) {
            var original = QuestBoard.generate(CONTENT, QUESTS, 7, 20600, 0, nonce, access, Set.of(), false, 5);
            var filtered = QuestBoard.generate(CONTENT, QUESTS, 7, 20600, 0, nonce, access, Set.of(), true, 5);
            assertNotNull(filtered);
            assertNotEquals(QuestDef.TYPE_HUNT, filtered.type(), "屏蔽讨伐后不应再生成讨伐单");
            if (original != null && QuestDef.TYPE_HUNT.equals(original.type())) {
                hunts++;
            }
        }
        assertTrue(hunts > 0, "原始生成中应能采到讨伐委托");
    }

    @Test
    void differentUsersAndEpochsGetDifferentBoards() {
        QuestBoard.Quest mine = generate(7L, 20600L, 0, 0, 0);
        QuestBoard.Quest other = generate(8L, 20600L, 0, 0, 0);
        QuestBoard.Quest later = generate(7L, 20601L, 0, 0, 0);
        QuestBoard.Quest refreshed = generate(7L, 20600L, 0, 1, 0);
        assertNotEquals(mine, other);
        assertNotEquals(mine, later);
        assertNotEquals(mine, refreshed);
    }

    @Test
    void rarityBandsWidenEpicWithDeskLevel() {
        int samples = 20000;
        int epicLow = 0;
        int epicHigh = 0;
        for (int i = 0; i < samples; i++) {
            long seed = HomesteadEngine.mix64(i * 131L + 17L);
            if (QuestBoard.RARITY_EPIC.equals(QuestBoard.rarityOf(seed, QUESTS.board().epicBp(0)))) {
                epicLow++;
            }
            if (QuestBoard.RARITY_EPIC.equals(QuestBoard.rarityOf(seed, QUESTS.board().epicBp(10)))) {
                epicHigh++;
            }
            String rarity = QuestBoard.rarityOf(seed, QUESTS.board().epicBp(0));
            assertTrue(Set.of(QuestBoard.RARITY_COMMON, QuestBoard.RARITY_FINE,
                    QuestBoard.RARITY_RARE, QuestBoard.RARITY_EPIC).contains(rarity), "任务品质只用四档");
        }
        // 任务台 0 级 2%、10 级 12%(采样误差 0.5pp 内)
        assertEquals(samples * 2 / 100, epicLow, samples / 200);
        assertEquals(samples * 12 / 100, epicHigh, samples / 200);
    }

    @Test
    void questShapeMatchesTemplate() {
        for (int slot = 0; slot < QUESTS.board().maxTasks(); slot++) {
            QuestBoard.Quest quest = generate(11L, 20600L + slot, slot, 0, 5);
            assertNotNull(quest);
            QuestDef.Template template = QUEST_TEMPLATE(quest.code());
            assertNotNull(template, "任务应指回模板:" + quest.code());
            assertEquals(template.type(), quest.type());
            assertEquals(template.rarity(), quest.rarity());
            assertEquals(template.minutes().intValue(), quest.minutes());
            assertEquals(template.tokens().intValue(), quest.tokens());
            assertTrue(quest.tokens() >= 1 && quest.tokens() <= 3, "凭证 1–3 张");
            assertTrue(quest.coins() >= 1, "奖励至少 1 文");
            assertNotNull(CONTENT.action(quest.action()), "任务动作应在图鉴里:" + quest.action());
            if (QuestDef.TYPE_DELIVER.equals(quest.type())) {
                assertNotNull(CONTENT.item(quest.item()), "交付任务应有交付物");
                assertTrue(quest.target() >= 1 && quest.target() <= 40, "交付件数应夹在 1..40");
            } else {
                assertNull(quest.item(), "非交付任务不带交付物");
            }
            if (QuestDef.TYPE_HUNT.equals(quest.type())) {
                assertNotNull(HomesteadDungeon.get(quest.targetCode()), "讨伐单应挂一张真实地图:" + quest.targetCode());
                assertTrue(quest.hits() >= 1 && quest.hits() <= 400, "讨伐场数应夹在 1..400");
                assertTrue(quest.target() >= quest.hits(), "HP 目标应不小于场数(战力至少 1)");
            } else {
                assertNull(HomesteadDungeon.get(quest.targetCode()), "杂务委托不挂地图:" + quest.targetCode());
                assertEquals(0, quest.hits(), "非讨伐任务不带场数");
                assertTrue(quest.target() >= 1 && quest.target() <= 400, "目标次数应夹在 1..400");
            }
        }
    }

    private static QuestDef.Template QUEST_TEMPLATE(String code) {
        for (QuestDef.Template template : QUESTS.templates()) {
            if (template.code().equals(code)) {
                return template;
            }
        }
        return null;
    }

    @Test
    void taskGearSummarizesWorkSpeedWorkXpAndDamage() {
        assertEquals(125, QuestBoard.damage(100, 2500), "战力 100 +25% 伤害");
        assertEquals(100, QuestBoard.damage(100, 0));
        assertEquals(0, QuestBoard.damage(0, 0), "没有命中时不记伤害");

        QuestBoard.TaskBonus empty = QuestBoard.taskBonus(CONTENT, List.of());
        assertEquals(0, empty.workSpeedBp());
        assertEquals(0, empty.workXpBp());
        assertEquals(0, empty.damageBp());

        List<HomesteadBonus.WornGear> gear = List.of(
                new HomesteadBonus.WornGear("TASK_BADGE", "COMMON", 0, List.of()),
                new HomesteadBonus.WornGear("TASK_BRACER", "COMMON", 0, List.of()),
                new HomesteadBonus.WornGear("TASK_BANNER", "COMMON", 0, List.of()));
        QuestBoard.TaskBonus bonus = QuestBoard.taskBonus(CONTENT, gear);
        assertEquals(1500, bonus.workSpeedBp(), "腰牌初始当前任务工作速度 +15%");
        assertEquals(500, bonus.workXpBp(), "护腕初始当前任务工作经验 +5%");
        assertEquals(1500, bonus.damageBp(), "令旗初始任务伤害 +15%");
    }

    @Test
    void sameWorkProgressFillsQuestsOneAfterAnother() {
        assertArrayEquals(new int[]{2, 1}, QuestBoard.sequenceProgress(new int[]{2, 3}, new int[]{0, 0}, 3),
                "先补满第一条,溢出的才轮到第二条");
        assertArrayEquals(new int[]{0, 2}, QuestBoard.sequenceProgress(new int[]{2, 3}, new int[]{2, 1}, 4),
                "已满的任务不再吃进度");
        assertArrayEquals(new int[]{0, 0}, QuestBoard.sequenceProgress(new int[]{2, 3}, new int[]{2, 3}, 5),
                "全满后进度作废");
        assertArrayEquals(new int[]{1, 0}, QuestBoard.sequenceProgress(new int[]{2, 3}, new int[]{1, 0}, 1));
    }

    @Test
    void fullSetBonusOnlyCountsThreePieces() {
        assertEquals(HomesteadConst.BP_BASE, QuestBoard.rewardBp(QUESTS, 0));
        assertEquals(HomesteadConst.BP_BASE, QuestBoard.rewardBp(QUESTS, 2));
        assertEquals(HomesteadConst.BP_BASE + QUESTS.board().rewardSetBonusBp(),
                QuestBoard.rewardBp(QUESTS, 3), "三件套 +5% 任务奖励");
    }

    @Test
    void visitorGiftIsStableAndWithinBand() {
        QuestDef.Visitor visitor = QUESTS.visitor();
        for (long day = 20600L; day < 20610L; day++) {
            Map<String, Long> first = QuestBoard.visitorGift(visitor, 9L, day);
            Map<String, Long> again = QuestBoard.visitorGift(visitor, 9L, day);
            assertEquals(first, again, "同一天重复读结果应一致");
            long count = first.values().stream().mapToLong(Long::longValue).sum();
            assertTrue(count >= visitor.min() && count <= visitor.max(),
                    "访客赠礼件数应在 1..3:" + count);
            first.keySet().forEach(code -> assertNotNull(CONTENT.item(code), "赠礼物品应在图鉴里:" + code));
        }
        // 不同账号同一天不应必然相同(至少在一个日期段里有差异)
        boolean differs = false;
        for (long day = 20600L; day < 20610L && !differs; day++) {
            differs = !QuestBoard.visitorGift(visitor, 9L, day).equals(QuestBoard.visitorGift(visitor, 10L, day));
        }
        assertTrue(differs, "不同账号的访客赠礼应有差异");
    }

    @Test
    void boardConfigIsSane() {
        QuestDef.Board board = QUESTS.board();
        assertEquals(10, board.maxTasks(), "任务列表默认 10 条");
        assertEquals(50, board.maxTasksMax(), "任务列表最多扩到 50 条");
        assertEquals(List.of(25, 30, 35, 45, 50), board.maxTaskCosts(), "任务格扩容价目");
        assertEquals(8, board.spawnHours(), "每 8 小时补一条");
        assertEquals(2, board.parallel(0));
        assertEquals(3, board.parallel(board.parallelDeskLevel()), "任务台到门槛解锁第三条并行");
        assertTrue(board.refreshCoins() >= 1, "刷新基础价至少 1 文");
        assertEquals(List.of(50, 75, 100, 125, 150), board.blockCosts(), "屏蔽槽扩容价目");
        assertEquals(9, board.blockSkillSlots(), "前 9 格为采集/加工技能屏蔽槽");
        assertEquals(10, board.blockMax(), "屏蔽槽上限 10 格(含讨伐槽)");
        assertEquals(board.blockSkillSlots() + 1, board.blockMax(), "第 10 格为讨伐屏蔽槽");
        assertFalse(QUESTS.exchange().isEmpty(), "兑换所不能为空");
        assertFalse(QUESTS.visitor().pool().isEmpty(), "访客赠礼池不能为空");
        List<QuestDef.Template> templates = QUESTS.templates();
        assertEquals(16, templates.size());
    }

    @Test
    void spawnEpochAdvancesEveryEightHours() {
        QuestDef.Board board = QUESTS.board();
        long morning = QuestBoard.spawnEpochOf(java.time.LocalDate.of(2026, 12, 1), 7, board);
        long noon = QuestBoard.spawnEpochOf(java.time.LocalDate.of(2026, 12, 1), 8, board);
        long evening = QuestBoard.spawnEpochOf(java.time.LocalDate.of(2026, 12, 1), 23, board);
        long nextDay = QuestBoard.spawnEpochOf(java.time.LocalDate.of(2026, 12, 2), 0, board);
        assertEquals(morning + 1, noon, "08:00 跨到下一轮");
        assertEquals(noon + 1, evening, "同一天最后一轮 16:00–24:00");
        assertEquals(evening + 1, nextDay, "跨日连续递增,不重置");
    }

    @Test
    void refreshCostDoublesEveryTime() {
        QuestDef.Board board = QUESTS.board();
        long base = board.refreshCoins();
        assertEquals(base, QuestBoard.refreshCost(board, 0), "第一次刷新是基础价");
        assertEquals(base * 2, QuestBoard.refreshCost(board, 1));
        assertEquals(base * 4, QuestBoard.refreshCost(board, 2));
        assertEquals(base * 8, QuestBoard.refreshCost(board, 3));
        assertEquals(base * 16, QuestBoard.refreshCost(board, 4));
        assertEquals(base * 16, QuestBoard.refreshCost(board, Integer.MAX_VALUE));
    }
}
