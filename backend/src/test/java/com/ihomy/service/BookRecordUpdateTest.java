package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.BookDTO;
import com.ihomy.entity.BookAccount;
import com.ihomy.entity.BookRecord;
import com.ihomy.mapper.BookAccountMapper;
import com.ihomy.mapper.BookRecordMapper;
import com.ihomy.mapper.SysUserMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 从 Jackson 解析请求到 MyBatis-Plus 绑定更新参数，覆盖账目解绑与部分修改。 */
class BookRecordUpdateTest {
    private static final JsonMapper JSON = new JsonMapper();
    private static final long FAMILY = 3L;
    private static final long USER = 5L;
    private static final long ID = 11L;
    private final BookRecordMapper records = mock(BookRecordMapper.class);
    private final BookAccountMapper accounts = mock(BookAccountMapper.class);
    private final BookService service = new BookService(records, mock(SysUserMapper.class), accounts);

    @BeforeAll
    static void mapping() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), BookRecord.class);
    }

    private void existing(String type, Long account, Long from, Long to) {
        var row = new BookRecord();
        row.setId(ID);
        row.setFamilyId(FAMILY);
        row.setCreatedBy(USER);
        row.setType(type);
        row.setAccountId(account);
        row.setFromAccountId(from);
        row.setToAccountId(to);
        when(records.selectById(ID)).thenReturn(row);
    }

    private void account(long id, long family) {
        var row = new BookAccount();
        row.setId(id);
        row.setFamilyId(family);
        when(accounts.selectBatchIds(List.of(id))).thenReturn(List.of(row));
    }

    private static BookDTO form(String json) {
        return JSON.readValue(json, BookDTO.class);
    }

    /** 依据 SET 子句的占位符匹配实际绑定值，区分不更新、写 NULL 与写具体账户。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private Map<String, Object> assignments() {
        ArgumentCaptor<LambdaUpdateWrapper<BookRecord>> captor =
                ArgumentCaptor.forClass((Class) LambdaUpdateWrapper.class);
        verify(records).update(isNull(BookRecord.class), captor.capture());
        verify(records, never()).updateById(any(BookRecord.class));
        var wrapper = captor.getValue();
        assertThat(wrapper.getSqlSegment()).contains("id = ", "family_id = ");
        var bindings = wrapper.getParamNameValuePairs();
        assertThat(bindings).containsValues(ID, FAMILY);
        var values = new LinkedHashMap<String, Object>();
        for (String clause : wrapper.getSqlSet().split(",")) {
            String column = clause.substring(0, clause.indexOf('=')).trim();
            String key = clause.substring(clause.lastIndexOf('.') + 1, clause.indexOf('}'));
            assertThat(bindings).containsKey(key);
            values.put(column, bindings.get(key));
        }
        return values;
    }

    @Test
    void explicitNullMovesExpenseToUnassigned() {
        existing(DictConst.BOOK_EXPENSE, 7L, null, null);
        service.update(ID, FAMILY, USER, false, form("{\"accountId\":null}"));
        var values = assignments();
        assertThat(values).containsOnlyKeys("type", "account_id", "from_account_id", "to_account_id");
        assertThat(values.get("account_id")).isNull();
        verifyNoInteractions(accounts);
    }

    @Test
    void omittedAccountsAndSpoofedFlagsDoNotOverwriteAccounts() {
        existing(DictConst.BOOK_INCOME, 7L, null, null);
        account(7L, FAMILY);
        var dto = form("""
                {"remark":"","accountIdSubmitted":true,"fromAccountIdSubmitted":true,"toAccountIdSubmitted":true}
                """);
        assertThat(JSON.writeValueAsString(dto)).doesNotContain("Submitted");
        service.update(ID, FAMILY, USER, false, dto);
        assertThat(assignments()).containsOnlyKeys("remark").containsEntry("remark", "");
    }

    @Test
    void clearingTransferSourcePreservesOmittedDestination() {
        existing(DictConst.BOOK_TRANSFER, null, 7L, 8L);
        account(8L, FAMILY);
        service.update(ID, FAMILY, USER, false, form("{\"fromAccountId\":null}"));
        var values = assignments();
        assertThat(values).containsKey("from_account_id").containsEntry("to_account_id", 8L);
        assertThat(values.get("from_account_id")).isNull();
    }

    @Test
    void clearingTransferDestinationPreservesOmittedSource() {
        existing(DictConst.BOOK_TRANSFER, null, 7L, 8L);
        account(7L, FAMILY);
        service.update(ID, FAMILY, USER, false, form("{\"toAccountId\":null}"));
        var values = assignments();
        assertThat(values).containsKey("to_account_id").containsEntry("from_account_id", 7L);
        assertThat(values.get("to_account_id")).isNull();
    }

    @Test
    void managerChangingTransferToIncomeClearsBothTransferColumns() {
        existing(DictConst.BOOK_TRANSFER, null, 7L, 8L);
        account(9L, FAMILY);
        service.update(ID, FAMILY, 6L, true, form("{\"type\":\"INCOME\",\"accountId\":9}"));
        var values = assignments();
        assertThat(values).containsEntry("type", DictConst.BOOK_INCOME).containsEntry("account_id", 9L)
                .containsKeys("from_account_id", "to_account_id");
        assertThat(values.get("from_account_id")).isNull();
        assertThat(values.get("to_account_id")).isNull();
    }

    @Test
    void rejectsEmptyTransferOrMatchingEndpointsAfterMerge() {
        existing(DictConst.BOOK_TRANSFER, null, 7L, 8L);
        assertThrows(BizException.class, () -> service.update(ID, FAMILY, USER, false,
                form("{\"fromAccountId\":null,\"toAccountId\":null}")));
        assertThrows(BizException.class, () -> service.update(ID, FAMILY, USER, false, form("{\"fromAccountId\":8}")));
        verify(records, never()).update(isNull(), any());
        verifyNoInteractions(accounts);
    }

    @Test
    void rejectsForeignRecordOtherMembersAndInvalidAccountOrAmount() {
        existing(DictConst.BOOK_EXPENSE, 7L, null, null);
        var clear = form("{\"accountId\":null}");
        assertThat(assertThrows(BizException.class,
                () -> service.update(ID, 99L, USER, true, clear)).getCode()).isEqualTo(ResultCode.NOT_FOUND.getCode());
        assertThat(assertThrows(BizException.class,
                () -> service.update(ID, FAMILY, 6L, false, clear)).getCode()).isEqualTo(ResultCode.FORBIDDEN.getCode());
        account(9L, 99L);
        assertThrows(BizException.class, () -> service.update(ID, FAMILY, USER, false, form("{\"accountId\":9}")));
        assertThrows(BizException.class, () -> service.update(ID, FAMILY, USER, false, form("{\"accountId\":null,\"amount\":0}")));
        verify(records, never()).update(isNull(), any());
        verify(records, never()).updateById(any(BookRecord.class));
    }
}
