package dev.knowledgegraph.sync.domain;

import java.util.List;

public interface ChangeFeed {

    Cursor latest();

    /** 현재 판 중 변경 번호가 after보다 큰 것을 번호순으로 돌려준다. */
    List<Change> after(long after, int limit);
}
