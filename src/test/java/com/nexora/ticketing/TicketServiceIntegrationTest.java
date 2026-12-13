package com.nexora.ticketing;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import com.nexora.ticketing.dto.ActivationRequest;
import com.nexora.ticketing.dto.BackupRecoveryRequest;
import com.nexora.ticketing.dto.BatchImportResponse;
import com.nexora.ticketing.dto.ScanResponse;
import com.nexora.ticketing.entity.ScanAttempt;
import com.nexora.ticketing.repository.ScanAttemptRepository;
import com.nexora.ticketing.repository.TicketRepository;
import com.nexora.ticketing.service.TicketService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class TicketServiceIntegrationTest {
    @Autowired TicketService ticketService;
    @Autowired TicketRepository ticketRepository;
    @Autowired ScanAttemptRepository scanAttemptRepository;

    @BeforeEach
    void cleanDatabase() {
        scanAttemptRepository.deleteAll();
        ticketRepository.deleteAll();
    }

    @Test
    void importedTicketMustBeActivatedAndCanOnlyBeRedeemedOnce() {
        String qrToken = "test-random-qr-token-1001";
        String backupCode = "ABCD-1234";
        String csv = manifestRow("NX27-OFF-TEST-0001", qrToken, backupCode);

        BatchImportResponse imported = ticketService.importManifest(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
        assertThat(imported.inserted()).isEqualTo(1);

        ScanResponse beforeActivation = ticketService.scanQr(
                "NX27|v1|UNBOUND2K27|NX27-OFF-TEST-0001|" + qrToken, "GATE-01", "gate1");
        assertThat(beforeActivation.valid()).isFalse();
        assertThat(beforeActivation.code()).isEqualTo("NOT_ACTIVATED");

        ticketService.activate("NX27-OFF-TEST-0001", new ActivationRequest("TEST-PAID"), "admin");

        ScanResponse first = ticketService.scanQr(
                "NX27|v1|UNBOUND2K27|NX27-OFF-TEST-0001|" + qrToken, "GATE-01", "gate1");
        ScanResponse second = ticketService.scanQr(
                "NX27|v1|UNBOUND2K27|NX27-OFF-TEST-0001|" + qrToken, "GATE-02", "gate2");

        assertThat(first.valid()).isTrue();
        assertThat(first.code()).isEqualTo("ACCEPTED");
        assertThat(second.valid()).isFalse();
        assertThat(second.code()).isEqualTo("DUPLICATE");
        assertThat(ticketRepository.count()).isEqualTo(1);
        assertThat(scanAttemptRepository.count()).isEqualTo(3);
    }

    @Test
    void backupCodeRecoveryRequiresSerialAndCorrectCode() {
        String qrToken = "test-random-qr-token-1002";
        String backupCode = "WXYZ-9876";
        String csv = manifestRow("NX27-OFF-TEST-0002", qrToken, backupCode);
        ticketService.importManifest(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
        ticketService.activate("NX27-OFF-TEST-0002", new ActivationRequest("TEST-PAID"), "admin");

        ScanResponse wrong = ticketService.recoverWithBackup(
                new BackupRecoveryRequest("NX27-OFF-TEST-0002", "NOPE-0000", "GATE-01"), "gate1");
        ScanResponse correct = ticketService.recoverWithBackup(
                new BackupRecoveryRequest("NX27-OFF-TEST-0002", backupCode, "GATE-01"), "gate1");

        assertThat(wrong.valid()).isFalse();
        assertThat(wrong.code()).isEqualTo("BACKUP_INVALID");
        assertThat(correct.valid()).isTrue();
        assertThat(correct.code()).isEqualTo("ACCEPTED");
    }

    @Test
    void deletesSelectedUnissuedTicketsAndPreservesActiveStock() {
        String first = "NX27-OFF-DELETE-0001";
        String second = "NX27-OFF-DELETE-0002";
        String third = "NX27-OFF-DELETE-0003";
        for (String number : java.util.List.of(first, second, third)) {
            String csv = manifestRow(number, "token-" + number, "KEY-" + number);
            ticketService.importManifest(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
        }
        ticketService.activate(third, new ActivationRequest("TEST-PAID"), "admin");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ticketService.deleteTickets(
                new com.nexora.ticketing.dto.DeleteTicketsRequest(java.util.List.of(first, third))))
                .isInstanceOf(IllegalStateException.class);
        assertThat(ticketRepository.count()).isEqualTo(3);
        assertThat(ticketService.deleteTickets(new com.nexora.ticketing.dto.DeleteTicketsRequest(
                java.util.List.of(first, second))).deleted()).isEqualTo(2);
        assertThat(ticketRepository.findByTicketNumber(third)).isPresent();
        assertThat(ticketRepository.count()).isEqualTo(1);
    }

    @Test
    void deletesCancelledAndRedeemedTicketsWhileKeepingScanHistory() {
        String cancelled = "NX27-OFF-DELETE-CANCELLED";
        String redeemed = "NX27-OFF-DELETE-REDEEMED";
        for (String number : java.util.List.of(cancelled, redeemed)) {
            String csv = manifestRow(number, "token-" + number, "KEY-" + number);
            ticketService.importManifest(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
        }
        ticketService.cancel(cancelled, "admin");
        ticketService.activate(redeemed, new ActivationRequest("TEST-PAID"), "admin");
        assertThat(ticketService.scanQr("NX27|v1|UNBOUND2K27|" + redeemed + "|token-" + redeemed, "GATE-01", "gate1").valid()).isTrue();
        assertThat(ticketService.deleteTickets(new com.nexora.ticketing.dto.DeleteTicketsRequest(
                java.util.List.of(cancelled, redeemed))).deleted()).isEqualTo(2);
        assertThat(ticketRepository.count()).isZero();
        assertThat(scanAttemptRepository.count()).isEqualTo(1);
    }

    @Test
    void adminCanDiscountUnissuedTicketWithoutChangingOriginalPriceOrQr() {
        String number = "NX27-PRICE-TEST";
        String token = "price-test-token";
        byte[] csv = manifestRow(number, token, "PRICE-KEY").getBytes(StandardCharsets.UTF_8);
        ticketService.importManifest(new ByteArrayInputStream(csv));
        var changed = ticketService.updatePrice(number, new java.math.BigDecimal("2400"), "Promotional discount", "admin");
        assertThat(changed.faceValueInr()).isEqualByComparingTo("2500");
        assertThat(changed.sellingPriceInr()).isEqualByComparingTo("2400");
        assertThat(changed.priceChangedBy()).isEqualTo("admin");
        assertThat(changed.priceChangeReason()).isEqualTo("Promotional discount");
        assertThat(ticketService.importManifest(new ByteArrayInputStream(csv)).alreadyImported()).isEqualTo(1);
        assertThat(ticketService.listTickets(number, null).getFirst().sellingPriceInr()).isEqualByComparingTo("2400");
        assertThat(new String(ticketService.attendanceCsv(), StandardCharsets.UTF_8)).contains("selling_price_inr,discount_inr").contains("2400.00", "100.00");
        for (String invalid : java.util.List.of("-1", "1.001", "10000000000")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> ticketService.updatePrice(number,
                    new java.math.BigDecimal(invalid), "Invalid test", "admin")).isInstanceOf(IllegalArgumentException.class);
        }
        ticketService.activate(number, new ActivationRequest("TEST-PAID"), "admin");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ticketService.updatePrice(number,
                new java.math.BigDecimal("2300"), "Late adjustment", "admin")).isInstanceOf(IllegalStateException.class);
        assertThat(ticketService.scanQr("NX27|v1|UNBOUND2K27|" + number + "|" + token, "GATE-01", "gate1").valid()).isTrue();
    }

    private String manifestRow(String ticketNumber, String qrToken, String backupCode) {
        String qrHash = com.nexora.ticketing.util.Hashing.sha256(qrToken);
        String backupHash = com.nexora.ticketing.util.Hashing.sha256(backupCode);
        return "ticket_number,batch_id,event_code,event_name,event_date,venue,ticket_type,quantity,face_value_inr,sales_channel,status,qr_payload_version,qr_token_sha256,backup_code_sha256\n"
                + ticketNumber + ",TEST-BATCH,UNBOUND2K27,Test Event,2026-12-31,Test Venue,STAG / SINGLE ENTRY,1,2500,OFFLINE,UNISSUED,1," + qrHash + "," + backupHash + "\n";
    }
}
