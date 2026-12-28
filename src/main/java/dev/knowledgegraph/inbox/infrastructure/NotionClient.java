package dev.knowledgegraph.inbox.infrastructure;

import dev.knowledgegraph.inbox.domain.InboxPage;
import dev.knowledgegraph.inbox.domain.InboxSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Notion에서 읽기만 한다. 쓰기 요청은 없다. */
class NotionClient implements InboxSource {

    private static final String VERSION = "2026-03-11";
    /** 첨부 주소의 서명은 읽을 때마다 바뀌고 곧 만료된다. 남겨 두면 내용이 바뀐 것으로 보인다. */
    private static final Pattern SIGNED_QUERY = Pattern.compile("(https://[^\\s?\"'<>)]+)\\?[^\\s\"'<>)]*X-Amz-[^\\s\"'<>)]*");

    /** 이 행 하나의 문제로 보는 상태. 그 밖의 401, 403, 429 등은 수집 전체를 멈춘다. */
    private static final Set<Integer> PAGE_FAILURES = Set.of(400, 404, 500, 504);

    private final RestClient http;
    private final String dataSourceId;

    NotionClient(RestClient.Builder builder, NotionProperties properties) {
        this.http = builder
                .baseUrl(properties.baseUrl().toString())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.token())
                .defaultHeader("Notion-Version", VERSION)
                .build();
        this.dataSourceId = properties.dataSourceId();
    }

    @Override
    public String provider() {
        return "notion";
    }

    @Override
    public List<InboxPage> editedSince(Instant since) {
        List<InboxPage> pages = new ArrayList<>();
        String cursor = null;
        do {
            Map<String, Object> request = new LinkedHashMap<>();
            request.put("sorts", List.of(Map.of("timestamp", "last_edited_time", "direction", "ascending")));
            request.put("page_size", 100);
            if (since != null) {
                request.put("filter", Map.of(
                        "timestamp", "last_edited_time",
                        "last_edited_time", Map.of("on_or_after", since.toString())));
            }
            if (cursor != null) {
                request.put("start_cursor", cursor);
            }
            JsonNode response = query(request);
            for (JsonNode page : response.path("results")) {
                if (page.has("properties") && !page.path("in_trash").asBoolean(false)) {
                    pages.add(toPage(page));
                }
            }
            cursor = response.path("has_more").asBoolean(false) ? text(response.path("next_cursor")) : null;
        } while (cursor != null && !cursor.isEmpty());
        return pages;
    }

    private JsonNode query(Map<String, Object> request) {
        try {
            return http.post().uri("/v1/data_sources/{id}/query", dataSourceId)
                    .contentType(MediaType.APPLICATION_JSON).body(request)
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            throw unavailable("수집함을 조회하지 못했습니다", e);
        }
    }

    @Override
    public String body(String pageId) {
        JsonNode response;
        try {
            response = http.get().uri("/v1/pages/{id}/markdown?markdown_version=v2", pageId)
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            if (e instanceof RestClientResponseException answer && PAGE_FAILURES.contains(answer.getStatusCode().value())) {
                throw new UnreadablePageException("HTTP " + answer.getStatusCode().value(), e);
            }
            throw unavailable("본문을 읽지 못했습니다", e);
        }
        String markdown = SIGNED_QUERY.matcher(text(response.path("markdown"))).replaceAll("$1");
        boolean partial = response.path("truncated").asBoolean(false) || !response.path("unknown_block_ids").isEmpty();
        return partial ? markdown.stripTrailing() + "\n\n> [!warning] Notion 본문 중 가져오지 못한 부분이 있습니다. 원본을 확인해 주세요."
                : markdown;
    }

    /** 응답 본문에는 개인 기록이 섞일 수 있어 상태 코드만 남긴다. */
    private static UnavailableException unavailable(String what, RestClientException e) {
        String reason = e instanceof RestClientResponseException answer
                ? "HTTP " + answer.getStatusCode().value() : e.getClass().getSimpleName();
        return new UnavailableException(what + " (" + reason + ")", e);
    }

    private static InboxPage toPage(JsonNode page) {
        JsonNode properties = page.path("properties");
        String title = "";
        for (JsonNode property : properties) {
            if ("title".equals(text(property.path("type")))) {
                title = plain(property.path("title"));
            }
        }
        List<String> domains = new ArrayList<>();
        properties.path("분야").path("multi_select").forEach(option -> domains.add(text(option.path("name"))));
        return new InboxPage(
                text(page.path("id")), text(page.path("url")), Instant.parse(text(page.path("last_edited_time"))),
                title, plain(properties.path("한 줄 메모").path("rich_text")), text(properties.path("출처 링크").path("url")),
                domains, text(properties.path("기록 유형").path("select").path("name")));
    }

    private static String plain(JsonNode richText) {
        return richText.valueStream().map(part -> text(part.path("plain_text"))).collect(Collectors.joining());
    }

    private static String text(JsonNode node) {
        return node.isString() ? node.stringValue() : "";
    }
}
