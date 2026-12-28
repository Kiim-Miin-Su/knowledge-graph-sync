package dev.knowledgegraph.note.domain;

import java.util.Optional;

/** 출처 한 건에 하나씩 있는 노트와 그 현재 판. */
public record Note(String id, int revision, String hash) {

    public static Note empty(SourceRef source) {
        return new Note(source.noteId(), 0, "");
    }

    /** 현재 판과 내용이 다를 때만 다음 판을 만든다. 예전 내용으로 되돌린 것도 새 판이다. */
    public Optional<Note> receive(SourceContent content) {
        String received = content.hash();
        return received.equals(hash) ? Optional.empty() : Optional.of(new Note(id, revision + 1, received));
    }
}
