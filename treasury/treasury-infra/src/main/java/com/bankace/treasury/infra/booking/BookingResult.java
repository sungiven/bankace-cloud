package com.bankace.treasury.infra.booking;

public record BookingResult(String dealNo, int journalLines, String mt300Ref) {}
