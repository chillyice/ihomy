package com.ihomy.homestead.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 巡山手札。六条路线同时记事，按路线依次交付，不消费另一条路线的战绩。 */
public final class HomesteadTrailBook {
    private HomesteadTrailBook() {}

    public record Line(String skill, String name, String nameEn, int level, List<Stage> stages) {}
    public record Stage(int level, String name, String nameEn, String request, String requestEn,
                        String reply, String replyEn, String workSkill, int workHave, int workNeed,
                        String monster, String battle, String battleEn, int battleHave, int battleNeed,
                        String blueprint, Map<String, Long> cost, Map<String, Long> reward) {}
    public record Prize(String blueprint, Map<String, Long> cost, Map<String, Long> reward,
                        String message, String messageEn) {}

    private static final String PREFIX = "TRAIL_BOOK_";
    private static final List<String> PARTS = List.of("A", "B", "PAIR");
    private static final List<String> SUPPLIES = List.of("FIELD", "WORK", "CARE");

    private enum Feat {
        SWIFT("15 秒内取胜", "finish within 15s"),
        LIGHT("不用干粮", "use no meals"),
        CRITICAL("打出暴击", "land a critical hit"),
        FLAWLESS("全程无伤", "take no damage"),
        CHAIN("命中至少 3 次", "land at least 3 hits"),
        BOSS("击败首领", "defeat a boss");

        final String name;
        final String nameEn;

        Feat(String name, String nameEn) {
            this.name = name;
            this.nameEn = nameEn;
        }

        boolean earned(HomesteadDuel.Outcome outcome, boolean boss) {
            return switch (this) {
                case SWIFT -> outcome.durationMs() > 0 && outcome.durationMs() <= 15_000;
                case LIGHT -> outcome.meals() == 0;
                case CRITICAL -> outcome.crits() > 0;
                case FLAWLESS -> outcome.damageTaken() == 0;
                case CHAIN -> outcome.hits() >= 3;
                case BOSS -> boss;
            };
        }
    }

    private record Chapter(String name, String nameEn, String request, String requestEn, String reply, String replyEn,
                           String workSkill, int workNeed, String monster, int battleNeed, Feat feat,
                           HomesteadDungeon.Region region, Map<String, Long> cost) {
        // 旧存档的劳作次数按手艺共用。首次推进某章时只复制该章应得的基数，之后不再写入共用计数。
        String workKey() { return PREFIX + "CHAPTER_" + monster; }
        int workHave(Map<String, Integer> progress) {
            return Math.min(workNeed, progress.getOrDefault(workKey(), progress.getOrDefault(PREFIX + "WORK_" + workSkill, 0)));
        }
        String battleKey() { return PREFIX + "BATTLE_" + monster; }
    }

    private record Route(String skill, String name, String nameEn, int firstTier,
                         String secondSupply, String thirdSupply, List<Chapter> chapters) {
        Chapter active(Map<String, Integer> progress) {
            int index = progress.getOrDefault(PREFIX + skill, 0);
            return index < 0 || index >= chapters.size() ? null : chapters.get(index);
        }

        // 老档两项已达标，或已交付的章节沿用当时的材料清单。新进度的章键在首次劳作或计战功时写入。
        Map<String, Long> delivery(Map<String, Integer> progress, int index, Chapter ch) {
            if (index == 0) return ch.cost();
            if (!progress.containsKey(ch.workKey()) && (progress.getOrDefault(PREFIX + skill, 0) > index
                    || (ch.workHave(progress) >= ch.workNeed() && progress.getOrDefault(ch.battleKey(), 0) >= ch.battleNeed()))) {
                return ch.cost();
            }
            var items = new LinkedHashMap<>(ch.cost());
            items.put(index == 1 ? secondSupply : thirdSupply, 2L * (firstTier + index - 1));
            return Map.copyOf(items);
        }

        Stage stage(Map<String, Integer> progress, int index) {
            Chapter ch = chapters.get(index);
            var region = ch.region();
            boolean lookout = HomesteadTrail.built(progress, "STARGAZING");
            String blueprint = "BP_TRAIL_" + skill + "_" + PARTS.get(index);
            String supply = "P2_" + skill + "_T" + (firstTier + index) + "_" + SUPPLIES.get(index) + "_ITEM";
            return new Stage(index + 1, ch.name(), ch.nameEn(), ch.request(), ch.requestEn(), ch.reply(), ch.replyEn(),
                    ch.workSkill(), ch.workHave(progress),
                    ch.workNeed(), ch.monster(),
                    region.name() + "每胜一波 +1，目标领阵 +2，" + ch.feat().name + " +1" + (lookout ? "，观星台 +1" : ""),
                    region.nameEn() + " • Win a wave +1, marked foe in the lead +2, " + ch.feat().nameEn + " +1"
                            + (lookout ? ", Star Lookout +1" : ""),
                    progress.getOrDefault(ch.battleKey(), 0), ch.battleNeed(), blueprint, delivery(progress, index, ch), Map.of(supply, 1L));
        }
    }

    public static List<Line> view(Map<String, Integer> progress) {
        var lines = new ArrayList<Line>();
        for (Route route : ROUTES) {
            var stages = new ArrayList<Stage>();
            for (int i = 0; i < route.chapters().size(); i++) stages.add(route.stage(progress, i));
            lines.add(new Line(route.skill(), route.name(), route.nameEn(),
                    progress.getOrDefault(PREFIX + route.skill(), 0), List.copyOf(stages)));
        }
        return List.copyOf(lines);
    }

    /** 每条路线只推进当前章。一次离线结算的超额劳作不会溢入后续章节。 */
    public static boolean work(Map<String, Integer> progress, String skill, long count) {
        if (count <= 0 || skill == null) return false;
        boolean changed = false;
        for (Route route : ROUTES) {
            Chapter ch = route.active(progress);
            if (ch == null || !skill.equals(ch.workSkill())) continue;
            int have = ch.workHave(progress);
            if (have >= ch.workNeed()) continue;
            progress.put(ch.workKey(), have + (int) Math.min(count, ch.workNeed() - have));
            changed = true;
        }
        return changed;
    }

    /** 普通和深处共用一组怪物。每胜一波都给基础分，战斗风格只影响额外分。 */
    public static boolean battle(Map<String, Integer> progress, String monster, boolean boss, int tier,
                                 HomesteadDuel.Outcome outcome) {
        if (monster == null || outcome == null || !outcome.won()) return false;
        boolean changed = false;
        for (Route route : ROUTES) {
            Chapter ch = route.active(progress);
            if (ch == null || tier < ch.region().tier() || !ch.region().contains(monster)) continue;
            int score = 1 + (monster.equals(ch.monster()) ? 2 : 0) + (ch.feat().earned(outcome, boss) ? 1 : 0)
                    + (HomesteadTrail.built(progress, "STARGAZING") ? 1 : 0);
            if (increase(progress, ch.battleKey(), score, ch.battleNeed())) {
                progress.putIfAbsent(ch.workKey(), ch.workHave(progress));
                changed = true;
            }
        }
        return changed;
    }

    private static boolean increase(Map<String, Integer> progress, String key, long count, int cap) {
        int before = progress.getOrDefault(key, 0);
        if (before >= cap) return false;
        progress.put(key, before + (int) Math.min(count, cap - before));
        return true;
    }

    public static int delivered(Map<String, Integer> progress) {
        return ROUTES.stream().mapToInt(route -> progress.getOrDefault(PREFIX + route.skill(), 0)).sum();
    }

    /** 已交付但尚未学会的图样。与战斗判定共享章节、对手和图样的对应关系。 */
    public static Map<String, List<String>> missingPatterns(Map<String, Integer> progress, java.util.Set<String> known) {
        var result = new LinkedHashMap<String, List<String>>();
        for (Route route : ROUTES) {
            for (int i = 0; i < Math.min(progress.getOrDefault(PREFIX + route.skill(), 0), route.chapters().size()); i++) {
                String pattern = "BP_TRAIL_" + route.skill() + "_" + PARTS.get(i);
                if (!known.contains(pattern))
                    result.computeIfAbsent(route.chapters().get(i).monster(), key -> new ArrayList<>()).add(pattern);
            }
        }
        return result;
    }

    /** 调用方在同一玩家事务中扣料、发放谢礼并判定图纸。 */
    public static Prize claim(Map<String, Integer> progress, String skill, int stage) {
        Route route = ROUTES.stream().filter(row -> row.skill().equals(skill)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("没有这条巡山路线"));
        String key = PREFIX + skill;
        if (stage < 1 || stage > route.chapters().size() || stage != progress.getOrDefault(key, 0) + 1) {
            throw new IllegalArgumentException("请依次交付巡山手札");
        }
        Stage current = route.stage(progress, stage - 1);
        if (current.workHave() < current.workNeed() || current.battleHave() < current.battleNeed()) {
            throw new IllegalArgumentException("手艺或战绩尚未达成");
        }
        progress.put(key, stage);
        return new Prize(current.blueprint(), current.cost(), current.reward(), current.reply(), current.replyEn());
    }

    private static Chapter chapter(String name, String nameEn, String workSkill, int count,
                                   String monster, int points, Feat feat, String find, long qty, String goods, long units,
                                   String request, String requestEn, String reply, String replyEn) {
        var region = HomesteadDungeon.all().stream().filter(row -> row.contains(monster)).findFirst().orElseThrow();
        return new Chapter(name, nameEn, request, requestEn, reply, replyEn,
                workSkill, count, monster, points, feat, region, Map.of(find, qty, goods, units));
    }

    private static final List<Route> ROUTES = List.of(
            new Route("WOOD", "一里归途", "The Last Mile", 1,
                    "P2_WOOD_T2_FIELD_ITEM", "P2_WOOD_T3_WORK_ITEM", List.of(
                    chapter("兔道上的信", "Mail on the Rabbit Run", "WOOD", 6,
                            "HUNT_RABBIT", 3, Feat.SWIFT, "RABBIT_FUR", 1, "SMALL_TIMBER", 4,
                            "山邮差的信散在兔道上。削几根矮路桩，给桩头裹层兔毛，雾里伸手也能认路。",
                            "The postman lost his letters on a rabbit trail. Wrap short posts in fur so he can feel his way in the fog.",
                            "信都送到了。邮差抬了抬手腕，解下踏风腕箍，让你照着描一张。",
                            "Every letter got through. The postman slipped off his cuff for you to trace."),
                    chapter("风从哪边来", "Which Way Blows the Wind?", "CRAFT", 12,
                            "SHOOT_PHEASANT", 9, Feat.CRITICAL, "PHEASANT_FEATHER", 2, "P2_WOOD_T2_CARE_ITEM", 4,
                            "两条岔路都朝东，只有回村那条有穿堂风。用木楔卡住雉羽，给路桩添双翅膀。",
                            "Both forks head east. Only the village path catches a breeze. Wedge a pair of feathers into the post.",
                            "两根羽毛一齐转向山坳。邮差把沿途量过的枝距刻在腕尺背面。",
                            "Both feathers turned toward the hollow. The postman marked the spaces between branches on his wrist ruler."),
                    chapter("会唱的路桩", "The Singing Posts", "WOOD", 48,
                            "HUNT_BOSS_1", 16, Feat.BOSS, "HUNT_SHARD_1", 1, "BAMBOO", 12,
                            "跑完青篱猎径整趟副本，带回豪猪牙片。把它悬进竹管，风再小也能敲响。",
                            "Clear the full Hedgerow trail dungeon. Hang the porcupine shard inside a bamboo tube to catch even a faint breeze.",
                            "雾里传来一长一短两声。最后一里路，终于连闭着眼也能走了。",
                            "A long note and a short one came through the mist. Now you could walk the last mile with your eyes shut."))),
            new Route("STONE", "井下回声", "Echoes Below", 1,
                    "P2_STONE_T2_FIELD_ITEM", "P2_STONE_T3_WORK_ITEM", List.of(
                    chapter("石缝滴答", "Drops in a Crack", "STONE", 8,
                            "NIGHT_PATROL", 4, Feat.LIGHT, "NIGHT_DEW", 2, "FLINT", 4,
                            "老井干了，檐影蝠却夜夜来饮水。把夜露点在燧石上，沿井壁找一找有风的缝。",
                            "Bats still visit the dry well to drink. Put night dew on flint and look for a draft along the wall.",
                            "一滴露珠往上爬了半寸。石匠伏在那道缝上，听见了水声。",
                            "One drop climbed half an inch. The mason put her ear to the crack and heard water."),
                    chapter("玉听子", "A Jade Listener", "SMITH", 12,
                            "DRIVE_FRIGHT", 9, Feat.CHAIN, "YIN_JADE", 2, "P2_STONE_T2_CARE_ITEM", 4,
                            "石匠年轻时能隔三层岩听出泉眼。把两枚阴玉磨薄，她想再试一次。",
                            "The mason once heard springs through three layers of rock. Polish two pieces of jade thin so she can try again.",
                            "她把玉片贴在护肩里，慢慢转身。转到北边，忽然笑起来。",
                            "She slipped the jade under her shoulder guards and turned slowly. Facing north, she broke into a smile."),
                    chapter("留一块活石", "Leave One Stone Loose", "STONE", 48,
                            "FIGHT_MOUNTAIN_SPIRIT", 16, Feat.FLAWLESS, "WATCH_TALISMAN", 4, "DOLOMITE", 12,
                            "山魈把泉口堵了。用白云石砌好护圈，四角各压一道守夜符，正北那块别砌死。",
                            "A mountain spirit plugged the spring. Line it with dolomite, set a ward at each corner and leave the north stone loose.",
                            "第一桶水给了石匠。她只喝一口，就把水瓢搁回井沿，留给夜里来的蝙蝠。",
                            "The mason got the first bucket. She took one sip and left the dipper on the rim for the bats."))),
            new Route("RANCH", "白耳不听铃", "The Lamb Who Couldn't Hear", 2,
                    "P2_RANCH_T3_CARE_ITEM", "P2_RANCH_T4_FIELD_ITEM", List.of(
                    chapter("篱笆缺一格", "A Gap in the Fence", "RANCH", 16,
                            "GUARD_GRANARY", 5, Feat.CRITICAL, "LAMP_FLOWER", 2, "WOOL", 8,
                            "鼠王咬断了篱笆，白耳跑丢了。它从小听不见铃声，试试把灯花缠进白羊毛，挂在高处。",
                            "The rat king gnawed through the fence. A deaf lamb slipped away. Weave lamp blossoms into white wool and hang it high.",
                            "羊群都回来了，只有白耳没有。灯下的篱笆上，多了一绺沾着泥的绒毛。",
                            "Every lamb but one came back. A muddy tuft of wool caught the lamplight on the fence."),
                    chapter("溪边的记号", "Signs at the Creek", "SEWING", 24,
                            "TRACK_DEER", 12, Feat.FLAWLESS, "DEER_ANTLER", 3, "P2_RANCH_T3_FIELD_ITEM", 6,
                            "鹿蹄印旁边跟着四个小泥点。用鹿角撑起护腰，沿溪搭几处能躲雨的小棚。",
                            "Four tiny marks trail the deer tracks. Prop thermal wraps on antlers to make little rain shelters along the creek.",
                            "第二处棚子还是暖的，第三处伸出一只湿漉漉的白耳朵。",
                            "The second shelter was still warm. A dripping white ear poked out of the third."),
                    chapter("袖口的小旗", "A Flag on the Sleeve", "RANCH", 80,
                            "HUNT_BOSS_4", 24, Feat.SWIFT, "HUNT_SHARD_4", 1, "M2_RANCH_T4_E", 16,
                            "打通断崖虎涧整趟副本，把猞猁牙片和驯鹿绒缝在长氅袖口。挥一挥，让白耳看见。",
                            "Clear the full Tiger ravine dungeon. Sew the lynx shard and reindeer down onto a sleeve, then wave to the lamb.",
                            "白耳扑进牧人的怀里。往后每天收牧，山坡上都会飘起一面小白旗。",
                            "The lamb leapt into the shepherd’s arms. Now a little white flag flies on the hillside every evening."))),
            new Route("FORAGE", "一泉两味", "One Spring, Two Tastes", 2,
                    "P2_FORAGE_T2_FIELD_ITEM", "P2_FORAGE_T4_FIELD_ITEM", List.of(
                    chapter("苦水煮茶", "Bitter Tea", "FORAGE", 16,
                            "CLEAN_HOUSE", 5, Feat.LIGHT, "TALISMAN_ASH", 2, "M2_FORAGE_T2_H", 8,
                            "一担泉水，两桶煮出两种味道。用符灰给桶底做记号，野茴香留作辨味。",
                            "Two pails from one spring brew very different tea. Mark the pails with ash and bring wild fennel for a taste test.",
                            "换过水桶，苦味还是跟着左手那桶走。采药人说，该回泉边看看了。",
                            "Even after swapping pails, the bitter tea came from the left one. The herbalist suggested a visit to the spring."),
                    chapter("香烟分两股", "A Fork in the Smoke", "ALCHEMY", 24,
                            "BREAK_CURSE", 12, Feat.CRITICAL, "DEMON_CRYSTAL", 3, "P2_FORAGE_T3_FIELD_ITEM", 6,
                            "泉边藤萝盖得严实。拿妖晶压住藤梢，点起清明香药，看看烟往哪儿飘。",
                            "Vines cover the spring. Weigh their tips down with crystals and follow the smoke of Clear Mind incense.",
                            "烟分两股，一股入林，一股钻进左岸的石缝。石缝下竟有一眼倒悬的泉。",
                            "One wisp drifted into the trees, the other into a crack on the left bank. An upside-down spring bubbled below."),
                    chapter("倒悬泉", "The Upside-Down Spring", "FORAGE", 80,
                            "EXORCISE_BOSS_4", 24, Feat.BOSS, "EXORCISE_SHARD_4", 1, "RAMIE", 16,
                            "跑完雾渡鬼市整趟副本，带回赤砂蜃灵片。用苎麻织两只滤袋，把蜃影留在袋中。",
                            "Clear the full Mist ferry market dungeon for a mirage shard. Weave two ramie strainers to catch its reflection.",
                            "左泉苦，右泉甘。两味水各煮半盏，合在一起，恰好是师父当年那壶茶。",
                            "Bitter on the left, sweet on the right. Half a cup of each made the tea her teacher used to brew."))),
            new Route("FISHING", "渔歌缺一弦", "A Missing String", 3,
                    "P2_FOOD_T4_1", "P2_FOOD_T5_1", List.of(
                    chapter("漂来的琴", "A Zither Adrift", "FISHING", 32,
                            "EXORCISE_BOSS_1", 10, Feat.BOSS, "EXORCISE_SHARD_1", 1, "MANDARIN_FISH", 12,
                            "鳜鱼群托着一张破琴。打通灰井旧宅整趟副本，取缠丝傀灵片，解开琴上的死结。",
                            "A shoal carries a broken zither. Clear the full Ashwell house dungeon for a puppet shard to loosen the knots.",
                            "琴腹刻着一张潮汐表，每逢满潮便缺一个字。渔翁认出那是女儿的笔迹。",
                            "A tide chart on the soundboard lacked a word at every high tide. The fisherman knew his daughter’s hand."),
                    chapter("灯下一餐", "Supper by Lamplight", "COOKING", 36,
                            "CAPTURE_DEMON", 18, Feat.CHAIN, "GHOST_ORCHID", 4, "P2_FOOD_T4_2", 8,
                            "雾灯妖留下的幽兰只在涨潮时开。备好风干鱼包，今晚陪渔翁在滩上等花。",
                            "Ghost orchids bloom on a rising tide. Pack dried fish and wait on the shore with the fisherman tonight.",
                            "花开时，远处有人哼起旧渔歌。每到缺字的地方，浪就拍一下船舷。",
                            "As the flowers opened, someone sang across the water. A wave slapped the hull at every missing word."),
                    chapter("听潮珠", "Beads of the Tide", "FISHING", 120,
                            "CALM_SOUL", 32, Feat.SWIFT, "SOUL_FIRE", 5, "STURGEON", 20,
                            "请断弦魂借一缕魂火照亮浅滩。循鲟鱼洄游的路找回散珠，按潮汐的次序串起来。",
                            "Borrow soul fire to light the shoals. Follow the sturgeon upstream and string the scattered beads in tide order.",
                            "原来缺的字都是「归」。珠子叮当响到天明，渔翁等来了三年没靠岸的女儿。",
                            "Every missing word meant home. The beads rang until dawn, when his daughter docked for the first time in three years."))),
            new Route("FARM", "藏一把春", "A Handful of Spring", 3,
                    "P2_FARM_T4_WORK_ITEM", "P2_DRINK_T5_1", List.of(
                    chapter("借谷帖", "A Loan of Grain", "FARM", 32,
                            "WARD_BOSS_1", 10, Feat.FLAWLESS, "WARD_SHARD_1", 1, "MILLET", 12,
                            "大水冲走了粮册。跑完漏月粮仓整趟副本，用纸灯狐符片压住借谷帖，先分一斗小米。",
                            "The flood swept away the grain ledger. Clear the full Moonlit granary dungeon. Pin down the loan slip with a fox shard and share out millet.",
                            "借谷帖上没有人名，只有一排小手印。村里的孩子说，等春天还。",
                            "The slip bore a row of little handprints in place of names. The children promised to repay the loan in spring."),
                    chapter("铃响三遍", "Three Bells", "BREWING", 36,
                            "CALM_NIGHT_CRY", 18, Feat.LIGHT, "BRONZE_BELL", 4, "P2_DRINK_T4_1", 8,
                            "夜啼鸮又闯进了粮仓。把铜铃挂满四角，给守夜人送几壶青梅麦酿。",
                            "Owls are back in the granary. Hang bells at all four corners and bring the night watch a few jugs of plum ale.",
                            "第三遍铃响，守夜人发现几个孩子正往空缸里放种子，一人只放一小把。",
                            "At the third chime the watch found children dropping seeds into an empty jar, one small handful at a time."),
                    chapter("春天的账", "The Spring Ledger", "FARM", 120,
                            "GUARD_VILLAGE_GATE", 32, Feat.CRITICAL, "CINNABAR", 5, "BUCKWHEAT", 20,
                            "铜面獒守着旧粮册。取回朱砂和荞麦，把今年的播种图描在锦带上，每户分一格。",
                            "A bronze hound guards the old ledger. Bring cinnabar and buckwheat. Mark out one plot per household on a brocade belt.",
                            "正月最后一天，种子满了三缸。孩子们把借谷帖翻过来，画上了下一季的田。",
                            "By the end of the first month, three jars were full. The children drew next season’s fields on the back of the loan slip."))));
}
