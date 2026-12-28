package dev.knowledgegraph.inbox;

import dev.knowledgegraph.inbox.application.CollectInbox;
import dev.knowledgegraph.inbox.domain.Checkpoint;
import dev.knowledgegraph.inbox.domain.InboxPage;
import dev.knowledgegraph.inbox.domain.InboxSource;
import dev.knowledgegraph.note.domain.SourceContent;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CollectInboxTest {

    private static final Instant NOW = Instant.parse("2026-01-01T10:00:30Z");

    private final FakeInbox inbox = new FakeInbox();
    private final Map<String, Instant> checkpoints = new HashMap<>();
    private final List<SourceContent> saved = new ArrayList<>();

    @Test
    void joinsMemoBodyAndLink() {
        inbox.add("a", "09:00", "본문");
        assertThat(run()).isEqualTo(new CollectInbox.Result(1, 0));
        assertThat(saved.getFirst().text()).isEqualTo("한 줄 메모\n\n본문\n\nhttps://example.com/ref");
        assertThat(saved.getFirst().recordType()).isEqualTo("학습");
    }

    @Test
    void waitsForAPageThatIsStillBeingEdited() {
        inbox.add("a", "09:00", "끝난 글");
        inbox.add("b", "10:00", "쓰는 중");
        run();
        assertThat(saved).hasSize(1);
        assertThat(checkpoint()).isEqualTo(at("09:00"));
    }

    @Test
    void doesNotMovePastAPageItCouldNotRead() {
        inbox.add("a", "09:00", "가");
        inbox.add("b", "09:10", new InboxSource.UnreadablePageException("HTTP 404", null));
        inbox.add("c", "09:20", "다");
        assertThat(run()).isEqualTo(new CollectInbox.Result(2, 1));
        assertThat(checkpoint()).isEqualTo(at("09:00"));

        inbox.add("b", "09:10", "이제 읽힌다");
        assertThat(run().failed()).isZero();
        assertThat(checkpoint()).isEqualTo(at("09:20"));
    }

    @Test
    void keepsProgressWhenTheServiceStopsAnswering() {
        inbox.add("a", "09:00", "가");
        inbox.add("b", "09:10", new InboxSource.UnavailableException("HTTP 429", null));
        assertThatThrownBy(this::run).isInstanceOf(InboxSource.UnavailableException.class);
        assertThat(saved).hasSize(1);
        assertThat(checkpoint()).isEqualTo(at("09:00"));
    }

    @Test
    void ignoresAnEmptyRow() {
        inbox.pages.put("a", new InboxPage("a", "https://example.com/a", at("09:00"), " ", "", "", List.of(), "학습"));
        inbox.bodies.put("a", "\n");
        assertThat(run()).isEqualTo(new CollectInbox.Result(0, 0));
        assertThat(saved).isEmpty();
    }

    private CollectInbox.Result run() {
        Checkpoint checkpoint = new Checkpoint() {
            @Override
            public Optional<Instant> find(String source) {
                return Optional.ofNullable(checkpoints.get(source));
            }

            @Override
            public void save(String source, Instant editedAt) {
                checkpoints.put(source, editedAt);
            }
        };
        return new CollectInbox(inbox, (source, content) -> saved.add(content), checkpoint,
                Clock.fixed(NOW, ZoneOffset.UTC), "inbox", Duration.ofMinutes(1)).run();
    }

    private Instant checkpoint() {
        return checkpoints.get("fake:inbox");
    }

    private static Instant at(String time) {
        return Instant.parse("2026-01-01T" + time + ":00Z");
    }

    private static class FakeInbox implements InboxSource {
        final Map<String, InboxPage> pages = new HashMap<>();
        final Map<String, Object> bodies = new HashMap<>();

        void add(String id, String time, Object body) {
            pages.put(id, new InboxPage(id, "https://example.com/" + id, at(time), "제목", "한 줄 메모",
                    "https://example.com/ref", List.of("Dev"), "학습"));
            bodies.put(id, body);
        }

        @Override
        public String provider() {
            return "fake";
        }

        @Override
        public List<InboxPage> editedSince(Instant since) {
            return pages.values().stream()
                    .filter(page -> since == null || !page.editedAt().isBefore(since))
                    .sorted(Comparator.comparing(InboxPage::editedAt)).toList();
        }

        @Override
        public String body(String pageId) {
            if (bodies.get(pageId) instanceof RuntimeException failure) {
                throw failure;
            }
            return (String) bodies.get(pageId);
        }
    }
}
