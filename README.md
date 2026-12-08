# Pantry Chef

장 본 영수증을 찍으면 **로컬 AI가 품목을 읽어 냉장고에 넣고**, 가진 재료로 만들 요리와 사야 할 재료를 알려 주는 두 사람용 식재료 관리 웹 앱.

[![CI](https://github.com/westco2/pantry-chef/actions/workflows/ci.yml/badge.svg)](https://github.com/westco2/pantry-chef/actions/workflows/ci.yml)
![Java 17](https://img.shields.io/badge/Java_17-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot_4.1-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL_16-4169E1?style=flat-square&logo=postgresql&logoColor=white)
![React](https://img.shields.io/badge/React_19-20232A?style=flat-square&logo=react&logoColor=61DAFB)
![TypeScript](https://img.shields.io/badge/TypeScript-3178C6?style=flat-square&logo=typescript&logoColor=white)
![Ollama](https://img.shields.io/badge/Ollama-gemma4_·_qwen3.8-000000?style=flat-square&logo=ollama&logoColor=white)
![Tests](https://img.shields.io/badge/tests-131-brightgreen?style=flat-square)

> **한 줄 요약**: 비전 LLM은 영수증을 *읽기만* 하고, 재료 연결 · 단위 계산 · 추천 점수 · 재고 차감은 테스트된 코드가 합니다. 메시지 브로커 없이 PostgreSQL 테이블 하나로 AI 작업 큐를 만들었습니다.

| 영수증 확인 | 냉장고 | 오늘 뭐 먹지 | 레시피 | 요리하기 |
| --- | --- | --- | --- | --- |
| <img src="docs/images/receipt-review.png" width="160" alt="영수증 확인 화면"> | <img src="docs/images/pantry.png" width="160" alt="냉장고 화면"> | <img src="docs/images/recommend.png" width="160" alt="추천 화면"> | <img src="docs/images/recipe.png" width="160" alt="레시피 화면"> | <img src="docs/images/cook-preview.png" width="160" alt="요리하기 미리 보기"> |
| AI가 읽은 품목을 확인 · 수정 | 재료별 합계, 유통기한 임박 순 | 냉장고 기준 점수로 추천 | 있음 · 모자람 · 없음 | 임박 묶음부터 차감 |

> 화면은 [예시용 가짜 영수증](docs/images/sample-receipt.png)과 데모 계정으로 찍었습니다.

## 왜 만들었나

매일 저녁 집에서 요리하면서 세 가지가 반복됐습니다. **무엇을 만들지** 매일 정해야 하고, **레시피를 따로 찾아야** 하고, 장을 볼 때 집에 뭐가 있는지 몰라 **있는 재료를 또 사거나 남은 재료를 버렸습니다.** 그래서 영수증 → 냉장고 → 요리 선택 → 레시피 → 부족한 재료를 한 흐름으로 묶었습니다. 두 사람이 냉장고 하나를 함께 씁니다.

## 기능

- **영수증 → 냉장고**: 사진을 올리면 비전 모델이 품목 · 수량 · 가격을 읽고, 코드가 재료 사전과 연결하고 양 · 유통기한을 계산합니다. 사람이 확인하고 고친 뒤 확정하면 냉장고에 들어갑니다. 고친 이름("앞다리살" → 돼지고기)은 별칭으로 배워 다음 영수증부터 바로 연결됩니다.
- **냉장고**: 산 날마다 유통기한이 다르므로 구매 묶음(lot) 단위로 저장하고, 쓰기 · 버리기 · 보정 이력을 남깁니다.
- **요리 이름으로 찾기**: 레시피와 함께 재료마다 우리 냉장고 기준 있음 · 모자람 · 없음을 보여 주고, 모자란 양만큼 장보기 목록에 담습니다.
- **오늘 뭐 먹지**: 저장된 레시피를 보유율 · 임박 재료 · 부족한 재료 수로 점수 매겨 추천합니다. 둘 중 한 명이라도 싫어요한 요리는 빠집니다.
- **요리하기**: 만든 만큼 유통기한이 가까운 묶음부터 냉장고에서 뺍니다.
- **되돌리기**: 잘못 누른 사용 · 버리기 · 요리하기를 24시간 안에 취소합니다. 기록은 지우지 않고 '취소됨'으로 남기며 통계에서만 빠집니다.
- **유통기한 임박 알림**: 앱 어느 탭에서나 3일 안에 끝나는 · 지난 재료를 배너로 알리고, 냉장고 탭에 개수 배지를 붙입니다.
- **알레르기 · 기피 재료**: 사람마다 설정하면 알레르기 재료가 든 요리는 가구 전체의 추천에서 빠지고, 기피 재료는 경고와 감점만 붙습니다. 레시피 상세에는 어느 재료가 누구에게 해당하는지 보입니다.
- **장보기**: 같은 재료는 단위를 맞춰 합치고(0.5kg + 200g → 700g), 영수증을 확정하면 산 재료가 자동으로 체크됩니다.
- **홈 화면 앱(PWA)**: 아이폰 · 안드로이드 홈 화면에 앱처럼 설치합니다.
- **모델 선택 · 비교 · 기록**: 작업마다 모델을 고를 수 있고, 확정한 영수증을 정답으로 여러 모델의 정확도와 처리 시간을 비교합니다. 버린 재료 비율, 영수증 수정 비율도 봅니다.

## 구성

```mermaid
flowchart LR
    B["브라우저<br/>(React)"] -- "/api · 세션 쿠키 + CSRF" --> A["Spring Boot API"]
    A -- "영수증 저장 + 작업 등록<br/>(한 트랜잭션)" --> D[("PostgreSQL")]
    W["AI 작업 워커<br/>(같은 앱, 기본 2개)"] -- "FOR UPDATE SKIP LOCKED<br/>로 작업 가져가기" --> D
    W -- "이미지 · 프롬프트 · JSON Schema" --> O["Ollama (로컬)<br/>gemma4 · qwen3.8"]
```

오래 걸리는 AI 작업(영수증 읽기 16~100초)은 `202 {jobId}`로 바로 응답하고, 워커가 처리하는 동안 앱은 작업 상태를 확인합니다. 메시지 브로커 없이 DB 테이블을 큐로 써서, 영수증 저장과 작업 등록이 한 트랜잭션에 들어갑니다("저장됐는데 작업이 없는" 상태가 없음).

영수증 한 장이 냉장고에 들어가기까지:

```mermaid
sequenceDiagram
    autonumber
    actor U as 사용자
    participant API as API
    participant DB as PostgreSQL
    participant W as 워커
    participant LLM as Ollama (비전)
    U->>API: 영수증 사진 업로드
    API->>DB: 영수증 + ai_job 저장 (한 트랜잭션)
    API-->>U: 202 { jobId }
    loop 몇 초마다
        U->>API: 작업 상태? (대기 순서 · 예상 시간)
    end
    W->>DB: 작업 가져가기 (SKIP LOCKED)
    W->>LLM: 사진 + JSON Schema
    LLM-->>W: 품목 · 수량 · 가격 (읽기만)
    Note over W: 코드가 재료 사전 연결 ·<br/>단위 · 유통기한 계산
    W->>DB: AI 제안값 저장 (짧은 트랜잭션)
    U->>API: 확인 · 수정 후 확정
    API->>DB: 구매 묶음(lot) 생성 · 별칭 학습 · 장보기 체크
```

| 패키지 | 맡은 일 |
| --- | --- |
| `receipt/` | 업로드, AI 제안 → 사람 확인 → 확정, 모델 비교 채점 |
| `job/` | `ai_job` 큐, 우선순위, 워커, 대기 순서 · 예상 시간 |
| `ai/` | Ollama 클라이언트, 모델 목록 · 기능(vision) 확인, 워밍업 |
| `ingredient/` | 재료 사전 · 별칭 · 단위 종류 |
| `pantry/` | 구매 묶음(lot) 재고, 쓰기 · 버리기 · 보정 이력 |
| `recipe/` · `recommend/` · `cook/` | 레시피 생성, 보유율 기반 추천 점수, 유통기한 순 차감 계획 |
| `preference/` | 사람별 알레르기 · 기피 재료 (알레르기는 추천에서 제외, 기피는 경고 · 감점) |
| `shopping/` · `stats/` | 장보기 합치기(단위 환산), 버린 비율 · 수정 비율 통계 |
| `auth/` · `household/` | 세션 로그인 + CSRF, 두 사람이 한 가구를 공유 |

## 기술적으로 고민한 것

### 1. DB 테이블을 작업 큐로 — `SKIP LOCKED`가 실제로 하는 일
작업 고르기와 상태 바꾸기를 `UPDATE … WHERE id = (SELECT … FOR UPDATE SKIP LOCKED LIMIT 1) RETURNING id` **한 문장**으로 했습니다([AiJobQueue](backend/src/main/java/dev/seomyeongin/pantry/job/AiJobQueue.java)). 워커 8개가 작업 40개를 동시에 가져가도 중복 · 누락이 없습니다. 그런데 `SKIP LOCKED`를 빼도 이 테스트는 통과했습니다. 중복을 막는 건 "한 문장" 덕분이고, `SKIP LOCKED`의 역할은 **다른 워커가 잡은 줄을 기다리지 않는 것**이었습니다. 그래서 "앞 작업이 잠겨 있으면 3초 안에 다음 작업을 가져간다" 테스트를 따로 만들었고, `SKIP LOCKED`를 빼면 이 테스트가 시간 초과로 실패하는 것까지 확인했습니다([테스트](backend/src/test/java/dev/seomyeongin/pantry/job/AiJobQueueConcurrencyTest.java)).

GPU가 하나라 작업은 한 번에 하나씩 처리합니다. 그래서 **사람이 화면에서 기다리는 작업(영수증 · 레시피)을 모델 비교 같은 뒷작업보다 먼저** 처리하고, 기다리는 동안 "앞에 1건 · 약 28초"처럼 대기 순서와 예상 시간(최근 처리 시간의 중앙값)을 보여 줍니다. 실제 모델로 재 보니 비교 작업 3개 뒤에 올린 영수증이 3분 30초가 아니라 27초 만에 끝났습니다. 워커는 두 개라 두 사람이 동시에 요청해도 둘 다 바로 시작하고(같은 모델 하나를 나눠 씀), 다른 모델을 쓰는 비교 작업은 혼자만 돌게 해서 기본 모델이 메모리에서 밀려나지 않게 했습니다. 기본 모델은 서버가 뜰 때 미리 올려 두어, 쉬었다 쓴 첫 영수증의 로딩 시간이 8.5초에서 수 ms로 줄었습니다.

### 2. 두 사람이 동시에 — 어디에 어떤 잠금을
| 상황 | 방법 | 테스트 결과 |
| --- | --- | --- |
| 같은 묶음을 동시에 사용 | 낙관적 락(`@Version`) → 409 | 8명 동시: 1명 성공, 7명 409, 수량은 정확히 1번만 줄어듦 |
| 같은 영수증을 동시에 확정 | 영수증 `version` | 6번 동시: 200 한 번, 묶음은 한 벌만 생김 |
| 같은 묶음으로 동시에 요리 | 묶음 `version`, 충돌하면 전체 롤백(요리 기록이 남지 않음) | 성공한 횟수만큼만 정확히 줄어듦 |
| 같은 기록(사용 · 버림 · 요리)을 동시에 취소 | 기록 행 잠금(`FOR UPDATE`) → 늦은 쪽 409 `ALREADY_CANCELED` | 6번 동시: 200 한 번 · 409 다섯 번, 수량은 한 번만 돌아옴 |
| 같은 사람이 알레르기 · 기피를 동시에 저장 | 사용자 행 잠금 | 8번 동시: 모두 200, 마지막 하나의 상태로 끝남 (**잠금을 빼면 500**) |
| 같은 요리를 동시에 찾기 | `pg_advisory_xact_lock`으로 "진행 중 확인 → 등록"을 직렬화 | 6명 동시: AI 작업 1개. **lock을 빼면 세 번 모두 6개** |

### 3. AI는 읽기만, 판단은 코드가
모델에게는 "영수증 읽기", "레시피 쓰기"까지만 맡기고 재료 사전 연결, 단위 계산, 추천 점수, 요리할 때 어느 묶음에서 뺄지는 **순수 함수**로 두었습니다([ReceiptSuggester](backend/src/main/java/dev/seomyeongin/pantry/receipt/ReceiptSuggester.java) · [RecommendScore](backend/src/main/java/dev/seomyeongin/pantry/recommend/RecommendScore.java) · [CookPlanner](backend/src/main/java/dev/seomyeongin/pantry/cook/CookPlanner.java)). 그래서 왜 이 순서로 추천했는지 설명할 수 있고 DB 없이 테스트할 수 있습니다. 요리하기 미리 보기와 실제 차감은 같은 함수를 써서 보여 준 계획과 다르게 빠지지 않습니다. 모델 호출(수십 초)은 트랜잭션 밖에서 하고 저장만 짧은 트랜잭션으로 해서, 기다리는 동안 DB 연결을 잡지 않습니다. 출력은 JSON Schema로 형식을 고정하고, 형식이 틀리면 한 번 더 시도합니다.

"고추장 1큰술"처럼 무게로 세는 재료의 계량 단위는 g으로 바꾸지 않고 **있는지만** 봅니다. 밀도를 지어내지 않기 위해서입니다([RecipeUnits](backend/src/main/java/dev/seomyeongin/pantry/recipe/RecipeUnits.java)).

### 4. 테스트는 통과했는데 실제 모델에서 틀린 것
가짜 모델로 만든 테스트가 모두 통과한 뒤 실제 Ollama로 끝까지 돌려 보고 찾은 문제입니다.
- **gemma4를 영수증에 고를 수 없었다**: Ollama `/api/tags`의 기능 목록에 gemma4의 vision이 빠져 있었습니다. 모델마다 `/api/show`에서 읽도록 바꿨습니다([OllamaClient](backend/src/main/java/dev/seomyeongin/pantry/ai/OllamaClient.java)).
- **서버를 켤 때 모델 정보가 저장되지 않았다**: 같은 클래스 안에서 `@Transactional` 메서드를 불러 프록시를 거치지 않았습니다. 테스트는 밖에서 불러 통과했습니다. 서버 시작과 같은 경로로 부르도록 테스트를 고쳐 버그를 재현한 뒤 수정했습니다([ModelCatalog](backend/src/main/java/dev/seomyeongin/pantry/ai/ModelCatalog.java)).
- **두부 300g × 2가 막혔다**: 모델은 맞게 읽었는데 사전에서 두부를 "개"로 셉니다. 개수로 세는 재료가 무게로 읽히면 산 개수를 쓰도록 규칙을 고쳤습니다.
- **추천이 비어 있었다**: 사전에 없는 양념(고춧가루, 후추)을 "없음"으로 세서 김치찌개가 걸러졌습니다. 있는지 모르는 재료는 점수에서 빼고 "확인 필요"로 따로 보여 줍니다.

### 5. 측정할 수 있게 저장하기
영수증 품목마다 **AI 제안값과 사용자 최종값을 둘 다** 저장해서 "AI가 맞힌 비율", "사람이 고친 비율"을 SQL로 바로 셉니다. AI가 읽은 줄은 지우지 않고 "빼기"로만 표시합니다(지우면 정확도를 셀 수 없음). 모델 비교는 **사용자가 확정한 영수증을 정답**으로 삼아, 같은 사진을 여러 모델로 다시 읽고 채점합니다([CompareScorer](backend/src/main/java/dev/seomyeongin/pantry/receipt/CompareScorer.java)). 정답 데이터를 따로 만들 필요 없이 쓰면서 쌓입니다.

예시용 가짜 영수증(재료 7줄)으로 잰 첫 결과입니다. 깨끗한 이미지 한 장이라 정확도 차이를 가리기에는 쉽고, 실제 휴대폰 사진으로 다시 잴 예정입니다.

| 모델 | 맞힌 줄 | 처리 시간(로딩 제외) |
| --- | --- | --- |
| gemma4:26b | 7/7 | 14.4초 |
| gemma4:31b | 7/7 | 63.8초 |
| qwen3.8:27b | 7/7 | 107.5초 |

## 이전 버전에서 바꾼 것

같은 기능을 TypeScript · tRPC · Neo4j로 만든 적이 있습니다. 그때 드러난 문제를 이번 설계에 반영했습니다.

| 이전 | 이번 |
| --- | --- |
| AI가 분류까지 끝내고 저장, 사람은 원문만 확인 | 사람이 분류 결과까지 확인한 뒤 확정 |
| 재료 이름을 글자 그대로 비교 ("대파" ≠ "파") | 재료 사전 + 별칭, 고친 이름이 별칭으로 쌓임 |
| 단위를 보지 않고 더함 (200g + 1개 = 2) | 재료마다 단위 종류와 기본 단위, 종류가 다르면 400 |
| 그래프 DB와 RDB에 이중 기록 | PostgreSQL 하나 |
| 추천을 AI가 전부 판단 | 점수는 코드, AI는 레시피 생성만 |
| 작업이 서버 메모리에만 있어 재시작 시 유실 | `ai_job` 테이블, 재시작하면 이어서 처리 |
| 자동 테스트 없음 | 테스트 131개 |

## 기술 스택

| 영역 | 사용 |
| --- | --- |
| 백엔드 | Java 17, Spring Boot 4.1, Spring Data JPA, Flyway, Spring Security(세션 + CSRF), JdbcClient(집계 · 큐) |
| DB | PostgreSQL 16 |
| 프런트엔드 | React 19, TypeScript, Vite, React Router, TanStack Query |
| AI | Ollama (gemma4:26b 기본, qwen3.8:27b · gemma4:31b 선택), 구조화 출력(JSON Schema) |
| 테스트 | JUnit 5, Testcontainers(PostgreSQL), 가짜 모델([FakeLlmClient](backend/src/test/java/dev/seomyeongin/pantry/support/FakeLlmClient.java)) |

백엔드는 기능별 패키지로 나눴습니다(`receipt/`, `pantry/`, `recipe/`, `job/` …). 기능 안의 내부 클래스는 package-private으로 두어 다른 기능은 공개된 서비스로만 씁니다.

## 실행

Docker, JDK 17, Node.js, [Ollama](https://ollama.com)가 필요합니다.

```sh
ollama pull gemma4:26b                     # 영수증 · 레시피 기본 모델
docker compose up -d                       # PostgreSQL (localhost:5433)
cd backend && ./gradlew bootRun            # API (localhost:8091)
cd frontend && npm install && npm run dev  # 화면 (localhost:5173, /api는 8091로 넘김)
```

설정은 환경 변수로 바꿉니다(`.env.example`): `OLLAMA_URL`, `AI_DEFAULT_MODEL`, `AI_NUM_CTX`(기본 32768), `AI_WORKER_CONCURRENCY`(기본 2), `DB_URL`, `UPLOAD_DIR`.
같은 Ollama를 다른 앱과 같이 쓴다면 `AI_NUM_CTX`를 Ollama의 `OLLAMA_CONTEXT_LENGTH`와 같게 맞추세요(다르면 번갈아 쓸 때마다 모델을 다시 올립니다). 동시 처리를 늘리려면 Ollama `OLLAMA_NUM_PARALLEL`과 `AI_WORKER_CONCURRENCY`를 함께 올립니다. 영수증 사진은 `UPLOAD_DIR`(기본 `backend/uploads/`)에 저장되고 git에 올리지 않습니다.

## 테스트

```sh
cd backend && ./gradlew test   # 131개. Testcontainers로 PostgreSQL을 띄움 (Docker 필요), Ollama는 필요 없음
```

푸시마다 GitHub Actions가 백엔드 테스트와 화면 타입 검사 · 린트 · 빌드를 돌립니다. HTTP 요청부터 DB까지 확인하는 통합 테스트와, 단위 계산 · 추천 점수 · 차감 계획 · 채점 같은 순수 함수의 단위 테스트, 동시성 테스트가 있습니다.

## 문서

- [설계 문서](docs/design.md): 테이블, API, AI 작업 큐, 추천 점수, 그리고 **결정 기록**(무엇을 왜 그렇게 정했는지)

## 아직 하지 않은 것

- 실제 휴대폰 영수증 사진으로 모델별 정확도 측정
- 유통기한 임박 웹 푸시 알림 (지금은 앱 안 배너 · 탭 배지만)
- 상시 운영(자동 시작) · 배포. 지금은 개발 서버로만 띄웁니다
