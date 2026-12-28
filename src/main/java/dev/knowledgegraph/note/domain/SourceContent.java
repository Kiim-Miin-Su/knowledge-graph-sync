package dev.knowledgegraph.note.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;

/** 출처에서 읽은 내용. 수정 시각은 내용이 아니므로 해시에 넣지 않는다. */
public record SourceContent(
        String title, String text, String url, List<String> domains, String recordType, Instant editedAt) {

    public SourceContent {
        domains = List.copyOf(domains);
    }

    public boolean isBlank() {
        return title.isBlank() && text.isBlank();
    }

    public String hash() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String part : List.of(title, text, url, String.join("\n", domains), recordType)) {
                byte[] bytes = part.getBytes(StandardCharsets.UTF_8);
                digest.update((bytes.length + ":").getBytes(StandardCharsets.UTF_8));
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
