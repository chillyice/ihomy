package com.ihomy.homestead.core;

import java.util.List;
import java.util.Map;

final class HomesteadVoyageAtlas {
    private HomesteadVoyageAtlas() {}

    record Copy(String zh, String en) {}
    record Page(String code, Copy title, Copy text) {}
    record Route(String code, Copy name, Copy description, int required, int capacity, String item,
                 Map<String, Long> cost, Map<String, Long> reward, List<Page> pages) {}

    static final List<Route> ROUTES = List.of(reeds(),
            crossing("LOOM", "染溪寻梭", "The Lost Shuttle", 2, 8, "RANCH", 1,
                    "蓝布挂满树梢，织娘的梭子却随水漂走了。", "Indigo cloth hangs from every tree. The weaver lost her shuttle upstream.",
                    "木梭", "shuttle", "布上的水纹织成了下一程的峡谷图。", "Watermarks on the cloth chart the gorge ahead."),
            kiln(),
            crossing("HERON", "鹭洲送药", "Heron Island", 7, 11, "FORAGE", 4,
                    "白鹭衔走了药包，岛上还有人在等药。", "A heron carried off the medicine. A patient on the island is waiting.",
                    "药包", "medicine pouch", "病人醒来，画出通往外海的星图。", "The patient wakes and sketches a chart of the outer sea."),
            stars(),
            crossing("BELL", "沉钟归港", "The Sunken Bell", 16, 16, "FISHING", 7,
                    "雾封归港的水道，老船工说沉在海外的铜钟能为百船指路。", "Fog seals the harbour. The old pilot wants the sunken bell to guide the fleet home.",
                    "铜钟", "bell", "钟响三声，六家铺子的灯一盏接一盏亮了。", "Three peals bring all six shops to life."));

    private static Route crossing(String code, String zh, String en, int need, int capacity, String family, int tier,
                                  String story, String storyEn, String relic, String relicEn,
                                  String ending, String endingEn) {
        String supply = "P2_" + family + "_T" + tier + "_FIELD_ITEM";
        var forks = List.of(new Copy("浅滩苇痕", "Reed tracks"), new Copy("回流深潭", "Whirlpool"), new Copy("渡夫旧舍", "Pilot’s hut"));
        var find = List.of(new Copy("下篙探取", "Probe with a pole"), new Copy("潜水打捞", "Dive for it"), new Copy("借网合捞", "Haul together"));
        var pages = new java.util.ArrayList<Page>();
        for (int i = 0; i < forks.size(); i++) {
            pages.add(new Page(code + "_" + i, new Copy(zh + " · " + forks.get(i).zh(), en + " · " + forks.get(i).en()),
                    new Copy(find.get(i).zh() + "，终于找回了" + relic + "。" + ending, "Recovered the " + relicEn + ". " + endingEn)));
        }
        return new Route(code, new Copy(zh, en), new Copy(story, storyEn), need, capacity,
                "P2_" + family + "_T" + tier + "_WORK_ITEM", Map.of(supply, 8L * tier * tier),
                Map.of("P2_DRINK_T" + tier + "_2", (long) tier + 1),
                pages);
    }

    private static Route reeds() {
        return new Route("REEDS", new Copy("芦湾拾灯", "Lanterns in the Reeds"),
                new Copy("上游放了百盏河灯，只回来九十九盏。帮掌灯人找找最后那一点光。",
                        "A hundred lanterns went upstream. Only ninety-nine returned. Find the last light."),
                1, 7, "P2_WOOD_T1_WORK_ITEM", Map.of("SMALL_TIMBER", 4L), Map.of("P2_DRINK_T1_2", 2L),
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
