package com.nexora.ticketing.dto;

public record BackupRecoveryRequest(String ticketNumber, String backupCode, String gateId) {}
