package dev.knowledgegraph.identity;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.ott.GenerateOneTimeTokenRequest;
import org.springframework.security.authentication.ott.OneTimeTokenService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** 기기 토큰을 가진 Mac에 화면을 열 일회용 링크를 준다. */
@RestController
class LoginLinkController {

    private final OneTimeTokenService links;

    LoginLinkController(OneTimeTokenService links) {
        this.links = links;
    }

    @PostMapping("/api/v1/learning/links")
    ResponseEntity<Link> create() {
        String token = links.generate(new GenerateOneTimeTokenRequest(SecurityConfiguration.OWNER)).getTokenValue();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Link(SecurityConfiguration.LOGIN + "?token=" + token));
    }

    /** 서버의 주소는 Mac이 접속한 주소에 따라 다르므로 경로만 준다. */
    record Link(String path) {
    }
}
