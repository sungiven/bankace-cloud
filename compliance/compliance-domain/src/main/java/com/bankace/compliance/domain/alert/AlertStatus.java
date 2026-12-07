package com.bankace.compliance.domain.alert;

import java.util.List;

/** OPEN → IN_PROGRESS → CLOSED / ESCALATED。OPEN、IN_PROGRESS 为"活动"状态，可被归并追加流水。 */
public enum AlertStatus {
    OPEN, IN_PROGRESS, CLOSED, ESCALATED;

    public static final List<AlertStatus> ACTIVE = List.of(OPEN, IN_PROGRESS);
}
