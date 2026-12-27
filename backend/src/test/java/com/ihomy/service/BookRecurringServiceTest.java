package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.BizException;
import com.ihomy.common.DictConst;
import com.ihomy.common.ResultCode;
import com.ihomy.dto.BookRecurringDTO;
import com.ihomy.entity.BookAccount;
import com.ihomy.entity.BookRecord;
import com.ihomy.entity.BookRecurring;
import com.ihomy.mapper.BookAccountMapper;
import com.ihomy.mapper.BookRecordMapper;
import com.ihomy.mapper.BookRecurringMapper;
import com.ihomy.mapper.SysUserMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 周期模板生成与表单规则(纯逻辑,不起 Spring/DB):
 * 抢占式幂等(重复跑不重复插)、生成流水字段来自模板、只收收支两种类型、账户必须属于本家庭。
 * 「抢占 + 插流水」的事务原子性由真实容器的 TransactionOperations 保证,这里只验证行为分支。
 */
class BookRecurringServiceTest {

    private static final JsonMapper JSON = new JsonMapper();
    private static final Long FAMILY = 3L;
    private static final Long USER = 7L;
    private static final Long ACCOUNT = 9L;

    private final BookRecurringMapper recurringMapper = mock(BookRecurringMapper.class);
    private final BookRecordMapper bookMapper = mock(BookRecordMapper.class);
    private final BookAccountMapper accountMapper = mock(BookAccountMapper.class);
    private final SysUserMapper userMapper = mock(SysUserMapper.class);
    /** 单测里没有事务容器:直接执行回调,真实环境由 TransactionTemplate 提交/回滚 */
    private final TransactionOperations tx = new TransactionOperations() {
        @Override
        public <T> T execute(TransactionCallback<T> action) {
            return action.doInTransaction(null);
        }
    };
    private final BookRecurringService service =
            new BookRecurringService(recurringMapper, bookMapper, accountMapper, userMapper, tx);

    /** 单测没有 MyBatis-Plus 启动扫描,手动注册实体信息,否则 LambdaWrapper 的列名解析会报错 */
    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), BookRecurring.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), BookRecord.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), BookAccount.class);
    }

    private BookRecurring dailyTemplate() {
        BookRecurring r = new BookRecurring();
        r.setId(11L);
        r.setFamilyId(FAMILY);
        r.setType(DictConst.BOOK_EXPENSE);
        r.setAmount(new BigDecimal("3000.00"));
        r.setCategory("家居");
        r.setAccountId(ACCOUNT);
        r.setRemark("房租");
        r.setPeriod("DAILY");
        r.setStartDate(LocalDate.now());
        r.setEnabled(1);
        r.setCreatedBy(USER);
        return r;
    }

    private BookRecord recordOn(LocalDate date) {
        BookRecord r = new BookRecord();
        r.setFamilyId(FAMILY);
        r.setType(DictConst.BOOK_EXPENSE);
        r.setAmount(new BigDecimal("3000.00"));
        r.setCategory("家居");
        r.setRecordDate(date);
        return r;
    }

    @Test
    void manualRunSkipsPeriodsAlreadyRecorded() {
        BookRecurring row = dailyTemplate();
        when(recurringMapper.selectList(any(Wrapper.class))).thenReturn(List.of(row));
        // 今天已有同类型同分类的一笔(上次生成过 / 用户手记过):这一期算已记过,不再插入
        when(bookMapper.selectList(any(Wrapper.class))).thenReturn(List.of(recordOn(LocalDate.now())));

        assertThat(service.backfillForFamily(FAMILY)).isZero();
        verify(bookMapper, never()).insert(any(BookRecord.class));
    }

    @Test
    void generatedRecordCopiesTemplateAndUsesOccurrenceDate() {
        BookRecurring row = dailyTemplate();
        when(recurringMapper.selectList(any(Wrapper.class))).thenReturn(List.of(row));

        service.backfillForFamily(FAMILY);

        ArgumentCaptor<BookRecord> captor = ArgumentCaptor.forClass(BookRecord.class);
        verify(bookMapper).insert(captor.capture());
        BookRecord r = captor.getValue();
        assertThat(r.getFamilyId()).isEqualTo(FAMILY);
        assertThat(r.getType()).isEqualTo(DictConst.BOOK_EXPENSE);
        assertThat(r.getAmount()).isEqualByComparingTo("3000.00");
        assertThat(r.getCategory()).isEqualTo("家居");
        assertThat(r.getAccountId()).isEqualTo(ACCOUNT);
        assertThat(r.getRemark()).isEqualTo("房租");
        assertThat(r.getCreatedBy()).isEqualTo(USER);
        assertThat(r.getRecordDate()).isEqualTo(LocalDate.now());
    }

    @Test
    void createBackfillsHistoryFromStartDate() {
        // 起始日两个月前 → 保存时就应生成 3 笔(而不是等次日的定时任务)
        BookRecurringDTO dto = new BookRecurringDTO();
        dto.setType(DictConst.BOOK_EXPENSE);
        dto.setAmount(new BigDecimal("3000"));
        dto.setCategory("家居");
        dto.setRemark("房租");
        dto.setPeriod("MONTHLY");
        dto.setStartDate(LocalDate.now().minusMonths(2));
        when(recurringMapper.update(isNull(), any())).thenReturn(1);

        var created = service.create(USER, FAMILY, dto);

        assertThat(created.get("generated")).isEqualTo(3);
        verify(bookMapper, times(3)).insert(any(BookRecord.class));
    }

    @Test
    void manualRunBackfillsFullHistoryNotJust90Days() {
        // 立即生成本来就不套定时任务的 90 天窗口:5 个月前的月度模板应补 6 笔
        BookRecurring row = dailyTemplate();
        row.setPeriod("MONTHLY");
        row.setStartDate(LocalDate.now().minusMonths(5));
        when(recurringMapper.selectList(any(Wrapper.class))).thenReturn(List.of(row));

        int generated = service.backfillForFamily(FAMILY);

        assertThat(generated).isEqualTo(6);
        verify(bookMapper, times(6)).insert(any(BookRecord.class));
    }

    @Test
    void manualRunIgnoresLastGeneratedDateAndFillsHistory() {
        // 「已生成日」已经很近(旧版本推进过),但起始日更早:历史缺口仍要补出来
        BookRecurring row = dailyTemplate();
        row.setPeriod("MONTHLY");
        row.setStartDate(LocalDate.now().minusMonths(5));
        row.setLastGeneratedDate(LocalDate.now().minusMonths(1)); // 只差最近 1 期的话,以前只补 1 笔
        when(recurringMapper.selectList(any(Wrapper.class))).thenReturn(List.of(row));

        assertThat(service.backfillForFamily(FAMILY)).isEqualTo(6);
        verify(bookMapper, times(6)).insert(any(BookRecord.class));
        // 补完把已生成日推到最后一期,定时任务接着往后生成
        assertThat(row.getLastGeneratedDate()).isAfterOrEqualTo(LocalDate.now().withDayOfMonth(1));
    }

    @Test
    void editingNeverGeneratedTemplateBackfillsHistory() {
        // 旧模板从未生成过(lastGeneratedDate 为空):编辑保存时补历史;已生成过的模板只影响后续
        BookRecurring row = dailyTemplate();
        row.setPeriod("MONTHLY");
        row.setStartDate(LocalDate.now().minusMonths(2));
        when(recurringMapper.selectById(11L)).thenReturn(row);
        when(recurringMapper.update(isNull(), any())).thenReturn(1);

        BookRecurringDTO dto = new BookRecurringDTO();
        dto.setAmount(new BigDecimal("3200"));
        int generated = service.update(11L, FAMILY, USER, true, dto);

        assertThat(generated).isEqualTo(3);
        verify(bookMapper, times(3)).insert(any(BookRecord.class));

        row.setLastGeneratedDate(LocalDate.now().minusMonths(1));
        assertThat(service.update(11L, FAMILY, USER, true, dto)).isZero();
    }

    @Test
    void failedFirstBackfillRollsBackTheTemplateEdit() {
        // 使用真实的注解事务拦截器，验证回补抛错时外层模板修改也走回滚。
        var transactions = mock(PlatformTransactionManager.class);
        var status = new SimpleTransactionStatus();
        when(transactions.getTransaction(any())).thenReturn(status);
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactions);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var factory = new ProxyFactory(service);
        factory.addAdvice(interceptor);
        var proxy = (BookRecurringService) factory.getProxy();

        var row = dailyTemplate();
        row.setStartDate(LocalDate.now());
        when(recurringMapper.selectById(row.getId())).thenReturn(row);
        when(recurringMapper.update(isNull(), any())).thenReturn(1);
        when(bookMapper.insert(any(BookRecord.class))).thenThrow(new IllegalStateException("insert failed"));
        var dto = new BookRecurringDTO();
        dto.setAmount(new BigDecimal("150"));

        assertThatThrownBy(() -> proxy.update(row.getId(), FAMILY, USER, false, dto))
                .isInstanceOf(IllegalStateException.class).hasMessage("insert failed");
        verify(recurringMapper).update(isNull(), any());
        verify(transactions).rollback(status);
        verify(transactions, never()).commit(any());
    }

    private BookRecurring existingTemplate() {
        BookRecurring row = dailyTemplate();
        row.setStartDate(LocalDate.of(2026, 1, 1));
        row.setEndDate(LocalDate.of(2026, 6, 30));
        row.setLastGeneratedDate(row.getStartDate());
        when(recurringMapper.selectById(row.getId())).thenReturn(row);
        return row;
    }

    /** 检查实际更新列，避免仅在加载的实体上改了值，却未将空值写进数据库。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private LambdaUpdateWrapper<BookRecurring> edit(BookRecurringDTO dto, String... columns) {
        assertThat(service.update(11L, FAMILY, USER, false, dto)).isZero();
        ArgumentCaptor<LambdaUpdateWrapper<BookRecurring>> captor =
                ArgumentCaptor.forClass((Class) LambdaUpdateWrapper.class);
        verify(recurringMapper).update(isNull(BookRecurring.class), captor.capture());
        verify(recurringMapper, never()).updateById(any(BookRecurring.class));
        verify(bookMapper, never()).insert(any(BookRecord.class));
        var change = captor.getValue();
        assertThat(Arrays.stream(change.getSqlSet().split(","))
                .map(item -> item.split("=")[0].trim()).toList()).containsExactly(columns);
        assertThat(change.getSqlSegment()).contains("id = ", "family_id = ");
        assertThat(change.getParamNameValuePairs()).containsValues(11L, FAMILY);
        return change;
    }

    @Test
    void omittedEndDatePreservesLimitAndLegacyOmittedAccountStillDetaches() {
        BookRecurring row = existingTemplate();
        var dto = JSON.readValue("""
                {"amount":1500,"startDate":"2026-01-01","endDateSubmitted":true}
                """, BookRecurringDTO.class);
        assertThat(dto.isEndDateSubmitted()).isFalse();
        assertThat(JSON.writeValueAsString(dto)).doesNotContain("endDateSubmitted");

        var change = edit(dto, "amount", "account_id", "start_date");
        assertThat(change.getParamNameValuePairs().containsValue(null)).isTrue();
        assertThat(row.getAccountId()).isNull();
        assertThat(row.getEndDate()).isEqualTo(LocalDate.of(2026, 6, 30));
        assertThat(row.getRemark()).isEqualTo("房租");
    }

    @Test
    void explicitNullClearsEndDateWithoutReplayingGeneratedHistory() {
        BookRecurring row = existingTemplate();
        BookAccount account = new BookAccount();
        account.setId(ACCOUNT);
        account.setFamilyId(FAMILY);
        when(accountMapper.selectById(ACCOUNT)).thenReturn(account);
        var dto = JSON.readValue("""
                {"amount":1500,"startDate":"2026-01-01","accountId":9,"endDate":null}
                """, BookRecurringDTO.class);

        var change = edit(dto, "amount", "account_id", "start_date", "end_date");
        assertThat(change.getParamNameValuePairs().containsValue(null)).isTrue();
        assertThat(row.getEndDate()).isNull();
        assertThat(row.getAccountId()).isEqualTo(ACCOUNT);
        assertThat(row.getLastGeneratedDate()).isEqualTo(row.getStartDate());
    }

    @Test
    void submittedDateReplacesLimitAndPausedTemplateStaysPaused() {
        BookRecurring row = existingTemplate();
        row.setEnabled(0);
        row.setLastGeneratedDate(null);
        var dto = JSON.readValue("""
                {"amount":1500,"startDate":"2026-01-01","endDate":"2028-02-29","remark":""}
                """, BookRecurringDTO.class);

        var change = edit(dto, "amount", "account_id", "remark", "start_date", "end_date");
        assertThat(row.getEndDate()).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(change.getParamNameValuePairs()).containsValues(row.getEndDate(), "");
        assertThat(row.getLastGeneratedDate()).isNull();
    }

    @Test
    void clearingEndDateBackfillsOnlyNeverGeneratedTemplate() {
        BookRecurring row = dailyTemplate();
        row.setPeriod("WEEKLY");
        row.setStartDate(LocalDate.now().minusWeeks(1));
        row.setEndDate(row.getStartDate());
        when(recurringMapper.selectById(row.getId())).thenReturn(row);
        var dto = new BookRecurringDTO();
        dto.setAmount(row.getAmount());
        dto.setStartDate(row.getStartDate());
        dto.setEndDate(null);

        assertThat(service.update(row.getId(), FAMILY, USER, false, dto)).isEqualTo(2);
        assertThat(service.update(row.getId(), FAMILY, USER, false, dto)).isZero();
        verify(bookMapper, times(2)).insert(any(BookRecord.class));
    }

    @Test
    void clearingEndDateStillRequiresSameFamilyAndOwnerOrManager() {
        BookRecurring row = existingTemplate();
        var dto = JSON.readValue("""
                {"amount":1500,"startDate":"2026-01-01","endDate":null}
                """, BookRecurringDTO.class);

        assertThat(assertThrows(BizException.class,
                () -> service.update(row.getId(), 99L, USER, true, dto)).getCode())
                .isEqualTo(ResultCode.NOT_FOUND.getCode());
        assertThat(assertThrows(BizException.class,
                () -> service.update(row.getId(), FAMILY, 99L, false, dto)).getCode())
                .isEqualTo(ResultCode.FORBIDDEN.getCode());
        verify(recurringMapper, never()).update(isNull(), any());
        verify(bookMapper, never()).insert(any(BookRecord.class));
    }

    @Test
    void pausedTemplateIsNotScanned() {
        // selectList 已按 enabled=1 过滤;返回空表示无启用模板
        when(recurringMapper.selectList(any(Wrapper.class))).thenReturn(List.of());

        assertThat(service.backfillForFamily(FAMILY)).isZero();
        verify(bookMapper, never()).insert(any(BookRecord.class));
    }

    @Test
    void manualRunKeepsHandEditedAmountAsAlreadyRecorded() {
        // 用户核对账单后手改了金额:分类仍对得上,视为这一期已记过,不再插一笔(避免重复记账)
        BookRecurring row = dailyTemplate();
        when(recurringMapper.selectList(any(Wrapper.class))).thenReturn(List.of(row));
        BookRecord edited = recordOn(LocalDate.now());
        edited.setAmount(new BigDecimal("2800.00"));
        when(bookMapper.selectList(any(Wrapper.class))).thenReturn(List.of(edited));

        assertThat(service.backfillForFamily(FAMILY)).isZero();
        verify(bookMapper, never()).insert(any(BookRecord.class));
    }

    @Test
    void coveredCheckTrustsAmountOnlyTogetherWithAccount() {
        // 只比金额会把「同一天恰好花了同样的钱」的别的支出当成这一期,金额必须与账户一起比
        BookRecurring row = dailyTemplate();
        when(recurringMapper.selectList(any(Wrapper.class))).thenReturn(List.of(row));

        service.backfillForFamily(FAMILY);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Wrapper<BookRecord>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(bookMapper).selectList(captor.capture());
        assertThat(captor.getValue().getSqlSegment())
                .contains("category")
                .contains("amount")
                .contains("account_id");
    }

    @Test
    void transferAndNonPositiveAmountAreRejected() {
        BookRecurringDTO transfer = new BookRecurringDTO();
        transfer.setType(DictConst.BOOK_TRANSFER);
        transfer.setAmount(new BigDecimal("10"));
        transfer.setStartDate(LocalDate.now());
        assertThatThrownBy(() -> service.create(USER, FAMILY, transfer))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("只支持支出和收入");

        BookRecurringDTO zero = new BookRecurringDTO();
        zero.setType(DictConst.BOOK_EXPENSE);
        zero.setAmount(BigDecimal.ZERO);
        zero.setStartDate(LocalDate.now());
        assertThatThrownBy(() -> service.create(USER, FAMILY, zero))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("金额必须大于 0");
    }

    @Test
    void accountMustBelongToTheFamily() {
        BookRecurringDTO dto = new BookRecurringDTO();
        dto.setType(DictConst.BOOK_EXPENSE);
        dto.setAmount(new BigDecimal("100"));
        dto.setStartDate(LocalDate.now());
        dto.setAccountId(ACCOUNT);

        BookAccount foreign = new BookAccount();
        foreign.setId(ACCOUNT);
        foreign.setFamilyId(99L);
        foreign.setName("别人家的账户");
        when(accountMapper.selectById(ACCOUNT)).thenReturn(foreign);

        assertThatThrownBy(() -> service.create(USER, FAMILY, dto))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("账户已失效");
    }

    @Test
    void endDateBeforeStartDateIsRejected() {
        BookRecurringDTO dto = new BookRecurringDTO();
        dto.setType(DictConst.BOOK_EXPENSE);
        dto.setAmount(new BigDecimal("100"));
        dto.setStartDate(LocalDate.of(2026, 10, 1));
        dto.setEndDate(LocalDate.of(2026, 9, 30));

        assertThatThrownBy(() -> service.create(USER, FAMILY, dto))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("结束日期不能早于起始日期");
    }
}
