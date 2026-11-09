package com.groupbuying.domain.user.dto;

/*
### 2.1 [POST] 회원가입 (F-AUTH-01)
* **Endpoint:** `POST /api/v1/auth/signup`
* **설명:** 신규 사용자 계정을 생성합니다.
* **Request Body:**
```json
{
  "email": "buyer1@example.com",
  "password": "Password123!",
  "name": "홍길동"
}
```
* **Response (201 Created):**
 */

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@Builder
@AllArgsConstructor
public class SignupRequest {
    @Email @Size(min = 1, max = 100) @NotBlank
    private String email;
    @Pattern(regexp = "(?=.*[A-Za-z])(?=.*[0-9]).*") @Size(min = 8, max = 20) @NotBlank
    private String password;
    @Size(min = 1, max = 50) @NotBlank
    private String name;
}
