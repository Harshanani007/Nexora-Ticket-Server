package com.nexora.ticketing.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.nexora.ticketing.entity.ScanAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ScanAttemptRepository extends JpaRepository<ScanAttempt, UUID> {
    long countByTicketNumberAndResultAndScannedAtAfter(String ticketNumber, String result, Instant after);
    List<ScanAttempt> findTop15ByOrderByScannedAtDesc();
    long countByResult(String result);
}
