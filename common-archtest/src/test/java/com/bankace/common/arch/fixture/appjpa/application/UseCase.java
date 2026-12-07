package com.bankace.common.arch.fixture.appjpa.application;

import jakarta.persistence.EntityManager;

/** 违规：application 依赖 jakarta.persistence。 */
public class UseCase {
    private EntityManager em;
}
