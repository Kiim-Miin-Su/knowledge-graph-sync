package dev.knowledgegraph.inbox.infrastructure;

import dev.knowledgegraph.inbox.domain.InboxPage;
import dev.knowledgegraph.inbox.domain.InboxSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class NotionClientTest {

    private MockRestServiceServer server;
    private NotionClient notion;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        notion = new NotionClient(builder, new NotionProperties(
                URI.create("https://notion.test"), "token", "inbox", Duration.ofMinutes(1)));
    }

    @Test
    void readsEveryPageOfTheQuery() {
        server.expect(requestTo("https://notion.test/v1/data_sources/inbox/query"))
                .andExpect(header("Authorization", "Bearer token"))
                .andExpect(header("Notion-Version", "2026-03-11"))
                .andExpect(content().json("""
                        {"filter": {"timestamp": "last_edited_time",
                                    "last_edited_time": {"on_or_after": "2026-01-01T09:00:00Z"}},
                         "sorts": [{"timestamp": "last_edited_time", "direction": "ascending"}]}"""))
                .andRespond(json("""
                        {"results": [{"id": "a", "url": "https://notion.test/a", "last_edited_time": "2026-01-01T09:00:00.000Z",
                          "in_trash": false, "properties": {
                            "제목": {"type": "title", "title": [{"plain_text": "결제 "}, {"plain_text": "취소"}]},
                            "한 줄 메모": {"type": "rich_text", "rich_text": [{"plain_text": "READY에서 가능한가?"}]},
                            "출처 링크": {"type": "url", "url": null},
                            "분야": {"type": "multi_select", "multi_select": [{"name": "Dev"}, {"name": "CS"}]},
                            "기록 유형": {"type": "select", "select": {"name": "학습"}},
                            "작성 안내": {"type": "rich_text", "rich_text": [{"plain_text": "읽지 않는 도움말"}]}}},
                          {"id": "partial", "object": "page"}],
                         "has_more": true, "next_cursor": "next"}"""));
        server.expect(content().json("{\"start_cursor\": \"next\"}"))
                .andRespond(json("""
                        {"results": [{"id": "b", "url": "https://notion.test/b", "last_edited_time": "2026-01-01T09:01:00.000Z",
                          "in_trash": false, "properties": {"Name": {"type": "title", "title": []},
                            "기록 유형": {"type": "select", "select": null}}}],
                         "has_more": false, "next_cursor": null}"""));

        assertThat(notion.editedSince(Instant.parse("2026-01-01T09:00:00Z"))).containsExactly(
                new InboxPage("a", "https://notion.test/a", Instant.parse("2026-01-01T09:00:00Z"),
                        "결제 취소", "READY에서 가능한가?", "", List.of("Dev", "CS"), "학습"),
                new InboxPage("b", "https://notion.test/b", Instant.parse("2026-01-01T09:01:00Z"),
                        "", "", "", List.of(), ""));
        server.verify();
    }

    @Test
    void expiringSignatureIsRemovedFromAttachmentLinks() {
        server.expect(requestTo("https://notion.test/v1/pages/a/markdown?markdown_version=v2")).andRespond(json("""
                {"markdown": "![그림](https://files.test/a.png?X-Amz-Date=1&X-Amz-Signature=abc) [글](https://example.com/?q=1)",
                 "truncated": false, "unknown_block_ids": []}"""));
        assertThat(notion.body("a")).isEqualTo("![그림](https://files.test/a.png) [글](https://example.com/?q=1)");
    }

    @Test
    void partialBodyIsMarked() {
        server.expect(requestTo("https://notion.test/v1/pages/a/markdown?markdown_version=v2"))
                .andRespond(json("{\"markdown\": \"앞부분\", \"truncated\": true, \"unknown_block_ids\": [\"x\"]}"));
        assertThat(notion.body("a")).startsWith("앞부분\n\n> [!warning]");
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 404, 500})
    void failureOfOnePageIsSeparated(int status) {
        respond(status);
        assertThatThrownBy(() -> notion.body("a")).isInstanceOf(InboxSource.UnreadablePageException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 429, 503, 529})
    void failureOfTheServiceStopsTheRun(int status) {
        respond(status);
        assertThatThrownBy(() -> notion.body("a")).isInstanceOf(InboxSource.UnavailableException.class)
                .hasMessageContaining("HTTP " + status).hasMessageNotContaining("비밀");
    }

    private void respond(int status) {
        server.expect(requestTo("https://notion.test/v1/pages/a/markdown?markdown_version=v2"))
                .andRespond(withStatus(HttpStatusCode.valueOf(status)).body("비밀 본문"));
    }

    private static org.springframework.test.web.client.ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }
}
