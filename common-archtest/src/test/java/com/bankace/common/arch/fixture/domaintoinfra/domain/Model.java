package com.bankace.common.arch.fixture.domaintoinfra.domain;

import com.bankace.common.arch.fixture.domaintoinfra.infra.Adapter;

/** 违规：domain 依赖本服务 infra。 */
public class Model {
    private Adapter adapter;
}
