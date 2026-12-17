# 코드 지도

먼저 읽고 필요한 파일만 연다. 결정 이유 · API 표는 `docs/design.md`, 화면 · 테이블은 `docs/project/*.yaml`.

## 폴더
- `backend/src/main/java/dev/seomyeongin/pantry/<기능>/`
  - `auth`(`SecurityConfig`) · `user` · `household` · `preference`(알레르기)
  - `ingredient` 재료 사전 · 단위 / `pantry` 냉장고 묶음 · 기록 · 되돌리기
  - `receipt` · `recipe` · `recommend` · `cook`(재료 차감) · `shopping` · `stats`
  - `ai` Ollama · 모델 설정 / `job` AI 큐 · 워커 / `common` 오류 처리
  - `resources/application.yml` · `resources/db/migration/`
- `frontend/src/` `api/`(`client.ts` · `queries.ts` · `types.ts`) · `pages/` · `components/` · `index.css`
- `frontend/mock/api.ts` 가짜 API · `frontend/tests/` 검사
- `.github/workflows/ci.yml` · `docker-compose.yml`(PostgreSQL 16)

## 스택
Java 17 · Spring Boot 4.1.2 · JPA · Flyway · PostgreSQL · Testcontainers / React 19.3 · TanStack Query 5 · Vite 8.3 · TypeScript 7.0 · oxlint

## 명령
```sh
docker compose up -d                 # DB 5433
cd backend && ./gradlew bootRun      # API 8091
cd frontend && npm run dev           # 5173, /api → 8091
cd frontend && npm run dev:mock      # 가짜 API
cd frontend && npx tsc -b && npx oxlint && npm test   # 검사
cd backend && ./gradlew test         # 검사 (Docker 필요)
```

## 관례
- 기능 패키지마다 `Controller` · `Service` · `Repository` · `Dtos`(record), AI 작업은 `Handler` · `Prompt`.
- 가구는 `HouseholdService.requireHouseholdId(userId)`로 찾는다.
- 오류는 `ApiException` → ProblemDetail(`code` · `detail`).
- 화면은 `client.ts`의 `api`로 호출, 서버 데이터는 TanStack Query.
- API를 바꾸면 `types.ts`와 `mock/api.ts`를 같이 고친다.
- 백엔드 테스트는 `<기능>/XxxApiTest`가 `support/IntegrationTest` 상속(실제 Postgres · MockMvc · `FakeLlmClient`).
- 프런트 테스트는 `node --test`로 `index.css` · 소스를 정적으로 읽는다.
- `docs/design-system.md`는 아직 없다.

## 위험한 곳
- **데이터**: DB는 실제 생활 데이터. 사용 · 버리기 · 요리는 `pantry_event`로 남아 통계가 된다. 되돌리기는 지우지 않고 `canceled_at` 표시. 영수증은 `/confirm`해야 냉장고에 들어간다. 사진 `uploads/`는 커밋 금지.
- **인증**: 세션 쿠키 + CSRF. 열린 곳은 signup · login · csrf · `/actuator/health`뿐.
- **공개 API**: `/api/` auth · households · me · ingredients · pantry · receipts · recipes · cook-logs · recommendations · shopping-items · stats · ai · jobs.
- **마이그레이션**: Flyway V1~V8. 적용된 파일은 고치지 말고 새 번호로. `ddl-auto: validate`.
- **AI 큐**: `AiJobQueue.claimNext()`가 `ai_job`을 `FOR UPDATE SKIP LOCKED`로 가져간다. 다른 모델 작업은 혼자 돈다. `enqueue`는 호출 쪽 트랜잭션 필수.
- **AI 설정**: `num-ctx` 32768은 Ollama 서버 값과 같게.
