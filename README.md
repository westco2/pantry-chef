# Pantry Chef

영수증을 찍으면 로컬 AI가 품목을 읽어 냉장고에 넣고, 가진 재료로 만들 요리와 사야 할 재료를 알려 주는 두 사람용 식재료 관리 앱.

- 설계: [docs/design.md](docs/design.md)
- 상태: 1주차 — 가입 · 로그인, 가구, 재료 사전, 냉장고 API와 테스트 (화면은 아직)

## 구성

| 폴더        | 내용                                                        |
| ----------- | ----------------------------------------------------------- |
| `backend/`  | Java 17, Spring Boot 4.1, JPA, Flyway, Spring Security       |
| `frontend/` | React 19, TypeScript, Vite                                  |
| `docs/`     | 설계 문서                                                    |

## 로컬 실행

```sh
docker compose up -d                 # PostgreSQL (localhost:5433)
cd backend && ./gradlew bootRun      # API (localhost:8080)
cd frontend && npm install && npm run dev
```

AI 기능은 Ollama가 필요하다 (`OLLAMA_URL`, 기본 `http://localhost:11434`). 설정 예시는 `.env.example`.

## 테스트

```sh
cd backend && ./gradlew test         # Testcontainers로 PostgreSQL을 띄운다 (Docker 필요)
```
