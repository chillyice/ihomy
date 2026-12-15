package com.ihomy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 小院慢生活玩家档(game_homestead_player):一人一行,服务端权威。
 * action_code 为空即空闲;action_seq 是当前动作的累计次数(稀有掉落计数,换动作归零);
 * last_settle_at 是离线补算锚点,每次结算后推进到当前时刻(时钟回拨时也前移,避免反复白算)。
 */
@Data
@TableName("game_homestead_player")
public class HomesteadPlayer {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long familyId;
    private Long coins;
    private String actionCode;
    private Long actionSeq;
    private Long actionProgressMs;
    private LocalDateTime lastSettleAt;
    private Long totalActions;
    /** 历史战斗场次(胜+负,成就指标) */
    private Long totalBattles;
    /** 历史战斗胜场(成就指标) */
    private Long totalWins;
    /** 赶集日:最近一次卖货的日期(与今天不同即额度已重置) */
    private LocalDate marketDate;
    /** 赶集日:当天已用掉的收购额度(件) */
    private Integer marketUsed;
    /** 探险积分(商店换宝箱/物品) */
    private Long explorePoints;
    /** 探险:上次派遣的日期(与今天不同即次数重置) */
    private LocalDate expeditionDate;
    /** 探险:当天已派遣次数 */
    private Integer expeditionUsed;
    /** 积分商店:兑换累计次数(确定性掷点序号) */
    private Long shopSeq;
    /** 任务凭证(兑换所货币;不进背包,任务领取与兑换直接加减本列) */
    private Integer taskToken;
    private Integer questPoints;
    private Long giftSeq;
    /** 已加冕的套装编码(逗号分隔;加冕后档位 3/6/9、效果 ×1.5、磨损阈值 ×2) */
    private String crownedSets;
    private String workshopProjects;
    /** 已习得的图样与首次来源。 */
    private String craftBlueprints;
    private String combatJournal;
    /** 在途服务类工作与最近一次完成回执(JSON 信封:job + last;与 action_code 共用唯一工作位) */
    private String serviceJob;
    /** 技能动作队列格数(含正在做的那格,初始 1,铜板扩容到 5) */
    private Integer queueSlots;
    /** 技能动作队列(JSON 列表:[{action,times,done}];队头即 action_code,做满即换下一件) */
    private String actionQueue;
    /** 主动战斗技能:各流派技能栏顺序、技能等级与施放熟练度(JSON 信封:{slots,levels,xp}) */
    private String combatSkills;
    private String professions;
    /** 最近一场对局的逐回合日志(JSON 信封;前端回放后 ack 清空) */
    private String battleLog;
    private String activeHand;
    private Integer gearCraftTier;
    /** 琢石上线时继承的旧宝石最高制作档；NULL 表示尚未回填。 */
    private Integer gemLegacyTier;
    private String contentVersion;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
