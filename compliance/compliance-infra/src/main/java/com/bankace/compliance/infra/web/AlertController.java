package com.bankace.compliance.infra.web;

import com.bankace.common.security.CurrentUsers;
import com.bankace.common.security.Module;
import com.bankace.common.security.PermissionLevel;
import com.bankace.common.security.RequirePermission;
import com.bankace.compliance.application.PageQuery;
import com.bankace.compliance.application.alert.AlertQueryService;
import com.bankace.compliance.application.alert.AlertWorkflowService;
import com.bankace.compliance.domain.alert.AlertStatus;
import com.bankace.compliance.domain.alert.Disposition;
import com.bankace.compliance.infra.web.AlertViews.AlertDetail;
import com.bankace.compliance.infra.web.AlertViews.AlertSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AlertController {
    private final AlertQueryService query;
    private final AlertWorkflowService workflow;

    public AlertController(AlertQueryService query, AlertWorkflowService workflow) {
        this.query = query;
        this.workflow = workflow;
    }

    public record NoteRequest(@NotBlank @Size(max = 1000) String comment) {}

    public record CloseRequest(@NotNull Disposition disposition, @NotBlank @Size(max = 1000) String comment) {}

    @GetMapping("/alerts")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.VIEW)
    public List<AlertSummary> list(@RequestParam(required = false) AlertStatus status,
            @RequestParam(required = false) String rule, @RequestParam(required = false) String subject,
            @RequestParam(required = false) String sourceRef, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return query.list(status, rule, subject, sourceRef, PageQuery.of(page, size)).stream()
                .map(AlertSummary::of).toList();
    }

    @GetMapping("/alerts/{alertNo}")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.VIEW)
    public AlertDetail get(@PathVariable String alertNo) {
        return AlertDetail.of(query.detail(alertNo));
    }

    @PostMapping("/alerts/{alertNo}/accept")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.OPERATE)
    public AlertDetail accept(@PathVariable String alertNo) {
        workflow.accept(alertNo, CurrentUsers.current());
        return get(alertNo);
    }

    @PostMapping("/alerts/{alertNo}/notes")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.OPERATE)
    public AlertDetail note(@PathVariable String alertNo, @Valid @RequestBody NoteRequest req) {
        workflow.note(alertNo, req.comment(), CurrentUsers.current());
        return get(alertNo);
    }

    @PostMapping("/alerts/{alertNo}/close")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.APPROVE)
    public AlertDetail close(@PathVariable String alertNo, @Valid @RequestBody CloseRequest req) {
        workflow.close(alertNo, req.disposition(), req.comment(), CurrentUsers.current());
        return get(alertNo);
    }

    @PostMapping("/alerts/{alertNo}/escalate")
    @RequirePermission(module = Module.COMPLIANCE, level = PermissionLevel.APPROVE)
    public AlertDetail escalate(@PathVariable String alertNo, @Valid @RequestBody NoteRequest req) {
        workflow.escalate(alertNo, req.comment(), CurrentUsers.current());
        return get(alertNo);
    }
}
