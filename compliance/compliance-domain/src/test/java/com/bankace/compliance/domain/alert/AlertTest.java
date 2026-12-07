package com.bankace.compliance.domain.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.error.BusinessException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** 告警聚合：状态机 OPEN → IN_PROGRESS → CLOSED / ESCALATED、受理人校验、审计记录。纯 Java，不起 Spring。 */
class AlertTest {
    private static final Instant T0 = Instant.parse("2026-12-07T01:00:00Z");
    private static final Instant T1 = Instant.parse("2026-12-07T02:00:00Z");
    private static final AlertActor ZHAOMIN = new AlertActor("U-1005", "赵敏", "COMPLIANCE_OFFICER", false);
    private static final AlertActor OTHER = new AlertActor("U-1099", "otherofficer", "COMPLIANCE_OFFICER", false);
    private static final AlertActor ADMIN = new AlertActor("U-1006", "admin", "SYS_ADMIN", true);

    private static Alert openAlert() {
        return Alert.restore(42L, "ALT-2026-1", "R-LARGE", "CP-1", "MEDIUM", AlertStatus.OPEN,
                new BigDecimal("1085000"), 1, null, null, null, T0, T0, 0L);
    }

    private static Alert inProgress() {
        Alert a = openAlert();
        a.accept(ZHAOMIN, T0);
        return a;
    }

    private static void assertCode(Runnable r, String code) {
        assertThatThrownBy(r::run).isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getCode().code()).isEqualTo(code));
    }

    @Test
    void acceptMovesOpenToInProgressAndRecordsAudit() {
        Alert a = openAlert();
        AlertAction act = a.accept(ZHAOMIN, T1);

        assertThat(a.status()).isEqualTo(AlertStatus.IN_PROGRESS);
        assertThat(a.assigneeId()).isEqualTo("U-1005");
        assertThat(a.assigneeName()).isEqualTo("赵敏");
        assertThat(a.updatedAt()).isEqualTo(T1);
        assertThat(act).isEqualTo(new AlertAction(null, 42L, AlertActionType.ACCEPT, "U-1005", "赵敏",
                "COMPLIANCE_OFFICER", null, T1));
    }

    @Test
    void acceptOnInProgressIsStateConflict() {
        Alert a = inProgress();
        assertCode(() -> a.accept(OTHER, T1), "CMP-4091");
        assertThat(a.assigneeId()).isEqualTo("U-1005");
    }

    @Test
    void nonAssigneeNonAdminCannotClose() {
        Alert a = inProgress();
        assertCode(() -> a.close(OTHER, Disposition.EXPLAINED, "x", T1), "CMP-4031");
        assertCode(() -> a.escalate(OTHER, "x", T1), "CMP-4031");
        assertCode(() -> a.note(OTHER, "x", T1), "CMP-4031");
        assertThat(a.status()).isEqualTo(AlertStatus.IN_PROGRESS);
    }

    @Test
    void assigneeAndAdminCanClose() {
        Alert mine = inProgress();
        AlertAction act = mine.close(ZHAOMIN, Disposition.EXPLAINED, "贸易背景真实", T1);
        assertThat(mine.status()).isEqualTo(AlertStatus.CLOSED);
        assertThat(mine.disposition()).isEqualTo(Disposition.EXPLAINED);
        assertThat(act.action()).isEqualTo(AlertActionType.CLOSE);
        assertThat(act.comment()).isEqualTo("[EXPLAINED] 贸易背景真实");

        Alert other = inProgress();
        AlertAction byAdmin = other.close(ADMIN, Disposition.NO_FURTHER_ACTION, "无需跟进", T1);
        assertThat(other.status()).isEqualTo(AlertStatus.CLOSED);
        assertThat(byAdmin.actorName()).isEqualTo("admin");
        assertThat(byAdmin.role()).isEqualTo("SYS_ADMIN");
    }

    @Test
    void closeRequiresDisposition() {
        Alert a = inProgress();
        assertCode(() -> a.close(ZHAOMIN, null, "x", T1), "COM-4000");
        assertThat(a.status()).isEqualTo(AlertStatus.IN_PROGRESS);
    }

    @Test
    void escalatedAlertRejectsEveryAction() {
        Alert a = inProgress();
        AlertAction esc = a.escalate(ZHAOMIN, "疑似拆分，上报", T1);
        assertThat(a.status()).isEqualTo(AlertStatus.ESCALATED);
        assertThat(esc.action()).isEqualTo(AlertActionType.ESCALATE);

        assertCode(() -> a.accept(ZHAOMIN, T1), "CMP-4091");
        assertCode(() -> a.note(ZHAOMIN, "x", T1), "CMP-4091");
        assertCode(() -> a.close(ZHAOMIN, Disposition.EXPLAINED, "x", T1), "CMP-4091");
        assertCode(() -> a.escalate(ZHAOMIN, "x", T1), "CMP-4091");
        assertCode(() -> a.close(ADMIN, Disposition.EXPLAINED, "x", T1), "CMP-4091");
    }

    @Test
    void openAlertRejectsCloseAndEscalateButAllowsAnyoneToNote() {
        Alert a = openAlert();
        assertCode(() -> a.close(ZHAOMIN, Disposition.EXPLAINED, "x", T1), "CMP-4091");
        assertCode(() -> a.escalate(ZHAOMIN, "x", T1), "CMP-4091");
        AlertAction note = a.note(OTHER, "先看一下", T1);
        assertThat(note.action()).isEqualTo(AlertActionType.NOTE);
        assertThat(note.comment()).isEqualTo("先看一下");
        assertThat(a.status()).isEqualTo(AlertStatus.OPEN);
    }

    @Test
    void missingRoleIsRecordedAsUnknown() {
        Alert a = openAlert();
        AlertAction act = a.accept(new AlertActor("U-9", "nobody", null, false), T1);
        assertThat(act.role()).isEqualTo("UNKNOWN");
    }

    @Test
    void newAlertAccumulatesTxnsAndSystemAudit() {
        Alert a = Alert.open(Alert.number(LocalDate.of(2026, 12, 7).getYear(), 7), "R-STRUCT", "CP-1", "HIGH", T0);
        assertThat(a.alertNo()).isEqualTo("ALT-2026-7");
        assertThat(a.status()).isEqualTo(AlertStatus.OPEN);
        assertThat(a.totalUsdAmount()).isEqualByComparingTo("0");
        a.addTxn(new BigDecimal("960000"), T1);
        a.addTxn(new BigDecimal("970000"), T1);
        assertThat(a.txnCount()).isEqualTo(2);
        assertThat(a.totalUsdAmount()).isEqualByComparingTo("1930000");
        assertThat(a.updatedAt()).isEqualTo(T1);

        AlertAction sys = AlertAction.system(5L, AlertActionType.ATTACH_TXN, "追加流水 FX-1", T1);
        assertThat(sys).isEqualTo(new AlertAction(null, 5L, AlertActionType.ATTACH_TXN, "system", "system",
                "SYSTEM", "追加流水 FX-1", T1));
    }
}
