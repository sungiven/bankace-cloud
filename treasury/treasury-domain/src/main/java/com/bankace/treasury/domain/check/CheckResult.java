package com.bankace.treasury.domain.check;

import java.util.Map;

public record CheckResult(CheckCode code, CheckLevel level, String message, Map<String, Object> details) {}
