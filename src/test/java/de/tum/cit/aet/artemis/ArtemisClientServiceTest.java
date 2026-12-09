package de.tum.cit.aet.artemis;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import de.tum.cit.aet.core.config.ArtemisConfig;
import de.tum.cit.aet.repositoryProcessing.dto.ParticipationDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Tests {@link ArtemisClientService} against a stub HTTP server that mimics the Artemis REST API.
 */
class ArtemisClientServiceTest {

    private HttpServer server;
    private String serverUrl;
    private final Map<String, String> responses = new ConcurrentHashMap<>();
    private final List<String> requestedUris = new CopyOnWriteArrayList<>();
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
        requestedUris.add(uri);
        String body = responses.get(uri);
        int status = body != null ? 200 : 404;
        byte[] bytes = (body != null ? body : "{}").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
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
    void isUserInstructor_usesCourseInstructorsEndpoint() {
        responses.put("/api/course/courses/478/instructors", "[{\"id\":5,\"login\":\"ge64zoh\",\"name\":\"Instructor\"}]");

        assertThat(service.isUserInstructor(serverUrl, "jwt", 478L, "ge64zoh")).isTrue();
        assertThat(service.isUserInstructor(serverUrl, "jwt", 478L, "someoneelse")).isFalse();
    }
}
