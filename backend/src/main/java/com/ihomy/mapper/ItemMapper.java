package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.Item;
import com.ihomy.service.access.ContentAccessService;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;

public interface ItemMapper extends BaseMapper<Item> {

    /**
     * 家庭物品列表:JOIN 房间/家具,支持关键词与层级过滤。
     * 关键词匹配:物品名/别名/位置/家具名/房间名(3期 AI 拆解出的名称与别名走同一条查询)。
     * visible 为空=只取本家庭全部(AI 语义内部使用);非空=按观看者可见性过滤(列表/搜索)。
     * sharedHouseIds 非空=并上「共享给我家的房子」里的物品(协作共享,PRIVATE 仍只作者本人可见)。
     */
    List<Map<String, Object>> selectItemByFamily(@Param("familyId") Long familyId,
                                                 @Param("keyword") String keyword,
                                                 @Param("roomId") Long roomId,
                                                 @Param("furnitureId") Long furnitureId,
                                                 @Param("type") String type,
                                                 @Param("visible") ContentAccessService.VisibleFilter visible,
                                                 @Param("sharedHouseIds") List<Long> sharedHouseIds,
                                                 @Param("limit") Integer limit,
                                                 @Param("itemId") Long itemId);

    /**
     * 取出食材:原子扣减库存(quantity = quantity - amount)。
     * 仅当 quantity 非空且 >= amount 时命中,返回受影响行数(0 = 库存不足)。
     */
    int takeAmount(@Param("id") Long id, @Param("familyId") Long familyId, @Param("amount") java.math.BigDecimal amount);
}
