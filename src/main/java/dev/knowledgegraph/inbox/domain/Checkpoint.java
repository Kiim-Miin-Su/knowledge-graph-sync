package dev.knowledgegraph.inbox.domain;

import java.time.Instant;
import java.util.Optional;

/** 어디까지 빠짐없이 수집했는지 기억한다. */
public interface Checkpoint {

    Optional<Instant> find(String source);

    void save(String source, Instant editedAt);
}
