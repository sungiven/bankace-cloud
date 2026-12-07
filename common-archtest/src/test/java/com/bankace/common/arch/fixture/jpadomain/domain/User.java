package com.bankace.common.arch.fixture.jpadomain.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** 违规：domain 带 JPA 注解。 */
@Entity
public class User {
    @Id
    private String id;
}
