package com.ihomy.common;

import com.ihomy.entity.FamilyLoan;
import com.ihomy.entity.FamilyLoanEvent;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 已保存贷款的分期计划。金额内部用整数分，输出元。利率为年百分数，
 * 每期利息、月供和过渡期利息各自取整到分，与 Web 试算的舍入位置相同。
 * 事件发生在第 N 期还款之后。同期按调息、换卡、提前还款排序，同类按写入顺序。
 */
public record LoanLedger(boolean valid, String error, String method, int months, int firstDays,
                         BigDecimal firstPayment, List<Row> rows, List<Segment> segments,
                         boolean settled, int settledAt, Summary summary, Baseline baseline, Delta delta) {

    public record Row(int period, LocalDate dueDate, Long accountId, double rate, BigDecimal payment,
                      BigDecimal principal, BigDecimal interest, BigDecimal balance, int days, boolean transition,
                      BigDecimal prepayInterest, int prepayDays, List<Map<String, Object>> events,
                      boolean rateChanged, boolean prepaid) {}

    public record Segment(int fromPeriod, int toPeriod, double rate, BigDecimal payment, BigDecimal firstPayment,
                          BigDecimal transitionPayment, BigDecimal lastPayment, BigDecimal interest, BigDecimal principal) {}

    public record Summary(int months, int periods, boolean settled, int settledAt, BigDecimal firstPayment,
                          BigDecimal lastPayment, BigDecimal totalPayment, BigDecimal totalPrincipal,
                          BigDecimal totalInterest, double interestRatio, BigDecimal prepaidTotal,
                          BigDecimal prepayInterest, double currentRate) {}

    public record Baseline(int periods, int settledAt, BigDecimal totalPayment, BigDecimal totalInterest) {}

    public record Delta(BigDecimal rateImpact, BigDecimal prepaySaved, BigDecimal totalDiff) {}

    public int paidPeriods(LocalDate asOf) {
        int paid = 0;
        for (Row row : rows) {
            if (row.dueDate == null || row.dueDate.isAfter(asOf)) break;
            paid++;
        }
        return paid;
    }

    public BigDecimal remaining(LocalDate asOf) {
        int paid = paidPeriods(asOf);
        return paid == 0 ? summary.totalPrincipal.add(summary.prepaidTotal) : rows.get(paid - 1).balance;
    }

    public static LoanLedger calculate(FamilyLoan loan, List<FamilyLoanEvent> events) {
        return calculate(loan, events, true);
    }

    public static LoanLedger calculate(FamilyLoan loan, List<FamilyLoanEvent> events, boolean includeAccounts) {
        if (!includeAccounts) {
            events = events.stream().filter(e -> !"ACCOUNT_CHANGE".equals(e.getType())).toList();
        }
        int days = daysBetween(loan.getLoanDate(), loan.getFirstPayDate());
        int firstDays = days == 0 ? 30 : days;
        if (days < 0 || days > 366) return invalid(loan, firstDays, "BAD_FIRST_DAYS");
        if (loan.getMonths() == null || loan.getMonths() <= 0 || loan.getMonths() > 1200) {
            return invalid(loan, firstDays, "BAD_PERIODS");
        }
        if (cents(loan.getAmount()) <= 0) return invalid(loan, firstDays, "NO_AMOUNT");
        if (loan.getRate() == null || loan.getRate().signum() < 0) return invalid(loan, firstDays, "BAD_EVENT_VALUE");
        long firstPayment = cents(loan.getFirstPayment());
        if (firstPayment > 0 && firstPayment <= interest(cents(loan.getAmount()), loan.getRate().doubleValue(), firstDays)) {
            return invalid(loan, firstDays, "FIRST_PAYMENT_TOO_LOW");
        }
        for (FamilyLoanEvent event : events) {
            Integer period = event.getEffectivePeriod();
            if (period == null || period < 1 || period > loan.getMonths()) return invalid(loan, firstDays, "BAD_EVENT_PERIOD");
            if (!validEvent(event)) return invalid(loan, firstDays, "BAD_EVENT_VALUE");
        }
        List<FamilyLoanEvent> ordered = events.stream()
                .sorted(Comparator.comparing(FamilyLoanEvent::getEffectivePeriod)
                        .thenComparingInt(e -> switch (e.getType()) {
                            case "RATE_CHANGE" -> 0;
                            case "ACCOUNT_CHANGE" -> 1;
                            default -> 2;
                        })
                        .thenComparing(FamilyLoanEvent::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        List<Row> rows = new Plan(loan, firstDays, includeAccounts ? loan.getAccountId() : null).run(ordered);
        if (rows.isEmpty()) return invalid(loan, firstDays, "PAYMENT_TOO_LOW");

        List<FamilyLoanEvent> rates = ordered.stream().filter(e -> "RATE_CHANGE".equals(e.getType())).toList();
        BigDecimal principal = rows.stream().map(Row::principal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal prepaid = loan.getAmount().subtract(principal);
        List<Row> rateOnly = prepaid.signum() == 0 ? rows : new Plan(loan, firstDays, null).run(rates);
        List<Row> base = rates.isEmpty() ? rateOnly : new Plan(loan, firstDays, null).run(List.of());
        BigDecimal actualInterest = totalInterest(rows);
        BigDecimal baseInterest = totalInterest(base);
        BigDecimal rateInterest = totalInterest(rateOnly);
        BigDecimal extra = rows.stream().map(Row::prepayInterest).reduce(BigDecimal.ZERO, BigDecimal::add);
        Summary summary = new Summary(rows.size(), rows.size(), true, rows.size(),
                rows.getFirst().payment, rows.getLast().payment, principal.add(actualInterest), principal,
                actualInterest, actualInterest.doubleValue() / principal.doubleValue(), prepaid, extra, rows.getLast().rate);
        Baseline baseline = new Baseline(base.size(), base.size(), loan.getAmount().add(baseInterest), baseInterest);
        Delta delta = new Delta(rateInterest.subtract(baseInterest), rateInterest.subtract(actualInterest),
                actualInterest.subtract(baseInterest));
        return new LoanLedger(true, "", loan.getMethod(), loan.getMonths(), firstDays, yuan(firstPayment),
                rows, segments(rows), true, rows.size(), summary, baseline, delta);
    }

    private static boolean validEvent(FamilyLoanEvent event) {
        if (event.getType() == null) return false;
        return switch (event.getType()) {
            case "RATE_CHANGE" -> event.getRate() != null && event.getRate().signum() >= 0
                    && event.getRate().compareTo(BigDecimal.valueOf(100)) <= 0;
            case "ACCOUNT_CHANGE" -> true;
            case "PREPAY" -> cents(event.getAmount()) > 0;
            default -> false;
        };
    }

    private static LoanLedger invalid(FamilyLoan loan, int firstDays, String error) {
        BigDecimal zero = BigDecimal.ZERO;
        Summary empty = new Summary(0, 0, false, 0, zero, zero, zero, zero, zero, 0, zero, zero, 0);
        return new LoanLedger(false, error, loan.getMethod(), 0, firstDays, BigDecimal.ZERO,
                List.of(), List.of(), false, 0, empty, null, null);
    }

    private static List<Segment> segments(List<Row> rows) {
        List<Segment> segments = new ArrayList<>();
        int start = 0;
        while (start < rows.size()) {
            Row first = rows.get(start);
            int end = start;
            BigDecimal principal = BigDecimal.ZERO;
            BigDecimal interest = BigDecimal.ZERO;
            BigDecimal regular = null;
            while (end < rows.size() && rows.get(end).rate == first.rate) {
                Row row = rows.get(end++);
                principal = principal.add(row.principal);
                interest = interest.add(row.interest);
                if (regular == null && row.period > 1 && !row.transition && row.prepayInterest.signum() == 0) {
                    regular = row.payment;
                }
            }
            Row last = rows.get(end - 1);
            segments.add(new Segment(first.period, last.period, first.rate, regular == null ? first.payment : regular,
                    first.payment, first.transition ? first.payment : BigDecimal.ZERO, last.payment, interest, principal));
            start = end;
        }
        return segments;
    }

    private static BigDecimal totalInterest(List<Row> rows) {
        return rows.stream().map(Row::interest).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static long cents(BigDecimal amount) {
        return amount == null ? 0 : amount.movePointRight(2).longValueExact();
    }

    private static BigDecimal yuan(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    private static int daysBetween(LocalDate from, LocalDate to) {
        return from == null || to == null ? 0 : Math.toIntExact(ChronoUnit.DAYS.between(from, to));
    }

    private static long interest(long balance, double rate, int days) {
        return Math.round(balance * rate * days / 36000);
    }

    private static long monthlyInterest(long balance, double rate) {
        return Math.round(balance * (rate / 1200));
    }

    private static long payment(long balance, double rate, int count) {
        if (rate == 0) return Math.round((double) balance / count);
        double monthlyRate = rate / 1200;
        double factor = Math.pow(1 + monthlyRate, count);
        return Math.round(balance * monthlyRate * factor / (factor - 1));
    }

    /** 单次滚动计算。step 在等额本金方式下表示固定本金，等额本息下为固定月供。 */
    private static final class Plan {
        private final FamilyLoan loan;
        private final boolean equalPrincipal;
        private final int firstDays;
        private long balance;
        private long step;
        private double rate;
        private int lastPeriod;
        private Long account;
        private boolean recalculate;
        private int transitionDays;
        private double oldRate;

        private Plan(FamilyLoan loan, int firstDays, Long accountId) {
            this.loan = loan;
            this.firstDays = firstDays;
            equalPrincipal = "EQUAL_PRINCIPAL".equals(loan.getMethod());
            balance = cents(loan.getAmount());
            rate = loan.getRate().doubleValue();
            account = accountId;
            lastPeriod = loan.getMonths();
            updateStep(lastPeriod);
        }

        private void updateStep(int count) {
            step = equalPrincipal ? Math.max(1, Math.round((double) balance / count)) : payment(balance, rate, count);
        }

        private List<Row> run(List<FamilyLoanEvent> events) {
            Map<Integer, List<FamilyLoanEvent>> byPeriod = events.stream()
                    .collect(Collectors.groupingBy(FamilyLoanEvent::getEffectivePeriod));
            List<Row> rows = new ArrayList<>(lastPeriod);
            for (int period = 1; period <= lastPeriod && balance > 0; period++) {
                LocalDate due = dueDate(period);
                Long chargedAccount = account;
                double chargedRate = rate;
                boolean transition = transitionDays > 0;
                long interest = interestFor(period);
                long principal = principalFor(period, interest);
                if (principal <= 0) return List.of();
                if (period == lastPeriod || principal >= balance) principal = balance;
                balance -= principal;
                Adjustment adjustment = new Adjustment();
                if (balance > 0) {
                    applyEvents(period, byPeriod.getOrDefault(period, List.of()), adjustment);
                }
                interest += adjustment.extra;
                rows.add(new Row(period, due, chargedAccount, chargedRate, yuan(principal + interest),
                        yuan(principal), yuan(interest), yuan(balance), period == 1 ? firstDays : 0, transition,
                        yuan(adjustment.extra), adjustment.days, adjustment.flags, adjustment.changed, adjustment.prepaid));
            }
            return rows;
        }

        private LocalDate dueDate(int period) {
            return loan.getFirstPayDate() == null ? null : loan.getFirstPayDate().plusMonths(period - 1L);
        }

        private long interestFor(int period) {
            if (period == 1) return interest(balance, rate, firstDays);
            if (transitionDays == 0) return monthlyInterest(balance, rate);
            double weighted = oldRate * (30 - transitionDays) + rate * transitionDays;
            return Math.round(balance * weighted / 36000);
        }

        private long principalFor(int period, long interest) {
            if (period == 1 && cents(loan.getFirstPayment()) > 0) return cents(loan.getFirstPayment()) - interest;
            if (equalPrincipal) return step;
            if (transitionDays > 0) return step - monthlyInterest(balance, oldRate);
            return step - (period == 1 ? monthlyInterest(balance, rate) : interest);
        }

        private void applyEvents(int period, List<FamilyLoanEvent> events, Adjustment adjustment) {
            boolean changeStep = recalculate;
            boolean shorten = false;
            transitionDays = 0;
            recalculate = false;
            LocalDate accruedTo = dueDate(period);
            for (FamilyLoanEvent event : events) {
                switch (event.getType()) {
                    case "ACCOUNT_CHANGE" -> account = event.getAccountId();
                    case "RATE_CHANGE" -> {
                        int days = daysBetween(event.getTriggerDate(), dueDate(period + 1));
                        if (days > 0 && days < 30) {
                            transitionDays = days;
                            oldRate = rate;
                            recalculate = true;
                        } else {
                            changeStep = true;
                        }
                        rate = event.getRate().doubleValue();
                        adjustment.changed = true;
                        adjustment.flags.add(Map.of("type", "RATE_CHANGE", "rate", rate));
                    }
                    case "PREPAY" -> {
                        long cut = Math.min(balance, cents(event.getAmount()));
                        int days = Math.min(30, daysBetween(accruedTo, event.getTriggerDate()));
                        if (days > 0) {
                            adjustment.extra += interest(cut, rate, days);
                            adjustment.days += days;
                            accruedTo = event.getTriggerDate();
                        }
                        balance -= cut;
                        boolean reduce = "REDUCE".equals(event.getStrategy());
                        if (reduce) changeStep = true;
                        else shorten = true;
                        adjustment.prepaid = true;
                        adjustment.flags.add(Map.of("type", "PREPAY", "amount", yuan(cut),
                                "strategy", reduce ? "REDUCE" : "SHORTEN"));
                    }
                }
            }
            if (balance == 0) return;
            if (shorten) shortenTerm(period);
            if (changeStep) updateStep(lastPeriod - period);
        }

        private void shortenTerm(int period) {
            long remaining = balance;
            for (int i = period + 1; i < lastPeriod; i++) {
                long part = equalPrincipal ? step : step - monthlyInterest(remaining, rate);
                if (part <= 0) return;
                remaining -= part;
                if (remaining <= 0) {
                    lastPeriod = i;
                    return;
                }
            }
        }
    }

    private static final class Adjustment {
        final List<Map<String, Object>> flags = new ArrayList<>();
        long extra;
        int days;
        boolean changed;
        boolean prepaid;
    }
}
