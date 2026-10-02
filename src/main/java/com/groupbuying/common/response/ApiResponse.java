package com.groupbuying.common.response;

import lombok.Getter;

@Getter
public class ApiResponse<T> {             // 1. 제네릭 타입 이름 하나

    private final boolean success;
    private final T data;                   // 2. data의 타입은?
    private final ErrorDetail error;

    private ApiResponse(boolean success, T data, ErrorDetail error) {
        // 3. 세 필드를 this.xxx = xxx; 로 채움
        this.success = success;
        this.data = data;
        this.error = error;
    }

    public static <T> ApiResponse<T> ok(T data) {
        // 4. 성공: success=true, data=data, error=null
        return new ApiResponse<T>(true, data, null);
    }

    public static   ApiResponse<Void> fail(ErrorDetail error) {
        // 5. 실패: success=false, data=null, error=error
        return new ApiResponse<Void>(false, null, error);
    }
}
