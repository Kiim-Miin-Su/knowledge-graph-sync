package dev.knowledgegraph.inbox.application;

import dev.knowledgegraph.inbox.domain.Checkpoint;
import dev.knowledgegraph.inbox.domain.InboxPage;
import dev.knowledgegraph.inbox.domain.InboxSource;
import dev.knowledgegraph.note.domain.NoteRepository;
import dev.knowledgegraph.note.domain.SourceContent;
import dev.knowledgegraph.note.domain.SourceRef;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 바뀐 행을 읽어 노트로 저장한다.
 *
 * <p>수정 시각이 분 단위로 반올림되므로 기준 시각과 같은 행도 다시 읽고, 바뀌었는지는 내용으로 판단한다.
 */
public class CollectInbox {

    private static final Logger log = LoggerFactory.getLogger(CollectInbox.class);

    private final InboxSource source;
    private final NoteRepository notes;
    private final Checkpoint checkpoint;
    private final Clock clock;
    private final String inboxId;
    private final Duration quietPeriod;

    public CollectInbox(InboxSource source, NoteRepository notes, Checkpoint checkpoint, Clock clock,
                        String inboxId, Duration quietPeriod) {
        this.source = source;
        this.notes = notes;
        this.checkpoint = checkpoint;
        this.clock = clock;
        this.inboxId = inboxId;
        this.quietPeriod = quietPeriod;
    }

    public Result run() {
        String key = source.provider() + ":" + inboxId;
        Instant since = checkpoint.find(key).orElse(null);
        Instant settledBefore = clock.instant().minus(quietPeriod);
        Instant done = since;
        int saved = 0;
        int failed = 0;
        try {
            for (InboxPage page : source.editedSince(since)) {
                if (page.editedAt().isAfter(settledBefore)) {
                    break; // 아직 쓰는 중일 수 있다. 뒤의 행은 더 최근에 고친 것이다.
                }
                try {
                    if (save(page)) {
                        saved++;
                    }
                } catch (InboxSource.UnreadablePageException e) {
                    failed++;
                    log.warn("수집하지 못한 행이 있어 다음에 다시 시도합니다: {} ({})", page.id(), e.getMessage());
                }
                if (failed == 0) { // 실패한 행보다 뒤로는 기준 시각을 옮기지 않는다.
                    done = page.editedAt();
                }
            }
        } finally {
            if (done != null && !done.equals(since)) {
                checkpoint.save(key, done);
            }
        }
        return new Result(saved, failed);
    }

    private boolean save(InboxPage page) {
        String text = Stream.of(page.memo(), source.body(page.id()), page.link())
                .map(String::strip)
                .filter(part -> !part.isEmpty())
                .collect(Collectors.joining("\n\n"));
        var content = new SourceContent(
                page.title().strip(), text, page.url(), page.domains(), page.recordType(), page.editedAt());
        return !content.isBlank() && notes.save(new SourceRef(source.provider(), page.id()), content);
    }

    public record Result(int saved, int failed) {
    }
}
