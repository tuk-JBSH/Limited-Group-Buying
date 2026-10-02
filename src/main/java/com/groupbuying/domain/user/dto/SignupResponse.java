package com.groupbuying.domain.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public class SignupResponse {
    @Email @Size(min = 1, max = 100) @NotBlank
    private String email;
    @Pattern(regexp = "(?=.*[A-Za-z])(?=.*[0-9]).*") @Size(min = 8, max = 20) @NotBlank
    private String password;
    @Size(min = 1, max = 50) @NotBlank
    private String name;
}
