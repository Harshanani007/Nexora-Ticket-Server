package com.nexora.ticketing.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "tickets", indexes = {
        @Index(name = "idx_ticket_status", columnList = "status"),
        @Index(name = "idx_ticket_batch", columnList = "batch_id"),
        @Index(name = "idx_ticket_event", columnList = "event_code")
})
public class Ticket {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "ticket_number", nullable = false, unique = true, length = 64)
    private String ticketNumber;

    @Column(name = "batch_id", nullable = false, length = 64)
    private String batchId;

    @Column(name = "event_code", nullable = false, length = 64)
    private String eventCode;

    @Column(name = "event_name", nullable = false, length = 160)
    private String eventName;

    @Column(name = "event_date", nullable = false)
    private LocalDate eventDate;

    @Column(nullable = false, length = 160)
    private String venue;

    @Column(name = "ticket_type", nullable = false, length = 80)
    private String ticketType;

    @Column(nullable = false)
    private Integer quantity;

    @Column(name = "face_value_inr", nullable = false, precision = 12, scale = 2)
    private BigDecimal faceValueInr;

    @Column(name = "selling_price_inr", precision = 12, scale = 2)
    private BigDecimal sellingPriceInr;
    @Column(name = "price_change_reason", length = 200)
    private String priceChangeReason;
    @Column(name = "price_changed_by", length = 100)
    private String priceChangedBy;
    @Column(name = "price_changed_at")
    private Instant priceChangedAt;

    public BigDecimal getSellingPriceInr() { return sellingPriceInr == null ? faceValueInr : sellingPriceInr; }
    public void setSellingPriceInr(BigDecimal value) { sellingPriceInr = value; }
    public String getPriceChangeReason() { return priceChangeReason; }
    public void setPriceChangeReason(String value) { priceChangeReason = value; }
    public String getPriceChangedBy() { return priceChangedBy; }
    public void setPriceChangedBy(String value) { priceChangedBy = value; }
    public Instant getPriceChangedAt() { return priceChangedAt; }
    public void setPriceChangedAt(Instant value) { priceChangedAt = value; }

    @Column(name = "sales_channel", nullable = false, length = 32)
    private String salesChannel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketStatus status;

    @Column(name = "qr_payload_version", nullable = false)
    private Integer qrPayloadVersion;

    @Column(name = "qr_token_sha256", nullable = false, length = 64)
    private String qrTokenSha256;

    @Column(name = "backup_code_sha256", nullable = false, length = 64)
    private String backupCodeSha256;

    @Column(name = "imported_at", nullable = false)
    private Instant importedAt;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Column(name = "activated_by", length = 100)
    private String activatedBy;

    @Column(name = "payment_reference", length = 120)
    private String paymentReference;

    @Column(name = "redeemed_at")
    private Instant redeemedAt;

    @Column(name = "redeemed_by", length = 100)
    private String redeemedBy;

    @Column(name = "gate_id", length = 64)
    private String gateId;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by", length = 100)
    private String cancelledBy;

    public UUID getId() { return id; }
    public String getTicketNumber() { return ticketNumber; }
    public void setTicketNumber(String ticketNumber) { this.ticketNumber = ticketNumber; }
    public String getBatchId() { return batchId; }
    public void setBatchId(String batchId) { this.batchId = batchId; }
    public String getEventCode() { return eventCode; }
    public void setEventCode(String eventCode) { this.eventCode = eventCode; }
    public String getEventName() { return eventName; }
    public void setEventName(String eventName) { this.eventName = eventName; }
    public LocalDate getEventDate() { return eventDate; }
    public void setEventDate(LocalDate eventDate) { this.eventDate = eventDate; }
    public String getVenue() { return venue; }
    public void setVenue(String venue) { this.venue = venue; }
    public String getTicketType() { return ticketType; }
    public void setTicketType(String ticketType) { this.ticketType = ticketType; }
    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }
    public BigDecimal getFaceValueInr() { return faceValueInr; }
    public void setFaceValueInr(BigDecimal faceValueInr) { this.faceValueInr = faceValueInr; }
    public String getSalesChannel() { return salesChannel; }
    public void setSalesChannel(String salesChannel) { this.salesChannel = salesChannel; }
    public TicketStatus getStatus() { return status; }
    public void setStatus(TicketStatus status) { this.status = status; }
    public Integer getQrPayloadVersion() { return qrPayloadVersion; }
    public void setQrPayloadVersion(Integer qrPayloadVersion) { this.qrPayloadVersion = qrPayloadVersion; }
    public String getQrTokenSha256() { return qrTokenSha256; }
    public void setQrTokenSha256(String qrTokenSha256) { this.qrTokenSha256 = qrTokenSha256; }
    public String getBackupCodeSha256() { return backupCodeSha256; }
    public void setBackupCodeSha256(String backupCodeSha256) { this.backupCodeSha256 = backupCodeSha256; }
    public Instant getImportedAt() { return importedAt; }
    public void setImportedAt(Instant importedAt) { this.importedAt = importedAt; }
    public Instant getActivatedAt() { return activatedAt; }
    public void setActivatedAt(Instant activatedAt) { this.activatedAt = activatedAt; }
    public String getActivatedBy() { return activatedBy; }
    public void setActivatedBy(String activatedBy) { this.activatedBy = activatedBy; }
    public String getPaymentReference() { return paymentReference; }
    public void setPaymentReference(String paymentReference) { this.paymentReference = paymentReference; }
    public Instant getRedeemedAt() { return redeemedAt; }
    public void setRedeemedAt(Instant redeemedAt) { this.redeemedAt = redeemedAt; }
    public String getRedeemedBy() { return redeemedBy; }
    public void setRedeemedBy(String redeemedBy) { this.redeemedBy = redeemedBy; }
    public String getGateId() { return gateId; }
    public void setGateId(String gateId) { this.gateId = gateId; }
    public Instant getCancelledAt() { return cancelledAt; }
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }
    public String getCancelledBy() { return cancelledBy; }
    public void setCancelledBy(String cancelledBy) { this.cancelledBy = cancelledBy; }
}
