package dev.knowledgegraph.sync.application;

import dev.knowledgegraph.sync.domain.Change;
import dev.knowledgegraph.sync.domain.ChangeFeed;
import dev.knowledgegraph.sync.domain.Cursor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class PullChanges {

    private final ChangeFeed feed;

    PullChanges(ChangeFeed feed) {
        this.feed = feed;
    }

    /** @param after 마지막으로 받은 커서. 처음이면 null */
    public Page pull(String after, int limit) {
        Cursor latest = feed.latest();
        Cursor from = after == null ? new Cursor(latest.epoch(), 0) : Cursor.parse(after);
        if (!from.isValidFor(latest)) {
            throw new CursorExpiredException();
        }
        List<Change> found = feed.after(from.change(), limit + 1);
        boolean hasMore = found.size() > limit;
        List<Change> items = hasMore ? found.subList(0, limit) : found;
        Cursor next = items.isEmpty() ? from : new Cursor(from.epoch(), items.getLast().change());
        return new Page(items, next.toString(), hasMore);
    }

    public record Page(List<Change> items, String nextCursor, boolean hasMore) {
    }

    public static class CursorExpiredException extends RuntimeException {
    }
}
