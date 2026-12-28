package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.ItemOperation;
import org.apache.ibatis.annotations.Param;

public interface ItemOperationMapper extends BaseMapper<ItemOperation> {
    int reserve(@Param("op") ItemOperation op);
    int finish(@Param("op") ItemOperation op);
    ItemOperation latestUndo(@Param("houseId") Long houseId, @Param("familyId") Long familyId,
                             @Param("userId") Long userId, @Param("version") long version);
    int invalidate(@Param("houseId") Long houseId);
    int purgeSnapshots();
    int purgeReceipts();
}
