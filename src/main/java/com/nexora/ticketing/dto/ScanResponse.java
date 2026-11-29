package com.nexora.ticketing.dto;

import java.time.Instant;

public record ScanResponse(boolean valid, String code, String message, String ticketNumber,
                           String ticketType, String status, Instant redeemedAt, String previousGate) {}
