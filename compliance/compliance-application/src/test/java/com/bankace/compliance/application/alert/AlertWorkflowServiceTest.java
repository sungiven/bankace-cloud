package com.bankace.compliance.application.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.error.BusinessException;
import com.bankace.common.security.CurrentUser;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.compliance.application.PageQuery;
import com.bankace.compliance.application.port.AlertActionRepository;
import com.bankace.compliance.application.port.AlertRepository;
import com.bankace.compliance.domain.alert.Alert;
import com.bankace.compliance.domain.alert.AlertAction;
import com.bankace.compliance.domain.alert.AlertActionType;
import com.bankace.compliance.domain.alert.AlertActor;
import com.bankace.compliance.domain.alert.AlertStatus;
import com.bankace.compliance.domain.alert.Disposition;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AlertWorkflowServiceTest {
    private final Map<String, Alert> store = new HashMap<>();
    private final List<Alert> saved = new ArrayList<>();
    private final List<AlertAction> audit = new ArrayList<>();

    private final AlertRepository alerts = new AlertRepository() {
        public Optional<Alert> findByAlertNo(String alertNo) { return Optional.ofNullable(store.get(alertNo)); }
        public Optional<Alert> findByAlertNoForUpdate(String alertNo) { return findByAlertNo(alertNo); }
        public List<Alert> findActiveForUpdate(String ruleCode, String subjectCode) { return List.of(); }
        public Alert save(Alert alert) { saved.add(alert); return alert; }
        public List<Alert> search(AlertStatus s, String r, String sub, String ref, PageQuery p) { return List.of(); }
    };
    private final AlertActionRepository actions = new AlertActionRepository() {
        public void append(AlertAction action) { audit.add(action); }
        public List<AlertAction> findByAlertId(long alertId) { return List.of(); }
    };
    private final AlertWorkflowService service = new AlertWorkflowService(alerts, actions);

    private static CurrentUser user(String id, String username, String name, List<String> roles, PermissionLevel lvl) {
        return new CurrentUser(id, username, name, roles, Map.of(Module.COMPLIANCE, lvl));
    }

    private void seed(String alertNo) {
        Instant t = Instant.parse("2026-12-07T01:00:00Z");
        store.put(alertNo, Alert.restore(7L, alertNo, "R-LARGE", "CP-1", "MEDIUM", AlertStatus.OPEN,
                new BigDecimal("1085000"), 1, null, null, null, t, t, 0L));
    }

    @Test
    void actorUsesDisplayNamePrimaryRoleAndComplianceAdminLevel() {
        assertThat(AlertWorkflowService.actorOf(user("U-1005", "zhaomin", "赵敏", List.of("COMPLIANCE_OFFICER"),
                PermissionLevel.APPROVE))).isEqualTo(new AlertActor("U-1005", "赵敏", "COMPLIANCE_OFFICER", false));
        // name 空白回退 username；无角色 → null（领域记 UNKNOWN）；ADMIN 级为管理员
        assertThat(AlertWorkflowService.actorOf(user("U-1006", "admin", " ", List.of(), PermissionLevel.ADMIN)))
                .isEqualTo(new AlertActor("U-1006", "admin", null, true));
    }

    @Test
    void acceptSavesAlertAndAppendsAudit() {
        seed("ALT-1");
        service.accept("ALT-1", user("U-1005", "zhaomin", "赵敏", List.of("COMPLIANCE_OFFICER"),
                PermissionLevel.OPERATE));
        assertThat(saved).singleElement().satisfies(a -> {
            assertThat(a.status()).isEqualTo(AlertStatus.IN_PROGRESS);
            assertThat(a.assigneeName()).isEqualTo("赵敏");
        });
        assertThat(audit).singleElement().satisfies(x -> {
            assertThat(x.alertId()).isEqualTo(7L);
            assertThat(x.action()).isEqualTo(AlertActionType.ACCEPT);
            assertThat(x.actorName()).isEqualTo("赵敏");
        });
    }

    @Test
    void adminClosesOthersAlert() {
        seed("ALT-2");
        service.accept("ALT-2", user("U-1005", "zhaomin", "赵敏", List.of("COMPLIANCE_OFFICER"),
                PermissionLevel.APPROVE));
        service.close("ALT-2", Disposition.FALSE_POSITIVE, "误报", user("U-1006", "admin", null,
                List.of("SYS_ADMIN"), PermissionLevel.ADMIN));
        assertThat(store.get("ALT-2").status()).isEqualTo(AlertStatus.CLOSED);
        assertThat(audit).extracting(AlertAction::action).containsExactly(AlertActionType.ACCEPT,
                AlertActionType.CLOSE);
    }

    @Test
    void unknownAlertIsCmp4041AndNothingWritten() {
        assertThatThrownBy(() -> service.note("ALT-NOPE", "x", user("U-1", "u", "u", List.of(),
                PermissionLevel.OPERATE)))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getCode().code()).isEqualTo("CMP-4041"));
        assertThat(saved).isEmpty();
        assertThat(audit).isEmpty();
    }
}
