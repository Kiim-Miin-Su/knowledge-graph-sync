package dev.knowledgegraph.inbox.domain;

import java.time.Instant;
import java.util.List;

/** 수집함의 행 하나. 본문은 필요할 때 따로 읽는다. */
public record InboxPage(
        String id, String url, Instant editedAt, String title, String memo, String link, List<String> domains) {
}
