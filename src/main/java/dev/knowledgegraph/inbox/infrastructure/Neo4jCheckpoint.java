package dev.knowledgegraph.inbox.infrastructure;

import dev.knowledgegraph.inbox.domain.Checkpoint;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.Values;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

@Repository
class Neo4jCheckpoint implements Checkpoint {

    private final Driver driver;

    Neo4jCheckpoint(Driver driver) {
        this.driver = driver;
    }

    @Override
    public Optional<Instant> find(String source) {
        try (Session session = driver.session()) {
            return session.executeRead(tx -> tx.run(
                            "MATCH (c:Checkpoint {source: $source}) RETURN c.editedAt AS editedAt",
                            Values.parameters("source", source))
                    .stream().findFirst()
                    .map(row -> row.get("editedAt").asOffsetDateTime().toInstant()));
        }
    }

    @Override
    public void save(String source, Instant editedAt) {
        try (Session session = driver.session()) {
            session.executeWrite(tx -> tx.run(
                    "MERGE (c:Checkpoint {source: $source}) SET c.editedAt = $editedAt",
                    Values.parameters("source", source, "editedAt", editedAt.atOffset(ZoneOffset.UTC))).consume());
        }
    }
}
