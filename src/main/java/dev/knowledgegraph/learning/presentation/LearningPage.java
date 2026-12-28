package dev.knowledgegraph.learning.presentation;

import dev.knowledgegraph.learning.application.LearningStatus;
import dev.knowledgegraph.learning.domain.SnapshotRepository.Received;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** 브라우저가 여는 학습 현황 화면. 틀은 정적 파일이고 내용은 /learning/data에서 읽는다. */
@Controller
class LearningPage {

    private final LearningStatus status;

    LearningPage(LearningStatus status) {
        this.status = status;
    }

    @GetMapping("/learning")
    String page() {
        return "forward:/learning/index.html";
    }

    /** 아직 받은 것이 없으면 204로 답한다. */
    @GetMapping("/learning/data")
    ResponseEntity<Received> data() {
        return status.current().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }
}
