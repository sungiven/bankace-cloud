package com.bankace.compliance.application.port;

import com.bankace.compliance.domain.rule.RuleDefinition;
import java.util.List;
import java.util.Optional;

/** 出站端口：规则定义（带乐观锁版本）。 */
public interface RuleDefinitionRepository {
    /** 全部规则，按 code 排序。 */
    List<RuleDefinition> findAll();

    Optional<RuleDefinition> findByCode(String code);

    boolean existsByCode(String code);

    /** 写回并立即刷库（并发修改 → 乐观锁冲突），返回刷库后的规则（含新版本）。 */
    RuleDefinition save(RuleDefinition rule);
}
