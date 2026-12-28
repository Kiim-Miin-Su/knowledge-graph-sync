package dev.knowledgegraph.note.domain;

public interface NoteRepository {

    /**
     * 현재 판을 잠근 채 {@link Note#receive}로 판단하고, 새 판이면 저장한다.
     *
     * @return 새 판을 저장했으면 true
     */
    boolean save(SourceRef source, SourceContent content);
}
