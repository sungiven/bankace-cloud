/**
 * 跨上下文的事件契约（生产方 / 消费方共享）。在单体中是 Spring Modulith 的开放模块：
 * 跨上下文协作只能经这里的契约类型。
 */
@ApplicationModule(type = ApplicationModule.Type.OPEN)
package com.bankace.contracts;

import org.springframework.modulith.ApplicationModule;
