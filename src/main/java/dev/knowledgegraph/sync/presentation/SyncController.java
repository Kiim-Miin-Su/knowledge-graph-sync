package dev.knowledgegraph.sync.presentation;

import dev.knowledgegraph.sync.application.PullChanges;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sync")
class SyncController {

    private static final int MAX_LIMIT = 100;

    private final PullChanges pullChanges;

    SyncController(PullChanges pullChanges) {
        this.pullChanges = pullChanges;
    }

    @GetMapping("/changes")
    PullChanges.Page changes(@RequestParam(required = false) String after,
                             @RequestParam(defaultValue = "100") int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit은 1부터 " + MAX_LIMIT + "까지입니다");
        }
        return pullChanges.pull(after, limit);
    }

    @ExceptionHandler
    ProblemDetail invalid(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler
    ProblemDetail expired(PullChanges.CursorExpiredException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.GONE, "커서가 더 이상 유효하지 않습니다. 처음부터 다시 받아 주세요");
    }
}
