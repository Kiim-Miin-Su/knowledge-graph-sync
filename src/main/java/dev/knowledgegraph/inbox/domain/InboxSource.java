package dev.knowledgegraph.inbox.domain;

import java.time.Instant;
import java.util.List;

public interface InboxSource {

    String provider();

    /** since와 같거나 그 뒤에 수정된 행을 오래된 순서로 돌려준다. since가 null이면 전부다. */
    List<InboxPage> editedSince(Instant since);

    String body(String pageId);

    /** 한 행만의 문제가 아니라서 이번 수집을 멈춰야 하는 실패. 인증 거부, 한도 초과, 연결 장애가 해당한다. */
    class UnavailableException extends RuntimeException {
        public UnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** 이 행만 읽지 못한 실패. */
    class UnreadablePageException extends RuntimeException {
        public UnreadablePageException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
