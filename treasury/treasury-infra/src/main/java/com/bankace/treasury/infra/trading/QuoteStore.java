package com.bankace.treasury.infra.trading;

import com.bankace.common.event.EventJson;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.time.Duration;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** 报价存 Redis，单次有效（取走即删，GETDEL）。 */
@Component
public class QuoteStore {
    static final String PREFIX = "treasury:quote:";
    private final StringRedisTemplate redis;

    public QuoteStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void save(Quote q, Duration ttl) {
        try {
            redis.opsForValue().set(PREFIX + q.quoteId(), EventJson.mapper().writeValueAsString(q), ttl);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 非破坏性读取（GET），用于校验阶段；真正消费须调用 take。 */
    public Optional<Quote> peek(String quoteId) {
        return read(redis.opsForValue().get(PREFIX + quoteId));
    }

    public Optional<Quote> take(String quoteId) {
        return read(redis.opsForValue().getAndDelete(PREFIX + quoteId));
    }

    private Optional<Quote> read(String json) {
        if (json == null) return Optional.empty();
        try {
            return Optional.of(EventJson.mapper().readValue(json, Quote.class));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
