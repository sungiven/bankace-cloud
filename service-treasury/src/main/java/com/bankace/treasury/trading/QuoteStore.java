package com.bankace.treasury.trading;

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

    public Optional<Quote> take(String quoteId) {
        String json = redis.opsForValue().getAndDelete(PREFIX + quoteId);
        if (json == null) return Optional.empty();
        try {
            return Optional.of(EventJson.mapper().readValue(json, Quote.class));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
