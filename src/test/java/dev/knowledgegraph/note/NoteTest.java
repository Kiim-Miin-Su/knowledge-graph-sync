package dev.knowledgegraph.note;

import dev.knowledgegraph.note.domain.Note;
import dev.knowledgegraph.note.domain.SourceContent;
import dev.knowledgegraph.note.domain.SourceRef;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NoteTest {

    private final SourceRef source = new SourceRef("notion", "page-1");

    @Test
    void sameContentDoesNotMakeANewRevision() {
        Note first = Note.empty(source).receive(content("취소 조건", "2026-01-01T00:00:00Z")).orElseThrow();
        assertThat(first.receive(content("취소 조건", "2026-01-02T00:00:00Z"))).isEmpty();
    }

    @Test
    void goingBackToOldContentIsANewRevision() {
        Note first = Note.empty(source).receive(content("가", "2026-01-01T00:00:00Z")).orElseThrow();
        Note second = first.receive(content("나", "2026-01-01T00:00:00Z")).orElseThrow();
        Note third = second.receive(content("가", "2026-01-01T00:00:00Z")).orElseThrow();
        assertThat(third.revision()).isEqualTo(3);
        assertThat(third.id()).isEqualTo(first.id());
    }

    @Test
    void textMovedBetweenFieldsIsADifferentContent() {
        var a = new SourceContent("ab", "c", "", List.of(), "", Instant.EPOCH);
        var b = new SourceContent("a", "bc", "", List.of(), "", Instant.EPOCH);
        assertThat(a.hash()).isNotEqualTo(b.hash());
    }

    @Test
    void changedRecordTypeIsADifferentContent() {
        var a = new SourceContent("제목", "글", "", List.of("Dev"), "", Instant.EPOCH);
        var b = new SourceContent("제목", "글", "", List.of("Dev"), "학습", Instant.EPOCH);
        assertThat(a.hash()).isNotEqualTo(b.hash());
    }

    @Test
    void noteIdDependsOnlyOnTheSource() {
        assertThat(new SourceRef("notion", "page-1").noteId()).isEqualTo(source.noteId());
        assertThat(new SourceRef("notion", "page-2").noteId()).isNotEqualTo(source.noteId());
    }

    private static SourceContent content(String text, String editedAt) {
        return new SourceContent("제목", text, "https://example.com", List.of("Dev"), "학습", Instant.parse(editedAt));
    }
}
