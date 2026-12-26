package com.ihomy.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ihomy.entity.FamilyLoanEvent;
import org.apache.ibatis.annotations.Param;

public interface FamilyLoanEventMapper extends BaseMapper<FamilyLoanEvent> {

    /** 编辑贷款时物理替换事件，账本只读或不可见的成员保留既有还款账户事件。 */
    int deleteByLoanId(@Param("loanId") Long loanId, @Param("includeAccounts") boolean includeAccounts);
}
