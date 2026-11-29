package com.nexora.ticketing.controller;

import com.nexora.ticketing.dto.BackupRecoveryRequest;
import com.nexora.ticketing.dto.ScanRequest;
import com.nexora.ticketing.dto.ScanResponse;
import com.nexora.ticketing.service.TicketService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/scanner")
public class ScannerController {
    private final TicketService ticketService;

    public ScannerController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    @PostMapping("/scan")
    public ScanResponse scan(@RequestBody ScanRequest request, Authentication authentication) {
        return ticketService.scanQr(request == null ? null : request.qrPayload(),
                request == null ? null : request.gateId(), authentication.getName());
    }

    @PostMapping("/recover")
    public ScanResponse recover(@RequestBody BackupRecoveryRequest request, Authentication authentication) {
        return ticketService.recoverWithBackup(request, authentication.getName());
    }
}
