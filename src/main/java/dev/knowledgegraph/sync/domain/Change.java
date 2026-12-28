package dev.knowledgegraph.sync.domain;

import java.time.Instant;
import java.util.List;

/** 노트 하나의 현재 판. 그사이 지나간 판은 보내지 않는다. */
public record Change(
        long change, String noteId, int revision, String sourceId, String sourceUrl,
        String title, String text, List<String> domains, String recordType, Instant editedAt) {
}
