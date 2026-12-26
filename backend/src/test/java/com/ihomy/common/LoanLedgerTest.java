package com.ihomy.common;

import com.ihomy.entity.FamilyLoan;
import com.ihomy.entity.FamilyLoanEvent;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LoanLedgerTest {
    @Test
    void matchesWebFixturesPerPeriod() {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode cases = mapper.readTree(getClass().getResourceAsStream("/loan-ledger-cases.json"));
        assertThat(cases.size()).isGreaterThanOrEqualTo(5);
        for (JsonNode sample : cases) {
            JsonNode input = sample.get("loan");
            FamilyLoan loan = mapper.treeToValue(input, FamilyLoan.class);
            List<FamilyLoanEvent> events = new ArrayList<>();
            for (JsonNode event : input.get("events")) events.add(mapper.treeToValue(event, FamilyLoanEvent.class));
            LoanLedger ledger = LoanLedger.calculate(loan, events);
            String name = sample.get("name").asString();
            assertThat(ledger.valid()).as(name).isTrue();
            assertThat(ledger.rows()).as(name).hasSize(sample.get("rows").size());
            for (JsonNode expected : sample.get("rows")) {
                int period = expected.get("period").asInt();
                LoanLedger.Row row = ledger.rows().get(period - 1);
                String label = name + " #" + period;
                assertThat(row.period()).as(label).isEqualTo(period);
                assertThat(row.dueDate()).as(label).isEqualTo(LocalDate.parse(expected.get("dueDate").asString()));
                assertThat(row.accountId()).as(label).isEqualTo(expected.get("accountId").isNull()
                        ? null : expected.get("accountId").asLong());
                assertThat(row.payment()).as(label).isEqualByComparingTo(expected.get("payment").decimalValue());
                assertThat(row.principal()).as(label).isEqualByComparingTo(expected.get("principal").decimalValue());
                assertThat(row.interest()).as(label).isEqualByComparingTo(expected.get("interest").decimalValue());
                assertThat(row.balance()).as(label).isEqualByComparingTo(expected.get("balance").decimalValue());
                assertThat(ledger.paidPeriods(row.dueDate())).as(label).isEqualTo(period);
            }
            assertThat(ledger.remaining(loan.getFirstPayDate().minusDays(1))).isEqualByComparingTo(loan.getAmount());
            assertThat(ledger.remaining(ledger.rows().getLast().dueDate())).isZero();
        }
    }

    @Test
    void transitionSeparatesRegularPaymentAndInterest() {
        FamilyLoan loan = new FamilyLoan();
        loan.setAmount(new BigDecimal("2480000"));
        loan.setRate(new BigDecimal("3.1"));
        loan.setMonths(360);
        loan.setMethod("EQUAL_INSTALLMENT");
        loan.setLoanDate(LocalDate.of(2025, 2, 17));
        loan.setFirstPayDate(LocalDate.of(2025, 3, 5));
        loan.setFirstPayment(new BigDecimal("7600.23"));
        FamilyLoanEvent change = new FamilyLoanEvent();
        change.setType("RATE_CHANGE");
        change.setEffectivePeriod(10);
        change.setRate(new BigDecimal("3.0"));
        change.setTriggerDate(LocalDate.of(2026, 1, 1));

        LoanLedger ledger = LoanLedger.calculate(loan, List.of(change));
        assertThat(ledger.rows().get(10).payment()).isEqualByComparingTo("10562.93");
        assertThat(ledger.rows().get(10).principal()).isEqualByComparingTo("4292.68");
        assertThat(ledger.rows().get(10).interest()).isEqualByComparingTo("6270.25");
        assertThat(ledger.segments().getLast().payment()).isEqualByComparingTo("10459.16");
        assertThat(ledger.segments().getLast().transitionPayment()).isEqualByComparingTo("10562.93");
    }
}
