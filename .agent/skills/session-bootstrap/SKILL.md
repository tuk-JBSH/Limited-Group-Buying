---
name: session-bootstrap
description: "Bootstraps a new agent session by synchronizing with brain/current_state.md, verifying project documentation, and immediately resuming the highest-priority milestone TODO."
---

# 🚀 Session Bootstrap & Context Synchronization Skill

새로운 대화 세션이 시작되거나 이전 작업을 재개할 때, 과거 대화 기록에 의존하지 않고 로컬 파일 시스템의 **장기 기억(`/brain`) 및 공식 문서(`/docs`)**를 기반으로 컨텍스트를 완벽하게 복원하고 즉시 작업을 재개하는 자동화 가이드입니다.

---

## 🔄 1. 세션 시작 자동 동기화 4단계 (Bootstrapping Sequence)

어떤 새로운 세션이 시작되더라도 에이전트는 반드시 다음 순서로 로컬 데이터를 동기화합니다:

```mermaid
graph TD
    A[1. brain/current_state.md 로드] --> B[2. brain/brain_index.md 및 최신 history 로드]
    B --> C[3. docs/ 불변 스펙 및 원칙 헌장 확인]
    C --> D[4. current_state.md의 최우선 TODO 작업 즉시 착수]
```

### [Step 1] `brain/current_state.md` 로드 (필수)
* 현재 프로젝트의 단계(Current Phase), 불변 기술 스택, 진행 중인 작업, **`## 🚀 Next Actionable TODOs`** 목록을 파악합니다.

### [Step 2] `brain/brain_index.md` & 최신 `history_partX.md` 로드
* 직전 세션에서 완료된 마지막 커밋과 작업 히스토리 로그의 컨텍스트를 파악합니다.

### [Step 3] `docs/` 핵심 문서 기준선 확인
* **[docs/project_principles.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/project_principles.md):** 4장 불변 기준 스택 (Java 21 LTS, Spring Boot 4.0.6, MySQL 8.0, Redis 7.x, Docker) 및 엔지니어링 판단 3대 원칙 숙지.
* **[docs/requirements_v0.1.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/requirements_v0.1.md):** 7장 ERD 및 데이터 사전 확인.
* **[docs/api_specification.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/api_specification.md):** REST API 명세 및 DTO 규격 확인.
* **[docs/technical_options_and_tradeoffs.md](file:///c:/Users/JSH/Limited-Group-Buying/docs/technical_options_and_tradeoffs.md):** 기술 선택지 도감 확인.

### [Step 4] 최우선 TODO 작업 즉시 개시
* `brain/current_state.md`의 `## 🚀 Next Actionable TODOs`에서 가장 상위에 있는 미완료 태스크(예: `0순위 아키텍처/제약조건 검토` ➡️ `1순위 STEP 1 비관적 락 서비스 구현`)를 식별하고, 사용자에게 현재 상태를 1~2줄로 브리핑한 후 곧바로 해당 작업을 시작합니다.

---

## ⚖️ 2. 세션 수행 중 필수 준수 행동 수칙

1. **임의 단정/가정 금지 (Consensus First):**
   * 문서에 정의되지 않은 새로운 기술 스택이나 라이브러리를 임의로 추가하지 않으며, 결정이 필요할 때는 사용자에게 사전 질문을 통해 합의합니다.
2. **엔지니어링 어조 유지:**
   * "절대 문제없다", "완벽하다" 등의 과장된 확언을 금지하고, `~할 가능성이 높다`, `~한 트레이드오프가 존재한다`와 같은 조건부/확률적 표현을 사용합니다.
3. **The Sentinel 저널링 자동화:**
   * 주요 작업(엔티티 수정, 비즈니스 로직 작성, 테스트 성공, 빌드 완료 등)이 완료되면 즉시 `brain/history_partX.md`에 타임라인을 기록하고 Git 커밋을 수행합니다.
