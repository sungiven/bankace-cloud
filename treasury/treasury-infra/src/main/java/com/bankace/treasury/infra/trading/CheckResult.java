package com.bankace.treasury.infra.trading;

import java.util.Map;

public record CheckResult(CheckCode code, CheckLevel level, String message, Map<String, Object> details) {}
