package com.nexora.ticketing.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record TicketView(String ticketNumber, String batchId, String eventName, LocalDate eventDate,
                         String venue, String ticketType, BigDecimal faceValueInr,
                         String salesChannel, String status, String paymentReference,
                         Instant activatedAt, Instant redeemedAt, String redeemedBy, String gateId,
                         BigDecimal sellingPriceInr, String priceChangeReason, String priceChangedBy, Instant priceChangedAt) {}
