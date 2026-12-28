package dev.knowledgegraph.inbox.infrastructure;

import dev.knowledgegraph.inbox.application.CollectInbox;
import dev.knowledgegraph.inbox.domain.Checkpoint;
import dev.knowledgegraph.inbox.presentation.CollectSchedule;
import dev.knowledgegraph.note.domain.NoteRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import java.time.Clock;

/** 토큰과 수집함 ID가 모두 있을 때만 Notion을 읽는다. 없으면 서버는 저장된 노트만 전달한다. */
@Configuration
@ConditionalOnProperty(prefix = "notion", name = {"token", "data-source-id"})
@EnableConfigurationProperties(NotionProperties.class)
class NotionConfiguration {

    @Bean
    NotionClient notionClient(RestClient.Builder builder, NotionProperties properties) {
        return new NotionClient(builder, properties);
    }

    @Bean
    CollectInbox collectInbox(NotionClient notion, NoteRepository notes, Checkpoint checkpoint, Clock clock,
                              NotionProperties properties) {
        return new CollectInbox(notion, notes, checkpoint, clock, properties.dataSourceId(), properties.quietPeriod());
    }

    @Bean
    CollectSchedule collectSchedule(CollectInbox collectInbox) {
        return new CollectSchedule(collectInbox);
    }
}
