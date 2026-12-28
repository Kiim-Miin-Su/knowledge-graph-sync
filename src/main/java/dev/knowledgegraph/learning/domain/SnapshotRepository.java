package dev.knowledgegraph.learning.domain;

import java.time.Instant;
import java.util.Optional;

public interface SnapshotRepository {

    /** 저장된 결과를 통째로 바꾼다. 저장된 쪽이 더 최근이면 그대로 두고 false를 돌려준다. */
    boolean replace(LearningSnapshot snapshot, Instant receivedAt);

    Optional<Received> find();

    record Received(Instant receivedAt, LearningSnapshot snapshot) {
    }
}
