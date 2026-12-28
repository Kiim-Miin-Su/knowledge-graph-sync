package dev.knowledgegraph.learning.presentation;

import dev.knowledgegraph.learning.application.LearningStatus;
import dev.knowledgegraph.learning.domain.LearningSnapshot;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.io.InputStream;

/** Mac이 보낸 학습 현황을 받는다. */
@RestController
@RequestMapping("/api/v1/learning")
class SnapshotController {

    private static final int MAX_BYTES = 1024 * 1024;

    private final LearningStatus status;
    private final JsonMapper strict;

    SnapshotController(LearningStatus status, JsonMapper json) {
        this.status = status;
        // 약속하지 않은 칸을 조용히 버리면, 노트의 글이 실수로 섞여 와도 알 수 없다
        this.strict = json.rebuild().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
    }

    @PutMapping("/snapshot")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void receive(InputStream body) throws IOException {
        byte[] bytes = body.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) {
            throw new TooLargeException();
        }
        LearningSnapshot snapshot = strict.readValue(bytes, LearningSnapshot.class);
        if (snapshot == null) {
            throw new IllegalArgumentException("내용이 비어 있습니다");
        }
        status.receive(snapshot);
    }

    @ExceptionHandler
    ProblemDetail invalid(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /** 받은 값은 답과 로그에 옮기지 않고, 잘못된 자리만 알려 준다. */
    @ExceptionHandler
    ProblemDetail unreadable(JacksonException e) {
        String detail = e.getCause() instanceof IllegalArgumentException cause ? cause.getMessage()
                : e instanceof DatabindException at ? "형식이 맞지 않는 칸이 있습니다: " + at.getPathReference() : "JSON이 아닙니다";
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    }

    @ExceptionHandler
    ProblemDetail stale(LearningStatus.StaleSnapshotException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "더 최근에 계산한 결과가 이미 있습니다");
    }

    @ExceptionHandler
    ProblemDetail tooLarge(TooLargeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, "1MB보다 큽니다");
    }

    private static class TooLargeException extends RuntimeException {
    }
}
