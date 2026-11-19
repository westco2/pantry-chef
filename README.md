# Pantry Chef

영수증을 찍으면 로컬 AI가 품목을 읽어 냉장고에 넣고, 가진 재료로 만들 요리와 사야 할 재료를 알려 주는 두 사람용 식재료 관리 앱.

- 설계: [docs/design.md](docs/design.md)
- 상태: Phase 4 완료 — 영수증 → 냉장고, 레시피와 있는 재료 · 사야 할 재료, 장보기, 냉장고 기준 추천, 요리하기(임박 재료부터 차감), 기록, 모델 비교

## 구성

| 폴더        | 내용                                                        |
| ----------- | ----------------------------------------------------------- |
| `backend/`  | Java 17, Spring Boot 4.1, JPA, Flyway, Spring Security       |
| `frontend/` | React 19, TypeScript, Vite                                  |
| `docs/`     | 설계 문서                                                    |

## 로컬 실행

```sh
docker compose up -d                 # PostgreSQL (localhost:5433)
cd backend && ./gradlew bootRun      # API (localhost:8091)
cd frontend && npm install && npm run dev   # 화면 (localhost:5173, /api는 8091로 넘김)
```

AI 기능은 Ollama가 필요하다 (`OLLAMA_URL`, 기본 `http://localhost:11434`). 설정 예시는 `.env.example`.
영수증 사진은 `UPLOAD_DIR`(기본 `backend/uploads/`)에 저장되고 git에 올리지 않는다.

## 테스트

```sh
cd backend && ./gradlew test         # Testcontainers로 PostgreSQL을 띄운다 (Docker 필요)
                                     # 모델은 가짜(FakeLlmClient)로 바꿔 끼워 Ollama 없이 돈다
```
