package dev.knowledgegraph.note.infrastructure;

import dev.knowledgegraph.note.domain.Note;
import dev.knowledgegraph.note.domain.NoteRepository;
import dev.knowledgegraph.note.domain.SourceContent;
import dev.knowledgegraph.note.domain.SourceRef;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.neo4j.driver.TransactionContext;
import org.neo4j.driver.Values;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

@Repository
class Neo4jNoteRepository implements NoteRepository {

    private final Driver driver;
    private final Clock clock;

    Neo4jNoteRepository(Driver driver, Clock clock) {
        this.driver = driver;
        this.clock = clock;
    }

    @Override
    public boolean save(SourceRef source, SourceContent content) {
        try (Session session = driver.session()) {
            return session.executeWrite(tx -> {
                // 변경 번호를 먼저 잠가 쓰기를 한 줄로 세운다. 읽는 쪽은 번호를 건너뛰지 않는다.
                long change = tx.run("MATCH (f:Feed {id: 'changes'}) SET f.locked = true RETURN f.last AS last")
                        .single().get("last").asLong() + 1;
                Optional<Note> next = find(tx, source).orElseGet(() -> Note.empty(source)).receive(content);
                next.ifPresent(note -> write(tx, source, content, note, change));
                tx.run("MATCH (f:Feed {id: 'changes'}) SET f.last = $last REMOVE f.locked",
                        Values.parameters("last", next.isPresent() ? change : change - 1)).consume();
                return next.isPresent();
            });
        }
    }

    private Optional<Note> find(TransactionContext tx, SourceRef source) {
        return tx.run("""
                        MATCH (:Source {provider: $provider, externalId: $externalId})
                              -[:CAPTURED_AS]->(n:Note)-[:CURRENT]->(r:Revision)
                        RETURN n.id AS id, r.seq AS seq, r.hash AS hash
                        """, Values.parameters("provider", source.provider(), "externalId", source.externalId()))
                .stream().findFirst()
                .map(row -> new Note(row.get("id").asString(), row.get("seq").asInt(), row.get("hash").asString()));
    }

    private void write(TransactionContext tx, SourceRef source, SourceContent content, Note note, long change) {
        tx.run("""
                MERGE (s:Source {provider: $provider, externalId: $externalId})
                MERGE (n:Note {id: $id})
                MERGE (s)-[:CAPTURED_AS]->(n)
                WITH n
                OPTIONAL MATCH (n)-[previous:CURRENT]->(:Revision)
                DELETE previous
                CREATE (n)-[:HAS_REVISION]->(r:Revision {
                    noteId: $id, seq: $seq, changeSeq: $change, hash: $hash,
                    title: $title, text: $text, url: $url, domains: $domains, recordType: $recordType,
                    editedAt: $editedAt, capturedAt: $capturedAt})
                CREATE (n)-[:CURRENT]->(r)
                """, Values.parameters(
                "provider", source.provider(), "externalId", source.externalId(),
                "id", note.id(), "seq", note.revision(), "change", change, "hash", note.hash(),
                "title", content.title(), "text", content.text(), "url", content.url(), "domains", content.domains(),
                "recordType", content.recordType(),
                "editedAt", content.editedAt().atOffset(ZoneOffset.UTC),
                "capturedAt", clock.instant().atOffset(ZoneOffset.UTC))).consume();
    }

    static List<String> schema() {
        return List.of(
                "CREATE CONSTRAINT source_identity IF NOT EXISTS FOR (s:Source) REQUIRE (s.provider, s.externalId) IS UNIQUE",
                "CREATE CONSTRAINT note_identity IF NOT EXISTS FOR (n:Note) REQUIRE n.id IS UNIQUE",
                "CREATE CONSTRAINT revision_identity IF NOT EXISTS FOR (r:Revision) REQUIRE (r.noteId, r.seq) IS UNIQUE",
                "CREATE CONSTRAINT revision_change IF NOT EXISTS FOR (r:Revision) REQUIRE r.changeSeq IS UNIQUE",
                "CREATE CONSTRAINT feed_identity IF NOT EXISTS FOR (f:Feed) REQUIRE f.id IS UNIQUE");
    }
}
