package dev.knowledgegraph.learning;

import dev.knowledgegraph.learning.domain.LearningSnapshot;
import dev.knowledgegraph.learning.domain.LearningSnapshot.Activity;
import dev.knowledgegraph.learning.domain.LearningSnapshot.Candidate;
import dev.knowledgegraph.learning.domain.LearningSnapshot.Coaching;
import dev.knowledgegraph.learning.domain.LearningSnapshot.Tool;
import dev.knowledgegraph.learning.domain.LearningSnapshot.Topic;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;

class LearningSnapshotTest {

    private static final LocalDate DAY = LocalDate.parse("2026-01-02");
    private static final List<Topic> TOPICS = List.of(new Topic("Outbox", "Dev", true));

    @Test
    void finishedCoachingsAreKeptNextToTheOpenOne() {
        assertThatNoException().isThrownBy(() -> snapshot(List.of(
                coaching(Coaching.Status.STARTED), coaching(Coaching.Status.DONE), coaching(Coaching.Status.MISSED)), List.of(), List.of()));
    }

    @Test
    void onlyOneCoachingCanBeOpen() {
        assertThatIllegalArgumentException().isThrownBy(() -> snapshot(List.of(
                        coaching(Coaching.Status.STARTED), coaching(Coaching.Status.PROPOSED)), List.of(), List.of()))
                .withMessageContaining("하나뿐");
    }

    @Test
    void recordsAndCandidatesUseOnlyListedTopics() {
        assertThatIllegalArgumentException().isThrownBy(() -> snapshot(List.of(), List.of(),
                List.of(new Activity(DAY, List.of("Saga"), List.of(), List.of(), null))));
        assertThatIllegalArgumentException().isThrownBy(() -> snapshot(List.of(),
                List.of(new Candidate("Saga", Candidate.Rule.QUESTION_OPEN, 1, 1)), List.of()));
    }

    /** AI 대화를 근거로 세면 내 실력으로 잘못 보인다. */
    @Test
    void chatsNeverCountAsEvidence() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new Activity(DAY, List.of("Outbox"), List.of(), List.of("Outbox"), new Activity.Chat(Tool.CLAUDE, 0)));
    }

    @Test
    void evidenceIsForTopicsOfTheSameRecord() {
        assertThatIllegalArgumentException().isThrownBy(() ->
                new Activity(DAY, List.of("Outbox"), List.of("Saga"), List.of(), null));
    }

    private static LearningSnapshot snapshot(List<Coaching> coachings, List<Candidate> candidates, List<Activity> records) {
        return new LearningSnapshot(1, Instant.EPOCH, coachings, candidates, TOPICS, records);
    }

    private static Coaching coaching(Coaching.Status status) {
        return new Coaching(Tool.CLAUDE, DAY, "Outbox", "제목", "이유", List.of("할 일"), "기준", status, List.of());
    }
}
