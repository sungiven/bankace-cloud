/**
 * 平台共享内核（DTO、错误码、鉴权上下文、事件信封、按模块迁移等）。在单体中是 Spring Modulith 的开放模块：
 * 各业务模块可以引用其任意子包。
 */
@ApplicationModule(type = ApplicationModule.Type.OPEN)
package com.bankace.common;

import org.springframework.modulith.ApplicationModule;
