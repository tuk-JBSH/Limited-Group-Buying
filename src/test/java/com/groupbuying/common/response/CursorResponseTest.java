package com.groupbuying.common.response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CursorResponseTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("다음 페이지가 있으면 content, nextCursor, hasNext=true 세 키만 직렬화된다")
    void serialize_withNext() {
        JsonNode json = objectMapper.valueToTree(CursorResponse.of(List.of("a", "b"), "abc123", true));

        assertThat(json.propertyNames()).containsExactlyInAnyOrder("content", "nextCursor", "hasNext");
        assertThat(json.get("content")).hasSize(2);
        assertThat(json.get("nextCursor").asString()).isEqualTo("abc123");
        assertThat(json.get("hasNext").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("마지막 페이지에서 nextCursor는 키가 사라지지 않고 null로 나가며 hasNext=false다")
    void serialize_lastPage_keepsNullCursor() {
        JsonNode json = objectMapper.valueToTree(CursorResponse.of(List.of("z"), null, false));

        assertThat(json.has("nextCursor")).isTrue();
        assertThat(json.get("nextCursor").isNull()).isTrue();
        assertThat(json.get("hasNext").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("totalElements 같은 offset 방식의 필드는 응답에 없다")
    void serialize_hasNoOffsetFields() {
        JsonNode json = objectMapper.valueToTree(CursorResponse.of(List.of(), null, false));

        assertThat(json.has("totalElements")).isFalse();
        assertThat(json.has("totalPages")).isFalse();
        assertThat(json.has("pageNumber")).isFalse();
        assertThat(json.get("content")).isEmpty();
    }
}
