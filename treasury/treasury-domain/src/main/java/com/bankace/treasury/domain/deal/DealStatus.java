package com.bankace.treasury.domain.deal;

/** 成交状态：待复核 →（批准记账）ACTIVE /（驳回）REJECTED。枚举名即落库值与报文值。 */
public enum DealStatus { PENDING_REVIEW, ACTIVE, REJECTED }
