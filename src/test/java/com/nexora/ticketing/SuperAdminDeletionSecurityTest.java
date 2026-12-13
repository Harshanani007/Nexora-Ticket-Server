package com.nexora.ticketing;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.nexora.ticketing.repository.TicketRepository;
import com.nexora.ticketing.service.TicketService;
import com.nexora.ticketing.util.Hashing;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "nexora.security.admin.username=testadmin",
        "nexora.security.admin.password=test-admin-password",
        "nexora.security.staff.users=testgate:test-gate-password",
        "NEXORA_SUPER_ADMIN_USERNAME=testsuper",
        "NEXORA_SUPER_ADMIN_PASSWORD=test-super-password-123"
})
class SuperAdminDeletionSecurityTest {
    @LocalServerPort int port;
    @Autowired TicketService ticketService;
    @Autowired TicketRepository tickets;

    @Test
    void deletionEndpointIsRestrictedToSuperAdmin() throws Exception {
        String number = "NX27-SUPER-SECURITY-TEST";
        String csv = "ticket_number,batch_id,event_code,event_name,event_date,venue,ticket_type,quantity,face_value_inr,sales_channel,status,qr_payload_version,qr_token_sha256,backup_code_sha256\n"
                + number + ",SECURITY-TEST,UNBOUND2K27,Test Event,2026-12-31,Test Venue,STAG,1,2500,OFFLINE,UNISSUED,1,"
                + Hashing.sha256("test-token") + "," + Hashing.sha256("TEST-KEY") + "\n";
        ticketService.importManifest(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));

        assertThat(reprice(number, "testgate", "test-gate-password")).isEqualTo(403);
        assertThat(reprice(number, "testadmin", "test-admin-password")).isEqualTo(200);
        assertThat(reprice(number, "testsuper", "test-super-password-123")).isEqualTo(200);
        assertThat(tickets.findByTicketNumber(number).orElseThrow().getSellingPriceInr()).isEqualByComparingTo("2400");
        assertThat(delete(number, "testadmin", "test-admin-password")).isEqualTo(403);
        assertThat(delete(number, "testgate", "test-gate-password")).isEqualTo(403);
        assertThat(tickets.findByTicketNumber(number)).isPresent();
        assertThat(delete(number, "testsuper", "test-super-password-123")).isEqualTo(200);
        assertThat(tickets.findByTicketNumber(number)).isEmpty();
    }

    private int reprice(String number, String username, String password) throws Exception {
        String auth = Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/admin/tickets/" + number + "/price"))
                .header("Authorization", "Basic " + auth)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"sellingPriceInr\":2400,\"reason\":\"Test discount\"}"))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private int delete(String number, String username, String password) throws Exception {
        String auth = Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/admin/tickets"))
                .header("Authorization", "Basic " + auth)
                .header("Content-Type", "application/json")
                .method("DELETE", HttpRequest.BodyPublishers.ofString("{\"ticketNumbers\":[\"" + number + "\"]}"))
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
