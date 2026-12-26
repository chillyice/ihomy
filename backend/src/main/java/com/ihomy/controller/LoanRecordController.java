package com.ihomy.controller;

import com.ihomy.annotation.OperationLog;
import com.ihomy.annotation.RequirePermission;
import com.ihomy.common.Result;
import com.ihomy.dto.FamilyLoanDTO;
import com.ihomy.dto.LoanRepaySyncDTO;
import com.ihomy.security.LoginUser;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.BookPermissionService;
import com.ihomy.service.LoanRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 家庭贷款记录接口:登记真实贷款与事件时间轴(利率调整/提前还款/换还款账户),
 * 已保存的贷款按服务端时间轴生成流水，授权成员可对账已到期的还款。
 */
@Tag(name = "家庭贷款记录")
@RestController
@RequestMapping("/loan")
@RequiredArgsConstructor
public class LoanRecordController {

    private final LoanRecordService loanRecordService;
    private final BookPermissionService bookPermissionService;
    private final SecurityHelper securityHelper;

    @Operation(summary = "贷款记录列表(含事件时间轴与已记账期次)")
    @RequirePermission("loan:view")
    @GetMapping("/list")
    public Result<List<Map<String, Object>>> list(@RequestParam(defaultValue = "false") boolean ledger) {
        LoginUser user = securityHelper.current();
        boolean canReadBook = bookPermissionService.canRead(bookPermissionService.levelOf(user));
        return Result.success(loanRecordService.list(user.getFamilyId(), ledger, canReadBook));
    }

    @Operation(summary = "家庭净资产与同日资产负债分项")
    @RequirePermission("loan:view")
    @GetMapping("/net-worth")
    public Result<Map<String, Object>> netWorth() {
        LoginUser user = securityHelper.current();
        bookPermissionService.requireRead(user);
        return Result.success(loanRecordService.netWorth(user.getFamilyId()));
    }

    /** 沿用旧同步接口的高频幂等调用方式，账户、分期和金额均由已保存的计划决定。 */
    @Operation(summary = "按已保存贷款对账到期月供")
    @RequirePermission("loan:view")
    @PostMapping("/repay/reconcile")
    public Result<Map<String, Object>> reconcile() {
        LoginUser user = securityHelper.current();
        bookPermissionService.requireWrite(user);
        return Result.success(loanRecordService.reconcile(user.getFamilyId()));
    }

    @Operation(summary = "新增贷款记录")
    @RequirePermission("loan:manage")
    @OperationLog(module = "LOAN", operationType = "CREATE", description = "新增贷款记录")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody FamilyLoanDTO dto) {
        LoginUser user = securityHelper.current();
        boolean canBind = bookPermissionService.canWrite(bookPermissionService.levelOf(user));
        return Result.success(loanRecordService.create(user.getUserId(), user.getFamilyId(), canBind, dto));
    }

    @Operation(summary = "编辑贷款记录(事件时间轴整体替换)")
    @RequirePermission("loan:manage")
    @OperationLog(module = "LOAN", operationType = "UPDATE", description = "编辑贷款记录")
    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody FamilyLoanDTO dto) {
        LoginUser user = securityHelper.current();
        boolean canBind = bookPermissionService.canWrite(bookPermissionService.levelOf(user));
        loanRecordService.update(id, user.getFamilyId(), canBind, dto);
        return Result.success();
    }

    @Operation(summary = "删除贷款记录")
    @RequirePermission("loan:manage")
    @OperationLog(module = "LOAN", operationType = "DELETE", description = "删除贷款记录")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        LoginUser user = securityHelper.current();
        loanRecordService.delete(id, user.getFamilyId());
        return Result.success();
    }

    /** 旧客户端的补偿接口，后端按已保存的计划重新计算。 */
    @Operation(summary = "同步贷款还款记账(补记已到期期次;换账户后把已记账目迁到新账户)")
    @RequirePermission("loan:view")
    @PostMapping("/repay/sync")
    public Result<Map<String, Object>> syncRepays(@Valid @RequestBody LoanRepaySyncDTO dto) {
        LoginUser user = securityHelper.current();
        // 自动记账 = 写家庭账本,只读档位不生成(避免只读成员把账本改出窟窿)
        bookPermissionService.requireWrite(user);
        return Result.success(loanRecordService.syncRepays(user.getFamilyId(), dto));
    }
}
