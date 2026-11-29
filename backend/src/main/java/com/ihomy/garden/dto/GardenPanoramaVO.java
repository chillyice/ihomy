package com.ihomy.garden.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 花园全景(GET /garden):窗台场景一屏所需的全部数据。
 * 世界摘要与玩家摘要用 Map(与 V1 weather 同风格);地块/仓库/信件为强类型。
 */
@Data
public class GardenPanoramaVO {
    /** {worldId, cycleStartAt, stage, season, seasonName} */
    private Map<String, Object> world;
    /** {playerUid, nickname, coins} */
    private Map<String, Object> player;
    private List<PlotVO> plots;
    /** 种子包(SEED_ 前缀,CONSUMABLE) */
    private List<GardenItemVO> seeds;
    /** 果实与其他存货 */
    private List<GardenItemVO> fruits;
    private Integer inventoryUsed;
    private Integer inventoryCap;
    private List<ShopItemVO> unlockedCrops;
    /** 桌上的信(未拆 + 旧便签) */
    private List<LetterVO> letters;
    /** 猫(FR-36 情绪层):{plotId, venue, slotNo, posture} 或 {plotId:null, venue=area, posture:STROLL};纯函数零存储 */
    private Map<String, Object> cat;
    /**
     * 灾害预警(玩法稿 §8.4):{code, title, text, plotCount, solutionCode/Name/Price, extraHint,
     * notify, tempMinC, uncoveredPlots, thirstyPlots};无预警时 code=null、plotCount=0。
     * notify=true 只在该家庭当天第一次拿到预警时为真(一天一条,settings.warned_date 打卡)。
     */
    private Map<String, Object> warnings;
    /**
     * 在手短效增益(食谱做出的效果):数组,每条 {code,name,kind,text,scope,venue,use,bp,minutes,
     * expireAt,remainingMinutes,accepted}。accepted=false 表示被「同类 ≤2 / 合计 ≤3」挤掉,面板要说明;
     * 空数组 = 没有增益(不是能力缺失,能力看 meta.capabilities.buffs)。
     */
    private List<Map<String, Object>> buffs;
}
