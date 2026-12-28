package dev.knowledgegraph.note.domain;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** 외부 자료 한 건의 불변 식별자. 제목이나 내용이 바뀌어도 같은 노트를 가리킨다. */
public record SourceRef(String provider, String externalId) {

    /** 같은 출처에서는 항상 같은 ID가 나온다. 서버 DB를 다시 만들어도 Mac에 노트가 두 개 생기지 않는다. */
    public String noteId() {
        return UUID.nameUUIDFromBytes(toString().getBytes(StandardCharsets.UTF_8)).toString();
    }

    @Override
    public String toString() {
        return provider + ":" + externalId;
    }
}
