package com.nexora.ticketing.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import com.nexora.ticketing.dto.ActivationRequest;
import com.nexora.ticketing.dto.BackupRecoveryRequest;
import com.nexora.ticketing.dto.BatchImportResponse;
import com.nexora.ticketing.dto.DashboardResponse;
import com.nexora.ticketing.dto.DeleteTicketsRequest;
import com.nexora.ticketing.dto.DeleteTicketsResponse;
import com.nexora.ticketing.dto.RecentScanView;
import com.nexora.ticketing.dto.ScanResponse;
import com.nexora.ticketing.dto.TicketView;
import com.nexora.ticketing.entity.ScanAttempt;
import com.nexora.ticketing.entity.Ticket;
import com.nexora.ticketing.entity.TicketStatus;
import com.nexora.ticketing.repository.ScanAttemptRepository;
import com.nexora.ticketing.repository.TicketRepository;
import com.nexora.ticketing.util.Hashing;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TicketService {
    private static final Pattern SHA256 = Pattern.compile("^[a-fA-F0-9]{64}$");
    private static final Pattern TICKET_NUMBER = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    private static final String QR_PREFIX = "NX27";

    @PersistenceContext
    private EntityManager entityManager;

    private final TicketRepository tickets;
    private final ScanAttemptRepository scans;
    private final String expectedEventCode;
    private final long maxCapacity;
    private final int backupMaxFailedAttempts;
    private final int backupLockMinutes;

    public TicketService(TicketRepository tickets,
                         ScanAttemptRepository scans,
                         @Value("${nexora.event.event-code}") String expectedEventCode,
                         @Value("${nexora.event.max-capacity:1500}") long maxCapacity,
                         @Value("${nexora.scanner.backup-max-failed-attempts:5}") int backupMaxFailedAttempts,
                         @Value("${nexora.scanner.backup-lock-minutes:10}") int backupLockMinutes) {
        this.tickets = tickets;
        this.scans = scans;
        this.expectedEventCode = expectedEventCode;
        this.maxCapacity = maxCapacity;
        this.backupMaxFailedAttempts = backupMaxFailedAttempts;
        this.backupLockMinutes = backupLockMinutes;
    }

    @Transactional
    public BatchImportResponse importManifest(InputStream input) {
        List<List<String>> rows;
        try {
            rows = parseCsv(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new IllegalArgumentException("Could not read the CSV manifest.");
        }
        if (rows.size() < 2) throw new IllegalArgumentException("The manifest is empty or contains only a header.");

        List<String> header = rows.getFirst();
        if (!header.isEmpty()) header.set(0, header.get(0).replace("\uFEFF", "").trim());
        Map<String, Integer> columns = new HashMap<>();
        for (int i = 0; i < header.size(); i++) columns.put(header.get(i).trim(), i);
        List<String> required = List.of("ticket_number", "batch_id", "event_code", "event_name", "event_date",
                "venue", "ticket_type", "quantity", "face_value_inr", "sales_channel", "status",
                "qr_payload_version", "qr_token_sha256", "backup_code_sha256");
        for (String name : required) {
            if (!columns.containsKey(name)) throw new IllegalArgumentException("Manifest is missing required column: " + name);
        }

        String batchId = null;
        int inserted = 0;
        int alreadyImported = 0;
        Instant importedAt = Instant.now();
        List<Ticket> toSave = new ArrayList<>();
        Set<String> ticketNumbersInFile = new HashSet<>();

        for (int rowIndex = 1; rowIndex < rows.size(); rowIndex++) {
            List<String> row = rows.get(rowIndex);
            if (row.size() == 1 && row.getFirst().isBlank()) continue;
            int csvLine = rowIndex + 1;
            try {
                String ticketNumber = value(row, columns, "ticket_number");
                String rowBatch = value(row, columns, "batch_id");
                String eventCode = value(row, columns, "event_code");
                int quantity = Integer.parseInt(value(row, columns, "quantity"));
                String qrHash = value(row, columns, "qr_token_sha256").toLowerCase(Locale.ROOT);
                String backupHash = value(row, columns, "backup_code_sha256").toLowerCase(Locale.ROOT);
                String rawStatus = value(row, columns, "status");

                if (ticketNumber.isBlank() || rowBatch.isBlank()) throw new IllegalArgumentException("Ticket number and batch ID are required.");
                if (!TICKET_NUMBER.matcher(ticketNumber).matches()) throw new IllegalArgumentException("Ticket number has invalid characters or exceeds 64 characters.");
                if (!ticketNumbersInFile.add(ticketNumber)) throw new IllegalArgumentException("Duplicate ticket number inside the CSV: " + ticketNumber);
                if (!eventCode.equals(expectedEventCode)) throw new IllegalArgumentException("Event code does not match this application: " + eventCode);
                if (quantity != 1) throw new IllegalArgumentException("Each QR must represent exactly one guest. Create separate QR tickets for a couple or group.");
                if (!SHA256.matcher(qrHash).matches() || !SHA256.matcher(backupHash).matches()) {
                    throw new IllegalArgumentException("QR and backup verifier values must be 64-character SHA-256 hashes.");
                }
                if (!"UNISSUED".equalsIgnoreCase(rawStatus)) {
                    throw new IllegalArgumentException("Imported stock must have UNISSUED status. Found: " + rawStatus);
                }
                if (batchId == null) batchId = rowBatch;
                if (!batchId.equals(rowBatch)) throw new IllegalArgumentException("A single import file must contain only one batch ID.");

                Optional<Ticket> existing = tickets.findByTicketNumber(ticketNumber);
                if (existing.isPresent()) {
                    Ticket saved = existing.get();
                    boolean same = saved.getBatchId().equals(rowBatch)
                            && Hashing.constantTimeEqualsHex(saved.getQrTokenSha256(), qrHash)
                            && Hashing.constantTimeEqualsHex(saved.getBackupCodeSha256(), backupHash);
                    if (!same) throw new IllegalArgumentException("Ticket number already exists with different verifier data: " + ticketNumber);
                    alreadyImported++;
                    continue;
                }

                Ticket ticket = new Ticket();
                ticket.setTicketNumber(ticketNumber);
                ticket.setBatchId(rowBatch);
                ticket.setEventCode(eventCode);
                ticket.setEventName(value(row, columns, "event_name"));
                ticket.setEventDate(LocalDate.parse(value(row, columns, "event_date")));
                ticket.setVenue(value(row, columns, "venue"));
                ticket.setTicketType(value(row, columns, "ticket_type"));
                ticket.setQuantity(quantity);
                ticket.setFaceValueInr(new BigDecimal(value(row, columns, "face_value_inr")));
                ticket.setSalesChannel(value(row, columns, "sales_channel"));
                ticket.setStatus(TicketStatus.UNISSUED);
                ticket.setQrPayloadVersion(Integer.parseInt(value(row, columns, "qr_payload_version")));
                ticket.setQrTokenSha256(qrHash);
                ticket.setBackupCodeSha256(backupHash);
                ticket.setImportedAt(importedAt);
                toSave.add(ticket);
                inserted++;
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException("Manifest row " + csvLine + ": " + ex.getMessage(), ex);
            }
        }

        if (batchId == null) throw new IllegalArgumentException("No valid ticket rows were found in the manifest.");
        tickets.saveAll(toSave);
        return new BatchImportResponse(batchId, inserted, alreadyImported, inserted + alreadyImported,
                "Manifest imported. Tickets remain UNISSUED until an administrator confirms payment and activates them.");
    }

    @Transactional
    public DeleteTicketsResponse deleteTickets(DeleteTicketsRequest request) {
        if (request == null || request.ticketNumbers() == null || request.ticketNumbers().isEmpty()) {
            throw new IllegalArgumentException("Select at least one ticket.");
        }
        Set<String> numbers = new java.util.LinkedHashSet<>();
        for (String number : request.ticketNumbers()) {
            if (number == null || !TICKET_NUMBER.matcher(number).matches()) {
                throw new IllegalArgumentException("Invalid ticket number in selection.");
            }
            numbers.add(number);
        }
        // Apply the status condition at deletion time, not just during a prior read.
        // If any selected ticket is missing or no longer eligible, roll back the entire request.
        int deleted = entityManager.createQuery(
                "delete from Ticket t where t.ticketNumber in :numbers and t.status in :statuses")
                .setParameter("numbers", numbers)
                .setParameter("statuses", List.of(TicketStatus.UNISSUED, TicketStatus.REDEEMED, TicketStatus.CANCELLED))
                .executeUpdate();
        if (deleted != numbers.size()) {
            throw new IllegalStateException("Selection contains a missing or active ticket. Nothing was deleted. Refresh inventory and cancel active tickets before deletion.");
        }
        return new DeleteTicketsResponse(deleted);
    }

    @Transactional
    public TicketView updatePrice(String ticketNumber, BigDecimal sellingPriceInr, String reason, String username) {
        if (sellingPriceInr == null || sellingPriceInr.signum() < 0
                || sellingPriceInr.compareTo(new BigDecimal("9999999999.99")) > 0
                || sellingPriceInr.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Enter a non-negative selling price with at most two decimal places.");
        }
        String note = trimToNull(reason);
        if (note == null || note.length() > 200) {
            throw new IllegalArgumentException("Enter a price adjustment reason (up to 200 characters).");
        }
        Ticket ticket = tickets.findForUpdate(ticketNumber)
                .orElseThrow(() -> new IllegalArgumentException("Ticket was not found: " + ticketNumber));
        if (ticket.getStatus() != TicketStatus.UNISSUED) {
            throw new IllegalStateException("Only unissued tickets can be repriced. Completed sales are locked.");
        }
        BigDecimal previous = ticket.getSellingPriceInr();
        ticket.setSellingPriceInr(sellingPriceInr.setScale(2));
        ticket.setPriceChangeReason(note);
        ticket.setPriceChangedBy(username);
        ticket.setPriceChangedAt(Instant.now());
        org.slf4j.LoggerFactory.getLogger(TicketService.class).info(
                "Ticket price changed: ticket={} operator={} old={} new={}", ticketNumber, username, previous, sellingPriceInr);
        return toView(tickets.save(ticket));
    }

    @Transactional
    public TicketView activate(String ticketNumber, ActivationRequest request, String username) {
        Ticket ticket = tickets.findForUpdate(ticketNumber)
                .orElseThrow(() -> new IllegalArgumentException("Ticket was not found: " + ticketNumber));
        if (ticket.getStatus() != TicketStatus.UNISSUED) {
            throw new IllegalStateException("Only UNISSUED tickets can be activated. Current status: " + ticket.getStatus());
        }
        long alreadyCommitted = tickets.countByStatus(TicketStatus.ACTIVE) + tickets.countByStatus(TicketStatus.REDEEMED);
        if (alreadyCommitted >= maxCapacity) {
            throw new IllegalStateException("Event capacity limit reached (" + maxCapacity + "). Do not activate another ticket.");
        }
        String paymentReference = request == null ? null : trimToNull(request.paymentReference());
        if (paymentReference == null) {
            throw new IllegalArgumentException("Enter a payment reference or a clear counter-sale note before activating the ticket.");
        }
        if (paymentReference.length() > 120) {
            throw new IllegalArgumentException("Payment reference must be 120 characters or fewer.");
        }
        ticket.setStatus(TicketStatus.ACTIVE);
        ticket.setActivatedAt(Instant.now());
        ticket.setActivatedBy(username);
        ticket.setPaymentReference(paymentReference);
        return toView(tickets.save(ticket));
    }

    @Transactional
    public TicketView cancel(String ticketNumber, String username) {
        Ticket ticket = tickets.findForUpdate(ticketNumber)
                .orElseThrow(() -> new IllegalArgumentException("Ticket was not found: " + ticketNumber));
        if (ticket.getStatus() == TicketStatus.REDEEMED) {
            throw new IllegalStateException("A redeemed ticket cannot be cancelled.");
        }
        if (ticket.getStatus() == TicketStatus.CANCELLED) {
            throw new IllegalStateException("Ticket is already cancelled.");
        }
        ticket.setStatus(TicketStatus.CANCELLED);
        ticket.setCancelledAt(Instant.now());
        ticket.setCancelledBy(username);
        return toView(tickets.save(ticket));
    }

    @Transactional(readOnly = true)
    public List<TicketView> listTickets(String query, String status) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String statusFilter = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        return tickets.findAllByOrderByTicketNumberAsc().stream()
                .filter(t -> q.isBlank() || t.getTicketNumber().toLowerCase(Locale.ROOT).contains(q)
                        || t.getTicketType().toLowerCase(Locale.ROOT).contains(q)
                        || t.getBatchId().toLowerCase(Locale.ROOT).contains(q))
                .filter(t -> statusFilter.isBlank() || t.getStatus().name().equals(statusFilter))
                .map(this::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public DashboardResponse dashboard() {
        List<RecentScanView> recent = scans.findTop15ByOrderByScannedAtDesc().stream()
                .map(s -> new RecentScanView(s.getTicketNumber(), s.getResult(), s.getMessage(), s.getGateId(),
                        s.getOperatorUsername(), s.getSource(), s.getScannedAt()))
                .toList();
        return new DashboardResponse(
                maxCapacity,
                tickets.count(),
                tickets.countByStatus(TicketStatus.UNISSUED),
                tickets.countByStatus(TicketStatus.ACTIVE),
                tickets.countByStatus(TicketStatus.REDEEMED),
                tickets.countByStatus(TicketStatus.CANCELLED),
                scans.countByResult("DUPLICATE"),
                recent);
    }

    @Transactional
    public ScanResponse scanQr(String qrPayload, String gateId, String username) {
        String safeGate = normaliseGate(gateId);
        if (qrPayload == null || qrPayload.isBlank()) {
            recordScan(null, "MALFORMED", "QR payload is empty.", safeGate, username, "QR");
            return invalid("MALFORMED", "QR payload is empty.", null, null, null);
        }
        if (qrPayload.length() > 1024) {
            recordScan(null, "MALFORMED", "QR payload exceeds the allowed length.", safeGate, username, "QR");
            return invalid("MALFORMED", "QR payload is too long.", null, null, null);
        }

        String[] parts = qrPayload.trim().split("\\|", -1);
        if (parts.length != 5 || !QR_PREFIX.equals(parts[0]) || !"v1".equals(parts[1])) {
            recordScan(null, "MALFORMED", "QR format is not recognised.", safeGate, username, "QR");
            return invalid("MALFORMED", "QR format is not recognised.", null, null, null);
        }
        String eventCode = parts[2];
        String ticketNumber = parts[3];
        String rawToken = parts[4];
        if (!TICKET_NUMBER.matcher(ticketNumber).matches() || rawToken.isBlank() || rawToken.length() > 256) {
            recordScan(null, "MALFORMED", "QR contains an invalid ticket reference or token.", safeGate, username, "QR");
            return invalid("MALFORMED", "QR contents are not valid.", null, null, null);
        }

        if (!expectedEventCode.equals(eventCode)) {
            recordScan(ticketNumber, "WRONG_EVENT", "QR belongs to a different event.", safeGate, username, "QR");
            return invalid("WRONG_EVENT", "This QR belongs to a different event.", ticketNumber, null, null);
        }

        Optional<Ticket> optional = tickets.findByTicketNumber(ticketNumber);
        if (optional.isEmpty()) {
            recordScan(ticketNumber, "UNKNOWN_TICKET", "Ticket number does not exist in the imported inventory.", safeGate, username, "QR");
            return invalid("UNKNOWN_TICKET", "Ticket is not present in Nexora's ticket inventory.", ticketNumber, null, null);
        }
        Ticket ticket = optional.get();
        String receivedHash = Hashing.sha256(rawToken);
        if (!Hashing.constantTimeEqualsHex(ticket.getQrTokenSha256(), receivedHash)) {
            recordScan(ticketNumber, "INVALID_TOKEN", "QR token did not match the stored verifier.", safeGate, username, "QR");
            return invalid("INVALID_TOKEN", "QR is invalid. The security token does not match.", ticketNumber, ticket.getTicketType(), ticket.getStatus().name());
        }
        return redeem(ticket, safeGate, username, "QR");
    }

    @Transactional
    public ScanResponse recoverWithBackup(BackupRecoveryRequest request, String username) {
        String ticketNumber = request == null ? null : trimToNull(request.ticketNumber());
        String backupCode = request == null ? null : trimToNull(request.backupCode());
        String safeGate = normaliseGate(request == null ? null : request.gateId());
        if (ticketNumber == null || backupCode == null) {
            recordScan(null, "BACKUP_MALFORMED", "Ticket number and backup code are required.", safeGate, username, "BACKUP");
            return invalid("BACKUP_MALFORMED", "Enter both the ticket number and backup code.", null, null, null);
        }
        if (!TICKET_NUMBER.matcher(ticketNumber).matches() || backupCode.length() > 32) {
            recordScan(null, "BACKUP_MALFORMED", "Ticket reference or backup code has an invalid format.", safeGate, username, "BACKUP");
            return invalid("BACKUP_MALFORMED", "Ticket number or backup code format is invalid.", null, null, null);
        }

        Instant lockWindowStart = Instant.now().minus(backupLockMinutes, ChronoUnit.MINUTES);
        long failures = scans.countByTicketNumberAndResultAndScannedAtAfter(ticketNumber, "BACKUP_INVALID", lockWindowStart);
        if (failures >= backupMaxFailedAttempts) {
            recordScan(ticketNumber, "BACKUP_LOCKED", "Backup verification temporarily locked after repeated failures.", safeGate, username, "BACKUP");
            return invalid("BACKUP_LOCKED", "Too many failed backup attempts. Ask a supervisor to verify this ticket.", ticketNumber, null, null);
        }

        Optional<Ticket> optional = tickets.findByTicketNumber(ticketNumber);
        if (optional.isEmpty()) {
            recordScan(ticketNumber, "BACKUP_INVALID", "Ticket number was not found.", safeGate, username, "BACKUP");
            return invalid("BACKUP_INVALID", "Ticket number or backup code is incorrect.", ticketNumber, null, null);
        }
        Ticket ticket = optional.get();
        String suppliedHash = Hashing.sha256(backupCode.toUpperCase(Locale.ROOT));
        if (!Hashing.constantTimeEqualsHex(ticket.getBackupCodeSha256(), suppliedHash)) {
            recordScan(ticketNumber, "BACKUP_INVALID", "Backup code did not match.", safeGate, username, "BACKUP");
            return invalid("BACKUP_INVALID", "Ticket number or backup code is incorrect.", ticketNumber, ticket.getTicketType(), ticket.getStatus().name());
        }
        return redeem(ticket, safeGate, username, "BACKUP");
    }

    @Transactional(readOnly = true)
    public byte[] attendanceCsv() {
        StringBuilder csv = new StringBuilder("ticket_number,batch_id,ticket_type,status,face_value_inr,activated_at,redeemed_at,redeemed_by,gate_id,selling_price_inr,discount_inr,price_change_reason,price_changed_by,price_changed_at\n");
        for (Ticket ticket : tickets.findAllByOrderByTicketNumberAsc()) {
            csv.append(csv(ticket.getTicketNumber())).append(',')
                    .append(csv(ticket.getBatchId())).append(',')
                    .append(csv(ticket.getTicketType())).append(',')
                    .append(csv(ticket.getStatus().name())).append(',')
                    .append(csv(ticket.getFaceValueInr().toPlainString())).append(',')
                    .append(csv(ticket.getActivatedAt() == null ? "" : ticket.getActivatedAt().toString())).append(',')
                    .append(csv(ticket.getRedeemedAt() == null ? "" : ticket.getRedeemedAt().toString())).append(',')
                    .append(csv(ticket.getRedeemedBy())).append(',')
                    .append(csv(ticket.getGateId())).append(',')
                    .append(csv(ticket.getSellingPriceInr().toPlainString())).append(',')
                    .append(csv(ticket.getFaceValueInr().subtract(ticket.getSellingPriceInr()).toPlainString())).append(',')
                    .append(csv(ticket.getPriceChangeReason())).append(',')
                    .append(csv(ticket.getPriceChangedBy())).append(',')
                    .append(csv(ticket.getPriceChangedAt() == null ? "" : ticket.getPriceChangedAt().toString())).append('\n');
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private ScanResponse redeem(Ticket ticket, String gateId, String username, String source) {
        if (ticket.getStatus() == TicketStatus.REDEEMED) {
            recordScan(ticket.getTicketNumber(), "DUPLICATE", "Ticket was already redeemed.", gateId, username, source);
            return new ScanResponse(false, "DUPLICATE", "ALREADY USED — first accepted entry was recorded earlier.",
                    ticket.getTicketNumber(), ticket.getTicketType(), ticket.getStatus().name(), ticket.getRedeemedAt(), ticket.getGateId());
        }
        if (ticket.getStatus() != TicketStatus.ACTIVE) {
            String code = ticket.getStatus() == TicketStatus.CANCELLED ? "CANCELLED" : "NOT_ACTIVATED";
            String message = ticket.getStatus() == TicketStatus.CANCELLED
                    ? "Ticket has been cancelled. Do not allow entry."
                    : "Ticket has not been activated by an administrator. Do not allow entry.";
            recordScan(ticket.getTicketNumber(), code, message, gateId, username, source);
            return invalid(code, message, ticket.getTicketNumber(), ticket.getTicketType(), ticket.getStatus().name());
        }

        Instant now = Instant.now();
        int updated = tickets.redeemIfActive(ticket.getTicketNumber(), TicketStatus.ACTIVE, TicketStatus.REDEEMED,
                now, username, gateId);
        if (updated == 1) {
            recordScan(ticket.getTicketNumber(), "ACCEPTED", "Entry accepted. Ticket redeemed successfully.", gateId, username, source);
            return new ScanResponse(true, "ACCEPTED", "ENTRY APPROVED — welcome to Unbound 2K27.",
                    ticket.getTicketNumber(), ticket.getTicketType(), TicketStatus.REDEEMED.name(), now, gateId);
        }

        Ticket latest = tickets.findByTicketNumber(ticket.getTicketNumber()).orElse(ticket);
        recordScan(ticket.getTicketNumber(), "DUPLICATE", "Ticket was redeemed by another scanner at the same time.", gateId, username, source);
        return new ScanResponse(false, "DUPLICATE", "ALREADY USED — another scanner accepted this ticket first.",
                latest.getTicketNumber(), latest.getTicketType(), latest.getStatus().name(), latest.getRedeemedAt(), latest.getGateId());
    }

    private void recordScan(String ticketNumber, String result, String message, String gateId, String username, String source) {
        ScanAttempt attempt = new ScanAttempt();
        attempt.setTicketNumber(ticketNumber);
        attempt.setResult(result);
        attempt.setMessage(message);
        attempt.setGateId(gateId);
        attempt.setOperatorUsername(username == null || username.isBlank() ? "unknown" : username);
        attempt.setSource(source);
        attempt.setScannedAt(Instant.now());
        scans.save(attempt);
    }

    private ScanResponse invalid(String code, String message, String ticketNumber, String ticketType, String status) {
        return new ScanResponse(false, code, message, ticketNumber, ticketType, status, null, null);
    }

    private TicketView toView(Ticket t) {
        return new TicketView(t.getTicketNumber(), t.getBatchId(), t.getEventName(), t.getEventDate(), t.getVenue(),
                t.getTicketType(), t.getFaceValueInr(), t.getSalesChannel(), t.getStatus().name(),
                t.getPaymentReference(), t.getActivatedAt(), t.getRedeemedAt(), t.getRedeemedBy(), t.getGateId(), t.getSellingPriceInr(), t.getPriceChangeReason(), t.getPriceChangedBy(), t.getPriceChangedAt());
    }

    private String normaliseGate(String gateId) {
        String gate = trimToNull(gateId);
        if (gate == null) return "GATE-UNASSIGNED";
        if (gate.length() > 64) throw new IllegalArgumentException("Gate ID must be 64 characters or fewer.");
        return gate;
    }

    private String value(List<String> row, Map<String, Integer> columns, String name) {
        Integer index = columns.get(name);
        if (index == null || index >= row.size()) throw new IllegalArgumentException("Missing value for " + name + ".");
        return row.get(index).trim();
    }

    private String trimToNull(String value) {
        if (value == null || value.trim().isBlank()) return null;
        return value.trim();
    }

    private String csv(String value) {
        if (value == null) return "\"\"";
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private List<List<String>> parseCsv(String content) {
        List<List<String>> records = new ArrayList<>();
        List<String> currentRecord = new ArrayList<>();
        StringBuilder currentField = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < content.length(); i++) {
            char ch = content.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < content.length() && content.charAt(i + 1) == '"') {
                        currentField.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    currentField.append(ch);
                }
            } else if (ch == '"' && currentField.isEmpty()) {
                inQuotes = true;
            } else if (ch == ',') {
                currentRecord.add(currentField.toString());
                currentField.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < content.length() && content.charAt(i + 1) == '\n') i++;
                currentRecord.add(currentField.toString());
                currentField.setLength(0);
                if (!(currentRecord.size() == 1 && currentRecord.getFirst().isBlank())) records.add(currentRecord);
                currentRecord = new ArrayList<>();
            } else {
                currentField.append(ch);
            }
        }
        if (inQuotes) throw new IllegalArgumentException("CSV contains an unclosed quoted field.");
        if (!currentField.isEmpty() || !currentRecord.isEmpty()) {
            currentRecord.add(currentField.toString());
            records.add(currentRecord);
        }
        return records;
    }
}
