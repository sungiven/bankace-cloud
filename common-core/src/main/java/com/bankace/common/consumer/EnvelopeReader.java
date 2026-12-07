package com.bankace.common.consumer;

import com.bankace.common.event.EventEnvelope;
import com.bankace.common.event.EventJson;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Optional;

/**
 * 把 Kafka 消息值（完整信封 JSON）解析为 {@link EventEnvelope}，按信封 {@code eventType} 分派到登记的 payload 类型。
 * <ul>
 *   <li>未登记的 eventType → {@link Optional#empty()}（调用方跳过并确认）；</li>
 *   <li>JSON 损坏、缺 eventId/eventType、payload 缺失或无法映射 → {@link InvalidEventException}（不重试，进死信）。</li>
 * </ul>
 */
public class EnvelopeReader {

    private final Map<String, Class<?>> payloadTypes;

    public EnvelopeReader(Map<String, Class<?>> payloadTypes) {
        this.payloadTypes = Map.copyOf(payloadTypes);
    }

    public Optional<EventEnvelope<?>> read(String json) {
        if (json == null || json.isBlank()) {
            throw new InvalidEventException("empty event value");
        }
        ObjectMapper mapper = EventJson.mapper();
        JsonNode root;
        try {
            root = mapper.readTree(json);
        } catch (JsonProcessingException e) {
            throw new InvalidEventException("malformed event JSON: " + e.getOriginalMessage(), e);
        }
        if (root == null || !root.isObject()) {
            throw new InvalidEventException("event JSON is not an object");
        }
        String eventType = text(root, "eventType");
        if (eventType == null) {
            throw new InvalidEventException("missing eventType");
        }
        if (text(root, "eventId") == null) {
            throw new InvalidEventException("missing eventId (eventType=" + eventType + ")");
        }
        Class<?> payloadClass = payloadTypes.get(eventType);
        if (payloadClass == null) {
            return Optional.empty();
        }
        JsonNode payload = root.get("payload");
        if (payload == null || payload.isNull()) {
            throw new InvalidEventException("missing payload (eventType=" + eventType + ")");
        }
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, payloadClass);
        try {
            EventEnvelope<?> env = mapper.treeToValue(root, type);
            return Optional.of(env);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new InvalidEventException("cannot map event (eventType=" + eventType + "): " + e.getMessage(), e);
        }
    }

    private static String text(JsonNode root, String field) {
        JsonNode n = root.get(field);
        if (n == null || !n.isTextual() || n.asText().isBlank()) {
            return null;
        }
        return n.asText();
    }
}
