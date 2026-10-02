# 회원가입 데이터 흐름 (S1)

요청·저장·응답은 서로 다른 객체이며, 각각 역할이 다름.

| 객체 | 비유 | 담는 것 | 누가 만드나 |
|---|---|---|---|
| `SignupRequest` | 가입 신청서 | email, 원문 password, name | 스프링(Jackson)이 JSON 본문으로 자동 생성 |
| `User` | 회원 명부의 한 줄 | uid, email, 암호화된 password, name, createdAt | 서비스가 생성, DB가 uid·createdAt 부여 |
| `SignupResponse` | 가입 완료 안내서 | uid, email, name, createdAt | 저장된 `User`를 보고 서비스가 생성 |

## 흐름

```
[클라이언트]  이메일/비번/이름 입력 → HTTP 본문(JSON)
     ▼
[Controller]  signup(@Valid @RequestBody SignupRequest request)
     │  - @RequestBody : JSON → SignupRequest 변환
     │  - @Valid       : SignupRequest의 검증 어노테이션 실행 (실패 시 400)
     │  userService.signUp(request) 호출
     ▼
[Service]     signUp(SignupRequest request)   (@Transactional)
     │  1. userRepository.existsByEmail(...) → 있으면 DuplicateEmailException (409)
     │  2. passwordEncoder.encode(원문 비번)
     │  3. User.builder()...build()            ← User를 여기서 처음 만듦
     │  4. userRepository.save(user)           ← uid, createdAt 채워짐
     │  5. SignupResponse.from(user)           ← 응답용 변환
     ▼
[Controller]  ApiResponse.ok(response) 를 201 Created 로 반환
```

## 자주 하는 오해
- 생성자 주입은 **데이터**가 아니라 **도구**(`UserRepository`, `PasswordEncoder`)를 받는 것. `@RequiredArgsConstructor` + `private final` 필드.
- `@Setter`는 생성자를 만들지 않음. 값 변경용 `setXxx()`를 만드는 어노테이션.
- `uid`, `createdAt`은 직접 넣지 않음. 저장 시점에 DB(IDENTITY)와 `@PrePersist`가 채움.
- `SignupResponse.from(User)`의 `User`는 서비스 안에서 방금 만든(저장한) 객체. 별도로 가져오지 않음.
- 응답을 `SignupRequest`에서 만들지 않는 이유: `uid`·`createdAt`이 없고, 원문 비밀번호가 응답으로 새기 쉬움.

## 계층 순서 관례
Repository → Service → Controller (아래에서 위로). DTO는 Service·Controller가 쓰므로 먼저 만들어 둠.

## 도구
| 상황 | 도구 | 출처 |
|---|---|---|
| JSON 본문을 객체로 받기 | `@RequestBody` | `org.springframework.web.bind.annotation` |
| 검증 어노테이션 실행 | `@Valid` | `jakarta.validation` |
| JSON을 반환하는 컨트롤러 | `@RestController` | `org.springframework.web.bind.annotation` |
| POST 경로 매핑 | `@PostMapping`, `@RequestMapping` | 같은 패키지 |
| 응답 상태코드 지정 | `ResponseEntity`, `HttpStatus` | `org.springframework.http` |
| 의존 객체 생성자 주입 | `@RequiredArgsConstructor` | Lombok |
