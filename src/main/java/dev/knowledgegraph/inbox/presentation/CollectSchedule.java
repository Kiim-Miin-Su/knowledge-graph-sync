package dev.knowledgegraph.inbox.presentation;

import dev.knowledgegraph.inbox.application.CollectInbox;
import dev.knowledgegraph.inbox.domain.InboxSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

public class CollectSchedule {

    private static final Logger log = LoggerFactory.getLogger(CollectSchedule.class);

    private final CollectInbox collectInbox;

    public CollectSchedule(CollectInbox collectInbox) {
        this.collectInbox = collectInbox;
    }

    @Scheduled(fixedDelayString = "${notion.interval}")
    void collect() {
        try {
            CollectInbox.Result result = collectInbox.run();
            log.info("수집 완료: 새 판 {}건, 실패 {}건", result.saved(), result.failed());
        } catch (InboxSource.UnavailableException e) {
            log.warn("이번 수집을 멈추고 다음 주기에 이어서 합니다: {}", e.getMessage());
        }
    }
}
