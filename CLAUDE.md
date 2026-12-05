# Pantry Chef — 작업 규칙

영수증 → 냉장고 재료 → 레시피 추천. 두 사람이 한 가구로 쓴다. 설계와 결정 기록은 `docs/design.md`.
공개 저장소(GitHub westco2/pantry-chef, 포트폴리오). **모든 설계 선택을 설명할 수 있게** 결정과 이유를 남긴다.
공개 저장소이므로 실제 생활 데이터 · 개인 정보 · 키가 커밋에 섞이지 않게 한다. 푸시하면 GitHub Actions CI가 돈다.

## 구조 요약
- `backend/` Java 17 · Spring Boot · PostgreSQL(Flyway). AI 작업은 `ai_job` 테이블 큐(`FOR UPDATE SKIP LOCKED`) + 워커.
- `frontend/` React 19 + Vite + TanStack Query. 개발 서버 5173, `/api`는 8091로 프록시.
- AI: 맥미니의 Ollama(`gemma4:26b` 기본, 같은 맥미니의 다른 앱과 모델을 공유). `num_ctx`는 서버 설정(32768)과 맞춘다.

## 명령 · 포트
```sh
cd backend && ./gradlew test                       # 테스트 (Testcontainers → Docker 필요, Ollama 불필요)
cd backend && ./gradlew bootRun                    # API 8091 (기본값. 8080은 다른 서비스가 쓴다)
cd frontend && npm run dev                         # 5173
cd frontend && npm run dev:mock                    # 가짜 API(메모리 데모 데이터)로 화면만 확인 · 캡처, 실제 백엔드에 닿지 않음
cd frontend && npx tsc -b && npx oxlint            # 타입 · 린트
```
- 지금은 개발 서버로만 띄운다. **자동 시작(launchd)은 하지 않기로 함** (사용자 결정, 2026-11-21).

## 데이터 규칙 (중요)
- 냉장고 · 영수증 데이터는 실제 생활 데이터다. **실제 데이터로 시험하지 않는다**(사용 · 버리기 · 삭제는 기록과 통계에 남는다).
  화면 확인은 `npm run dev:mock`(가짜 API)이나 백엔드 테스트로. API를 바꾸면 `frontend/mock/api.ts`도 같이 고친다.
- 실제 영수증 이미지(`uploads/`) · `.env` · 키를 커밋하지 않는다.
- AI가 분류한 결과는 사용자가 확인한 뒤 저장한다(자동 저장 금지).

## 커밋
- 작성자: 서명인 <westco2@naver.com>. 메시지는 한국어로, 무엇을 · 왜.
- 진행 단계 이름은 "Phase 1, Phase 2…" ("주차" 아님).
- Ollama 서버 설정(맥미니 launchd) 변경은 사용자 확인 후.
