package de.tum.cit.aet.artemis;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import de.tum.cit.aet.core.config.ArtemisConfig;
import de.tum.cit.aet.core.exceptions.ArtemisConnectionException;
import de.tum.cit.aet.repositoryProcessing.dto.ArtemisSshPublicKeyDTO;
import de.tum.cit.aet.repositoryProcessing.dto.ParticipationDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * Tests {@link ArtemisClientService} against a stub HTTP server that mimics the Artemis REST API.
 */
class ArtemisClientServiceTest {

    private HttpServer server;
    private String serverUrl;
    private final Map<String, String> responses = new ConcurrentHashMap<>();
    private final List<String> requestedUris = new CopyOnWriteArrayList<>();
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();
    private ArtemisClientService service;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", this::handle);
        server.start();
        serverUrl = "http://localhost:" + server.getAddress().getPort();
        service = new ArtemisClientService(mock(ArtemisConfig.class));
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String uri = exchange.getRequestURI().toString();
        String method = exchange.getRequestMethod();
        requestedUris.add(uri);
        String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        requests.add(new RecordedRequest(method, uri, requestBody, exchange.getRequestHeaders().getFirst("Cookie")));
        // Responses can be keyed by "METHOD uri" or by uri alone (any method)
        String body = responses.getOrDefault(method + " " + uri, responses.get(uri));
        int status = body != null ? 200 : 404;
        byte[] bytes = (body != null ? body : "{}").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private record RecordedRequest(String method, String uri, String body, String cookie) {
    }

    private static String pageUri(int page) {
        return "/api/exercise/exercises/7/participations/page?page=" + page + "&pageSize=200&sortingOrder=ASCENDING&sortedColumn=id";
    }

    private static String participationEntry(long participationId, Long teamId) {
        String team = teamId != null ? ",\"teamId\":" + teamId : "";
        return "{\"participationId\":" + participationId + team
                + ",\"repositoryUri\":\"https://git/repo-" + participationId + ".git\",\"submissionCount\":3,"
                + "\"participantName\":\"ignored\",\"initializationState\":\"INITIALIZED\"}";
    }

    @Test
    void fetchParticipations_joinsPagedParticipationsWithTeams() {
        responses.put("/api/exercise/exercises/7/teams", """
                [{"id":11,"name":"Team A","shortName":"a","image":"x",
                  "owner":{"id":1,"login":"tutor1","name":"Tutor","email":"tutor@tum.de"},
                  "students":[{"id":2,"login":"alice","name":"Alice","firstName":"Alice","email":"alice@tum.de"}]}]
                """);
        // First page is full, so the client must request a second one
        String fullPage = IntStream.rangeClosed(1, 200)
                .mapToObj(i -> participationEntry(i, 11L))
                .collect(Collectors.joining(",", "[", "]"));
        responses.put(pageUri(0), fullPage);
        // Individual practice participation (no team) and a participation of an unknown team are skipped
        responses.put(pageUri(1), "[" + participationEntry(201, 11L) + "," + participationEntry(202, null) + ","
                + participationEntry(203, 99L) + "]");

        List<ParticipationDTO> participations = service.fetchParticipations(serverUrl, "jwt", 7L);

        assertThat(participations).hasSize(201);
        assertThat(participations).allSatisfy(participation -> assertThat(participation.team()).isNotNull());
        ParticipationDTO first = participations.getFirst();
        assertThat(first.id()).isEqualTo(1L);
        assertThat(first.repositoryUri()).isEqualTo("https://git/repo-1.git");
        assertThat(first.submissionCount()).isEqualTo(3);
        assertThat(first.team().name()).isEqualTo("Team A");
        assertThat(first.team().students()).singleElement()
                .satisfies(student -> assertThat(student.email()).isEqualTo("alice@tum.de"));
        assertThat(first.team().owner().login()).isEqualTo("tutor1");
        assertThat(participations.getLast().id()).isEqualTo(201L);
        assertThat(requestedUris).doesNotContain(pageUri(2));
    }

    @Test
    void fetchParticipations_teamWithoutStudentsHasEmptyStudentList() {
        // Artemis omits empty lists (@JsonInclude NON_EMPTY), so a team without members has no "students" field
        responses.put("/api/exercise/exercises/7/teams", "[{\"id\":11,\"name\":\"Empty Team\",\"shortName\":\"e\"}]");
        responses.put(pageUri(0), "[" + participationEntry(1, 11L) + "]");

        List<ParticipationDTO> participations = service.fetchParticipations(serverUrl, "jwt", 7L);

        assertThat(participations).singleElement()
                .satisfies(participation -> assertThat(participation.team().students()).isNotNull().isEmpty());
    }

    @Test
    void isUserInstructor_usesCourseInstructorsEndpoint() {
        responses.put("/api/course/courses/478/instructors", "[{\"id\":5,\"login\":\"ge64zoh\",\"name\":\"Instructor\"}]");

        assertThat(service.isUserInstructor(serverUrl, "jwt", 478L, "ge64zoh")).isTrue();
        assertThat(service.isUserInstructor(serverUrl, "jwt", 478L, "someoneelse")).isFalse();
    }

    @Test
    void fetchSshCloneUrlTemplate_readsManagementInfo() {
        responses.put("/management/info", "{\"sshCloneURLTemplate\":\"ssh://git@host:7921/\",\"build\":{}}");

        assertThat(service.fetchSshCloneUrlTemplate(serverUrl)).isEqualTo("ssh://git@host:7921/");
        assertThat(requests).singleElement().satisfies(request -> assertThat(request.cookie()).isNull());
    }

    @Test
    void fetchSshCloneUrlTemplate_throwsWhenMissing() {
        responses.put("/management/info", "{\"build\":{}}");

        assertThatThrownBy(() -> service.fetchSshCloneUrlTemplate(serverUrl))
                .isInstanceOf(ArtemisConnectionException.class)
                .hasMessageContaining("Artemis does not offer SSH access");
    }

    @Test
    void fetchSshHostKeyFingerprints_returnsFingerprints() {
        responses.put("/api/localvc/public/ssh-fingerprints", """
                {"hostKeys":[{"algorithm":"Ed25519","fingerprint":"SHA256:oDe+WH0gv74gIyAwrYlcBHm/GY+5m9DfsRnSHM/t5lM"},
                             {"algorithm":"RSA","fingerprint":"SHA256:other"}]}
                """);

        assertThat(service.fetchSshHostKeyFingerprints(serverUrl))
                .containsExactlyInAnyOrder("SHA256:oDe+WH0gv74gIyAwrYlcBHm/GY+5m9DfsRnSHM/t5lM", "SHA256:other");
    }

    @Test
    void addSshPublicKey_postsLabelKeyAndExpiry() {
        responses.put("POST /api/programming/ssh-settings/public-key", "");
        ZonedDateTime expiry = ZonedDateTime.of(2027, 6, 7, 12, 0, 0, 0, ZoneOffset.UTC);

        service.addSshPublicKey(serverUrl, "jwt-token", "Harmonia", "ecdsa-sha2-nistp384 AAAAkey", expiry);

        assertThat(requests).singleElement().satisfies(request -> {
            assertThat(request.method()).isEqualTo("POST");
            assertThat(request.uri()).isEqualTo("/api/programming/ssh-settings/public-key");
            assertThat(request.cookie()).isEqualTo("jwt=jwt-token");
            assertThat(request.body())
                    .contains("\"label\":\"Harmonia\"")
                    .contains("\"publicKey\":\"ecdsa-sha2-nistp384 AAAAkey\"")
                    .contains("\"expiryDate\":\"2027-06-07T12:00:00Z\"");
        });
    }

    @Test
    void listSshPublicKeys_parsesIdAndPublicKey() {
        responses.put("GET /api/programming/ssh-settings/public-keys", """
                [{"id":42,"label":"Harmonia","publicKey":"ecdsa-sha2-nistp384 AAAAkey","keyHash":"SHA256:x",
                  "creationDate":"2026-12-09T10:00:00Z","lastUsedDate":null,"expiryDate":"2027-06-07T12:00:00Z"}]
                """);

        List<ArtemisSshPublicKeyDTO> keys = service.listSshPublicKeys(serverUrl, "jwt-token");

        assertThat(keys).singleElement().satisfies(key -> {
            assertThat(key.id()).isEqualTo(42L);
            assertThat(key.label()).isEqualTo("Harmonia");
            assertThat(key.publicKey()).isEqualTo("ecdsa-sha2-nistp384 AAAAkey");
            assertThat(key.expiryDate().toInstant()).isEqualTo(Instant.parse("2027-06-07T12:00:00Z"));
        });
        assertThat(requests.getFirst().cookie()).isEqualTo("jwt=jwt-token");
    }

    @Test
    void deleteSshPublicKey_ignoresNotFound() {
        // No response registered: the stub answers 404
        assertThatCode(() -> service.deleteSshPublicKey(serverUrl, "jwt-token", 42L)).doesNotThrowAnyException();

        assertThat(requests).singleElement().satisfies(request -> {
            assertThat(request.method()).isEqualTo("DELETE");
            assertThat(request.uri()).isEqualTo("/api/programming/ssh-settings/public-key/42");
        });
    }
}
