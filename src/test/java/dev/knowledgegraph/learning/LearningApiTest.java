package dev.knowledgegraph.learning;

import dev.knowledgegraph.learning.application.LearningStatus;
import dev.knowledgegraph.learning.domain.LearningSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.neo4j.driver.Driver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.neo4j.Neo4jContainer;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

/** 저장의 순서와 로그인은 모의 객체로 확인할 수 없어 실제 Neo4j와 보안 설정으로 검사한다. */
@SpringBootTest(properties = "device.token=" + LearningApiTest.TOKEN)
@AutoConfigureMockMvc
@Testcontainers
class LearningApiTest {

    static final String TOKEN = "test-token-test-token-test-token-test";
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    @Container
    @ServiceConnection
    static final Neo4jContainer neo4j = new Neo4jContainer("neo4j:5.26-community");

    @Autowired
    Driver driver;
    @Autowired
    LearningStatus status;
    @Autowired
    MockMvcTester mvc;

    @BeforeEach
    void clear() {
        try (var session = driver.session()) {
            session.run("MATCH (s:LearningSnapshot) DELETE s").consume();
        }
    }

    @Test
    void theNewestResultReplacesTheWholePreviousOne() {
        assertThat(put(json(NOW.minusSeconds(60), "Kafka"))).hasStatus(204);
        assertThat(put(json(NOW, "Outbox"))).hasStatus(204);
        assertThat(put(json(NOW, "Outbox"))).as("응답을 받지 못해 다시 보낸 것").hasStatus(204);
        assertThat(put(json(NOW.minusSeconds(30), "Saga"))).hasStatus(409);
        assertThat(status.current()).hasValueSatisfying(it -> {
            assertThat(it.snapshot().computedAt()).isEqualTo(NOW);
            assertThat(it.snapshot().topics()).extracting(LearningSnapshot.Topic::name).containsExactly("Outbox");
        });
    }

    @Test
    void simultaneousResultsLeaveTheNewest() throws Exception {
        List<Callable<MvcTestResult>> sends = IntStream.range(0, 24)
                .<Callable<MvcTestResult>>mapToObj(i -> () -> put(json(NOW.minusSeconds(i * 7 % 24), "Outbox"))).toList();
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (var result : pool.invokeAll(sends)) {
                assertThat(result.get().getResponse().getStatus()).isIn(204, 409);
            }
        }
        assertThat(status.current()).hasValueSatisfying(it -> assertThat(it.snapshot().computedAt()).isEqualTo(NOW));
        try (var session = driver.session()) {
            assertThat(session.run("MATCH (s:LearningSnapshot) RETURN count(s) AS n").single().get("n").asInt()).isEqualTo(1);
        }
    }

    /** 노트의 글이 약속하지 않은 칸에 섞여 오면 저장하지 않고, 받은 값을 답에 옮기지도 않는다. */
    @Test
    void unknownFieldsAreRefusedWithoutRepeatingTheirValues() {
        String leaked = json(NOW, "Outbox").replace("\"topics\": [\"Outbox\"]", "\"topics\": [\"Outbox\"], \"body\": \"노트에 적은 글\"");
        assertThat(put(leaked)).hasStatus(400).bodyText().contains("records").doesNotContain("노트에 적은 글");
        assertThat(status.current()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "{", "[]", "{\"schemaVersion\": 2}"})
    void malformedResultsAreRefused(String body) {
        assertThat(put(body)).hasStatus(400);
    }

    /** 먼 미래의 시각을 받으면 그 뒤의 올바른 결과가 모두 거절된다. */
    @Test
    void resultsFromTheFutureAreRefused() {
        assertThat(put(json(Instant.now().plus(1, ChronoUnit.HOURS), "Outbox"))).hasStatus(400);
    }

    @Test
    void oversizedResultsAreRefused() {
        assertThat(put(" ".repeat(1024 * 1024 + 1))).hasStatus(413);
    }

    @Test
    void sendingNeedsTheDeviceToken() {
        assertThat(mvc.put().uri("/api/v1/learning/snapshot").content(json(NOW, "Outbox"))).hasStatus(401);
        assertThat(mvc.post().uri("/api/v1/learning/links")).hasStatus(401);
        assertThat(mvc.post().uri("/ott/generate").param("username", "owner").with(csrf())).hasStatus(401);
    }

    @Test
    void aLinkOpensThePageOnlyOnce() throws Exception {
        put(json(NOW, "Outbox"));
        String token = link();
        assertThat(mvc.get().uri("/login/ott").param("token", token)).hasStatusOk().bodyText().contains(token);

        MvcTestResult login = login(token);
        assertThat(login).hasStatus(302).hasRedirectedUrl("/learning");
        var session = (MockHttpSession) login.getRequest().getSession(false);
        assertThat(mvc.get().uri("/learning").session(session)).hasStatusOk().hasForwardedUrl("/learning/index.html");
        assertThat(mvc.get().uri("/learning/data").session(session)).hasStatusOk()
                .bodyJson().extractingPath("$.snapshot.topics[0].name").isEqualTo("Outbox");

        assertThat(login(token)).as("이미 쓴 링크").hasStatus(401);
    }

    /** 로그인 쿠키와 기기 토큰은 서로의 자리에서 통하지 않는다. */
    @Test
    void thePageAndTheApiDoNotShareCredentials() throws Exception {
        var session = (MockHttpSession) login(link()).getRequest().getSession(false);
        assertThat(mvc.get().uri("/api/v1/sync/changes").session(session)).hasStatus(401);
        assertThat(mvc.get().uri("/learning/data").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)).hasStatus(401);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/learning", "/learning/data", "/learning/index.html", "/learning/app.js"})
    void nothingIsShownWithoutLogin(String path) {
        assertThat(mvc.get().uri(path)).hasStatus(401).bodyText().contains("kg learning open");
    }

    @Test
    void beforeTheFirstResultThePageHasNoData() throws Exception {
        var session = (MockHttpSession) login(link()).getRequest().getSession(false);
        assertThat(mvc.get().uri("/learning/data").session(session)).hasStatus(204);
    }

    private MvcTestResult put(String body) {
        return mvc.put().uri("/api/v1/learning/snapshot").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                .contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private String link() throws Exception {
        String body = mvc.post().uri("/api/v1/learning/links").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
                .exchange().getResponse().getContentAsString();
        return body.replaceAll(".*token=([^\"]+)\".*", "$1");
    }

    private MvcTestResult login(String token) {
        return mvc.post().uri("/login/ott").param("token", token).with(csrf()).exchange();
    }

    private static String json(Instant computedAt, String topic) {
        return """
                {"schemaVersion": 1, "computedAt": "%s",
                 "coachings": [{"by": "CLAUDE", "pickedOn": "2026-01-02", "topic": "%s", "title": "제목", "why": "이유",
                   "steps": ["할 일"], "doneWhen": "기준", "status": "STARTED", "log": [{"date": "2026-01-03", "type": "WORKED"}]}],
                 "candidates": [{"topic": "%s", "rule": "MENTIONED_NOT_PRACTICED", "mentions": 2, "openQuestions": 1}],
                 "topics": [{"name": "%s", "area": "Dev", "goal": true}],
                 "records": [{"date": "2026-01-02", "topics": ["%s"], "explained": [], "practiced": [], "chat": {"tool": "CODEX", "openQuestions": 1}}]}
                """.formatted(computedAt, topic, topic, topic, topic);
    }
}
