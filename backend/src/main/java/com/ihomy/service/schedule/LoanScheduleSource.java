package com.ihomy.service.schedule;

import com.ihomy.common.LoanLedger;
import com.ihomy.entity.FamilyLoan;
import com.ihomy.security.SecurityHelper;
import com.ihomy.service.LoanRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 贷款还款日只读来源。按已保存的分期计划展开，提前结清或缩期后移除多余的还款提醒。
 * 展示需 {@code loan:view}(与 /loan/list 一致),无权限时整段跳过。
 */
@Component
@Order(10)
@RequiredArgsConstructor
public class LoanScheduleSource implements ScheduleSourceProvider {

    private final LoanRecordService loanRecordService;
    private final SecurityHelper securityHelper;

    @Override
    public String source() {
        return "LOAN";
    }

    @Override
    public boolean available(Long familyId) {
        return familyId != null && securityHelper.hasPermission("loan:view");
    }

    @Override
    public void append(Long familyId, LocalDate from, LocalDate to, List<Map<String, Object>> items) {
        for (LoanRecordService.SavedPlan plan : loanRecordService.plans(familyId)) {
            FamilyLoan loan = plan.loan();
            if (loan.getFirstPayDate() == null || !plan.ledger().valid()) continue;
            for (LoanLedger.Row row : plan.ledger().rows()) {
                LocalDate due = row.dueDate();
                if (due.isBefore(from)) continue;
                if (due.isAfter(to)) break;
                Map<String, Object> item = ScheduleSourceProvider.readOnlyItem(
                        source(), loan.getId(), loan.getName(), due, "/book?tab=loan");
                item.put("period", row.period());
                item.put("periods", plan.ledger().rows().size());
                items.add(item);
            }
        }
    }

}
