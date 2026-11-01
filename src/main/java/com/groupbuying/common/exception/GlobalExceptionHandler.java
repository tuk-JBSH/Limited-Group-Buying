package com.groupbuying.common.exception;

import com.groupbuying.common.response.ApiResponse;
import com.groupbuying.common.response.ErrorDetail;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {
    // ErrorDetail 반복 감소
    private ResponseEntity<ApiResponse<Void>> toResponseEntity(ErrorCode errorCode) {
        ErrorDetail detail = new ErrorDetail(errorCode.name(), errorCode.getMessage());
        return ResponseEntity
                .status(errorCode.getStatus())             // HttpStatus는 ErrorCode 안에 있음
                .body(ApiResponse.fail(detail));
    }

    // (1) 비즈니스 규칙 위반: 상태코드는 예외가 들고 있는 ErrorCode에서 꺼냄
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusiness(BusinessException e) {
        ErrorCode errorCode = e.getErrorCode();
        return toResponseEntity(errorCode);
    }

    // (2) @Valid 검증 실패 → INVALID_INPUT
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException e) {
        return toResponseEntity(ErrorCode.INVALID_INPUT);
    }

    // 깨진 Http 메세지
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleHttpMessageValidation(HttpMessageNotReadableException e) {
        return toResponseEntity(ErrorCode.INVALID_INPUT);
    }

    // 유효하지 않은 uid/oid/gid 사용
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoResourceFoundException e) {
        log.error("Resources are not found", e);
        return toResponseEntity(ErrorCode.RESOURCE_NOT_FOUND);
    }

    // 지원하지 않는 HTTP 메서드
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleHttpMethodSupport(HttpRequestMethodNotSupportedException e) {
        log.error("That GET/PUT/POST/DELETE method is not supported", e);
        return toResponseEntity(ErrorCode.NOT_SUPPORTED_HTTP_METHOD);
    }

    // 잘못된 입력 400
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Void>> handleHttpMethodSupport(MethodArgumentTypeMismatchException e) {
        log.error("Method argument type mismatched", e);
        return toResponseEntity(ErrorCode.INVALID_INPUT);
    }

    // ******************************
    // (4) 그 밖의 모든 예외 → 500
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception e) {
        log.error("Unexpected error", e);      // 원인은 로그에만 남기고, 응답에는 노출하지 않음
        return toResponseEntity(ErrorCode.INTERNAL_SERVER_ERROR);
    }
}