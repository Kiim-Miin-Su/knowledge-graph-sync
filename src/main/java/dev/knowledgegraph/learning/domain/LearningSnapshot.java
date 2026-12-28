package dev.knowledgegraph.learning.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Mac이 노트를 세어 보낸 학습 현황 전체. 노트의 제목과 글은 들어 있지 않다. */
public record LearningSnapshot(
        int schemaVersion, Instant computedAt, List<Coaching> coachings, List<Candidate> candidates,
        List<Topic> topics, List<Activity> records) {

    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_CANDIDATES = 5;

    public LearningSnapshot {
        require(schemaVersion == SCHEMA_VERSION, "schemaVersion은 " + SCHEMA_VERSION + "이어야 합니다");
        require(computedAt != null, "computedAt이 없습니다");
        coachings = copy(coachings, "coachings");
        candidates = copy(candidates, "candidates");
        topics = copy(topics, "topics");
        records = copy(records, "records");
        Set<String> names = topics.stream().map(Topic::name).collect(Collectors.toSet());
        require(names.size() == topics.size(), "topics에 같은 이름이 있습니다");
        require(candidates.size() <= MAX_CANDIDATES, "candidates는 " + MAX_CANDIDATES + "개까지입니다");
        require(candidates.stream().allMatch(it -> names.contains(it.topic())), "topics에 없는 주제가 candidates에 있습니다");
        require(records.stream().allMatch(it -> names.containsAll(it.topics())), "topics에 없는 주제가 records에 있습니다");
        require(coachings.stream().filter(Coaching::isOpen).count() <= 1, "진행 중인 코칭은 하나뿐이어야 합니다");
    }

    public boolean isOlderThan(Instant other) {
        return computedAt.isBefore(other);
    }

    /** 등록한 개념. */
    public record Topic(String name, String area, boolean goal) {
        public Topic {
            requireText(name, "topics.name");
            require(area != null, "topics.area가 없습니다");
        }
    }

    /**
     * 노트나 AI 대화 하나. topics는 나온 주제 전부이고, 그중 내 말로 설명한 것과 직접 해 본 것을 따로 적는다.
     * chat은 AI 대화에만 있다.
     */
    public record Activity(LocalDate date, List<String> topics, List<String> explained, List<String> practiced, Chat chat) {
        public Activity {
            require(date != null, "records에 date가 없습니다");
            topics = copy(topics, "records.topics");
            explained = copy(explained, "records.explained");
            practiced = copy(practiced, "records.practiced");
            require(topics.containsAll(explained) && topics.containsAll(practiced), "records.topics에 없는 주제를 근거로 셌습니다");
            require(chat == null || explained.isEmpty() && practiced.isEmpty(), "AI 대화는 근거로 세지 않습니다");
        }

        public record Chat(Tool tool, int openQuestions) {
            public Chat {
                require(tool != null && openQuestions >= 0, "records.chat의 tool, openQuestions를 확인해 주세요");
            }
        }
    }

    /** 규칙이 찾은 추천 후보. */
    public record Candidate(String topic, Rule rule, int mentions, int openQuestions) {
        public Candidate {
            requireText(topic, "candidates.topic");
            require(rule != null && mentions >= 0 && openQuestions >= 0, "candidates의 rule, mentions, openQuestions를 확인해 주세요");
        }

        public enum Rule { MENTIONED_NOT_PRACTICED, EXPLAINED_NOT_PRACTICED, QUESTION_OPEN, GOAL_NOT_STARTED }
    }

    /** 추천 하나와 그 뒤의 진행. 끝난 것도 지우지 않고 모두 온다. */
    public record Coaching(
            Tool by, LocalDate pickedOn, String topic, String title, String why, List<String> steps, String doneWhen,
            Status status, List<Progress> log) {
        public Coaching {
            require(by != null && pickedOn != null && status != null, "coachings에 by, pickedOn, status가 있어야 합니다");
            requireText(topic, "coachings.topic");
            requireText(title, "coachings.title");
            requireText(why, "coachings.why");
            requireText(doneWhen, "coachings.doneWhen");
            steps = copy(steps, "coachings.steps");
            log = copy(log, "coachings.log");
        }

        boolean isOpen() {
            return status == Status.PROPOSED || status == Status.STARTED;
        }

        /** MISSED는 시작하지 않은 채 다음 추천으로 넘어간 것이다. */
        public enum Status { PROPOSED, STARTED, DONE, SKIPPED, MISSED }

        public record Progress(LocalDate date, Type type) {
            public Progress {
                require(date != null && type != null, "coachings.log에 date나 type이 없습니다");
            }

            public enum Type { WORKED, DONE, SKIPPED }
        }
    }

    public enum Tool { CLAUDE, CODEX }

    private static <T> List<T> copy(List<T> values, String name) {
        require(values != null && values.stream().noneMatch(Objects::isNull), name + "이(가) 없거나 빈 값이 있습니다");
        return List.copyOf(values);
    }

    private static void requireText(String value, String name) {
        require(value != null && !value.isBlank(), name + "이(가) 비어 있습니다");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
