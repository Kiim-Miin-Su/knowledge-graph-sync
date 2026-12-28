package dev.knowledgegraph.sync.infrastructure;

import dev.knowledgegraph.sync.domain.Change;
import dev.knowledgegraph.sync.domain.ChangeFeed;
import dev.knowledgegraph.sync.domain.Cursor;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.Value;
import org.neo4j.driver.Values;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
class Neo4jChangeFeed implements ChangeFeed {

    private final Driver driver;

    Neo4jChangeFeed(Driver driver) {
        this.driver = driver;
    }

    @Override
    public Cursor latest() {
        try (Session session = driver.session()) {
            return session.executeRead(tx -> {
                var row = tx.run("MATCH (f:Feed {id: 'changes'}) RETURN f.epoch AS epoch, f.last AS last").single();
                return new Cursor(row.get("epoch").asString(), row.get("last").asLong());
            });
        }
    }

    @Override
    public List<Change> after(long after, int limit) {
        try (Session session = driver.session()) {
            return session.executeRead(tx -> tx.run("""
                    MATCH (s:Source)-[:CAPTURED_AS]->(n:Note)-[:CURRENT]->(r:Revision)
                    WHERE r.changeSeq > $after
                    RETURN r {.*, sourceId: s.provider + ':' + s.externalId} AS r
                    ORDER BY r.changeSeq
                    LIMIT $limit
                    """, Values.parameters("after", after, "limit", limit)).list(row -> toChange(row.get("r"))));
        }
    }

    private static Change toChange(Value r) {
        return new Change(
                r.get("changeSeq").asLong(), r.get("noteId").asString(), r.get("seq").asInt(),
                r.get("sourceId").asString(), r.get("url").asString(), r.get("title").asString(), r.get("text").asString(),
                r.get("domains").asList(Value::asString),
                r.get("recordType").asString(""), // 기록 유형을 읽기 전에 저장한 판에는 없다
                r.get("editedAt").asOffsetDateTime().toInstant());
    }
}
