package dev.knowledgegraph.inbox.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

@ConfigurationProperties("notion")
record NotionProperties(URI baseUrl, String token, String dataSourceId, Duration quietPeriod) {

    @Override
    public String toString() { // 토큰이 로그에 남지 않게 한다.
        return "NotionProperties[dataSourceId=" + dataSourceId + "]";
    }
}
