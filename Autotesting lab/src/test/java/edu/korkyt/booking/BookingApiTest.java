package edu.korkyt.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BookingApiTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper mapper = new JsonMapper();

    @LocalServerPort
    private int port;

    @Test
    void createsListsRejectsOverlapAndCancels() throws Exception {
        var equipment = get("/api/equipment");
        assertEquals(200, equipment.statusCode());
        assertEquals(3, mapper.readTree(equipment.body()).size());

        String payload = booking("oscilloscope", "2030-04-08T10:00", "2030-04-08T11:00");
        var created = post(payload);
        assertEquals(201, created.statusCode());
        var booking = mapper.readTree(created.body());
        String id = booking.get("id").asString();
        assertEquals("Aida", booking.get("studentName").asString());
        assertTrue(get("/api/bookings").body().contains(id));

        var conflict = post(booking("oscilloscope", "2030-04-08T10:30", "2030-04-08T11:30"));
        assertEquals(409, conflict.statusCode());
        assertEquals("This equipment is already booked during that time.",
                mapper.readTree(conflict.body()).get("message").asString());

        var otherEquipment = post(booking("multimeter", "2030-04-08T10:30", "2030-04-08T11:30"));
        assertEquals(201, otherEquipment.statusCode());
        assertEquals(204, delete(mapper.readTree(otherEquipment.body()).get("id").asString()).statusCode());

        assertEquals(204, delete(id).statusCode());
        assertFalse(get("/api/bookings").body().contains(id));
        assertEquals(404, delete(id).statusCode());

        var replacement = post(payload);
        assertEquals(201, replacement.statusCode());
        assertEquals(204, delete(mapper.readTree(replacement.body()).get("id").asString()).statusCode());
    }

    @Test
    void returnsErrorsForInvalidRequests() throws Exception {
        assertEquals(400, post(booking("oscilloscope", "2030-04-09T11:00", "2030-04-09T10:00")).statusCode());
        assertEquals(400, post("{").statusCode());
        assertEquals(404, post(booking("unknown", "2030-04-09T10:00", "2030-04-09T11:00")).statusCode());
    }

    @Test
    void allowsOnlyOneConcurrentBookingForTheSameEquipmentAndSlot() throws Exception {
        var request = postRequest(booking("oscilloscope", "2030-04-10T10:00", "2030-04-10T11:00"));
        var first = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        var second = client.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        var responses = List.of(first.get(), second.get());
        assertEquals(List.of(201, 409), responses.stream().map(HttpResponse::statusCode).sorted().toList());
        var created = responses.stream().filter(response -> response.statusCode() == 201).findFirst().orElseThrow();
        assertEquals(204, delete(mapper.readTree(created.body()).get("id").asString()).statusCode());
    }

    private String booking(String equipment, String start, String end) {
        return """
                {"equipmentId":"%s","studentName":"Aida","start":"%s","end":"%s"}
                """.formatted(equipment, start, end);
    }

    private HttpResponse<String> get(String path) throws Exception {
        return client.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String json) throws Exception {
        return client.send(postRequest(json), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest postRequest(String json) {
        return request("/api/bookings").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build();
    }

    private HttpResponse<String> delete(String id) throws Exception {
        return client.send(request("/api/bookings/" + id).DELETE().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
    }
}
