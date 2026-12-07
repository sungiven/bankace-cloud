package com.bankace.compliance.application.port;

/** 出站端口：主体级事务锁——同一主体的监控处理串行，提交 / 回滚时自动释放。须在事务内调用。 */
public interface SubjectLock {
    void lock(String subjectCode);
}
