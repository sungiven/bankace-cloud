package com.bankace.compliance.domain.rule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.common.error.BusinessException;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuleDefinitionTest {
    private static final Instant NOW = Instant.parse("2026-12-07T03:00:00Z");

    private static RuleDefinition large() {
        return new RuleDefinition("R-LARGE", "大额", "AML", "ALERT", "MEDIUM", true, Map.of("threshold", 1000000),
                null, null, 3L);
    }

    private static void assertCode(Runnable r, String code) {
        assertThatThrownBy(r::run).isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getCode().code()).isEqualTo(code));
    }

    @Test
    void updateAppliesAndReturnsChangeRecord() {
        RuleDefinition r = large();
        RuleChange c = r.update(false, Map.of("threshold", 2000000), 3L, "U-1005", "赵敏", NOW);

        assertThat(r.enabled()).isFalse();
        assertThat(r.params()).containsEntry("threshold", 2000000);
        assertThat(r.updatedBy()).isEqualTo("赵敏");
        assertThat(r.updatedAt()).isEqualTo(NOW);
        assertThat(c).isEqualTo(new RuleChange(null, "R-LARGE", true, Map.of("threshold", 1000000), false,
                Map.of("threshold", 2000000), "U-1005", "赵敏", NOW));
    }

    @Test
    void staleVersionIsCmp4092AndNothingChanges() {
        RuleDefinition r = large();
        assertCode(() -> r.update(false, Map.of("threshold", 2000000), 2L, "U-1", "x", NOW), "CMP-4092");
        assertThat(r.enabled()).isTrue();
        assertThat(r.params()).containsEntry("threshold", 1000000);
    }

    @Test
    void absentVersionSkipsCheckButParamsAreValidated() {
        RuleDefinition r = large();
        assertCode(() -> r.update(true, Map.of("threshold", -1), null, "U-1", "x", NOW), "CMP-4001");
        assertThat(r.params()).containsEntry("threshold", 1000000);
        r.update(true, Map.of("threshold", 5), null, "U-1", "x", NOW);
        assertThat(r.params()).containsEntry("threshold", 5);
    }

    @Test
    void recordOnlyFollowsAction() {
        assertThat(large().recordOnly()).isFalse();
        assertThat(new RuleDefinition("R-ROUND", "n", "c", "RECORD_ONLY", "LOW", true, Map.of("multiple", 1), null,
                null, 0L).recordOnly()).isTrue();
    }
}
