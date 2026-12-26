package com.ihomy.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.ihomy.common.BizException;
import com.ihomy.common.LoanLedger;
import com.ihomy.common.ResultCode;
import com.ihomy.controller.LoanRecordController;
import com.ihomy.dto.FamilyLoanDTO;
import com.ihomy.dto.LoanRepaySyncDTO;
import com.ihomy.entity.BookAccount;
import com.ihomy.entity.BookPermission;
import com.ihomy.entity.BookRecord;
import com.ihomy.entity.FamilyLoan;
import com.ihomy.entity.FamilyLoanEvent;
import com.ihomy.entity.FamilyLoanRepay;
import com.ihomy.mapper.BookAccountMapper;
import com.ihomy.mapper.BookPermissionMapper;
import com.ihomy.mapper.BookRecordMapper;
import com.ihomy.mapper.FamilyLoanEventMapper;
import com.ihomy.mapper.FamilyLoanMapper;
import com.ihomy.mapper.FamilyLoanRepayMapper;
import com.ihomy.mapper.SysUserMapper;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 年利率边界:与 rate 列 DECIMAL(6,4) 对齐,越界输入抛 400 而不是落库炸约束走 500。
 * 还款记账同步:期次范围、还款日不晚于今天、账户必须是这笔贷款配置过的账户。
 */
class LoanRecordServiceTest {

    private final FamilyLoanMapper loanMapper = mock(FamilyLoanMapper.class);
    private final FamilyLoanEventMapper eventMapper = mock(FamilyLoanEventMapper.class);
    private final FamilyLoanRepayMapper repayMapper = mock(FamilyLoanRepayMapper.class);
    private final BookAccountMapper accountMapper = mock(BookAccountMapper.class);
    private final BookRecordMapper recordMapper = mock(BookRecordMapper.class);
    private final SysUserMapper userMapper = mock(SysUserMapper.class);
    private final BookAccountService accounts = mock(BookAccountService.class);
    private final FinanceService finance = mock(FinanceService.class);
    private final LoanRecordService service =
            new LoanRecordService(loanMapper, eventMapper, repayMapper, accountMapper, recordMapper, userMapper, accounts, finance);

    /** 单测没有 MyBatis-Plus 启动扫描,手动注册实体信息,否则 LambdaWrapper 的列名解析会报错 */
    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), FamilyLoanRepay.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), BookRecord.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), FamilyLoan.class);
    }

    private FamilyLoanDTO dto(String rate, FamilyLoanDTO.EventDTO event) {
        FamilyLoanDTO d = new FamilyLoanDTO();
        d.setName("商贷");
        d.setAmount(new BigDecimal("100000"));
        d.setMonths(120);
        d.setRate(new BigDecimal(rate));
        if (event != null) d.setEvents(List.of(event));
        return d;
    }

    private FamilyLoanDTO.EventDTO rateChange(String rate) {
        FamilyLoanDTO.EventDTO e = new FamilyLoanDTO.EventDTO();
        e.setType("RATE_CHANGE");
        e.setEffectivePeriod(12);
        e.setRate(new BigDecimal(rate));
        return e;
    }

    @Test
    void rateAtColumnCeilingAccepted() {
        assertThatCode(() -> service.create(1L, 1L, true, dto("99.9999", null))).doesNotThrowAnyException();
    }

    @Test
    void rateAt100RejectedAsBadRequest() {
        assertThatThrownBy(() -> service.create(1L, 1L, true, dto("100", null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("99.9999")
                .satisfies(e -> assertThat(((BizException) e).getCode())
                        .isEqualTo(ResultCode.BAD_REQUEST.getCode()));
    }

    @Test
    void scaleBeyondFourRejectedEvenWhenValueFits() {
        assertThatThrownBy(() -> service.create(1L, 1L, true, dto("50.12345", null)))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> service.create(1L, 1L, true, dto("-1", null)))
                .isInstanceOf(BizException.class);
    }

    @Test
    void eventRateAt100Rejected() {
        assertThatThrownBy(() -> service.create(1L, 1L, true, dto("4.9", rateChange("100"))))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("99.9999");
    }

    /* ==================== 首次绑定还款账户 ==================== */

    private FamilyLoanDTO.EventDTO accountChange(int period, Long accountId) {
        FamilyLoanDTO.EventDTO e = new FamilyLoanDTO.EventDTO();
        e.setType("ACCOUNT_CHANGE");
        e.setEffectivePeriod(period);
        e.setAccountId(accountId);
        return e;
    }

    @Test
    void accountChangeAtFirstPeriodBecomesInitialAccount() {
        // 未绑定初始账户时,「第 1 期后换账户」实际是首次绑定:并成初始账户,第 1 期才扣得到
        when(accountMapper.selectBatchIds(any())).thenReturn(List.of(accountOf(7L)));
        service.create(1L, 1L, true, dto("4.9", accountChange(1, 7L)));

        ArgumentCaptor<FamilyLoan> captor = ArgumentCaptor.forClass(FamilyLoan.class);
        verify(loanMapper).insert(captor.capture());
        assertThat(captor.getValue().getAccountId()).isEqualTo(7L);
        verify(eventMapper, never()).insert(any(FamilyLoanEvent.class));
    }

    @Test
    void accountChangeAfterFirstPeriodStaysAnEvent() {
        // 已有初始账户时的第 1 期后换账户 / 更高期次换账户:仍是普通事件(第 N+1 期起)
        when(accountMapper.selectBatchIds(any())).thenReturn(List.of(accountOf(7L)));
        service.create(1L, 1L, true, dto("4.9", accountChange(12, 7L)));

        verify(eventMapper).insert(any(FamilyLoanEvent.class));
    }

    /* ==================== 还款记账同步 ==================== */

    private FamilyLoan loanOf(long id, int months) {
        FamilyLoan loan = new FamilyLoan();
        loan.setId(id);
        loan.setFamilyId(1L);
        loan.setCreatedBy(9L);
        loan.setName("商贷");
        loan.setMonths(months);
        loan.setAmount(BigDecimal.valueOf(5100L * months));
        loan.setFirstPayDate(LocalDate.now().minusMonths(5));
        loan.setRate(BigDecimal.ZERO);
        loan.setMethod("EQUAL_INSTALLMENT");
        return loan;
    }

    private LoanRepaySyncDTO syncDto(Long accountId, LocalDate dueDate, String amount) {
        LoanRepaySyncDTO.Item item = new LoanRepaySyncDTO.Item();
        item.setLoanId(1L);
        item.setPeriod(1);
        item.setDueDate(dueDate);
        item.setAmount(new BigDecimal(amount));
        item.setAccountId(accountId);
        LoanRepaySyncDTO d = new LoanRepaySyncDTO();
        d.setItems(List.of(item));
        return d;
    }

    /** 打桩:一笔 120 期贷款、账户 7 属于本家庭、该贷款还没记过任何一期 */
    private void stubSyncContext() {
        when(loanMapper.selectList(any())).thenReturn(List.of(loanOf(1L, 120)));
        when(accountMapper.selectBatchIds(any())).thenReturn(List.of(accountOf(7L)));
        when(repayMapper.selectList(any())).thenReturn(List.of());
        when(eventMapper.selectList(any())).thenReturn(List.of());
    }

    private BookAccount accountOf(long id) {
        BookAccount account = new BookAccount();
        account.setId(id);
        account.setFamilyId(1L);
        return account;
    }

    @Test
    void syncCreatesOneRecordForDuePeriod() {
        stubSyncContext();
        // 贷款初始账户 7 → 允许写入
        when(loanMapper.selectList(any())).thenReturn(List.of(withAccount(loanOf(1L, 120), 7L)));
        Map<String, Object> res = service.syncRepays(1L, syncDto(7L, LocalDate.now().minusDays(1), "5307.26"));
        assertThat(res.get("created")).isEqualTo(1);
        assertThat(res.get("moved")).isEqualTo(0);
    }

    @Test
    void syncRejectsFutureDueDate() {
        stubSyncContext();
        when(loanMapper.selectList(any())).thenReturn(List.of(withAccount(loanOf(1L, 120), 7L)));
        assertThatThrownBy(() -> service.syncRepays(1L, syncDto(7L, LocalDate.now().plusDays(1), "5307.26")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("还款日还没到");
    }

    @Test
    void syncRejectsAccountNotConfiguredOnLoan() {
        stubSyncContext();
        // 账户 8 属于本家庭,但不是这笔贷款绑定过/换过的账户
        when(accountMapper.selectBatchIds(any())).thenReturn(List.of(accountOf(8L)));
        when(loanMapper.selectList(any())).thenReturn(List.of(withAccount(loanOf(1L, 120), 7L)));
        assertThatThrownBy(() -> service.syncRepays(1L, syncDto(8L, LocalDate.now().minusDays(1), "5307.26")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不是这笔贷款的还款账户");
    }

    @Test
    void syncRejectsPeriodBeyondTerm() {
        stubSyncContext();
        when(loanMapper.selectList(any())).thenReturn(List.of(withAccount(loanOf(1L, 12), 7L)));
        LoanRepaySyncDTO d = syncDto(7L, LocalDate.now().minusDays(1), "5307.26");
        d.getItems().get(0).setPeriod(13);
        assertThatThrownBy(() -> service.syncRepays(1L, d))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("超出贷款期数");
    }

    /* ==================== 换账户后历史账目迁移 ==================== */

    /** 已记账的一期台账(账户 7、生成的流水 ID 100) */
    private FamilyLoanRepay bookedRepay(long period, Long accountId) {
        FamilyLoanRepay r = new FamilyLoanRepay();
        r.setId(500L + period);
        r.setFamilyId(1L);
        r.setLoanId(1L);
        r.setPeriod((int) period);
        r.setDueDate(LocalDate.now().minusMonths(1));
        r.setAmount(new BigDecimal("5307.26"));
        r.setAccountId(accountId);
        r.setRecordId(100L + period);
        return r;
    }

    private BookRecord recordOf(long id, Long accountId) {
        BookRecord r = new BookRecord();
        r.setId(id);
        r.setFamilyId(1L);
        r.setAccountId(accountId);
        // 与台账快照一致(自动生成且未被手改):金额/日期/账户都对得上
        r.setAmount(new BigDecimal("5307.26"));
        r.setRecordDate(LocalDate.now().minusMonths(1));
        return r;
    }

    /** 打桩:贷款初始账户 7,第 3 期后换到账户 9(两账户都算「配置过的账户」) */
    private void stubAccountSwitch() {
        when(loanMapper.selectList(any())).thenReturn(List.of(withAccount(loanOf(1L, 120), 7L)));
        when(accountMapper.selectBatchIds(any())).thenReturn(List.of(accountOf(9L)));
        when(recordMapper.update(isNull(), any())).thenReturn(1);
        FamilyLoanEvent change = new FamilyLoanEvent();
        change.setLoanId(1L);
        change.setType("ACCOUNT_CHANGE");
        change.setEffectivePeriod(3);
        change.setAccountId(9L);
        when(eventMapper.selectList(any())).thenReturn(List.of(change));
    }

    @Test
    void syncMovesAlreadyBookedEntriesToTheNewAccount() {
        stubAccountSwitch();
        FamilyLoanRepay booked = bookedRepay(4, 7L); // 已记的期次当初扣的账户 7
        when(repayMapper.selectList(any())).thenReturn(List.of(booked));
        when(recordMapper.selectBatchIds(any())).thenReturn(List.of(recordOf(104L, 7L)));

        Map<String, Object> res = service.syncRepays(1L, syncDtoOfPeriod(4, 9L));

        // 换账户后这一期归新账户:台账与记账流水一起迁
        assertThat(res.get("created")).isEqualTo(0);
        assertThat(res.get("moved")).isEqualTo(1);
        assertThat(booked.getAccountId()).isEqualTo(9L);
        verify(repayMapper).update(isNull(), any());
        verify(recordMapper).update(isNull(), any());
    }

    @Test
    void syncKeepsUserEditedRecordAccount() {
        stubAccountSwitch();
        FamilyLoanRepay booked = bookedRepay(4, 7L);
        when(repayMapper.selectList(any())).thenReturn(List.of(booked));
        // 用户在记账本里把这笔流水改挂到账户 12:迁移不覆盖用户的选择
        when(recordMapper.selectBatchIds(any())).thenReturn(List.of(recordOf(104L, 12L)));

        service.syncRepays(1L, syncDtoOfPeriod(4, 9L));

        verify(repayMapper).update(isNull(), any()); // 台账仍是系统凭证,照实纠正
        verify(recordMapper, never()).update(any(), any());
    }

    /* ==================== 贷款信息改动后重算历史账目 ==================== */

    @Test
    void syncRecomputesBookedAmountAfterLoanChanged() {
        stubAccountSwitch();
        FamilyLoanRepay booked = bookedRepay(4, 7L); // 上次记账按旧利率 5307.26
        when(repayMapper.selectList(any())).thenReturn(List.of(booked));
        when(recordMapper.selectBatchIds(any())).thenReturn(List.of(recordOf(104L, 7L)));

        // 补录了 1 月 1 日的利率调整后,这一期应改为新利率算出的金额
        Map<String, Object> res = service.syncRepays(1L, syncDtoOfPeriod(4, 9L, "5100.00"));

        assertThat(res.get("created")).isEqualTo(0);
        assertThat(res.get("adjusted")).isEqualTo(1);
        assertThat(booked.getAmount()).isEqualByComparingTo("5100.00");
        verify(repayMapper).update(isNull(), any()); // 台账快照跟着新计划走
        verify(recordMapper).update(isNull(), any()); // 自动生成的流水一起改金额
    }

    @Test
    void syncKeepsUserEditedRecordAmount() {
        stubAccountSwitch();
        FamilyLoanRepay booked = bookedRepay(4, 7L);
        when(repayMapper.selectList(any())).thenReturn(List.of(booked));
        BookRecord edited = recordOf(104L, 7L);
        edited.setAmount(new BigDecimal("5288.88")); // 用户核对账单后手改过金额
        when(recordMapper.selectBatchIds(any())).thenReturn(List.of(edited));

        Map<String, Object> res = service.syncRepays(1L, syncDtoOfPeriod(4, 9L, "5100.00"));

        assertThat(res.get("adjusted")).isEqualTo(0);
        verify(recordMapper, never()).update(any(), any());
    }

    @Test
    void syncUsesServerPlanEvenWhenClientSentOldAmounts() {
        stubSyncContext();
        FamilyLoan loan = withAccount(loanOf(1L, 120), 7L);
        when(loanMapper.selectList(any())).thenReturn(List.of(loan));
        var request = syncDto(7L, LocalDate.now(), "1.00");
        request.setItems(List.of(request.getItems().getFirst(), request.getItems().getFirst()));
        assertThat(service.syncRepays(1L, request)).containsEntry("created", 1);
        ArgumentCaptor<BookRecord> record = ArgumentCaptor.forClass(BookRecord.class);
        verify(recordMapper).insert(record.capture());
        assertThat(record.getValue().getAmount()).isEqualByComparingTo("5100.00");
        assertThat(record.getValue().getRecordDate()).isEqualTo(loan.getFirstPayDate());
    }

    @Test
    void syncRejectsPreviouslyConfiguredButStaleAccount() {
        stubAccountSwitch();
        assertThatThrownBy(() -> service.syncRepays(1L, syncDtoOfPeriod(4, 7L)))
                .isInstanceOf(BizException.class).hasMessageContaining("还款账户");
        verify(recordMapper, never()).insert(any(BookRecord.class));
    }

    @Test
    void reconcileSkipsUnboundFutureAndDeletedPayments() {
        stubSyncContext();
        FamilyLoan loan = withAccount(loanOf(1L, 120), 7L);
        loan.setFirstPayDate(LocalDate.now());
        when(loanMapper.selectList(any())).thenReturn(List.of(loan, loanOf(2L, 120)));
        when(repayMapper.selectList(any())).thenReturn(List.of(bookedRepay(1, 7L)));
        when(recordMapper.selectBatchIds(any())).thenReturn(List.of());
        assertThat(service.reconcile(1L)).containsEntry("created", 0).containsEntry("adjusted", 0);
        verify(recordMapper, never()).insert(any(BookRecord.class));
        verify(recordMapper, never()).update(any(), any());
    }

    @Test
    void reconcileBooksTodayOnlyOnceAndHandlesUniqueKeyRace() {
        stubSyncContext();
        FamilyLoan loan = withAccount(loanOf(1L, 120), 7L);
        loan.setFirstPayDate(LocalDate.now());
        when(loanMapper.selectList(any())).thenReturn(List.of(loan));
        when(repayMapper.insert(any(FamilyLoanRepay.class))).thenReturn(1)
                .thenThrow(new org.springframework.dao.DuplicateKeyException("concurrent insert"));
        assertThat(service.reconcile(1L)).containsEntry("created", 1);
        assertThat(service.reconcile(1L)).containsEntry("created", 0);
        verify(recordMapper).insert(any(BookRecord.class));
    }

    private LoanRecordController controller(String level) {
        SecurityHelper helper = mock(SecurityHelper.class);
        when(helper.current()).thenReturn(new LoginUser(9L, "loan", "MEMBER", 1L));
        BookPermissionMapper permissions = mock(BookPermissionMapper.class);
        BookPermission rule = new BookPermission();
        rule.setPermLevel(level);
        when(permissions.selectList(any())).thenReturn(List.of(rule));
        return new LoanRecordController(service, new BookPermissionService(permissions, null, userMapper), helper);
    }

    @Test
    void hiddenBookReturnsLoanMathWithoutAccountOrBookingMetadata() {
        stubAccountSwitch();
        var controller = controller("NONE");
        for (boolean extended : List.of(false, true)) {
            var view = controller.list(extended).getData().getFirst();
            assertThat(view).containsEntry("accountId", null).containsEntry("accountName", null)
                    .containsEntry("bookedPeriods", List.of()).containsEntry("events", List.of());
            if (extended) {
                var ledger = (LoanLedger) view.get("ledger");
                assertThat(ledger.rows()).hasSize(120).allMatch(r -> r.accountId() == null);
            } else {
                assertThat(view).doesNotContainKeys("ledger", "paidPeriods", "asOf");
            }
        }
        verify(accountMapper, never()).selectBatchIds(any());
        verify(repayMapper, never()).selectBookedPeriods(any());
        assertThatThrownBy(controller::netWorth).isInstanceOf(BizException.class);
        verify(accounts, never()).list(any());
        verify(finance, never()).list(any());
    }

    @Test
    void hiddenAndReadOnlyCannotReconcileOrCreateNewBindings() {
        for (String level : List.of("NONE", "READ")) {
            var controller = controller(level);
            assertThatThrownBy(controller::reconcile).isInstanceOf(BizException.class);
            assertThatThrownBy(() -> controller.syncRepays(syncDtoOfPeriod(1, 7L))).isInstanceOf(BizException.class);
            assertThatThrownBy(() -> controller.create(dto("4.9", accountChange(1, 7L))))
                    .isInstanceOf(BizException.class).hasMessageContaining("权限");
        }
        verify(loanMapper, never()).selectList(any());
        verify(loanMapper, never()).insert(any(FamilyLoan.class));
        verify(recordMapper, never()).insert(any(BookRecord.class));
        assertThat(controller("READ").netWorth().getData()).containsEntry("available", true);
    }

    @Test
    void protectedLoanEditPreservesStoredAccountAndEvents() {
        when(loanMapper.selectById(1L)).thenReturn(withAccount(loanOf(1L, 120), 7L));
        var form = dto("4.9", accountChange(3, 8L));
        form.setAccountId(8L);
        controller("READ").update(1L, form);
        verify(eventMapper).deleteByLoanId(1L, false);
        verify(eventMapper, never()).insert(any(FamilyLoanEvent.class));
        verify(accountMapper, never()).selectBatchIds(any());
        var update = ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper.class);
        verify(loanMapper).update(isNull(), update.capture());
        assertThat(update.getValue().getSqlSet()).doesNotContain("account_id");
    }

    @Test
    void concurrentEditBetweenFetchAndConditionalWriteIsNotReportedAsMoved() {
        stubAccountSwitch();
        when(repayMapper.selectList(any())).thenReturn(List.of(bookedRepay(4, 7L)));
        when(recordMapper.selectBatchIds(any())).thenReturn(List.of(recordOf(104L, 7L)));
        when(recordMapper.update(isNull(), any())).thenReturn(0);
        assertThat(service.syncRepays(1L, syncDtoOfPeriod(4, 9L)))
                .containsEntry("created", 0).containsEntry("moved", 0).containsEntry("adjusted", 0);
        verify(recordMapper, never()).insert(any(BookRecord.class));
        verify(recordMapper).update(isNull(), any());
    }

    @Test
    void netWorthIncludesMaturedButNotRedeemedOrCancelled() {
        FamilyLoan loan = loanOf(1L, 2);
        loan.setFirstPayDate(LocalDate.now());
        when(loanMapper.selectList(any())).thenReturn(List.of(loan));
        when(accounts.list(1L)).thenReturn(List.of(Map.of("balance", new BigDecimal("2200.32"))));
        when(finance.list(1L)).thenReturn(List.of(
                Map.of("status", "HOLDING", "principal", new BigDecimal("1234.56")),
                Map.of("status", "MATURED", "principal", new BigDecimal("5000.00")),
                Map.of("status", "CANCELLED", "principal", new BigDecimal("50.00")),
                Map.of("status", "REDEEMED", "principal", new BigDecimal("10.00"))));
        var result = service.netWorth(1L);
        assertThat(result).containsEntry("available", true);
        assertThat((BigDecimal) result.get("net")).isEqualByComparingTo("3334.88");
        loan.setFirstPayment(BigDecimal.ONE);
        loan.setRate(BigDecimal.TEN);
        assertThat(service.netWorth(1L)).containsEntry("available", false).doesNotContainKey("net");
    }

    /** 指定期次与账户的同步表单(换账户场景要落在被迁移的那一期上) */
    private LoanRepaySyncDTO syncDtoOfPeriod(int period, Long accountId) {
        return syncDtoOfPeriod(period, accountId, "5307.26");
    }

    /** 指定期次、账户与金额(贷款信息改动后重算历史账目用) */
    private LoanRepaySyncDTO syncDtoOfPeriod(int period, Long accountId, String amount) {
        LoanRepaySyncDTO d = syncDto(accountId, LocalDate.now().minusDays(1), amount);
        d.getItems().get(0).setPeriod(period);
        return d;
    }

    private FamilyLoan withAccount(FamilyLoan loan, Long accountId) {
        loan.setAccountId(accountId);
        return loan;
    }
}
