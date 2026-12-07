package com.bankace.treasury.application.port;

import com.bankace.treasury.domain.quote.Quote;
import java.time.Duration;
import java.util.Optional;

/** 出站端口：报价存储，单次有效（取走即删）。 */
public interface QuoteStore {
    void save(Quote quote, Duration ttl);

    /** 非破坏性读取，用于校验阶段；真正消费须调用 {@link #take}。 */
    Optional<Quote> peek(String quoteId);

    /** 原子地取出并删除。 */
    Optional<Quote> take(String quoteId);
}
