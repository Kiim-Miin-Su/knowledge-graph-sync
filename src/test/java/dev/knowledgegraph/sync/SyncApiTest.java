package dev.knowledgegraph.sync;

import dev.knowledgegraph.note.domain.NoteRepository;
import dev.knowledgegraph.note.domain.SourceContent;
import dev.knowledgegraph.note.domain.SourceRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.Driver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.neo4j.Neo4jContainer;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** 유일성, 잠금, 커서는 모의 객체로 확인할 수 없어 실제 Neo4j에서 검사한다. */
@SpringBootTest(properties = "device.token=" + SyncApiTest.TOKEN)
@AutoConfigureMockMvc
@Testcontainers
class SyncApiTest {

    static final String TOKEN = "test-token-test-token-test-token-test";

    @Container
    @ServiceConnection
    static final Neo4jContainer neo4j = new Neo4jContainer("neo4j:5.26-community");

    @Autowired
    NoteRepository notes;
    @Autowired
    Driver driver;
    @Autowired
    MockMvcTester mvc;

    @BeforeEach
    void clear() {
        run("MATCH (n) WHERE NOT n:Feed DETACH DELETE n");
        run("MATCH (f:Feed) SET f.last = 0, f.epoch = randomUUID()");
    }

    @Test
    void theSamePageCollectedAgainIsStillOneNote() {
        assertThat(save("a", "가")).isTrue();
        assertThat(save("a", "가")).isFalse();
        assertThat(save("a", "나")).isTrue();
        assertThat(count("Note")).isEqualTo(1);
        assertThat(count("Revision")).isEqualTo(2);

        assertThat(get("")).hasStatusOk().bodyJson().satisfies(json -> {
            assertThat(json).extractingPath("$.items.length()").isEqualTo(1);
            assertThat(json).extractingPath("$.items[0].text").isEqualTo("나");
            assertThat(json).extractingPath("$.items[0].revision").isEqualTo(2);
            assertThat(json).extractingPath("$.items[0].sourceId").isEqualTo("notion:a");
            assertThat(json).extractingPath("$.items[0].noteId").isEqualTo(new SourceRef("notion", "a").noteId());
        });
    }

    @Test
    void recordTypeIsDeliveredAndMayBeMissingInOldRevisions() {
        save("a", "가");
        save("b", "나");
        run("MATCH (r:Revision {text: '나'}) REMOVE r.recordType");
        assertThat(get("")).bodyJson().extractingPath("$.items[*].recordType").asArray().containsExactly("학습", "");
    }

    @Test
    void simultaneousCollectionsDoNotDuplicateOrSkip() throws Exception {
        List<Callable<Boolean>> writes = IntStream.range(0, 40)
                .<Callable<Boolean>>mapToObj(i -> () -> save("page-" + i % 4, "본문 " + i % 8)).toList();
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (var result : pool.invokeAll(writes)) {
                result.get();
            }
        }
        assertThat(count("Note")).isEqualTo(4);
        long revisions = count("Revision");
        assertThat(single("MATCH (f:Feed) RETURN f.last AS value")).isEqualTo(revisions);
        assertThat(single("MATCH (r:Revision) RETURN count(DISTINCT r.changeSeq) AS value")).isEqualTo(revisions);
        assertThat(single("MATCH (:Note)-[c:CURRENT]->() RETURN count(c) AS value")).isEqualTo(4);
    }

    @Test
    void cursorContinuesWhereTheMacStopped() {
        save("a", "가");
        save("b", "나");
        save("c", "다");
        String first = nextCursor("?limit=2");
        assertThat(get("?limit=2")).bodyJson().extractingPath("$.hasMore").isEqualTo(true);
        assertThat(get("?after=" + first)).bodyJson().extractingPath("$.items[*].text").asArray().containsExactly("다");
        String last = nextCursor("?after=" + first);
        assertThat(get("?after=" + last)).bodyJson().extractingPath("$.items").asArray().isEmpty();
        assertThat(nextCursor("?after=" + last)).isEqualTo(last);

        save("a", "가 고침");
        assertThat(get("?after=" + last)).bodyJson().extractingPath("$.items[*].text").asArray().containsExactly("가 고침");
    }

    @Test
    void cursorFromAnotherDatabaseIsRejected() {
        save("a", "가");
        String cursor = nextCursor("");
        run("MATCH (f:Feed) SET f.epoch = randomUUID()");
        assertThat(get("?after=" + cursor)).hasStatus(410);
        assertThat(get("?after=broken")).hasStatus(400);
        assertThat(get("?limit=0")).hasStatus(400);
        assertThat(get("?limit=101")).hasStatus(400);
    }

    @Test
    void requestWithoutTheDeviceTokenIsRejected() {
        save("a", "비공개 메모");
        assertThat(mvc.get().uri("/api/v1/sync/changes")).hasStatus(401).body().isEmpty();
        assertThat(mvc.get().uri("/api/v1/sync/changes").header("Authorization", "Bearer " + TOKEN + "x")).hasStatus(401);
        assertThat(mvc.get().uri("/other")).hasStatus(401);
    }

    private boolean save(String page, String text) {
        return notes.save(new SourceRef("notion", page),
                new SourceContent("제목", text, "https://example.com/" + page, List.of("Dev"), "학습", Instant.EPOCH));
    }

    private org.springframework.test.web.servlet.assertj.MvcTestResult get(String query) {
        return mvc.get().uri("/api/v1/sync/changes" + query).header("Authorization", "Bearer " + TOKEN).exchange();
    }

    private String nextCursor(String query) {
        var holder = new String[1];
        assertThat(get(query)).bodyJson().extractingPath("$.nextCursor").asString().satisfies(value -> holder[0] = value);
        return holder[0];
    }

    private long count(String label) {
        return single("MATCH (n:" + label + ") RETURN count(n) AS value");
    }

    private long single(String cypher) {
        try (var session = driver.session()) {
            return session.run(cypher).single().get("value").asLong();
        }
    }

    private void run(String cypher) {
        try (var session = driver.session()) {
            session.run(cypher).consume();
        }
    }
}
