package com.ihomy.homestead.core;

import com.ihomy.homestead.core.HomesteadRiver.Change;
import com.ihomy.homestead.core.HomesteadRiver.Context;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class HomesteadRiverside {
    public record Stage(int level, String name, String nameEn, String request, String requestEn,
                        String reply, String replyEn, Map<String, Long> cost, Map<String, Long> reward) {
        public Stage {
            // 加工品无法出售，按三份原料折算。补贴按用量的平方根增长，避免高期工程挤掉货船兑换。
            long units = cost.entrySet().stream().mapToLong(entry ->
                    entry.getValue() * (entry.getKey().startsWith("P2_") ? 3 : 1)).sum();
            var gifts = new LinkedHashMap<>(reward);
            gifts.merge("REPAIR_STONE", (long) Math.sqrt(units / 48), Math::addExact);
            reward = Map.copyOf(gifts);
            // 首次开渡仍可用入门采集完成，扩建按阶段加量，补贴沿用原基数。
            int batches = switch (level) {
                case 1 -> 1;
                case 2 -> 5;
                case 3 -> 10;
                default -> 20;
            };
            var required = new LinkedHashMap<>(cost);
            required.replaceAll((item, qty) -> Math.multiplyExact(qty, batches));
            cost = Map.copyOf(required);
        }
    }

    public record Place(String skill, String name, String nameEn, String resident, String residentEn,
                        List<Stage> stages) {}

    public record PlaceView(String skill, String name, String nameEn, String resident, String residentEn,
                            int level, List<Stage> stages) {}

    public record Fair(boolean claimed, Map<String, Long> reward, String message, String messageEn) {}

    private static final String FAIR_KEY = "QUAY_FAIR";
    private static final List<Place> PLACES = List.of(boatyard(), stoneworks(), sailLoft(), lanterns(), jetty(), teahouse());

    private HomesteadRiverside() {}

    public static List<Place> places() {
        return PLACES;
    }

    private static int level(Context ctx, Place place) {
        return Math.clamp(ctx.value("QUAY_" + place.skill()), 0, place.stages().size());
    }

    public static Map<String, Object> view(Context ctx) {
        var rows = PLACES.stream().map(place -> new PlaceView(place.skill(), place.name(), place.nameEn(),
                place.resident(), place.residentEn(), level(ctx, place), place.stages())).toList();
        return Map.of("total", rows.stream().mapToInt(PlaceView::level).sum(), "places", rows, "fair", fair(ctx));
    }

    public static Change act(Context ctx, String action, String target, int quantity) {
        if (FAIR_KEY.equals(action)) {
            if (!"SIX_LIGHTS".equals(target) || quantity != 1) throw new IllegalArgumentException("开市请帖有误");
            Fair fair = fair(ctx);
            if (fair.claimed()) throw new IllegalArgumentException("已收下六灯开市的谢礼");
            if (PLACES.stream().anyMatch(place -> level(ctx, place) != place.stages().size())) {
                throw new IllegalArgumentException("请先建好河街六处铺面");
            }
            ctx.progress().put(FAIR_KEY, 1);
            return new Change(Map.of(), fair.reward(), fair.message(), fair.messageEn());
        }
        if (!"QUAY_RESTORE".equals(action)) throw new IllegalArgumentException("未知的河街事务");
        Place place = PLACES.stream().filter(row -> row.skill().equals(target)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("河街没有这间铺子"));
        int current = level(ctx, place);
        if (current == 1 && "WOOD".equals(target) && ctx.value("VOY_FINISHED_REEDS") == 0)
            throw new IllegalArgumentException("先走完芦湾拾灯，带回开埠的消息");
        if (current == 0) {
            Place next = PLACES.stream().filter(row -> level(ctx, row) == 0).findFirst().orElseThrow();
            if (next != place) throw new IllegalArgumentException("请先建好" + next.name());
            if (!"WOOD".equals(target) && ctx.value("VOY_FINISHED_REEDS") == 0)
                throw new IllegalArgumentException("先走完芦湾拾灯，带回开埠的消息");
        }
        if (current == place.stages().size() || quantity != current + 1) {
            throw new IllegalArgumentException("建设进度已变，请查看下一道工序");
        }
        Stage stage = place.stages().get(current);
        if (stage.cost().entrySet().stream().anyMatch(entry -> ctx.count(entry.getKey()) < entry.getValue())) {
            throw new IllegalArgumentException("建设所需的物资还没备齐");
        }
        ctx.progress().put("QUAY_" + place.skill(), stage.level());
        return new Change(stage.cost(), stage.reward(), stage.reply(), stage.replyEn());
    }

    private static Fair fair(Context ctx) {
        return new Fair(ctx.value(FAIR_KEY) > 0,
                Map.of("REPAIR_STONE", 24L, "STAR_TRAVEL_LOG", 6L, "P2_FOOD_T9_1", 6L, "P2_DRINK_T9_2", 6L),
                "船坞挑起头一盏灯，石狮脚下亮起第二盏。帆、纸、鱼、茶四盏沿街亮起。禾娘把第七只碗递给你。今夜，轮到我们请你。",
                "The boatyard lights the first lamp and the stone lion guards the second. Four more for sail, paper, fish and tea. Madam He hands you a seventh bowl. Tonight we treat you.");
    }

    private static Map<String, Long> launchGift(String skill) {
        return Map.of("SMALL_TIMBER", 4L, "P2_" + skill + "_T1_FIELD_ITEM", 1L);
    }

    private static Place boatyard() {
        return new Place("WOOD", "乌篷船坞", "Black Awning Boatyard", "阿桐", "A-Tong", List.of(
                new Stage(1, "垫平船台", "Level the slipway",
                        "这片浅滩正好下船。咱们用原木垫起船台，再拿松枝当滚杠，把第一条船送下水。",
                        "The shallows are just right. Lay logs for a slipway and roll our first boat down on pine branches.",
                        "船浮起来了！我把剩下的原木绑上船头，头一趟就陪你去。",
                        "She floats! I'll lash the spare logs to the bow and come along on your first trip.",
                        Map.of("SMALL_TIMBER", 72L, "PINE_TWIG", 24L), launchGift("WOOD")),
                new Stage(2, "补漏听声", "Listen for leaks",
                        "船底有只小耗子，水滴一响它就叫。带几包木楔，再给守夜的人烙点饼。",
                        "The mouse below squeaks at every drip. Bring wedges and a few cakes for the night watch.",
                        "一夜没听见动静。早上倒见它抱着半块饼，睡在我的鞋里。",
                        "Silence all night. Come dawn the mouse was asleep in my shoe, clutching half a cake.",
                        Map.of("P2_WOOD_T1_CARE_ITEM", 48L, "P2_FOOD_T1_1", 24L),
                        Map.of("WOOD_RESIN_INCENSE", 2L)),
                new Stage(3, "香樟货格", "Camphor lockers",
                        "有客商托运一箱旧书。得用香樟木隔个干舱，再拿苎麻裹住书角。",
                        "A merchant has a crate of old books. We need a dry camphor locker and ramie to wrap the corners.",
                        "书里夹着本造船笔记，正是我爹那手歪歪扭扭的字。客商让我留着。",
                        "A shipwright's notebook fell out. Dad's crooked handwriting! The merchant let me keep it.",
                        Map.of("CAMPHOR_WOOD", 240L, "RAMIE", 60L, "P2_WOOD_T4_WORK_ITEM", 72L),
                        Map.of("CRAFT_LUBAN_SEAL", 4L, "REPAIR_STONE", 6L)),
                new Stage(4, "万家摆渡", "A ferry for everyone",
                        "最后一页画了六条渡船，每条船头都有盏灯。木楔得按船队的份量备。",
                        "The last page shows six ferries, a lamp on each bow. We'll need wedges for a whole fleet.",
                        "我在船灯下添了行小字。头班渡船，接送两岸上学的孩子。",
                        "I hung a note under the bow lamp. The first ferry takes children from both banks to school.",
                        Map.of("P2_WOOD_T7_CARE_ITEM", 3072L, "BOXWOOD", 384L, "P2_RANCH_T7_CARE_ITEM", 96L),
                        Map.of("WOOD_RARE_PRIMER", 2L, "P2_WOOD_T7_FIELD_ITEM", 24L))));
    }

    private static Place stoneworks() {
        return new Place("STONE", "听潮石作", "Tidewater Stoneworks", "石伯", "Uncle Shi", List.of(
                new Stage(1, "凿石系舟", "A mooring stone",
                        "阿桐带回消息，芦湾的船也想来靠岸。拿卵石铺个平地，打把铁凿，咱们开张吧。",
                        "A-Tong says the boatmen from Reed Bay want a berth. Pave a yard with pebbles and forge a chisel from iron. We have our first order!",
                        "第一根缆绳系上了！下回出船捎上我，我去听听哪段水下藏着好石头。",
                        "Our first mooring line! Take me along next time. I can hear where good stone lies below the water.",
                        Map.of("PEBBLE", 48L, "IRON_ORE", 24L), launchGift("STONE")),
                new Stage(2, "砥石成磬", "A stone chime",
                        "客船靠岸时听不见招呼。拿天然砥石来，咱们磨一片会唱歌的石头。野莓饮就摆在案头。",
                        "Our calls get lost on the water. Bring natural whetstones to tune a stone chime, and a berry drink for the bench.",
                        "叮，叮。云姨隔着河应了一声。她说以后听见这声，就知道新布到了。",
                        "Two clear notes. Aunt Yun called back from across the river. Now she knows when her cloth comes in.",
                        Map.of("P2_STONE_T1_CARE_ITEM", 48L, "P2_DRINK_T1_1", 24L),
                        Map.of("STONE_SALT_CHARM", 2L)),
                new Stage(3, "刻水位尺", "Cut a tide gauge",
                        "满载的货船吃水深。拿玉砂磨平青砂石，刻把水尺，立在咱们铺子前。",
                        "Freight boats sit low. Polish bluestone with jade grit and carve a depth gauge for the landing.",
                        "第一条货船照着刻度靠了岸。船家说，往后不用再拿长篙一点点试了。",
                        "The first trader docked by the marks. No more feeling for the bottom with a pole!",
                        Map.of("BLUESTONE", 240L, "M2_STONE_T4_C", 96L, "P2_STONE_T4_WORK_ITEM", 72L),
                        Map.of("SMITH_EDGE_OIL", 4L, "REPAIR_STONE", 6L)),
                new Stage(4, "石狮望渡", "The watchful lion",
                        "给渡口雕一头守夜的石狮吧。选两块黑纹玉做眼睛，叫它望着来船的方向。",
                        "Let us carve a guardian lion for the landing. Pick two pieces of dark jade for eyes that look out for the boats.",
                        "小满给狮子挂了盏灯。入夜后，船家远远就能看见它那双亮眼睛。",
                        "Xiaoman hung a lantern on the lion. After dusk the boatmen can see its bright eyes from far away.",
                        Map.of("P2_STONE_T7_FIELD_ITEM", 1536L, "M2_STONE_T7_D", 288L, "P2_WOOD_T7_CARE_ITEM", 192L),
                        Map.of("STONE_RARE_PRIMER", 2L, "P2_STONE_T7_CARE_ITEM", 24L))));
    }

    private static Place sailLoft() {
        return new Place("RANCH", "暖帆坊", "Warm Sail Loft", "云姨", "Aunt Yun", List.of(
                new Stage(1, "穿起旧梭", "Thread the shuttle",
                        "这老织机脾气大，先喂点乳脂，再穿兔绒。你扶着，我来踩。",
                        "This loom is fussy. Grease it with cream and thread it with rabbit down. Steady it while I tread.",
                        "咔哒，咔哒！我把针线装好了，上船有破有漏都能补。",
                        "Clickety-clack! My sewing kit's packed. I can mend a torn sail on board.",
                        Map.of("M2_RANCH_T1_E", 48L, "M2_RANCH_T1_G", 24L), launchGift("RANCH")),
                new Stage(2, "百家补丁", "A patch from each house",
                        "街坊各送了一块旧布。备好补缀绳和热饼，咱们围一桌，把它们拼成帆。",
                        "Each household sent a scrap. Bring mending cord and hot cakes. We'll piece a sail around one table.",
                        "瞧这块蓝花的。你小时候的围嘴！让它去见见大江吧。",
                        "That blue flower was on your baby bib! Time it saw the wide river.",
                        Map.of("P2_RANCH_T1_CARE_ITEM", 48L, "P2_FOOD_T1_2", 24L),
                        Map.of("RANCH_GRASS_SMOKE", 2L)),
                new Stage(3, "迎风短褂", "Jackets for the crossing",
                        "头一批跑船的要过风口。驯鹿绒作里，苎麻作面，领口留宽些。",
                        "The first crews are bound for the windy pass. Reindeer down inside, ramie outside. Leave room at the neck.",
                        "袖里都缝了家书袋。听说有个小伙儿头一封就写了八页。",
                        "Every sleeve has a pocket for letters home. One lad filled eight pages on his first night.",
                        Map.of("M2_RANCH_T4_E", 192L, "RAMIE", 120L, "P2_RANCH_T4_WORK_ITEM", 72L),
                        Map.of("SEWING_GOLD_NEEDLE", 4L, "REPAIR_STONE", 6L)),
                new Stage(4, "灯下认帆", "The homeward sail",
                        "给每条船都备上护腰。还要春鹿绒，我想把六户人家的灯绣在帆上。",
                        "Pack warm wraps for every boat. With spring deer down I'll embroider six household lamps on our sail.",
                        "风把帆撑开了。远看，整条河街都跟着船出门啦。",
                        "The wind has filled it! From the bank it looks like the whole street is sailing away.",
                        Map.of("P2_RANCH_T7_FIELD_ITEM", 1536L, "M2_RANCH_T7_E", 384L, "P2_FORAGE_T7_CARE_ITEM", 96L),
                        Map.of("RANCH_RARE_PRIMER", 2L, "P2_RANCH_T7_CARE_ITEM", 24L))));
    }

    private static Place lanterns() {
        return new Place("FORAGE", "纸灯铺", "Paper Lantern Shop", "小满", "Xiaoman", List.of(
                new Stage(1, "薄荷灯芯", "A mint wick",
                        "灯芯受潮了，借我些亚麻和薄荷。点起来有香气，闭上眼也能找到这儿。",
                        "My wicks got damp. Lend me flax and wild mint. With that scent I could find the shop blindfolded.",
                        "闻到了吗？我给船头也留了一盏。下回去芦湾，带上我找路！",
                        "Smell it? I saved a lamp for the bow. Let me guide you through the reeds!",
                        Map.of("FLAX", 48L, "M2_FORAGE_T1_H", 24L), launchGift("FORAGE")),
                new Stage(2, "野莓印章", "Berry stamp",
                        "我想用野莓汁印一枚月亮。劳你牵条藤索，让灯纸能晾到屋檐下。",
                        "I want to stamp a moon in berry juice. Help me hang a fibre line to dry the paper under the eaves.",
                        "月亮晕开，倒像只兔子。小孩们都要这种，我只好照着错的再印一遍。",
                        "The moon ran and turned into a rabbit. Now every child wants one. I'll have to repeat my mistake!",
                        Map.of("P2_FORAGE_T1_CARE_ITEM", 48L, "P2_DRINK_T1_1", 24L),
                        Map.of("FORAGE_HERB_SACHET", 2L)),
                new Stage(3, "水上星图", "Stars on the water",
                        "把山野观测录借我抄几页，再用香蒲穗描星。迷路的船抬头低头都能认路。",
                        "Lend me a few Wilds logs and cattail heads to paint the stars. A lost crew can look up or down for directions.",
                        "倒影里左和右反了！我把河图翻面贴上，这回船家直夸我聪明。",
                        "The reflections ran backwards! I flipped the paper and the skippers called me a genius.",
                        Map.of("STAR_WILD_LOG", 18L, "M2_FORAGE_T4_H", 144L, "P2_FORAGE_T4_WORK_ITEM", 72L),
                        Map.of("STAR_CRAFT_LOG", 4L, "REPAIR_STONE", 6L)),
                new Stage(4, "万灯归岸", "Lanterns come ashore",
                        "今年放灯，咱们在每盏灯底都系根丝线。等大伙许完愿，还能把灯收回来。",
                        "This year let's tether every lamp with silk. Once the wishes are made we can reel them all back in.",
                        "数了两遍，一盏都没少。你那盏我挂在铺门口，什么时候路过都能看见。",
                        "I counted twice. Every lamp came home. Yours will hang by the door whenever you pass.",
                        Map.of("P2_FORAGE_T7_CARE_ITEM", 1536L, "M2_FORAGE_T7_F", 384L, "P2_WOOD_T7_WORK_ITEM", 96L),
                        Map.of("FORAGE_RARE_PRIMER", 2L, "P2_FORAGE_T7_FIELD_ITEM", 24L))));
    }

    private static Place jetty() {
        return new Place("FISHING", "归潮埠", "Home Tide Jetty", "阿鲤", "A-Li", List.of(
                new Stage(1, "试探回水", "Find the eddy",
                        "这片芦苇里哪儿能停船？拿些田螺和溪鱼来，引那只老鹭给咱们带路。",
                        "Where can we moor among these reeds? Bring snails and creek fish to coax that heron into leading us.",
                        "它落脚的地方刚够一条船靠。水深我记下了，带我去掌舵吧！",
                        "There's room for one boat where it landed. I've marked the depth. Let me take the helm!",
                        Map.of("STREAM_FISH", 48L, "POND_SNAIL", 24L), launchGift("FISHING")),
                new Stage(2, "活水鱼篓", "A floating creel",
                        "吊鱼篓的转轴生锈了，烦你抹点护具油。晚饭就吃溪鲜面饼好不好？",
                        "The creel pulley is rusty. Could you oil it? And how about creek fish cakes for supper?",
                        "鱼篓提起来了！第一篓归老鹭，谁让它是咱们请的头一个帮手呢。",
                        "Up she comes! The first creel goes to the heron. It was our very first helper, after all.",
                        Map.of("P2_FISHING_T1_CARE_ITEM", 48L, "P2_FOOD_T1_2", 24L),
                        Map.of("FISHING_BAIT_BOX", 2L)),
                new Stage(3, "清晨鱼市", "Dawn fish market",
                        "赶早市的船明天来。备足鲜鱼、河蟹和调和剂，我来搭第一个摊子。",
                        "The market boats arrive tomorrow. Stock up on fish, crabs and seasoning. I'll set up our first stall.",
                        "天还没亮摊子就空了。咦，谁付了我两根白羽毛？",
                        "Sold out before sunrise! Hang on, who paid me with two white feathers?",
                        Map.of("SILVER_FISH", 240L, "RIVER_CRAB", 72L, "P2_FISHING_T4_WORK_ITEM", 72L),
                        Map.of("COOKING_MUSHROOM_SAUCE", 4L, "REPAIR_STONE", 6L)),
                new Stage(4, "留一条汊", "Leave one channel open",
                        "船多了，幼鱼游不回去。咱们用浮标留一条汊，巡河船也得备足护具油。",
                        "The fry can't get past all these boats. Mark a channel with buoys and stock the patrol boats with oil.",
                        "鱼灯一亮，水里全是小银点。老鹭也回来了，这次身后跟着两只小的。",
                        "The fish lamp reveals a thousand silver dots. Our heron is back too, with two chicks in tow.",
                        Map.of("P2_FISHING_T7_CARE_ITEM", 1536L, "MUSSEL", 288L, "P2_STONE_T7_FIELD_ITEM", 96L),
                        Map.of("FISHING_RARE_PRIMER", 2L, "P2_FISHING_T7_FIELD_ITEM", 24L))));
    }

    private static Place teahouse() {
        return new Place("FARM", "半碗茶寮", "Half Bowl Teahouse", "禾娘", "Madam He", List.of(
                new Stage(1, "茶炉初火", "The first brew",
                        "我想在这儿开间茶寮，只倒半碗，空下半碗好添热的。先炒把豆子，加点甜菜试味。",
                        "I pour half a bowl so there's room for a hot refill. Let's roast some beans and sweeten them with beet.",
                        "炉火旺了。哪天你去行船，我拎上小壶，路上也能喝口热的。",
                        "The stove's roaring! I'll bring my little kettle so we can have a hot drink afloat.",
                        Map.of("BEAN", 48L, "M2_FARM_T1_L", 24L), launchGift("FARM")),
                new Stage(2, "甜酿旧坛", "The old crock",
                        "我从老家带来一只酒坛。找些发酵料，添点野莓清酿，听听它还会不会唱歌。",
                        "I brought a crock from home. Add starter and a splash of berry brew. Let's see if it still sings.",
                        "咕嘟，咕嘟。隔壁的猫天天来听，赶都赶不走。",
                        "Bubble, bubble. The cat next door comes to listen every day. Won't leave for anything.",
                        Map.of("P2_FARM_T1_WORK_ITEM", 48L, "P2_DRINK_T1_2", 24L),
                        Map.of("FARM_CHAFF_CAKE", 2L)),
                new Stage(3, "赶集长桌", "The market table",
                        "开市总有人赶不上饭点。搭张长桌，温上清谷饮，留几十份便当。",
                        "Someone always misses lunch on market day. Set out a long table with warm grain drinks and packed meals.",
                        "桌子从屋里摆到了街上。最后坐下的客人，正是当初载咱们来这儿的船家。",
                        "The table reaches into the street. The last to sit down was the boatman who brought us here.",
                        Map.of("BARLEY", 240L, "P2_DRINK_T4_2", 72L, "P2_FOOD_T4_1", 72L),
                        Map.of("BREWING_YEAST_SACHET", 4L, "REPAIR_STONE", 6L)),
                new Stage(4, "留灯等渡", "A light for late ferries",
                        "河上跑夜船的人多了。我想备一季的酒曲、黍米和鱼饭，夜深也能开席。",
                        "More crews are sailing at night. Stock a season's starter, millet and fish dinners so we can serve them late.",
                        "茶灯一直留到末班船。六家铺子的碗都齐了，我还悄悄多添了一只。",
                        "The tea lamp stays lit till the last ferry. Six bowls for six shops, and one extra I've slipped in.",
                        Map.of("P2_FARM_T7_WORK_ITEM", 1536L, "PROSO_MILLET", 384L, "P2_FOOD_T7_2", 96L),
                        Map.of("FARM_RARE_PRIMER", 2L, "P2_FARM_T7_FIELD_ITEM", 24L))));
    }
}
