package com.groupbuying.domain.groupbuying;

import com.groupbuying.common.exception.BusinessException;
import com.groupbuying.common.exception.ErrorCode;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Base64;

/*
    마지막 항목의 정렬 기준 시각과 gid, 불투명 문자열로 주고받음
 */

public record GroupBuyingCursor(LocalDateTime at, Long gid) {
    String encode() {
        String atS = at.toString();
        String gidS = gid.toString();
        String concat = atS + "|" + gidS;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(concat.getBytes(StandardCharsets.UTF_8));
    }

    static GroupBuyingCursor decode(String encoded) {
        LocalDateTime parsedDate;
        long parsedGid;
        try {
            if (encoded == null || encoded.isEmpty()) {
                throw new IllegalArgumentException();
            }
            Base64.Decoder decoder = Base64.getUrlDecoder();
            byte[] decodedBytes = decoder.decode(encoded);

            String decodedStr = new String(decodedBytes, StandardCharsets.UTF_8);
            String[] splits = decodedStr.split("\\|", -1);
            if (splits.length != 2) {
                throw new IllegalArgumentException();
            }

            parsedDate = LocalDateTime.parse(splits[0]);
            parsedGid = Long.parseLong(splits[1]);
        } catch (DateTimeParseException | IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        return new GroupBuyingCursor(parsedDate, parsedGid);
    }
}
