package com.bankace.treasury.infra.redis;

import com.bankace.common.event.EventJson;
import com.bankace.treasury.application.port.QuoteStore;
import com.bankace.treasury.domain.quote.Quote;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.time.Duration;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** 报价存 Redis（键 treasury:quote:{quoteId}，值为 Quote JSON），单次有效（取走即删，GETDEL）。 */
@Component
class RedisQuoteStore implements QuoteStore {
    static final String PREFIX = "treasury:quote:";
    private final StringRedisTemplate redis;

    RedisQuoteStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void save(Quote q, Duration ttl) {
        try {
            redis.opsForValue().set(PREFIX + q.quoteId(), EventJson.mapper().writeValueAsString(q), ttl);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public Optional<Quote> peek(String quoteId) {
        return read(redis.opsForValue().get(PREFIX + quoteId));
    }

    @Override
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
