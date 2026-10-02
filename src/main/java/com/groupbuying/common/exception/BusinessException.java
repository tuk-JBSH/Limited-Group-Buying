package com.groupbuying.common.exception;

import lombok.Getter;

/*
 * [문제]   서비스에서 "재고 없음", "판매 기간 아님" 같은 규칙 위반이 생기면
 *          흐름을 중단하고 어떤 에러인지 바깥(ExceptionHandler)에 알려야 한다.
 * [필요]   규칙 위반을 표현하는 예외 클래스
 * [도구]   RuntimeException을 상속 (java.lang, 별도 import 불필요)
 * [이유]   ① RuntimeException 계열은 메서드마다 throws를 적지 않아도 된다. (UncheckedException)
 *          ② Spring은 이 계열 예외에서만 트랜잭션을 자동 롤백한다.
 *
 * abstract: 직접 new 하지 않고 OutOfStockException 처럼 도메인별로 상속해서 쓰기 위해
 */
@Getter   // ExceptionHandler가 getErrorCode()로 에러 정보를 꺼내기 위해
public abstract class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;   // [이유] 어떤 에러인지 들고 다녀야 하고, 중간에 바뀌면 안 되므로 final

    // [문법] protected: 자기 자신과 자식 클래스만 호출 가능
    protected BusinessException(ErrorCode errorCode) {
        // [문법] super(...): 부모(RuntimeException) 생성자를 호출해 예외 메시지를 넘긴다.
        //        넘길 메시지는 errorCode에서 꺼낸다.
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }
}