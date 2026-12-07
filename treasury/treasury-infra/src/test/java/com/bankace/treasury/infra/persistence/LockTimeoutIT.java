package com.bankace.treasury.infra.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bankace.treasury.AbstractTreasuryIT;
import java.sql.Connection;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 悲观锁等待有上限（3s），超时抛 PessimisticLockingFailureException（→ GlobalExceptionHandler 409）。 */
class LockTimeoutIT extends AbstractTreasuryIT {
    @Autowired NostroAccountJpaRepository nostros;
    @Autowired PlatformTransactionManager txm;
    @Autowired DataSource dataSource;

    @Test
    void pessimisticLockWaitTimesOut() throws Exception {
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (Statement st = holder.createStatement()) {
                st.execute("SELECT * FROM treasury.nostro_account WHERE currency = 'USD' FOR UPDATE");
            }
            long t0 = System.nanoTime();
            assertThatThrownBy(() -> new TransactionTemplate(txm)
                    .executeWithoutResult(s -> nostros.findForUpdate("USD")))
                    .isInstanceOf(PessimisticLockingFailureException.class);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            assertThat(ms).isBetween(2_000L, 10_000L);
            holder.rollback();
        }
    }
}
