package com.groupbuying.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/*
 * [문제]   에러마다 "HTTP 상태코드 + 코드명 + 기본 메시지"를 한곳에서 관리하고 싶다.
 * [필요]   정해진 값 목록을 표현하는 타입 → enum
 * [도구]   enum (Java 문법). 값마다 필드를 가질 수 있다.
 * [이유]   enum 목록 값으로 제한
 */
@Getter   // [도구] lombok.Getter / [이유] getStatus(), getMessage()를 자동 생성. 아래 필드를 꺼내 쓰기 위해
public enum ErrorCode {
    // API 명세 Business 표 상세 참고.
    OUT_OF_STOCK(HttpStatus.CONFLICT, "준비된 재고가 모두 소진되었습니다."),
    INVALID_PERIOD(HttpStatus.BAD_REQUEST, "현재 공동구매 판매 기간이 아닙니다."),
    EXCEEDED_MAX_QUANTITY(HttpStatus.BAD_REQUEST, "1인당 최대 구매 가능 수량을 초과했습니다."),
    ORDER_EXPIRED(HttpStatus.BAD_REQUEST, "결제 시간이 초과되어 주문이 취소되었습니다."),
    ALREADY_PROCESSED_ORDER(HttpStatus.CONFLICT, "이미 완료되었거나 취소 된 주문입니다."),
    PAYMENT_AMOUNT_MISMATCH(HttpStatus.BAD_REQUEST, "주문 금액과 결제 요청 금액이 일치하지 않습니다."),
    PG_SERVICE_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "결제 대행사 응답 지연으로 결제에 실패했습니다."),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "요청하신 리소스를 찾을 수 없습니다."),
    FORBIDDEN_ACCESS(HttpStatus.FORBIDDEN, "해당 리소스에 접근할 권한이 없습니다."),
    // API 명세 1.4의 400, 500 Error 정의
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다."),
    // 회원 정보/인증에 필요한 에러코드
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증이 필요합니다."),
    // 405: 지원되지않는 HTTP Method
    NOT_SUPPORTED_HTTP_METHOD(HttpStatus.METHOD_NOT_ALLOWED, "지원되지 않는 HTTP 메서드입니다."),
    // 409: 이미 등록되어 발생
    ALREADY_SELLER(HttpStatus.CONFLICT, "이미 판매자로 등록된 사용자입니다."),
    DUPLICATE_BUSINESS_NUM(HttpStatus.CONFLICT, "이미 등록된 사업자등록번호입니다."),
    DUPLICATE_ROUND(HttpStatus.CONFLICT, "이미 개설된 회차입니다."),
    PAYMENT_IN_PROGRESS(HttpStatus.CONFLICT, "이미 결제가 진행 중입니다."),
    HAS_ACTIVE_ORDER(HttpStatus.CONFLICT, "진행 중인 주문이 있어 탈퇴할 수 없습니다."),
    HAS_ACTIVE_GROUPBUYING(HttpStatus.CONFLICT, "진행 중인 공동구매가 있어 탈퇴할 수 없습니다.");

    /*
     * [문제]   상태코드를 숫자(409)로 쓰면 무슨 뜻인지 알기 어렵다.
     * [필요]   상태코드에 이름을 붙여 표현하는 타입 -
     * [도구]   HttpStatus (org.springframework.http.HttpStatus, starter-web에 포함)
     * More information of HttpStatus: Status name & code can be shown by Ctrl + b
     */
    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }
}