package dev.knowledgegraph.learning.infrastructure;

import dev.knowledgegraph.learning.domain.LearningSnapshot;
import dev.knowledgegraph.learning.domain.SnapshotRepository;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.Value;
import org.neo4j.driver.Values;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

/** 화면이 늘 전체를 읽으므로 관계로 풀지 않고 노드 하나에 JSON으로 둔다. */
@Repository
class Neo4jSnapshotRepository implements SnapshotRepository, InitializingBean {

    private final Driver driver;
    private final JsonMapper json;

    Neo4jSnapshotRepository(Driver driver, JsonMapper json) {
        this.driver = driver;
        this.json = json;
    }

    @Override
    public void afterPropertiesSet() {
        try (Session session = driver.session()) {
            session.run("CREATE CONSTRAINT learning_snapshot_identity IF NOT EXISTS"
                    + " FOR (s:LearningSnapshot) REQUIRE s.id IS UNIQUE").consume();
        }
    }

    @Override
    public boolean replace(LearningSnapshot snapshot, Instant receivedAt) {
        String payload = json.writeValueAsString(snapshot);
        try (Session session = driver.session()) {
            return session.executeWrite(tx -> {
                // 노드를 먼저 잠근 뒤 비교해야 동시에 온 두 결과 중 최근 것이 남는다
                Value stored = tx.run("""
                        MERGE (s:LearningSnapshot {id: 'current'})
                        SET s.locked = true REMOVE s.locked
                        RETURN s.computedAt AS computedAt
                        """).single().get("computedAt");
                if (!stored.isNull() && snapshot.isOlderThan(stored.asOffsetDateTime().toInstant())) {
                    return false;
                }
                tx.run("""
                        MATCH (s:LearningSnapshot {id: 'current'})
                        SET s.computedAt = $computedAt, s.receivedAt = $receivedAt, s.payload = $payload
                        """, Values.parameters(
                        "computedAt", snapshot.computedAt().atOffset(ZoneOffset.UTC),
                        "receivedAt", receivedAt.atOffset(ZoneOffset.UTC),
                        "payload", payload)).consume();
                return true;
            });
        }
    }

    @Override
    public Optional<Received> find() {
        try (Session session = driver.session()) {
            return session.executeRead(tx -> tx.run("""
                            MATCH (s:LearningSnapshot {id: 'current'})
                            RETURN s.receivedAt AS receivedAt, s.payload AS payload
                            """).stream().findFirst()
                    .map(row -> new Received(
                            row.get("receivedAt").asOffsetDateTime().toInstant(),
                            json.readValue(row.get("payload").asString(), LearningSnapshot.class))));
        }
    }
}
