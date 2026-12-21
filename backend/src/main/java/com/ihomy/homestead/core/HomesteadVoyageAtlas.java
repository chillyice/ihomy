package com.ihomy.homestead.core;

import java.util.List;
import java.util.Map;

final class HomesteadVoyageAtlas {
    private HomesteadVoyageAtlas() {}

    record Copy(String zh, String en) {}
    record Scene(Copy title, Copy text, Copy steady, Copy daring, Copy aided, String supply) {}
    record Page(String code, Copy title, Copy text) {}
    record Route(String code, Copy name, Copy description, int required, int capacity, String item,
                 Map<String, Long> cost, Map<String, Long> reward, Scene departure, List<Scene> forks,
                 List<Scene> downstream, List<Page> pages) {
        int steps() {
            return downstream.size() + 2;
        }

        Scene scene(int step, int fork) {
            return switch (step) {
                case 1 -> departure;
                case 2 -> forks.get(fork);
                default -> downstream.get(step - 3);
            };
        }
    }

    static final List<Route> ROUTES = List.of(reeds(),
            crossing("LOOM", "染溪寻梭", "The Lost Shuttle", 2, 8, "RANCH", 1,
                    "蓝布挂满树梢，织娘的梭子却随水漂走了。", "Indigo cloth hangs from every tree. The weaver lost her shuttle upstream.",
                    "染坊", "Dyehouse", "木梭", "shuttle", "布上的水纹织成了下一程的峡谷图。", "Watermarks on the cloth chart the gorge ahead."),
            kiln(),
            crossing("HERON", "鹭洲送药", "Heron Island", 7, 11, "FORAGE", 4,
                    "白鹭衔走了药包，岛上还有人在等药。", "A heron carried off the medicine. A patient on the island is waiting.",
                    "药庐", "Infirmary", "药包", "medicine pouch", "病人醒来，画出通往外海的星图。", "The patient wakes and sketches a chart of the outer sea."),
            stars(),
            crossing("BELL", "沉钟归港", "The Sunken Bell", 16, 16, "FISHING", 7,
                    "雾封归港的水道，老船工说沉在海外的铜钟能为百船指路。", "Fog seals the harbour. The old pilot wants the sunken bell to guide the fleet home.",
                    "灯塔", "Lighthouse", "铜钟", "bell", "钟响三声，六家铺子的灯一盏接一盏亮了。", "Three peals bring all six shops to life."));

    private static Route crossing(String code, String zh, String en, int need, int capacity, String family, int tier,
                                  String story, String storyEn, String port, String portEn, String relic, String relicEn,
                                  String ending, String endingEn) {
        String supply = "P2_" + family + "_T" + tier + "_FIELD_ITEM";
        var safe = new Copy("沿岸慢行", "Hug the shore");
        var risk = new Copy("抢过急弯", "Shoot the rapids");
        var help = new Copy("备物请船工引路", "Provision a pilot");
        var forks = List.of(new Copy("浅滩苇痕", "Reed tracks"), new Copy("回流深潭", "Whirlpool"), new Copy("渡夫旧舍", "Pilot’s hut"));
        var clues = List.of(new Copy("芦叶倒向水底，篙尖碰到了什么。", "Bent reeds lead down to something solid."),
                new Copy("漩涡里闪过一道亮光，船正在打转。", "A glint in the eddy. The boat starts to spin."),
                new Copy("老船工指着屋后的旧网，网里缠着东西。", "The pilot points to a tangle in his old nets."));
        var find = List.of(new Copy("下篙探取", "Probe with a pole"), new Copy("潜水打捞", "Dive for it"), new Copy("借网合捞", "Haul together"));
        var legs = new java.util.ArrayList<Scene>();
        var pages = new java.util.ArrayList<Page>();
        for (int i = 0; i < forks.size(); i++) {
            legs.add(new Scene(forks.get(i), clues.get(i), find.get(0), find.get(1), find.get(2), supply));
            pages.add(new Page(code + "_" + i, new Copy(zh + " · " + forks.get(i).zh(), en + " · " + forks.get(i).en()),
                    new Copy(find.get(i).zh() + "，终于找回了" + relic + "。" + ending, "Recovered the " + relicEn + ". " + endingEn)));
        }
        var downstream = new java.util.ArrayList<Scene>();
        if (tier >= 4) downstream.add(new Scene(new Copy("断缆", "Snapped line"),
                new Copy("拖缆断了，水势把船推向暗礁。", "A line snaps. The boat drifts toward a reef."),
                new Copy("抛锚重结", "Anchor and retie"), new Copy("借风脱险", "Ride a gust"), new Copy("换上新缆", "Rig a spare line"), supply));
        if (tier >= 7) downstream.add(new Scene(new Copy("雾中辨声", "Blind passage"),
                new Copy("钟声从两面石壁传来，哪边才是港口？", "The cliffs echo on both sides. Where is the harbour?"),
                new Copy("等雾散", "Wait for dawn"), new Copy("循低音驶入", "Follow the lower note"), help, supply));
        downstream.add(new Scene(new Copy(port, portEn), new Copy("岸上有人招手，如何把" + relic + "送上岸？",
                "Someone waves. How will you land the " + relicEn + "?"),
                new Copy("靠岸交还", "Hand it over"), new Copy("飞索送抵", "Use a flying line"), new Copy("搭浮桥相送", "Build a pontoon"), supply));
        return new Route(code, new Copy(zh, en), new Copy(story, storyEn), need, capacity,
                "P2_" + family + "_T" + tier + "_WORK_ITEM", Map.of(supply, 8L * tier * tier),
                Map.of("P2_DRINK_T" + tier + "_2", (long) tier + 1),
                new Scene(new Copy(zh, en), new Copy(story, storyEn), safe, risk, help, supply), legs, downstream, pages);
    }

    private static Route reeds() {
        return new Route("REEDS", new Copy("芦湾拾灯", "Lanterns in the Reeds"),
                new Copy("上游放了百盏河灯，只回来九十九盏。帮掌灯人找找最后那一点光。",
                        "A hundred lanterns went upstream. Only ninety-nine returned. Find the last light."),
                1, 7, "P2_WOOD_T1_WORK_ITEM", Map.of("SMALL_TIMBER", 4L), Map.of("P2_DRINK_T1_2", 2L),
                new Scene(new Copy("两道浮光", "Two trails of light"),
                        new Copy("一串烛泪漂向芦丛。远处有尾红鲤，背上也驮着一团光。桥头的孩子拼命招手。",
                                "Wax beads drift into the reeds. A carp carries a glow on its back. A child waves from the bridge."),
                        new Copy("跟着烛泪划", "Follow the wax"),
                        new Copy("追上红鲤", "Race the carp"),
                        new Copy("分块饼给带路的孩子", "Share a cake with the young guide"), "P2_FOOD_T1_1"),
                List.of(
                        new Scene(new Copy("芦花巢", "A nest of down"),
                                new Copy("水鸟衔着一截红线，线头挂在低垂的芦秆上。水面下还有字。",
                                        "A coot tugs a red cord caught in a reed. There is writing beneath the water."),
                                new Copy("等鸟离巢", "Wait for the bird to leave"),
                                new Copy("探身捞线", "Reach over for the cord"),
                                new Copy("结绳托起芦秆", "Lift the reed with a sling"), "P2_RANCH_T1_CARE_ITEM"),
                        new Scene(new Copy("柳根水道", "Willow narrows"),
                                new Copy("鲤鱼一甩尾，光碎成十几片。水下有枚刻着灯号的铜片。",
                                        "The carp scatters its glow into a dozen pieces. A brass lantern tag lies below."),
                                new Copy("用桨拨向浅处", "Nudge it into the shallows"),
                                new Copy("钻过柳根", "Slip under the roots"),
                                new Copy("用护石袋压住渔网", "Weight a net with stones"), "P2_STONE_T1_FIELD_ITEM"),
                        new Scene(new Copy("倒着走的桥", "The backward bridge"),
                                new Copy("孩子说低头就能看见第二座桥。倒影里的桥墩上果真有个小门。",
                                        "The child points down. There is a little gate in the reflected bridge."),
                                new Copy("敲三下桥柱", "Tap the pier three times"),
                                new Copy("撑船贴近水门", "Pole close to the gate"),
                                new Copy("点炉照桥洞", "Light a stove under the arch"), "P2_WOOD_T1_FIELD_ITEM")),
                List.of(new Scene(new Copy("第一百盏", "The hundredth lantern"),
                        new Copy("最后一盏卡在水闸上，一行小字写着「给夜渡的人」。灯油快尽了。",
                                "The missing lantern hangs on a sluice. Its wick is nearly out. The tag reads ‘For the night ferry’."),
                        new Copy("挂上渡亭檐角", "Hang it from the ferry shelter"),
                        new Copy("趁开闸放灯", "Launch it as the sluice opens"),
                        new Copy("添油送到对岸", "Refill it for the far bank"), "P2_FARM_T1_CARE_ITEM")),
                List.of(
                        new Page("EAVES", new Copy("檐下人", "Under the eaves"),
                                new Copy("天亮时，亭下多了一双沾泥的小鞋。灯罩上有人添了一个歪歪扭扭的「谢」字。",
                                        "At dawn a pair of muddy little shoes rested in the shelter. Someone had scrawled ‘thanks’ on the shade.")),
                        new Page("TAIL", new Copy("鲤尾印", "A carp's mark"),
                                new Copy("闸开的一瞬，红鲤托着灯游过急流。每年这一天，它都要送一趟夜渡。",
                                        "As the gates opened, the carp bore the light across the rapids. It makes this crossing once a year.")),
                        new Page("WICKS", new Copy("两岸灯芯", "Two wicks"),
                                new Copy("对岸的掌灯人分了一半灯芯。此后雾再大，两座渡亭也总能认出彼此。",
                                        "The keeper split the wick in two. Even in deep fog the shelters could now find each other."))));
    }

    private static Route kiln() {
        return new Route("KILN", new Copy("回声窑峡", "Echo Kiln Gorge"),
                new Copy("歇火三十年的老窑忽然传出碗碟声。循声入峡，给失散的瓷片找个归处。",
                        "A kiln cold for thirty years rings with the sound of crockery. Trace the missing pieces."),
                4, 10, "P2_STONE_T4_WORK_ITEM", Map.of("P2_STONE_T4_FIELD_ITEM", 64L), Map.of("P2_DRINK_T4_2", 3L),
                new Scene(new Copy("三声开窑", "Three kiln bells"),
                        new Copy("左岸传来敲碗声，右边石隙传来回音。岸上守窑的老人正收拾空饭盒。",
                                "A bowl chimes on the left. The cliffs answer on the right. An old kiln tender packs an empty lunch box."),
                        new Copy("寻左岸的敲碗声", "Follow the chime"),
                        new Copy("逆流追逐回声", "Chase the echo upstream"),
                        new Copy("请守窑人吃顿便饭", "Share lunch with the tender"), "P2_FOOD_T4_1"),
                List.of(
                        new Scene(new Copy("会唱歌的浅滩", "The singing shoal"),
                                new Copy("碎瓷埋在细沙里，一退潮便叮当作响。半只青碗露出了底款。",
                                        "Porcelain rings in the ebbing sand. Half a blue bowl shows a maker's mark."),
                                new Copy("等潮退尽", "Wait for low tide"),
                                new Copy("踏浪拾碗", "Step into the breakers"),
                                new Copy("用修具索编一面筛", "Weave a sieve from cord"), "P2_FORAGE_T4_CARE_ITEM"),
                        new Scene(new Copy("夹船石", "The pinch"),
                                new Copy("一线天里有只破窑车，车轮每转一圈，峡谷就响一下。",
                                        "A broken kiln cart sits in a crack of sky. Each turn of its wheel makes the gorge ring."),
                                new Copy("听准间隔绕行", "Time a passage around it"),
                                new Copy("趁轮停钻过", "Dash beneath the wheel"),
                                new Copy("楔住车轮", "Brace the wheel"), "P2_WOOD_T4_CARE_ITEM"),
                        new Scene(new Copy("窑后小灶", "The tender's kitchen"),
                                new Copy("老人把碗底翻过来。那枚小小的鱼纹，和崖壁上的刻痕一模一样。",
                                        "The tender flips a bowl over. Its little fish mark matches the carving on the cliff."),
                                new Copy("照样描下鱼纹", "Trace the mark"),
                                new Copy("爬上崖壁比对", "Climb up to compare them"),
                                new Copy("点炊火照出暗纹", "Reveal the pattern by firelight"), "P2_WOOD_T4_FIELD_ITEM")),
                List.of(
                        new Scene(new Copy("沉在水里的饭桌", "The submerged table"),
                                new Copy("一张石桌上摆着七只缺口的碗。水流经过时，缺口各唱一个音。",
                                        "Seven chipped bowls rest on a stone table. Each gap whistles a different note."),
                                new Copy("按音高记下次序", "Write down the notes"),
                                new Copy("下潜转动石桌", "Dive to turn the table"),
                                new Copy("用青梅麦酿试音", "Tune them with plum brew"), "P2_DRINK_T4_1"),
                        new Scene(new Copy("缺席的一只碗", "An empty place"),
                                new Copy("拼好的青碗恰好补全第八个位置。洞口石门开了，露出一条回家的路。",
                                        "The mended bowl fits the eighth setting. A stone gate opens onto the way home."),
                                new Copy("让青碗留在桌上", "Leave the bowl in place"),
                                new Copy("敲响第八个音", "Strike the eighth note"),
                                new Copy("为青碗缝个护套", "Stitch a padded bowl case"), "P2_RANCH_T4_CARE_ITEM")),
                List.of(
                        new Page("TABLE", new Copy("开饭了", "Supper is ready"),
                                new Copy("水退后，石桌边浮现八双脚印。最后一个离席的人，把每一只碗都倒扣得整整齐齐。",
                                        "Eight sets of prints emerged at low tide. The last to leave had turned all the bowls neatly upside down.")),
                        new Page("ECHO", new Copy("第八个音", "The eighth note"),
                                new Copy("远处的窑工听见那声响，放下了肩上的担子。那是三十年前收工的号子。",
                                        "Far away, a potter set down his load. He knew the signal that ended every shift thirty years ago.")),
                        new Page("FISH", new Copy("游鱼归窑", "A fish returns"),
                                new Copy("守窑人接过青碗，笑说鱼总算游回来了。原来那是他头一天学艺时刻的款。",
                                        "The tender smiled. His fish had swum home at last. It was the first mark he had carved as an apprentice."))));
    }

    private static Route stars() {
        return new Route("STARS", new Copy("星潮外海", "Sea of Falling Stars"),
                new Copy("海上多出一颗逆行的星。带上远行观测录，找出它每夜偏离航线的缘由。",
                        "A new star moves against the tide. Take a travel log and follow its nightly detour."),
                10, 13, "P2_FORAGE_T7_WORK_ITEM", Map.of("P2_WOOD_T7_CARE_ITEM", 192L, "STAR_TRAVEL_LOG", 1L),
                Map.of("P2_STONE_T7_FIELD_ITEM", 4L),
                new Scene(new Copy("逆星", "The wandering star"),
                        new Copy("观测录上的航线通往灯塔。那颗星却朝海沟沉下去，身后跟着一条小船。",
                                "The log points toward a beacon. The star sinks into a trench, followed by a skiff."),
                        new Copy("照观测录行船", "Follow the log"),
                        new Copy("追星下海沟", "Run for the trench"),
                        new Copy("带着鳗脯去问路", "Offer smoked eel to the skiff"), "P2_FOOD_T7_1"),
                List.of(
                        new Scene(new Copy("熄灭的灯塔", "The dark beacon"),
                                new Copy("塔顶的镜片缺了一块。有人用盐在地上写了一个日期，正是今晚。",
                                        "The beacon mirror has a gap. Someone has written tonight's date in salt."),
                                new Copy("顺着盐迹走", "Follow the salt"),
                                new Copy("攀上风中的镜架", "Scale the swaying mirror frame"),
                                new Copy("磨亮镜边", "Polish the mirror rim"), "P2_STONE_T7_CARE_ITEM"),
                        new Scene(new Copy("发光的鲸路", "The whale road"),
                                new Copy("海沟下方亮起一排细灯。巨鲸游过时，灯光随它的呼吸一明一暗。",
                                        "A line of lights appears below. They pulse in time with a passing whale's breath."),
                                new Copy("数鲸的呼吸", "Count its breaths"),
                                new Copy("乘鲸尾的浪", "Ride the wake"),
                                new Copy("系索放下探灯", "Lower a lamp on a line"), "P2_RANCH_T7_CARE_ITEM"),
                        new Scene(new Copy("无桨人的海图", "The chart of the oarless sailor"),
                                new Copy("小船的主人摊开油布。那上面画的是鲸群迁徙的路，终点就在脚下。",
                                        "The sailor unfolds an oilskin chart. A whale migration route ends beneath the boat."),
                                new Copy("记下鲸群的来路", "Trace their journey"),
                                new Copy("让两船并行借浪", "Ride the swell side by side"),
                                new Copy("用护具油补好海图", "Seal the chart with oil"), "P2_FISHING_T7_CARE_ITEM")),
                List.of(
                        new Scene(new Copy("一盏会呼吸的星", "A breathing star"),
                                new Copy("一头幼鲸浮上来。它背上挂着半块镜片，正把星光一下一下抛向天空。",
                                        "A calf surfaces. A shard of mirror on its back sends starshine up into the sky."),
                                new Copy("让船静静漂着", "Let the boat drift"),
                                new Copy("纵身跃上鲸背", "Leap onto the calf's back"),
                                new Copy("抹上护创膏取镜", "Use salve to ease the shard free"), "P2_FISHING_T7_FIELD_ITEM"),
                        new Scene(new Copy("两重天", "Twin skies"),
                                new Copy("海面平得像镜子。幼鲸在两片星空里打转，听不到母鲸的呼唤。",
                                        "A mirror-smooth sea doubles the sky. The calf turns in circles, unable to hear its mother."),
                                new Copy("轻击船舷引路", "Tap a rhythm on the hull"),
                                new Copy("扬帆破开镜海", "Cut a wake through the reflection"),
                                new Copy("升起一盏船灯", "Raise a ship's lantern"), "P2_WOOD_T7_FIELD_ITEM"),
                        new Scene(new Copy("鲸群归航", "The pod returns"),
                                new Copy("母鲸终于游来。临别时，一道水柱把旧镜片送回甲板，碎光落了满船。",
                                        "The mother arrives. A farewell spout returns the mirror shard in a shower of light."),
                                new Copy("把镜片送还灯塔", "Return the shard to the beacon"),
                                new Copy("追上鲸群送最后一程", "Chase the pod to open water"),
                                new Copy("以岩香熟酿映星制图", "Chart the stars in a cup of brew"), "P2_DRINK_T7_1")),
                List.of(
                        new Page("BEACON", new Copy("一灯向海", "A light to sea"),
                                new Copy("镜片归位后，塔顶的光分成两束。一束平照船帆，一束俯向鲸群的来路。",
                                        "The mended mirror casts two beams. One sweeps the sails, the other points down the whale road.")),
                        new Page("WHALE", new Copy("水下星座", "A constellation below"),
                                new Copy("鲸群依次潜下，背上的磷光连成新星座。小鲸在最末一颗，还回头望了两次。",
                                        "One by one the whales dived, a constellation of living light. The smallest star looked back twice.")),
                        new Page("CHART", new Copy("杯底航图", "A chart in a cup"),
                                new Copy("熟酿干后，杯底留下细密的盐线。沿线往北，竟能找到一条风浪碰不到的小航道。",
                                        "When the brew dried, tiny salt lines remained. North along those lines lies a passage beyond the reach of storms."))));
    }
}
