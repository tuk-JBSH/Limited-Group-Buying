package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GroupBuyingCursorTest {

    private static String b64(String raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("인코딩 후 디코딩하면 같은 값이다 (마이크로초까지 보존)")
    void roundTrip_preservesMicroseconds() {
        GroupBuyingCursor cursor = new GroupBuyingCursor(LocalDateTime.of(2026, 11, 17, 12, 0, 0, 123_456_000), 42L);

        assertThat(GroupBuyingCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    @DisplayName("초·나노가 0인 시각도 왕복된다 (toString이 초를 생략해도 파싱된다)")
    void roundTrip_zeroSecondsAndNanos() {
        GroupBuyingCursor cursor = new GroupBuyingCursor(LocalDateTime.of(2026, 11, 17, 12, 0), 7L);

        assertThat(GroupBuyingCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    @DisplayName("gid가 아주 커도(Long 최댓값) 왕복된다")
    void roundTrip_largeGid() {
        GroupBuyingCursor cursor = new GroupBuyingCursor(LocalDateTime.of(2026, 1, 1, 0, 0, 0, 1_000), Long.MAX_VALUE);

        assertThat(GroupBuyingCursor.decode(cursor.encode())).isEqualTo(cursor);
    }

    @Test
    @DisplayName("인코딩 결과는 URL에 그대로 넣을 수 있는 문자(영문·숫자·-·_)만 쓰고 패딩(=)이 없다")
    void encoded_isUrlSafe() {
        for (long gid = 1; gid <= 300; gid++) {
            String encoded = new GroupBuyingCursor(LocalDateTime.of(2026, 11, 17, 12, 0).plusSeconds(gid * 37), gid).encode();

            assertThat(encoded).matches("[A-Za-z0-9_-]+");
        }
    }

    @ParameterizedTest(name = "잘못된 커서 [{0}] -> INVALID_INPUT")
    @NullAndEmptySource
    @ValueSource(strings = {
            "!!!",                                   // Base64가 아님
            "abc",                                   // 디코딩하면 구분자가 없는 쓰레기
    })
    void decode_garbage_isInvalidInput(String value) {
        assertThatThrownBy(() -> GroupBuyingCursor.decode(value))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    @Test
    @DisplayName("Base64는 맞지만 내용 형식이 틀린 커서는 모두 INVALID_INPUT이다 (구분자·시각·gid)")
    void decode_wrongContent_isInvalidInput() {
        String[] contents = {
                "no-separator",                          // 구분자 없음
                "2026-11-17T12:00:00|",                  // gid 비어 있음
                "|5",                                    // 시각 비어 있음
                "2026-11-17T12:00:00|5|",                // 끝에 구분자가 하나 더(조각 3개)
                "2026-11-17T12:00:00|5|6",               // 조각 3개
                "not-a-time|5",                          // 시각 파싱 실패
                "2026-13-45T25:61:00|5",                 // 존재하지 않는 시각
                "2026-11-17T12:00:00|abc",               // gid가 숫자가 아님
                "2026-11-17T12:00:00|1.5",               // gid가 정수가 아님
                "2026-11-17T12:00:00|99999999999999999999", // Long 범위 초과
        };
        for (String content : contents) {
            assertThatThrownBy(() -> GroupBuyingCursor.decode(b64(content)))
                    .as("내용 [%s]", content)
                    .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        }
    }
}
