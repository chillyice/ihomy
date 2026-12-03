package com.ihomy.garden.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 能力协商(架构分册 §28.2):客户端按 capabilities 渲染,能力缺失不渲染入口(不置灰)。
 * capabilities 只管游戏内功能,不含「首页便签」位(FR-32);登录后 world 给出世界摘要。
 */
@Data
public class GardenMetaVO {
    private String protocolVersion = "1.0";
    private String platform = "IHOMY";
    private String contentVersion;
    /** points/fridge/weather/notify/photo/registry/realtime/p2pSignal(最小闭环均为 false,除 notify 通道可用) */
    private Map<String, Object> capabilities;
    /** 内容规模 {crops, byUse{FOOD,ORNAMENT,MATERIAL}, byStage{1..10}}:图鉴 x/N 与任务阈值读这里,前端不写死 86 */
    private Map<String, Object> content;
    /** 设施目录(玩法稿 §14.4:code/name/price/unlockStage/effect/effectText;地块 VO 只带 facility 码) */
    private List<Map<String, Object>> facilities;
    /** 状态异常目录(玩法稿 §8.2:code/name/tone/growthBp/yieldBp/solverText;地块 VO 的 states 只带实例) */
    private List<Map<String, Object>> anomalies;
    /** 登录成员返回 {worldId, kind, origin, authority, cycleStartAt};匿名返回 null */
    private Map<String, Object> world;
}
