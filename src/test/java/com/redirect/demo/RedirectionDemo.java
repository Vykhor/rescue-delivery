package com.redirect.demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.redirect.RescueDeliveryApplication;
import com.redirect.repository.RedirectionRepository;
import org.springframework.boot.Banner;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

/**
 * Runs the task example from SPEC.md, section 6, over real HTTP. Starts its own application on a
 * free port, so the data is always fresh. Fails if any step gives an unexpected result.
 */
public final class RedirectionDemo {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String baseUrl;
    private final RedirectionRepository repository;

    private RedirectionDemo(String baseUrl, RedirectionRepository repository) {
        this.baseUrl = baseUrl;
        this.repository = repository;
    }

    public static void main(String[] args) throws Exception {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(RescueDeliveryApplication.class)
                .bannerMode(Banner.Mode.OFF)
                .run("--server.port=0", "--server.address=127.0.0.1", "--logging.level.root=error")) {
            String port = context.getEnvironment().getRequiredProperty("local.server.port");
            new RedirectionDemo("http://127.0.0.1:" + port, context.getBean(RedirectionRepository.class)).run();
        }
    }

    private void run() throws IOException, InterruptedException {
        step("1. U1 looks for pickup points for parcel P1");
        Response options = findPoints("U1", "P1");
        check(options.status() == 200 && options.body().findValuesAsText("id").equals(List.of("A", "B")),
                "U1 sees A, then B");

        step("2. U2 takes the last slot at A for parcel P2");
        check(confirm("U2", "P2", "A", "u2-key-1").status() == 201, "U2 gets a receipt for A");

        step("3. U1 tries A, which is now full");
        Response full = confirm("U1", "P1", "A", "u1-key-1");
        check(full.status() == 409
                        && full.body().path("code").asText().equals("POINT_FULL")
                        && full.body().path("suggestion").path("id").asText().equals("B"),
                "A is full and B is suggested");

        step("4. U1 confirms B");
        Response receipt = confirm("U1", "P1", "B", "u1-key-2");
        check(receipt.status() == 201, "U1 gets a receipt for B");

        step("5. U1 did not see the response and retries with the same key");
        Response retry = confirm("U1", "P1", "B", "u1-key-2");
        check(retry.equals(receipt), "The receipt is the same");

        // No parcel is in transit any more, so the slots of B cannot be read through the API.
        step("6. Slots left at B, read from the in-memory state");
        int slots = repository.findPoint("B").orElseThrow().slots();
        System.out.println("   B: " + slots);
        check(slots == 1, "B has one slot left");

        System.out.println("\nDemo finished: every step gave the expected result.");
    }

    private Response findPoints(String callerId, String parcelId) throws IOException, InterruptedException {
        String path = "/api/v1/parcels/" + parcelId + "/pickup-points";
        System.out.println("   GET " + path + "  X-Caller-Id: " + callerId);
        return send(request(path, callerId).GET().build());
    }

    private Response confirm(String callerId, String parcelId, String pointId, String requestKey)
            throws IOException, InterruptedException {
        String path = "/api/v1/parcels/" + parcelId + "/redirections";
        String body = objectMapper.createObjectNode().put("pointId", pointId).toString();
        System.out.println("   POST " + path + "  X-Caller-Id: " + callerId
                + "  Idempotency-Key: " + requestKey + "  " + body);
        return send(request(path, callerId)
                .header("Idempotency-Key", requestKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build());
    }

    private HttpRequest.Builder request(String path, String callerId) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(TIMEOUT).header("X-Caller-Id", callerId);
    }

    private Response send(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        System.out.println("   " + response.statusCode() + " " + response.body());
        return new Response(response.statusCode(), objectMapper.readTree(response.body()));
    }

    private static void step(String title) {
        System.out.println("\n" + title);
    }

    private static void check(boolean passed, String expectation) {
        if (!passed) {
            throw new IllegalStateException("Unexpected result. Expected: " + expectation);
        }
        System.out.println("   OK: " + expectation);
    }

    private record Response(int status, JsonNode body) {
    }
}
