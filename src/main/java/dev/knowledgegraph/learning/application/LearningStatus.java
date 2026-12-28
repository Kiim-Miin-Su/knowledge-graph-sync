package dev.knowledgegraph.learning.application;

import dev.knowledgegraph.learning.domain.LearningSnapshot;
import dev.knowledgegraph.learning.domain.SnapshotRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
public class LearningStatus {

    private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

    private final SnapshotRepository snapshots;
    private final Clock clock;

    LearningStatus(SnapshotRepository snapshots, Clock clock) {
        this.snapshots = snapshots;
        this.clock = clock;
    }

    public void receive(LearningSnapshot snapshot) {
        Instant now = clock.instant();
        // 먼 미래의 시각을 저장하면 그 뒤에 온 올바른 결과가 모두 오래된 것으로 거절된다
        if (!snapshot.isOlderThan(now.plus(CLOCK_SKEW))) {
            throw new IllegalArgumentException("computedAt이 서버의 시각보다 뒤입니다. Mac의 시계를 확인해 주세요");
        }
        if (!snapshots.replace(snapshot, now)) {
            throw new StaleSnapshotException();
        }
    }

    public Optional<SnapshotRepository.Received> current() {
        return snapshots.find();
    }

    public static class StaleSnapshotException extends RuntimeException {
    }
}
