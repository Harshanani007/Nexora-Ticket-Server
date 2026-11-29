package com.nexora.ticketing.dto;

import java.time.Instant;

public record RecentScanView(String ticketNumber, String result, String message, String gateId,
                             String operatorUsername, String source, Instant scannedAt) {}
