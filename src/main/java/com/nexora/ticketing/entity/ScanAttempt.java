package com.nexora.ticketing.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

@Entity
@Table(name = "scan_attempts", indexes = {
        @Index(name = "idx_scan_ticket_time", columnList = "ticket_number, scanned_at"),
        @Index(name = "idx_scan_result_time", columnList = "result, scanned_at")
})
public class ScanAttempt {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "ticket_number", length = 64)
    private String ticketNumber;

    @Column(nullable = false, length = 32)
    private String result;

    @Column(nullable = false, length = 240)
    private String message;

    @Column(name = "gate_id", length = 64)
    private String gateId;

    @Column(nullable = false, length = 100)
    private String operatorUsername;

    @Column(nullable = false, length = 24)
    private String source;

    @Column(name = "scanned_at", nullable = false)
    private Instant scannedAt;

    public UUID getId() { return id; }
    public String getTicketNumber() { return ticketNumber; }
    public void setTicketNumber(String ticketNumber) { this.ticketNumber = ticketNumber; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getGateId() { return gateId; }
    public void setGateId(String gateId) { this.gateId = gateId; }
    public String getOperatorUsername() { return operatorUsername; }
    public void setOperatorUsername(String operatorUsername) { this.operatorUsername = operatorUsername; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public Instant getScannedAt() { return scannedAt; }
    public void setScannedAt(Instant scannedAt) { this.scannedAt = scannedAt; }
}
