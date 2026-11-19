# 무한 스크롤 시연 페이지의 프런트 빌드

시연 페이지(`src/main/resources/static/feed-demo.html`)의 스타일을 만드는 곳이다. **Tailwind CSS v4 + Preline 5 테마 토큰**으로 CSS 한 파일을 빌드하고, 그 산출물(`src/main/resources/static/feed-demo/feed-demo.css`)을 저장소에 **커밋**한다. 그래서 Java 빌드와 실행에는 Node가 필요 없다. 스타일을 바꿀 때만 아래를 쓴다.

```bash
cd frontend
npm install --ignore-scripts   # 패키지의 설치 스크립트를 실행하지 않는다(공급망 위험을 줄임). 버전은 package.json에 정확히 고정
npm run build                  # ../src/main/resources/static/feed-demo/feed-demo.css 를 만든다(압축)
```

- 입력: `src/input.css` (Tailwind, Preline의 `variants.css`와 `theme.css`). 클래스 이름은 `feed-demo.html`의 마크업과 스크립트 안의 클래스 문자열에서 찾는다(`@source`).
- 색: Preline의 의미 기반 토큰(`bg-layer`, `border-layer-line`, `bg-primary`, `text-muted-foreground-1` 등)을 쓰고, 다크 모드는 `.dark` 클래스(시스템 설정을 따라 페이지 스크립트가 붙임)로 전환된다. 상태 배지는 Tailwind 기본 팔레트(teal, blue, yellow, gray).
- Preline의 컴포넌트 스크립트는 쓰지 않는다(탭과 무한 스크롤은 페이지 자체 코드). 그래서 페이지가 불러오는 정적 파일은 CSS 하나이고, 외부 CDN 스크립트도 없다.
- 보안: 페이지에서 로그인 토큰은 메모리 변수에만 두고(브라우저 저장소 미사용), 서버에서 받은 문자열은 `textContent`로만 넣는다. 이 규칙과 열어 둔 경로 범위는 `FeedDemoPageTest`가 지킨다.
- `node_modules/`는 git에 올리지 않는다(`.gitignore`).
