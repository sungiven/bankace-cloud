package com.bankace.common.idempotency;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 消费幂等：processed_event 去重记录与业务动作处于同一事务，动作失败则去重记录一并回滚。 */
public class IdempotentHandler {
    private final JdbcTemplate jdbc;

    public IdempotentHandler(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** @return true 表示首次处理并已执行 action；false 表示重复事件，未执行。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean handleOnce(String consumer, UUID eventId, Runnable action) {
        int n = jdbc.update("INSERT INTO processed_event (consumer, event_id) VALUES (?, ?) "
                + "ON CONFLICT DO NOTHING", consumer, eventId);
        if (n == 0) {
            return false;
        }
        action.run();
        return true;
    }
}
