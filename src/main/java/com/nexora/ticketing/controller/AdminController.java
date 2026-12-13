package com.nexora.ticketing.controller;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.nexora.ticketing.dto.ActivationRequest;
import com.nexora.ticketing.dto.BatchImportResponse;
import com.nexora.ticketing.dto.DeleteTicketsRequest;
import com.nexora.ticketing.dto.DeleteTicketsResponse;
import com.nexora.ticketing.dto.DashboardResponse;
import com.nexora.ticketing.dto.TicketView;
import com.nexora.ticketing.service.TicketService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.RequestPart;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AdminController.class);
    private final TicketService ticketService;

    public AdminController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    @PostMapping(value = "/batches/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BatchImportResponse importBatch(@RequestPart("file") MultipartFile file) {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Choose the Nexora CSV manifest first.");
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase().endsWith(".csv")) {
            throw new IllegalArgumentException("Only CSV manifest files are accepted.");
        }
        try {
            return ticketService.importManifest(file.getInputStream());
        } catch (java.io.IOException ex) {
            throw new IllegalArgumentException("Unable to read the uploaded manifest.");
        }
    }

    @GetMapping("/dashboard")
    public DashboardResponse dashboard() {
        return ticketService.dashboard();
    }

    @GetMapping("/tickets")
    public List<TicketView> tickets(@RequestParam(required = false) String q,
                                    @RequestParam(required = false) String status) {
        return ticketService.listTickets(q, status);
    }

    @DeleteMapping("/tickets")
    public DeleteTicketsResponse deleteTickets(@RequestBody DeleteTicketsRequest request, Authentication authentication) {
        DeleteTicketsResponse result = ticketService.deleteTickets(request);
        log.warn("Super-admin {} permanently deleted {} ticket(s): {}", authentication.getName(), result.deleted(), request.ticketNumbers());
        return result;
    }

    public record PriceRequest(java.math.BigDecimal sellingPriceInr, String reason) {}

    @PostMapping("/tickets/{ticketNumber}/price")
    public TicketView updatePrice(@PathVariable String ticketNumber,
                                  @RequestBody PriceRequest request,
                                  Authentication authentication) {
        if (request == null) throw new IllegalArgumentException("Price request is required.");
        return ticketService.updatePrice(ticketNumber, request.sellingPriceInr(), request.reason(), authentication.getName());
    }

    @PostMapping("/tickets/{ticketNumber}/activate")
    public TicketView activate(@PathVariable String ticketNumber,
                               @RequestBody(required = false) ActivationRequest request,
                               Authentication authentication) {
        return ticketService.activate(ticketNumber, request, authentication.getName());
    }

    @PostMapping("/tickets/{ticketNumber}/cancel")
    public TicketView cancel(@PathVariable String ticketNumber, Authentication authentication) {
        return ticketService.cancel(ticketNumber, authentication.getName());
    }

    @GetMapping("/reports/attendance.csv")
    public ResponseEntity<byte[]> attendanceCsv() {
        byte[] body = ticketService.attendanceCsv();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
        headers.setContentDisposition(ContentDisposition.attachment().filename("nexora-attendance-report.csv").build());
        return ResponseEntity.ok().headers(headers).body(body);
    }
}
