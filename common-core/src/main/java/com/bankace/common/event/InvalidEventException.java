package com.bankace.common.consumer;

/**
 * 非法事件（毒消息）：JSON 损坏、信封缺字段、payload 无法映射或业务校验不通过。
 * 不可重试——消费侧错误处理器会把它直接投递到死信主题。
 */
public class InvalidEventException extends RuntimeException {
    public InvalidEventException(String message) {
        super(message);
    }

    public InvalidEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
