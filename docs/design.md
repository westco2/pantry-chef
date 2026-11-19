# Pantry Chef 설계

> 초안 2026-11-18, Phase 2 · 3 · 4 반영 2026-11-19. 만들면서 바뀐 결정은 이 문서와 [결정 기록](#결정-기록)에 함께 남긴다.

## 1. 왜 만드나

매일 저녁 집에서 요리하면서 세 가지가 반복됐다.

1. **무엇을 만들지** 매일 정해야 한다.
2. 정한 뒤에는 **레시피를 따로 찾아야** 한다.
3. 장을 볼 때 집에 뭐가 있는지 몰라 **있는 재료를 또 사거나, 남은 재료를 버린다.**

그래서 **장보기(영수증) → 보유 재료 → 요리 선택 → 레시피 → 부족한 재료**를 한 흐름으로 묶는다. 두 사람이 냉장고 하나를 함께 쓴다.

| 불편                       | 기능                                                         |
| -------------------------- | ------------------------------------------------------------ |
| 재료를 일일이 입력하기 귀찮다 | 영수증 촬영 → 로컬 AI가 품목 · 수량 추출 → 확인 · 수정 후 저장 |
| 집에 뭐가 있는지 모른다     | 냉장고(구매 묶음 단위 재고, 유통기한)                         |
| 뭘 만들지 매번 고민된다     | 가진 재료 · 임박 재료를 최대한 쓰는 요리 추천                  |
| 레시피를 따로 찾아야 한다   | 요리를 고르면 레시피와 함께 표시                              |
| 불필요한 소비               | 요리를 정하면 "있는 재료 / 사야 할 재료" → 장보기 목록         |

### 측정할 것

- **입력 편의**: 영수증 품목 인식 정확도, 사용자가 고친 항목 비율, 영수증 1장 처리 시간
- **모델 비교**: 모델별 정확도 · JSON 형식 오류율 · 처리 시간
- **소비**: 버린 재료의 양과 비율, 장보기 횟수

## 2. 이전 버전에서 배운 것

이전에 만든 생활 앱(TypeScript, tRPC, Neo4j)의 냉장고 기능을 Java · Spring Boot로 다시 만든다. 그때 드러난 문제와 이번 설계의 답이다.

| 이전 문제                                              | 이번 설계                                                           |
| ------------------------------------------------------ | ------------------------------------------------------------------- |
| 사람은 영수증 원문만 확인하고, 식재료 분류는 저장 뒤 AI가 혼자 함 | 인식 + 분류를 먼저 끝내고, 사용자가 **분류 결과까지 확인한 뒤** 확정    |
| 재료 이름을 글자 그대로 비교 ("대파" ≠ "파")             | `ingredient` + `ingredient_alias`. 사용자가 고친 이름이 별칭으로 쌓임   |
| 단위를 보지 않고 수량을 더함 (200g + 1개 = 2)            | 재료마다 단위 종류(무게 · 부피 · 개수)와 기본 단위를 두고 그 단위로만 저장 |
| 그래프 DB와 RDB에 같은 데이터를 이중 기록               | PostgreSQL 하나                                                      |
| "가진 재료 최대한 활용"을 AI가 전부 판단                 | 추천 점수는 코드로 계산, AI는 레시피 생성에만                          |
| AI 작업 내용이 서버 메모리에만 있어 재시작 시 유실         | `ai_job` 테이블에 저장, `FOR UPDATE SKIP LOCKED`로 가져감              |
| 자동 테스트 없음                                        | 단위 계산 · 추천 점수 · 권한 · 동시성부터 테스트                        |

## 3. 구성

```
휴대폰 · PC 브라우저 (React, PWA)
        │  Tailscale (두 사람만 접속)
        ▼
Spring Boot API ── PostgreSQL
        │
        └─ AI 워커 (같은 앱 안, 동시 실행 1) ── Ollama (맥미니, gemma4:26b · qwen3.8:27b)
```

- **백엔드**: Java 17, Spring Boot 4.1, Spring Data JPA, Flyway, Spring Security(세션)
- **프론트엔드**: React 19, TypeScript, Vite. 카메라는 `<input type="file" accept="image/*" capture="environment">`
- **AI**: Ollama. 모델은 설정과 요청으로 고를 수 있다(6장).
- **테스트**: JUnit 5, Testcontainers(PostgreSQL)

## 4. 테이블

```
── 사용자 · 가구 ──────────────────────────────────────
app_user             id PK, email UQ, password_hash, display_name, created_at
household            id PK, name, invite_code UQ, created_at
household_member     household_id FK, user_id FK, role ENUM(OWNER, MEMBER), joined_at
                     PK(household_id, user_id)
user_preference      user_id PK/FK, allergies JSONB, avoid_ingredient_ids JSONB, spice_level

── 재료 사전 ──────────────────────────────────────────
ingredient           id PK, canonical_name UQ, category,
                     unit_type ENUM(WEIGHT, VOLUME, COUNT), base_unit (g | ml | 개),
                     default_shelf_life_days, created_at
ingredient_alias     id PK, ingredient_id FK, alias_normalized UQ,
                     source ENUM(SEED, AI, USER), created_at

── 영수증 ─────────────────────────────────────────────
receipt              id PK, household_id FK, created_by_user_id FK,
                     image_path, store_name, purchased_at, total_amount,
                     status ENUM(UPLOADED, PARSING, PARSED, CONFIRMED, FAILED),
                     parser ENUM(VISION), model_id FK NULL, last_job_id FK NULL, parse_ms,
                     version,                                                    -- 동시 확정 방지
                     created_at, confirmed_at
receipt_line         id PK, receipt_id FK, line_no, UQ(receipt_id, line_no)
                     raw_name, raw_qty, raw_price,                               -- 원문
                     ai_is_ingredient, ai_name, ai_ingredient_id,                -- AI 제안
                     ai_qty, ai_unit, ai_expires_at,
                     ingredient_id, qty, unit, expires_at, excluded,             -- 최종값
                     user_added,                                                 -- 사용자가 직접 추가한 줄
                     edited BOOLEAN                                              -- 확정 시 계산: 제안 ≠ 최종

── 냉장고 ─────────────────────────────────────────────
pantry_lot           id PK, household_id FK, ingredient_id FK, created_by_user_id FK,
                     qty_initial, qty_remaining,           -- ingredient.base_unit 기준
                     purchased_at, expires_at,
                     source ENUM(RECEIPT, MANUAL), receipt_line_id FK NULL,
                     status ENUM(ACTIVE, USED_UP, DISCARDED), closed_at,
                     version                                -- 낙관적 락
                     INDEX (household_id, status, expires_at)
pantry_event         id PK, lot_id FK, user_id FK, type ENUM(ADD, CONSUME, DISCARD, ADJUST),
                     qty_delta, cook_log_id FK NULL, reason, created_at

── 레시피 ─────────────────────────────────────────────
recipe               id PK, name, name_normalized, servings, cook_time_min, difficulty,
                     steps JSONB, source ENUM(AI, USER), model_id FK NULL, created_at
                     INDEX (name_normalized, created_at DESC)    -- 같은 이름은 최신 레시피
recipe_ingredient    id PK, recipe_id FK, position, name,        -- name: AI가 쓴 재료 이름
                     ingredient_id FK NULL,                      -- 사전에 없으면 NULL ("확인 필요")
                     qty NULL, unit (g · kg · ml · l · 개 · 큰술 · 작은술 · 컵 · 약간), optional
recipe_feedback      user_id FK, recipe_id FK, rating ENUM(LIKE, DISLIKE), created_at
                     PK(user_id, recipe_id)
cook_log             id PK, household_id FK, user_id FK, recipe_id FK, servings, cooked_at

── 장보기 ─────────────────────────────────────────────
shopping_item        id PK, household_id FK, created_by_user_id FK, name, ingredient_id FK NULL,
                     qty NULL, unit NULL, source_recipe_id FK NULL, checked, checked_at, version, created_at

── AI ────────────────────────────────────────────────
ai_model             id PK, name UQ (예: gemma4:26b), display_name,
                     supports_vision, enabled, created_at
household_ai_setting household_id FK, task ENUM(RECEIPT_PARSE, RECIPE_GEN),
                     model_id FK,  PK(household_id, task)
ai_job               id PK, household_id FK, user_id FK,
                     type ENUM(RECEIPT_PARSE, RECIPE_LOOKUP, RECOMMEND, RECEIPT_COMPARE)
                     status ENUM(QUEUED, RUNNING, DONE, FAILED),
                     model_id FK, prompt_version, payload JSONB, result JSONB,
                     error, attempts, latency_ms, output_valid BOOLEAN,
                     created_at, started_at, finished_at
                     INDEX (created_at, id) WHERE status = 'QUEUED' 
```

### 설계 포인트

- **구매 묶음(lot)**: 같은 재료라도 산 날마다 유통기한이 다르다. 소비는 유통기한이 가까운 묶음부터 차감하고, 버린 양은 `DISCARD` 이벤트로 남겨 "버린 재료"를 잰다.
- **제안값과 최종값**: `receipt_line`에 AI 제안과 사용자 최종값을 둘 다 저장한다. 인식 정확도와 수정 비율을 SQL로 바로 셀 수 있다.
- **가구 단위 권한**: 모든 데이터는 `household_id`로 묶는다. 다른 가구의 묶음 id로 요청하면 **404**(존재 여부도 알려 주지 않음). 가구가 없으면 403 `HOUSEHOLD_REQUIRED`.
- **동시 소비**: 두 사람이 같은 묶음을 동시에 쓰면 `version`(낙관적 락)으로 늦은 쪽을 409 `CONCURRENT_UPDATE`로 막는다. 앱은 새로 불러와 다시 시도한다. (테스트: 8명이 동시에 쓰면 1명 성공, 7명 409, 수량은 정확히 1만 줄어듦)
- **단위**: 입력은 g · kg · ml · l · 개. 단 · 팩 · 봉지 · 모 · 알 · 통은 "개"로 본다. 종류가 다른 단위는 400 `UNIT_MISMATCH`.
- **영수증 확정**: 빼지 않은 줄마다 묶음을 만든다. 두 사람이 동시에 확정하면 영수증 `version`으로 한쪽만 성공한다 (테스트: 6번 동시 확정 → 200 한 번, 409 다섯 번, 묶음은 한 벌).
- **별칭 배우기**: AI가 붙인 이름(`ai_name`, 예: "깐마늘")이 사전에 없었고 사용자가 재료(마늘)를 골랐다면, 확정할 때 그 이름을 별칭으로 저장한다. 다음 영수증부터는 바로 연결된다.
- **AI가 읽은 줄은 지우지 않는다**: 잘못 읽은 줄은 "빼기"(`excluded`)로만. 지우면 인식 정확도를 셀 수 없다. 사용자가 직접 추가한 줄만 지울 수 있다.
- **레시피와 냉장고 비교**: 재료마다 필요한 양(인분 반영)을 기본 단위로 바꿔 냉장고 합계와 비교한다. 큰술 · 작은술 · 컵은 부피로 세는 재료(간장)만 ml로 바꾸고, 무게로 세는 재료(고추장 1큰술)와 "약간"은 **있는지만** 본다. 밀도를 지어내 g으로 바꾸지 않는다.
- **장보기 합치기**: 같은 재료의 체크 안 한 줄이 있으면 새 줄 대신 양을 더한다(0.5kg + 200g → 700g). 영수증을 확정하면 산 재료의 줄은 자동으로 체크된다.
- **취향 합치기**: 추천 시 두 사람의 알레르기 · 기피 재료는 합집합으로 제외, 한 명이라도 싫어요한 레시피는 제외.

## 5. API

로그인한 사용자의 가구를 자동으로 찾아 쓴다. 오래 걸리는 AI 작업은 `202 {jobId}`를 돌려주고 `GET /api/jobs/{id}`로 확인한다.

### 인증 · 가구

| 메서드 | 경로                        | 설명                  |
| ------ | --------------------------- | --------------------- |
| GET    | `/api/auth/csrf`            | XSRF-TOKEN 쿠키 발급(앱 시작 시) |
| POST   | `/api/auth/signup`          | 가입                  |
| POST   | `/api/auth/login` · `/logout` | 세션 로그인          |
| GET    | `/api/auth/me`              | 내 정보와 가구        |
| POST   | `/api/households`           | 가구 만들기            |
| POST   | `/api/households/join`      | 초대 코드로 참여       |
| GET    | `/api/households/me`        | 내 가구, 구성원        |

### 영수증

| 메서드         | 경로                                | 설명                                                                  |
| -------------- | ----------------------------------- | --------------------------------------------------------------------- |
| POST           | `/api/receipts`                     | 이미지 업로드(multipart, 선택 `modelId`) → `202 {receiptId, jobId}`     |
| GET            | `/api/receipts/{id}`                | 상태와 품목별 AI 제안                                                   |
| PATCH          | `/api/receipts/{id}/lines/{lineId}` | 재료 · 수량 · 단위 · 유통기한 · 제외 여부 수정                           |
| GET            | `/api/receipts`                     | 최근 영수증 50장                                                       |
| PATCH          | `/api/receipts/{id}`                | 구매일 · 가게 이름 수정                                                 |
| POST · DELETE  | `/api/receipts/{id}/lines[/{lineId}]` | 품목 추가 · 삭제 (삭제는 직접 추가한 줄만)                             |
| POST           | `/api/receipts/{id}/confirm`        | 확정 → 묶음 생성, 고친 이름은 별칭으로 저장. 이미 확정이면 409          |
| POST           | `/api/receipts/{id}/reparse`        | `{modelId}` 다른 모델로 다시 인식                                       |
| POST · GET     | `/api/receipts/{id}/compare`        | `{modelIds}` 확정한 영수증을 정답으로 여러 모델이 다시 읽고 채점           |

품목마다 `problems`(확정 전에 고칠 것)를 돌려준다: `NO_INGREDIENT`(사전에 없음), `NO_QTY`, `NO_UNIT`, `UNIT_MISMATCH`, `INVALID_EXPIRY`. 하나라도 남으면 확정은 400 `RECEIPT_HAS_PROBLEMS`.

### 재료 사전

| 메서드 | 경로                            | 설명                    |
| ------ | ------------------------------- | ----------------------- |
| GET    | `/api/ingredients?q=`           | 자동완성 (별칭 포함)     |
| POST   | `/api/ingredients`              | 새 재료                  |
| POST   | `/api/ingredients/{id}/aliases` | 별칭 추가                |

### 냉장고

| 메서드 | 경로                                     | 설명                                             |
| ------ | ---------------------------------------- | ------------------------------------------------ |
| GET    | `/api/pantry?category=&expiringWithin=`  | 재료별 합계와 묶음, 임박 순                         |
| POST   | `/api/pantry/lots`                       | 직접 추가                                         |
| POST   | `/api/pantry/lots/{id}/consume`          | `{qty, unit}` 사용. 단위 종류가 다르면 400          |
| POST   | `/api/pantry/lots/{id}/discard`          | `{qty, reason}` 버림                               |
| PATCH  | `/api/pantry/lots/{id}`                  | 수량 · 유통기한 보정                                |
| GET    | `/api/stats?from=&to=`                   | 버린 비율 · 버린 재료, 영수증 고친 비율, 요리 횟수 (기본 최근 30일) |

### 추천 · 레시피

| 메서드 | 경로                                        | 설명                                                          |
| ------ | ------------------------------------------- | ------------------------------------------------------------- |
| GET    | `/api/recommendations?maxMissing=&limit=`   | 저장된 레시피를 냉장고 기준 점수순으로, 임박 재료 목록 |
| POST   | `/api/recommendations/ai`                   | `{modelId?}` AI에게 요리 이름 제안받기 → 202 `{jobId}` (결과의 dishes) |
| POST   | `/api/recipes/lookup`                       | `{dishName, modelId?, regenerate?}` 저장된 레시피가 있으면 200 `{recipeId}`, 없으면 202 `{jobId}` |
| GET    | `/api/recipes?q=`                           | 찾아본 요리 (이름마다 최신 하나)                                 |
| GET    | `/api/recipes/{id}?servings=`               | 재료마다 이 가구 냉장고 기준 있음 · 모자람 · 없음 · 확인 필요       |
| POST   | `/api/recipes/{id}/ingredients/{rowId}/link` | "확인 필요" 재료를 사전 재료와 연결, 이름은 별칭으로 배움         |
| GET · PUT | `/api/recipes/{id}/feedback`             | `{rating: LIKE · DISLIKE · null}` 내 평가와 가구 구성원 평가       |
| GET    | `/api/recipes/{id}/cook-preview?servings=&skip=` | 어떤 묶음에서 얼마를 뺄지 미리 보기 (실제 차감과 같은 계산)   |
| POST   | `/api/recipes/{id}/cook`                    | `{servings, skipRowIds}` → cook_log, CONSUME 이벤트 (임박 묶음부터) |

### 장보기 · AI · 작업

| 메서드               | 경로                                          | 설명                                     |
| -------------------- | --------------------------------------------- | ---------------------------------------- |
| POST                 | `/api/shopping-items/from-recipe/{recipeId}`  | `{servings?, includeOptional?}` 모자란 양만큼 담음, 같은 재료는 합침 |
| GET · POST           | `/api/shopping-items`                         | 목록(살 것 먼저), 직접 추가(재료 또는 이름만) |
| PATCH · DELETE       | `/api/shopping-items/{id}`                    | 체크 · 양 수정, 삭제                      |
| DELETE               | `/api/shopping-items/checked`                 | 산 것 지우기                              |
| GET                  | `/api/ai/models`                              | 쓸 수 있는 모델과 기능(이미지 입력 여부)    |
| GET · PUT            | `/api/households/me/ai-settings`              | 작업별 기본 모델                           |
| GET                  | `/api/ai/stats?task=&from=&to=`               | 모델별 처리 시간, 형식 오류율, 수정 비율     |
| GET                  | `/api/jobs/{id}`                              | 작업 상태와 결과                           |

## 6. AI

- **호출은 한 곳에서**: `LlmClient` 인터페이스 하나로 감싼다. 작업 코드는 모델 이름을 모른다.
- **모델 결정 순서**: 요청의 `modelId` → 가구의 작업별 설정 → 시스템 기본값(`pantry.ai.default-model`).
- **모델 목록**: 서버 시작 시 Ollama `/api/tags`로 이름을, 모델마다 `/api/show`로 기능을 가져와 `ai_model`을 채운다. `/api/tags`의 기능 목록은 모델에 따라 빠져 있어 쓰지 않는다(gemma4:26b는 이미지를 읽는데 vision이 없음). 이미지 입력이 안 되는 모델은 영수증 인식에서 고를 수 없다. Ollama에서 사라진 모델은 지우지 않고 `enabled=false`.
- **선택한 모델이 없으면** 다른 모델로 몰래 바꾸지 않고 실패시킨다. 비교 데이터가 섞이지 않게 하기 위해서다.
- **요청 설정**: `"think": false`(생각 과정 끄기), `format`에 JSON 스키마(구조화 출력), 낮은 temperature.
- **기록**: 작업마다 모델, 프롬프트 버전, 처리 시간, 출력 형식 유효 여부를 남긴다.
- **모델을 메모리에 남겨 두기**: 기본 모델만 `keep_alive` 30분, 나머지는 Ollama 기본값(5분). 서버가 뜰 때 기본 모델을 미리 올린다(서버 시작은 막지 않음). 처리 시간 측정에서는 로딩 시간을 뺀다.
  - 실측: 미리 올리기 전에는 쉬었다 쓴 첫 영수증의 로딩이 8.5초, 미리 올린 뒤 2~6ms.
  - 처음에는 모든 모델에 30분을 줬는데, 모델 비교로 gemma4:31b를 부르자 Ollama가 기본 모델을 내리고 31b(22GB)를 30분 동안 붙잡았다. 그래서 기본 모델만 오래 둔다.
  - 남은 문제: 31b를 올리면 기본 모델이 여전히 내려간다(두 모델 합 40GB < 64GB인데도). 모델마다 컨텍스트를 262,144 토큰으로 잡아 메모리를 크게 예약하는 것이 원인으로 보인다. 영수증 · 레시피는 수천 토큰이면 충분하므로 `num_ctx`를 줄였을 때 두 모델이 함께 올라가는지, 속도가 어떻게 바뀌는지 재 볼 것.
- **레시피 만들기**: 모델은 레시피(재료 이름 · 양 · 순서)만 쓰고, 사전 연결과 "있음 / 사야 함" 판단은 코드가 한다. 요리가 아닌 입력("아이폰")은 모델이 `isDish: false`로 답하고, 작업은 다시 시도하지 않고 바로 실패한다. 물 · 얼음은 재료에서 뺀다.
- **같은 요리 동시 요청**: 두 사람이 같은 요리를 동시에 찾으면 작업을 하나만 만든다. "진행 중인 작업 확인 → 없으면 등록"을 PostgreSQL advisory lock(`pg_advisory_xact_lock`)으로 감싸 그 사이에 다른 요청이 끼어들지 못하게 했다. (테스트: 6명 동시 요청 → 작업 1개. lock을 빼면 세 번 모두 작업 6개)
- **영수증 인식**: 비전 모델 한 번 호출로 품목 읽기와 "일반 재료 이름 붙이기"(예: "국산 깐마늘 200g" → "깐마늘")까지. 재료 사전 연결, 수량 × 용량 계산, 유통기한은 코드가 한다(`ReceiptSuggester`, DB 없이 단위 테스트). OCR · 정규식 대체 경로는 비전 모델 실패율을 재 보고 필요하면 넣는다.

### AI 작업 큐

```
업로드 ─(같은 트랜잭션)─ receipt 저장 + ai_job(QUEUED) 등록 → 202 {receiptId, jobId}

워커 (스케줄러 스레드 1개, 1초마다 큐가 빌 때까지)
  ① 가져가기   UPDATE ai_job SET status='RUNNING', attempts+1
              WHERE id = (SELECT id … WHERE status='QUEUED' ORDER BY created_at
                          LIMIT 1 FOR UPDATE SKIP LOCKED) RETURNING id
  ② 모델 호출  트랜잭션 밖 (수십 초 동안 DB 연결을 잡지 않음)
  ③ 저장      짧은 트랜잭션: 품목을 통째로 바꾸고 PARSED, 작업 DONE
  실패        형식 오류 · 연결 오류 → 최대 2번까지 다시, 모델 없음(404) → 바로 FAILED
  재시작      RUNNING으로 남은 작업을 QUEUED로 (워커가 한 대일 때만 안전)
  우선순위    ORDER BY priority, created_at — 영수증 · 레시피(0) → AI 추천(1) → 모델 비교(9)
```

- **우선순위**: GPU가 하나라 작업은 한 번에 하나씩 처리한다. 그러면 모델 비교(세 모델에 약 3분)가 그동안 들어온 영수증을 막는다. 그래서 사람이 화면에서 기다리는 작업을 먼저 처리한다. 실측: 비교 작업 3개 뒤에 올린 영수증이 처리 중이던 비교 1개만 기다리고 27초 만에 끝남 (우선순위가 없으면 약 3분 30초). 뒷작업은 사람 작업이 계속 들어오면 밀릴 수 있지만, 두 사람이 쓰는 지금은 문제가 되지 않아 나이 먹기(aging)는 넣지 않았다.
- **기다리는 이유 보여 주기**: 작업 조회에 `ahead`(먼저 처리될 작업 수)와 예상 시간을 돌려준다. 예상은 모델 · 작업 종류별 최근 20건 처리 시간의 중앙값. 실측: 예상 28초, 실제 27초.
- **동시 처리 측정 (2026-11-19)**: 같은 모델(gemma4:26b) 하나를 여러 요청이 나눠 쓰도록 Ollama `OLLAMA_NUM_PARALLEL=3`, 앱은 워커 수(`pantry.ai.worker.concurrency`)를 1~3으로 바꿔 같은 영수증 6장을 한꺼번에 올렸다(Apple M4 Pro, 64GB).

  | 설정 | 6장 전체 | 한 장 처리 시간(중앙값) | 결과 |
  | --- | --- | --- | --- |
  | A. 컨텍스트 262,144(모델 기본), 워커 1 | 79.1초 | 12.3초 | 6장 모두 같음 (8줄 중 재료 5개 연결) |
  | B. 컨텍스트 8,192, 워커 1 | 78.0초 | 12.4초 | 같음 |
  | C. 컨텍스트 8,192, 워커 2 | 64.9초 (−17%) | 20.3초 | 같음 |
  | D. 컨텍스트 8,192, 워커 3 | 55.7초 (−30%) | 27.1초 | 같음 |
  | 영수증 2 + 레시피 1, 워커 1 | 37.4초 (먼저 온 것 12초, 마지막 37초) | 12.1초 | |
  | 영수증 2 + 레시피 1, 워커 3 | 26.8초 (셋 다 약 26초) | 25.5초 | |

  - **메모리 부족은 없었다.** 컨텍스트를 8,192로 줄이면 모델 파일을 메모리에 그대로 매핑(mmap)하고 작업 메모리는 2.4GB뿐이라, 동시 처리 수를 늘려도 약 19.5GB에서 거의 늘지 않는다. 262,144일 때는 Ollama가 21GB를 잡고 다른 모델을 올릴 때 이 모델을 내렸다.
  - **처리량은 늘지만 한 건은 느려진다.** GPU 하나를 나눠 쓰기 때문. 워커 3개면 전체 30% 빨라지는 대신 한 장이 12초 → 27초. 요청이 하나뿐일 때는 동시 처리 설정이 있어도 12초 그대로다.
  - **컨텍스트 크기 자체는 속도에 영향이 없었다** (A와 B). 효과는 메모리.
  - 남은 위험: 워커가 여럿이면 모델 비교(다른 모델) 작업이 영수증과 동시에 돌아 두 모델이 함께 올라갈 수 있다. 다른 모델의 작업은 혼자만 돌게 막는 규칙이 필요하다.
- **Ollama 하나를 여러 앱이 같이 쓸 때 (2026-11-19)**: 이 맥미니에는 같은 gemma4:26b를 쓰는 다른 앱이 있고, Ollama가 둘 떠 있었다(Homebrew 서버는 IPv6 `*:11434`, Ollama 앱은 IPv4 `127.0.0.1:11434`). 둘 다 `localhost`로 접속했지만 Node는 `::1`, Java는 `127.0.0.1`로 해석해 서로 다른 서버로 갔고, 동시에 쓰면 모델이 두 벌 올라갈 수 있었다. 하나로 합치면서 알게 된 것:
  - 요청마다 `num_ctx`가 다르면 Ollama는 모델을 다시 올린다. 그래서 앱의 `num_ctx`와 서버 기본값(`OLLAMA_CONTEXT_LENGTH`)을 **32,768로 맞췄다**. 다른 앱은 크기를 보내지 않으므로 서버 기본값을 쓴다. 실측: 다른 앱 방식의 요청이 와도 로딩 2ms(다시 올리지 않음).
  - 32,768 × 동시 3건의 작업 메모리는 3.6GB(8,192일 때 2.4GB). 모델(약 17GB)은 파일 매핑이라 별도.

- **중복 방지와 SKIP LOCKED의 역할을 나눠서 테스트했다**: 워커 8개가 작업 40개를 동시에 가져가도 중복 · 누락이 없다. 그런데 `SKIP LOCKED`를 빼도 이 테스트는 통과했다. 중복을 막는 건 "고르기 + 바꾸기"를 한 문장으로 한 덕분이고, `SKIP LOCKED`가 하는 일은 **다른 워커가 잡은 줄을 기다리지 않는 것**이다. 그래서 "앞 작업이 잠겨 있으면 3초 안에 다음 작업을 가져간다" 테스트를 따로 두었다 (`SKIP LOCKED`를 빼면 시간 초과로 실패).
- **같은 작업이 두 번 돌아도 결과는 한 벌**: 저장 단계에서 품목을 지우고 다시 넣는다. 서버가 ②와 ③ 사이에 꺼져도 다시 돌리면 된다.

### 모델 비교 기능으로 잰 결과 (2026-11-19, 참고용)

같은 가짜 영수증(재료 7줄)을 확정한 뒤 모델 비교로 다시 읽은 결과. 세 모델 모두 7줄을 다 맞혔고 처리 시간만 크게 달랐다. 깨끗한 이미지 한 장이라 정확도 차이를 가리기에는 너무 쉽다. 실제 휴대폰 사진으로 다시 잰다.

| 모델 | 정확도 | 처리 시간(로딩 제외) |
| --- | --- | --- |
| gemma4:26b | 7/7 | 14.4초 |
| gemma4:31b | 7/7 | 63.8초 |
| qwen3.8:27b | 7/7 | 107.5초 |

### 첫 측정 (2026-11-19, 참고용)

직접 만든 가짜 영수증 이미지 1장(품목 9줄 + 할인 1줄, 깨끗한 렌더링)으로 한 번씩 돌린 결과다. 실제 휴대폰 사진은 더 어렵고, 표본이 하나라 모델 선택의 근거로 쓰지 않는다. Phase 4 비교 기능에서 여러 장 · 여러 번으로 다시 잰다.

| 모델 | 처리 시간(로딩 제외) | 형식 | 품목 줄 | 메모 |
| --- | --- | --- | --- | --- |
| gemma4:26b | 16.5초, 16.7초 | 2/2 유효 | 9/9 | 같은 입력 · temperature 0인데 "삼겹살 600g"을 한 번은 1개, 한 번은 600g으로 읽음 |
| qwen3.8:27b | 96.0초 | 1/1 유효 | 8/9 | 종량제봉투 줄을 빠뜨림 (재료가 아니라 영향은 없음) |

두 모델 모두 가게 · 날짜 · 합계를 맞혔고 할인 줄은 넣지 않았다. 처음 돌렸을 때 "두부 300g × 2"와 "당근 1kg"이 단위 불일치로 막혔는데, 모델이 틀린 게 아니라 사전에서 두부 · 당근을 "개"로 세기 때문이었다. 개수로 세는 재료가 무게로 읽히면 산 개수를 쓰도록 규칙을 고쳤다.

### 추천 점수

```
score = 0.6 × 필수 재료 보유율            ("있음"만 보유. 모자람 · 없음은 부족)
      + 0.3 × (임박 재료 중 이 요리가 쓰는 비율)   (임박 = 3일 안에 유통기한이 끝남)
      − 0.1 × 부족한 필수 재료 수
제외: 가구에서 한 명이라도 싫어요한 레시피, 부족한 재료가 maxMissing(기본 2)보다 많은 레시피,
      가진 재료를 하나도 쓰지 않는 레시피
```

- 점수는 코드(`RecommendScore`, 순수 함수)로 계산해 순서를 설명하고 테스트할 수 있다. 가중치는 실제로 쓰면서 조정한다.
- **"확인 필요"(사전에 없는 재료)는 점수에서 뺀다.** 처음에는 부족으로 셌는데, 실제로 돌려 보니 김치 · 돼지고기 · 두부가 다 있어도 고춧가루 · 후추 때문에 부족이 4개가 되어 김치찌개가 추천에서 빠졌다. 있는지 모르는 것을 없다고 치지 않고 따로 보여 준다.
- 저장된 레시피가 모자라면 AI에게 **요리 이름만** 제안받는다(작업 하나, 실측 8초). 고른 요리는 보통의 "요리 이름으로 찾기"로 레시피가 된다. 세 요리의 레시피를 한 번에 만들면 수십 초씩 세 배가 걸리기 때문이다.
- 알레르기 · 기피 재료(`user_preference`)는 아직 만들지 않았다.

### 요리하기

- 필요한 양을 냉장고 묶음에서 **유통기한이 가까운 것부터** 뺀다(`CookPlanner`, 순수 함수). 미리 보기와 실제 차감이 같은 함수를 써서 보여 준 것과 다르게 빠지지 않는다.
- 양을 알 수 없는 재료(약간, 고추장 1큰술)와 사전에 없는 재료는 빼지 않고 알려 준다. 넣지 않은 재료는 사용자가 체크를 풀면 빠진다.
- 두 사람이 동시에 요리하면 묶음 `version` 충돌로 한쪽이 409를 받고, 그쪽의 요리 기록도 함께 취소된다. (테스트: 성공한 횟수 × 200g만 정확히 줄어듦)

### 모델 비교

- **정답은 사용자가 확인하고 확정한 영수증.** 같은 사진을 고른 모델들로 다시 읽어(`RECEIPT_COMPARE` 작업) 줄마다 원문 이름으로 짝을 짓고, 재료와 양(기본 단위로 바꿔서)을 맞혔는지 센다(`CompareScorer`). 영수증과 냉장고는 바꾸지 않는다.
- 공정하게 비교하려면 처음 읽은 모델도 다시 돌린다. 그사이 배운 별칭이 모든 모델에 똑같이 적용되도록.

## 7. Phase

- **Phase 1**: 가구 · 인증, 재료 사전 · 별칭 · 단위, 냉장고 묶음 CRUD, 테스트 — 완료 2026-11-18
- **Phase 2**: 영수증 업로드 → AI 작업 워커 → 확인 → 확정, 모델 선택 — 완료 2026-11-19
- **Phase 3**: 요리 이름으로 검색, 장보기 목록 — 완료 2026-11-19
- **Phase 4**: 추천 점수, 요리하기(소비 차감), 통계, 모델 비교 — 완료 2026-11-19

## 결정 기록

| 날짜       | 결정                                   | 이유                                                     |
| ---------- | -------------------------------------- | -------------------------------------------------------- |
| 2026-11-18 | Java 17 · Spring Boot 4.1               | 실무와 같은 언어 버전. 맥미니에 설치된 JDK                  |
| 2026-11-18 | PostgreSQL 하나, 그래프 DB 없음          | 이전 버전의 이중 기록 문제. 재료 관계는 관계형으로 충분       |
| 2026-11-18 | React 웹(PWA) 하나, 모바일 앱 없음       | 카메라는 브라우저로 충분. 백엔드에 집중                     |
| 2026-11-18 | 기본 모델 gemma4:26b, 모델 선택 가능     | 이전 버전에서 영수증 인식 검증. 최종 선택은 측정으로        |
| 2026-11-18 | 두 사람이 쓰는 가구(household) 단위       | 두 사람이 냉장고 하나를 함께 씀                             |
| 2026-11-18 | 한 사람은 가구 하나에만 속함 (`UNIQUE(user_id)`) | 냉장고가 둘이면 어느 쪽에 넣을지 매번 골라야 함. 필요해지면 푼다 |
| 2026-11-18 | 다른 가구 데이터는 403이 아니라 404       | 남의 묶음 id가 존재하는지조차 알려 주지 않기 위해            |
| 2026-11-18 | 세션 쿠키 + CSRF(SPA 방식), JWT 안 씀     | 같은 출처의 웹 앱 하나뿐. 로그아웃 · 만료를 서버에서 바로 처리 |
| 2026-11-18 | 재료 사전은 가구와 상관없이 공유          | 별칭이 쌓일수록 모두의 인식이 좋아짐. 기본 재료 20개를 시드로 넣음 |
| 2026-11-18 | 동시 수정은 낙관적 락 + 409              | 충돌이 드묾(두 사람). 비관적 락보다 단순하고 DB 잠금이 없음    |
| 2026-11-19 | 재료 분류(CLASSIFY)를 영수증 인식 호출에 합침 | 모델 호출 한 번으로 줄임. 모델은 일반 이름까지만, 사전 연결은 코드가 해서 결과를 테스트할 수 있게 |
| 2026-11-19 | 모델 호출은 트랜잭션 밖, 저장은 짧은 트랜잭션 | 호출이 수십 초 걸림. 그동안 DB 연결과 잠금을 잡지 않기 위해 |
| 2026-11-19 | 작업 큐는 DB 테이블 + `SKIP LOCKED`, 메시지 브로커 없음 | 작업이 하루 몇 건. 영수증 저장과 작업 등록이 한 트랜잭션에 들어가 "저장됐는데 작업이 없는" 상태가 없음 |
| 2026-11-19 | AI가 읽은 줄은 삭제 대신 "빼기"          | 지우면 인식 정확도 · 수정 비율을 셀 수 없음                    |
| 2026-11-19 | 개수로 세는 재료가 무게로 읽히면 산 개수로 | 실제 모델로 돌려 보니 두부 · 당근이 단위 불일치로 막힘           |
| 2026-11-19 | 모델 기능은 `/api/show`에서              | `/api/tags`에는 gemma4의 vision이 빠져 있어 영수증에 고를 수 없었음 |
| 2026-11-19 | 이미지는 JPEG · PNG만, 파일 앞부분으로 판단 | Ollama가 읽는 형식. 확장자 · Content-Type은 바꿔 보낼 수 있음  |
| 2026-11-19 | 화면은 React Router + TanStack Query, UI 라이브러리 없음 | 서버 상태(영수증 · 냉장고)가 대부분이라 캐시 · 폴링을 TanStack Query에 맡김. 화면 수가 적어 직접 CSS로 충분 |
| 2026-11-19 | 사진은 브라우저에서 긴 변 1600px JPEG로 줄여 올림 | 휴대폰 원본은 수 MB. 영수증 글자는 이 크기로 충분하고 업로드가 빨라짐 |
| 2026-11-19 | 인식 대기는 영수증을 2초마다 다시 조회 (WebSocket 없음) | 기다리는 화면이 하나뿐이고 길어야 2분. 연결 관리 코드가 필요 없음 |
| 2026-11-19 | 화면에서 l은 L로, 1000ml · 1000g 이상은 L · kg로 | 소문자 l이 숫자 1처럼 보임 ("2l" → "21"?) |
| 2026-11-19 | 레시피는 가구와 상관없이 함께 씀, 이름이 같으면 최신 것 | 개인 정보가 없는 일반 레시피. 한 번 만든 레시피는 AI 호출 없이 바로(실측 16초 → 0.3초) |
| 2026-11-19 | 계량 단위(큰술)는 부피 재료만 ml로 바꾸고 나머지는 있는지만 | 고추장 1큰술이 몇 g인지 지어내지 않기 위해 |
| 2026-11-19 | 같은 요리 동시 요청은 advisory lock으로 작업 하나만 | 큰 모델 호출이 수십 초라 중복 호출 비용이 큼. 테이블 잠금 없이 이름 단위로만 줄 세움 |
| 2026-11-19 | 장보기 목록은 재료 사전에 없는 것도 이름만으로 | "키친타월"처럼 재료가 아닌 것도 사야 함. 사전에 있는 이름이면 재료로 담아 영수증 자동 체크가 되게 |
| 2026-11-19 | 추천 점수에서 "확인 필요" 재료는 뺌         | 실제로 써 보니 양념(고춧가루 · 후추) 때문에 가장 그럴듯한 요리가 빠짐 |
| 2026-11-19 | AI 추천은 요리 이름만, 레시피는 고를 때 만듦 | 레시피 세 개를 한 번에 만들면 처리 시간이 세 배. 고르지 않을 레시피에 시간을 쓰지 않음 |
| 2026-11-19 | 요리하기 미리 보기와 차감은 같은 순수 함수   | 보여 준 계획과 실제 차감이 어긋나지 않게. DB 없이 테스트 |
| 2026-11-19 | 모델 비교의 정답은 확정한 영수증            | 정답 데이터를 따로 만들 필요 없이 쓰면서 쌓임 |
| 2026-11-19 | 통계는 JPA 대신 SQL(JdbcClient)            | 집계(FILTER, percentile)는 SQL이 짧고 정확함. 분모가 0이면 0%가 아니라 null("데이터 없음") |
| 2026-11-19 | 작업 우선순위: 사람이 기다리는 작업 먼저      | 모델 비교(약 3분)가 영수증을 막음. 실측 3분 30초 → 27초 |
| 2026-11-19 | 대기 순서 · 예상 시간 표시                  | "읽는 중 · 40초"만으로는 왜 기다리는지 모름 |
| 2026-11-19 | 기본 모델만 30분 유지, 서버 시작 때 미리 올림 | 첫 요청 로딩 8.5초 → 수 ms. 비교용 모델까지 오래 두면 22GB를 붙잡음 |
| 2026-11-19 | 원본 사진이 없으면 다시 시도하지 않고 바로 실패 | 다시 해도 같음. 요청 단계에서 409 `RECEIPT_IMAGE_MISSING`으로 알려 줌 |
| 2026-11-19 | 요청 컨텍스트 8,192 (`num_ctx`)             | 영수증 · 레시피는 수천 토큰이면 충분. 모델 기본 262,144는 메모리를 21GB 예약해 다른 모델을 밀어냄. 실측 속도 차이 없음 |
| 2026-11-19 | 컨텍스트 8,192 → 32,768, 서버 기본값과 같게    | 같은 Ollama · 같은 모델을 쓰는 다른 앱과 값이 다르면 번갈아 쓸 때마다 모델을 다시 올림. 32K × 3건도 작업 메모리 3.6GB |
| 2026-11-19 | 워커 수를 설정으로 (기본 1)                  | 실측: 3개면 전체 처리량 +30%, 한 건은 12초 → 27초. 기본값은 사용 방식을 보고 정함 |
