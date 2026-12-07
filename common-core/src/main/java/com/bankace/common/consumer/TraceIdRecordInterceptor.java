package com.bankace.common.consumer;

import java.nio.charset.StandardCharsets;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.MDC;
import org.springframework.kafka.listener.RecordInterceptor;

/**
 * 把 Kafka 头 {@code traceId} 放进 MDC {@code requestId}，使消费日志与网关请求串起来。
 * <p>
 * 时序（spring-kafka 3.3）：intercept → 监听器 → success/failure → 错误处理器（重试/死信）→ afterRecord。
 * 因此在 afterRecord 恢复原值；failure 时<b>不</b>恢复，好让错误处理器（重试、死信投递）的日志仍带 traceId。
 * 重试路径上错误处理器以抛异常方式让容器 seek，afterRecord 会被跳过——所以 intercept 每条记录都重新设置
 * （有头则写入、无头则移除），不会把上一条的 traceId 带到下一条；容器线程退出时 clearThreadState 兜底恢复。
 */
public class TraceIdRecordInterceptor implements RecordInterceptor<Object, Object> {

    public static final String HEADER = "traceId";
    public static final String MDC_KEY = "requestId";

    /** 进入第一条记录前线程上原有的 MDC 值；未进入时为 null（区别于"原值为 null"）。 */
    private static final ThreadLocal<String[]> SAVED = new ThreadLocal<>();

    @Override
    public ConsumerRecord<Object, Object> intercept(ConsumerRecord<Object, Object> record,
                                                    Consumer<Object, Object> consumer) {
        if (SAVED.get() == null) {
            SAVED.set(new String[] {MDC.get(MDC_KEY)});
        }
        String traceId = traceId(record);
        if (traceId != null) {
            MDC.put(MDC_KEY, traceId);
        } else {
            MDC.remove(MDC_KEY);
        }
        return record;
    }

    @Override
    public void afterRecord(ConsumerRecord<Object, Object> record, Consumer<Object, Object> consumer) {
        restore();
    }

    @Override
    public void clearThreadState(Consumer<?, ?> consumer) {
        restore();
    }

    private static void restore() {
        String[] saved = SAVED.get();
        if (saved == null) {
            return;
        }
        SAVED.remove();
        if (saved[0] != null) {
            MDC.put(MDC_KEY, saved[0]);
        } else {
            MDC.remove(MDC_KEY);
        }
    }

    private static String traceId(ConsumerRecord<?, ?> record) {
        Header h = record.headers().lastHeader(HEADER);
        if (h == null || h.value() == null || h.value().length == 0) {
            return null;
        }
        return new String(h.value(), StandardCharsets.UTF_8);
    }
}
