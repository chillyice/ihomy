package com.ihomy.homestead.content;

import com.ihomy.homestead.core.HomesteadTier;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Set;

/** 山海奇境的单体敌人由路线推进器选取，不进入常规战斗、挂机队列或随机遇敌池。 */
public final class HomesteadWildCatalog {
    public static final String FILE = "wilds.json";
    private static final List<String> STYLES = List.of("GALE", "BULWARK", "EMBER", "TIDE");
    private static final List<String> KINDS = List.of(ActionDef.BATTLE_NORMAL, ActionDef.BATTLE_NORMAL,
            ActionDef.BATTLE_ELITE, ActionDef.BATTLE_BOSS);

    public record File(List<Enemy> enemies, List<Series> series) {}

    public record Enemy(int id, String name, String nameEn, String drop, String dropEn,
                        ActionDef.MonsterStats stats, int seconds, long xp, AttackType move, AttackType.Group dodge,
                        List<AttackType> weak, List<AttackType> tough, List<BattleSkillDef> skills) {}

    public record Series(String style, HomesteadCrafting.TrailSeries base,
                         String bossSlot, String bossWorkshop, HomesteadCrafting.TrailPiece boss) {}

    private final List<Series> series;
    private final List<ActionDef> enemies;
    private final List<ItemDef> items;
    private final List<List<BattleSkillDef>> skills;

    HomesteadWildCatalog(File file) {
        this.series = List.copyOf(file.series());
        if (!series.stream().map(Series::style).toList().equals(STYLES)
                || file.enemies().size() != series.size() * KINDS.size()) {
            throw new IllegalStateException("homestead wild regions");
        }
        var actions = new ArrayList<ActionDef>();
        var drops = new ArrayList<ItemDef>();
        var moves = new ArrayList<List<BattleSkillDef>>();
        for (var enemy : file.enemies()) {
            int id = actions.size();
            int tier = series.get(id / KINDS.size()).base().tier();
            if (enemy.id() != id || tier < 1 || tier > HomesteadTier.LEVELS.size()
                    || enemy.stats() == null || enemy.seconds() <= 0 || enemy.xp() <= 0
                    || enemy.drop().isBlank() || enemy.dropEn().isBlank() || enemy.skills().isEmpty()
                    || enemy.skills().stream().anyMatch(s -> !"MONSTER".equals(s.school())
                    || !Set.of(BattleSkillDef.TYPE_ATTACK, BattleSkillDef.TYPE_DEBUFF).contains(s.type()))) {
                throw new IllegalStateException("homestead wild enemy " + id);
            }
            int level = HomesteadTier.LEVELS.get(tier - 1);
            String drop = "WILD_DROP_" + id;
            String kind = KINDS.get(id % KINDS.size());
            var defenses = new EnumMap<AttackType, ActionDef.Defense>(AttackType.class);
            for (var attack : AttackType.values()) {
                int dodge = attack.group == enemy.dodge() ? 2000 : 1000;
                int resist = enemy.weak().contains(attack) ? -3000 : enemy.tough().contains(attack) ? 5000 : 0;
                defenses.put(attack, new ActionDef.Defense(dodge, resist));
            }
            var battle = new ActionDef.BattleDef(enemy.stats(), kind, enemy.name(), enemy.nameEn(),
                    enemy.weak(), enemy.tough(), enemy.dodge(), enemy.move(), defenses);
            actions.add(new ActionDef("WILD_" + id, null, enemy.name(), enemy.nameEn(), level, enemy.seconds(),
                    enemy.xp(), List.of(), List.of(ActionDef.ItemAmount.of(drop, 1)), null, null, null, battle, null, null));
            drops.add(new ItemDef(drop, enemy.drop(), enemy.dropEn(), ItemDef.CAT_MATERIAL, 2L * tier,
                    null, null, level, null, null, false, null, null));
            moves.add(List.copyOf(enemy.skills()));
        }
        this.enemies = List.copyOf(actions);
        this.items = List.copyOf(drops);
        this.skills = List.copyOf(moves);
    }

    private int index(int id) {
        if (id < 0 || id >= enemies.size()) throw new IllegalArgumentException("未知的奇境敌人");
        return id;
    }

    public ActionDef enemy(int id) { return enemies.get(index(id)); }
    public List<BattleSkillDef> skills(int id) { return skills.get(index(id)); }
    public List<ActionDef> enemies() { return enemies; }
    public List<ItemDef> items() { return items; }
    public List<Series> series() { return series; }

    List<BattleSkillDef> allSkills() { return skills.stream().flatMap(List::stream).toList(); }
}
