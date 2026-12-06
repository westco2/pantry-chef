/**
 * 가짜 API (화면 확인 · 수정 전/후 캡처용). `npm run dev:mock`일 때만 Vite 개발 서버에 붙는다.
 *
 * 왜: 개발 서버의 /api는 실제 백엔드(실제 냉장고 · 영수증 데이터)로 간다. 화면을 자동으로 눌러 보는
 * 시험이 실제 데이터를 바꾸거나 캡처에 찍히면 안 되므로, 같은 모양의 응답을 메모리에서 돌려준다.
 * - 데이터는 서버를 켤 때마다 같은 가짜 데이터로 새로 시작한다(전/후 비교가 같은 조건).
 * - 응답 모양은 src/api/types.ts를 그대로 쓴다(타입 검사로 백엔드 DTO와 어긋남을 잡는다).
 * - 로그인은 되어 있는 상태(데모 가구)로 시작한다. 로그아웃하면 로그인 화면이 나오고, 아무 값으로나 다시 들어온다.
 * - AI 작업(영수증 읽기 · 레시피 만들기 · 추천)은 1.5초 뒤 끝난 것으로 돌려준다.
 */
import type { IncomingMessage, ServerResponse } from 'node:http'
import type { Plugin } from 'vite'
import type {
  AiModel,
  AiSettings,
  Availability,
  CookPreview,
  CookStep,
  FeedbackView,
  Household,
  HistoryEntry,
  HouseholdStats,
  Ingredient,
  IngredientRef,
  Job,
  Lot,
  Me,
  MemberPreferences,
  ModelStats,
  PantryItem,
  PreferenceWarning,
  Preferences,
  Rating,
  Receipt,
  ReceiptLine,
  RecipeIngredientLine,
  RecipeUnit,
  RecipeView,
  RecommendResponse,
  ShoppingItem,
  SuggestedDish,
  Unit,
} from '../src/api/types.ts'

const DAY = 86_400_000
const iso = (d: Date) => d.toISOString()
const dateOnly = (offsetDays: number) => iso(new Date(Date.now() + offsetDays * DAY)).slice(0, 10)
const daysLeft = (date: string | null) => (date ? Math.round((Date.parse(date) - Date.parse(dateOnly(0))) / DAY) : null)

type RecipeRow = { name: string; qty: number | null; unit: RecipeUnit | null; optional: boolean; ingredientId: number | null }
type Recipe = { id: number; name: string; servings: number; cookTimeMin: number | null; difficulty: string | null; model: string | null; createdAt: string; rows: (RecipeRow & { id: number })[]; steps: string[] }
type LotRow = Lot & { ingredientId: number }
/** 최근 기록 + 취소할 때 되돌릴 양. cancelable은 보낼 때 계산한다. */
type HistoryRow = Omit<HistoryEntry, 'cancelable'> & { restore: { lotId: number; amount: number }[] }
type PrefRow = { userId: number; ingredientId: number; kind: 'ALLERGY' | 'AVOID' }
type JobRow = Job & { doneAt: number; dishes?: SuggestedDish[] }

/** 서버를 켤 때마다 새로 만드는 가짜 데이터 */
function seed() {
  let nextId = 1000
  const id = () => nextId++
  const ingredients: Ingredient[] = [
    { id: 1, name: '우유', category: '유제품', unitType: 'VOLUME', baseUnit: 'ml', defaultShelfLifeDays: 10, aliases: ['서울우유'] },
    { id: 2, name: '계란', category: '달걀', unitType: 'COUNT', baseUnit: '개', defaultShelfLifeDays: 21, aliases: ['달걀', '특란'] },
    { id: 3, name: '두부', category: '콩 · 두부', unitType: 'WEIGHT', baseUnit: 'g', defaultShelfLifeDays: 7, aliases: ['부침두부'] },
    { id: 4, name: '대파', category: '채소', unitType: 'COUNT', baseUnit: '개', defaultShelfLifeDays: 10, aliases: ['파'] },
    { id: 5, name: '양파', category: '채소', unitType: 'COUNT', baseUnit: '개', defaultShelfLifeDays: 30, aliases: [] },
    { id: 6, name: '애호박', category: '채소', unitType: 'COUNT', baseUnit: '개', defaultShelfLifeDays: 7, aliases: ['호박'] },
    { id: 7, name: '돼지고기', category: '육류', unitType: 'WEIGHT', baseUnit: 'g', defaultShelfLifeDays: 4, aliases: ['앞다리살', '삼겹살'] },
    { id: 8, name: '김치', category: '반찬', unitType: 'WEIGHT', baseUnit: 'g', defaultShelfLifeDays: 60, aliases: ['배추김치'] },
    { id: 9, name: '된장', category: '양념', unitType: 'WEIGHT', baseUnit: 'g', defaultShelfLifeDays: 180, aliases: [] },
    { id: 10, name: '밥', category: '곡류', unitType: 'WEIGHT', baseUnit: 'g', defaultShelfLifeDays: 2, aliases: ['햇반'] },
  ]
  const lot = (ingredientId: number, qty: number, unit: Unit, boughtDaysAgo: number, expiresIn: number | null, source: Lot['source'] = 'RECEIPT'): LotRow => {
    const expiresAt = expiresIn === null ? null : dateOnly(expiresIn)
    return { id: id(), ingredientId, qtyRemaining: qty, unit, purchasedAt: dateOnly(-boughtDaysAgo), expiresAt, daysLeft: daysLeft(expiresAt), source }
  }
  const lots: LotRow[] = [
    lot(1, 900, 'ml', 3, 4),
    lot(2, 8, '개', 5, 16),
    lot(3, 300, 'g', 2, 1),
    lot(4, 2, '개', 4, 6),
    lot(5, 3, '개', 10, 20, 'MANUAL'),
    lot(6, 1, '개', 3, -1),
    lot(7, 400, 'g', 1, 2),
    lot(8, 800, 'g', 30, 30, 'MANUAL'),
    lot(9, 450, 'g', 60, 120, 'MANUAL'),
  ]
  const row = (name: string, qty: number | null, unit: RecipeUnit | null, ingredientId: number | null, optional = false) => ({ id: id(), name, qty, unit, optional, ingredientId })
  const recipes: Recipe[] = [
    {
      id: 1, name: '된장찌개', servings: 2, cookTimeMin: 25, difficulty: '쉬움', model: 'gemma4:26b', createdAt: iso(new Date(Date.now() - 6 * DAY)),
      rows: [row('된장', 40, 'g', 9), row('두부', 150, 'g', 3), row('애호박', 1, '개', 6), row('양파', 1, '개', 5), row('대파', 1, '개', 4), row('청양고추', 1, '개', null, true)],
      steps: ['물 500ml에 된장을 풀어 끓인다.', '양파 · 애호박을 넣고 5분 끓인다.', '두부와 대파를 넣고 3분 더 끓인다.'],
    },
    {
      id: 2, name: '김치볶음밥', servings: 1, cookTimeMin: 15, difficulty: '쉬움', model: 'gemma4:26b', createdAt: iso(new Date(Date.now() - 3 * DAY)),
      rows: [row('김치', 150, 'g', 8), row('밥', 210, 'g', 10), row('계란', 1, '개', 2), row('대파', 0.5, '개', 4), row('참기름', 1, '작은술', null)],
      steps: ['대파를 썰어 기름에 볶아 파기름을 낸다.', '김치를 넣고 볶다가 밥을 넣어 섞는다.', '계란 프라이를 올리고 참기름을 두른다.'],
    },
    {
      id: 3, name: '제육볶음', servings: 2, cookTimeMin: 30, difficulty: '보통', model: 'gemma4:26b', createdAt: iso(new Date(Date.now() - 1 * DAY)),
      rows: [row('돼지고기', 500, 'g', 7), row('양파', 1, '개', 5), row('대파', 1, '개', 4), row('고추장', 2, '큰술', null)],
      steps: ['돼지고기를 양념에 20분 재운다.', '센 불에 고기를 볶는다.', '양파 · 대파를 넣고 숨이 죽을 때까지 볶는다.'],
    },
  ]
  const models: AiModel[] = [
    { id: 1, name: 'gemma4:26b', displayName: 'Gemma 4 26B', supportsVision: true, enabled: true, isDefault: true },
    { id: 2, name: 'qwen3-vl:8b', displayName: 'Qwen3-VL 8B', supportsVision: true, enabled: true, isDefault: false },
  ]
  const household: Household = {
    id: 1, name: '데모 가구', inviteCode: 'DEMO-1234',
    members: [{ userId: 1, displayName: '데모', role: 'OWNER' }, { userId: 2, displayName: '짝꿍', role: 'MEMBER' }],
  }
  const me: Me = { id: 1, email: 'demo@example.com', displayName: '데모', household: { id: 1, name: '데모 가구' } }
  const shopping: ShoppingItem[] = [
    { id: id(), name: '청양고추', ingredientId: null, qty: null, unit: null, sourceRecipeId: 1, sourceRecipeName: '된장찌개', checked: false, createdAt: iso(new Date(Date.now() - DAY)) },
    { id: id(), name: '우유', ingredientId: 1, qty: 1000, unit: 'ml', sourceRecipeId: null, sourceRecipeName: null, checked: true, createdAt: iso(new Date(Date.now() - 2 * DAY)) },
  ]
  const receiptLine = (lineNo: number, rawName: string, rawQty: number, rawPrice: number, ing: Ingredient | null, qty: number | null, unit: Unit | null, expiresIn: number | null): ReceiptLine => {
    const expiresAt = expiresIn === null ? null : dateOnly(expiresIn)
    return {
      id: id(), lineNo, rawName, rawQty, rawPrice, userAdded: false,
      suggestion: { isIngredient: ing !== null, name: ing?.name ?? rawName, ingredientId: ing?.id ?? null, ingredientName: ing?.name ?? null, qty, unit, expiresAt },
      ingredientId: ing?.id ?? null, ingredientName: ing?.name ?? null, qty, unit, expiresAt, excluded: ing === null, problems: [],
    }
  }
  const receipts: Receipt[] = [
    {
      id: 1, status: 'PARSED', storeName: '동네마트', purchasedAt: dateOnly(0), totalAmount: 18400, model: 'gemma4:26b', parseMs: 41200,
      jobId: null, jobStatus: null, error: null, createdAt: iso(new Date(Date.now() - 3600_000)), confirmedAt: null, canConfirm: true,
      lines: [
        receiptLine(1, '서울우유 1L', 1, 2980, ingredients[0]!, 1000, 'ml', 10),
        receiptLine(2, '특란 10구', 1, 5480, ingredients[1]!, 10, '개', 21),
        receiptLine(3, '애호박', 1, 1990, ingredients[5]!, 1, '개', 7),
        receiptLine(4, '봉투 20L', 1, 100, null, null, null, null),
      ],
    },
    {
      id: 2, status: 'CONFIRMED', storeName: '큰마트', purchasedAt: dateOnly(-5), totalAmount: 32100, model: 'gemma4:26b', parseMs: 38800,
      jobId: null, jobStatus: null, error: null, createdAt: iso(new Date(Date.now() - 5 * DAY)), confirmedAt: iso(new Date(Date.now() - 5 * DAY)), canConfirm: false,
      lines: [receiptLine(1, '부침두부 300g', 1, 1580, ingredients[2]!, 300, 'g', 7), receiptLine(2, '양파 3입', 1, 2490, ingredients[4]!, 3, '개', 30)],
    },
  ]
  const hoursAgo = (h: number) => iso(new Date(Date.now() - h * 3600_000))
  // 최근 기록 데모: 30시간 전 버림(취소 기한 지남), 2시간 전 요리(취소하면 김치 150g · 계란 1개가 묶음에 돌아온다)
  const history: HistoryRow[] = [
    { kind: 'COOK', id: id(), ingredientName: null, qty: null, unit: null, reason: null, recipeName: '김치볶음밥', userName: '짝꿍', at: hoursAgo(2), canceledAt: null, restore: [{ lotId: lots[7]!.id, amount: 150 }, { lotId: lots[1]!.id, amount: 1 }] },
    { kind: 'DISCARD', id: id(), ingredientName: '양파', qty: 1, unit: '개', reason: '상했어요', recipeName: null, userName: '데모', at: hoursAgo(30), canceledAt: null, restore: [] },
  ]
  const feedback = new Map<number, Rating | null>([[1, 'LIKE']])
  // 알레르기 · 기피 데모: 데모(나)는 애호박 기피, 짝꿍은 돼지고기 알레르기
  const prefs: PrefRow[] = [{ userId: 1, ingredientId: 6, kind: 'AVOID' }, { userId: 2, ingredientId: 7, kind: 'ALLERGY' }]
  return { id, ingredients, lots, recipes, models, household, me, shopping, receipts, feedback, prefs, history, jobs: [] as JobRow[], aiSettings: { RECEIPT_PARSE: 1, RECIPE_GEN: 1 } as Record<keyof AiSettings['models'], number | null>, loggedIn: true }
}

type State = ReturnType<typeof seed>

/* ---------- 계산 (백엔드 규칙을 단순하게 흉내) ---------- */

function pantry(s: State): PantryItem[] {
  const by = new Map<number, LotRow[]>()
  for (const l of s.lots) if (l.qtyRemaining > 0) by.set(l.ingredientId, [...(by.get(l.ingredientId) ?? []), l])
  return [...by.entries()]
    .map(([ingredientId, lots]) => {
      const ing = s.ingredients.find((i) => i.id === ingredientId)!
      const sorted = [...lots].sort((a, b) => (a.expiresAt ?? '9999').localeCompare(b.expiresAt ?? '9999'))
      const nearest = sorted[0]!.expiresAt
      return {
        ingredientId, ingredientName: ing.name, category: ing.category,
        totalQty: lots.reduce((n, l) => n + l.qtyRemaining, 0), unit: lots[0]!.unit,
        nearestExpiresAt: nearest, daysLeft: daysLeft(nearest),
        lots: sorted.map(({ ingredientId: _drop, ...l }) => ({ ...l, daysLeft: daysLeft(l.expiresAt) })),
      }
    })
    .sort((a, b) => (a.daysLeft ?? 999) - (b.daysLeft ?? 999))
}
const have = (s: State, ingredientId: number) => s.lots.filter((l) => l.ingredientId === ingredientId).reduce((n, l) => n + l.qtyRemaining, 0)

/** 가구 구성원 중 이 재료를 알레르기 · 기피로 둔 사람 이름 (가입 순) */
const whoHas = (s: State, ingredientId: number | null, kind: PrefRow['kind']): string[] =>
  ingredientId === null ? [] : s.household.members.filter((m) => s.prefs.some((p) => p.userId === m.userId && p.ingredientId === ingredientId && p.kind === kind)).map((m) => m.displayName)
/** 같은 재료가 여러 줄이어도 하나로 합친다 (백엔드 Warning.of와 같은 규칙) */
const warnings = (lines: RecipeIngredientLine[], who: (l: RecipeIngredientLine) => string[]): PreferenceWarning[] => {
  const byIngredient = new Map<number, PreferenceWarning>()
  for (const l of lines) if (l.ingredientId !== null && who(l).length > 0 && !byIngredient.has(l.ingredientId)) byIngredient.set(l.ingredientId, { name: l.ingredientName ?? l.name, who: who(l) })
  return [...byIngredient.values()]
}
const prefRefs = (s: State, userId: number, kind: PrefRow['kind']): IngredientRef[] =>
  s.prefs.filter((p) => p.userId === userId && p.kind === kind).map((p) => ({ ingredientId: p.ingredientId, name: s.ingredients.find((i) => i.id === p.ingredientId)!.name }))
const prefsOf = (s: State, userId: number): Preferences => ({ allergies: prefRefs(s, userId, 'ALLERGY'), avoids: prefRefs(s, userId, 'AVOID') })

function recipeView(s: State, r: Recipe, servings = r.servings): RecipeView {
  const k = servings / r.servings
  const ingredients: RecipeIngredientLine[] = r.rows.map((row) => {
    const ing = row.ingredientId ? s.ingredients.find((i) => i.id === row.ingredientId) ?? null : null
    const needQty = row.qty === null ? null : Math.round(row.qty * k * 10) / 10
    const haveQty = ing ? have(s, ing.id) : null
    let status: Availability = 'UNKNOWN'
    if (ing && needQty !== null && haveQty !== null) status = haveQty >= needQty ? 'HAVE' : haveQty > 0 ? 'SHORT' : 'MISSING'
    return {
      id: row.id, name: row.name, qty: needQty, unit: row.unit, optional: row.optional, ingredientId: ing?.id ?? null, ingredientName: ing?.name ?? null,
      baseUnit: ing?.baseUnit ?? null, status, needQty: ing ? needQty : null, haveQty, shortQty: status === 'SHORT' && needQty !== null && haveQty !== null ? needQty - haveQty : null,
      allergyOf: whoHas(s, ing?.id ?? null, 'ALLERGY'), avoidOf: whoHas(s, ing?.id ?? null, 'AVOID'),
    }
  })
  const count = (st: Availability) => ingredients.filter((i) => i.status === st).length
  return {
    id: r.id, name: r.name, servings, baseServings: r.servings, cookTimeMin: r.cookTimeMin, difficulty: r.difficulty, model: r.model, createdAt: r.createdAt,
    ingredients, steps: r.steps, summary: { have: count('HAVE'), shortage: count('SHORT'), missing: count('MISSING'), unknown: count('UNKNOWN') },
    allergyWarnings: warnings(ingredients, (l) => l.allergyOf),
  }
}

function cookSteps(s: State, r: Recipe, servings: number, skip: number[]): CookStep[] {
  const view = recipeView(s, r, servings)
  return view.ingredients.map((line) => {
    if (skip.includes(line.id)) return { rowId: line.id, name: line.name, ingredientId: line.ingredientId, kind: 'SKIPPED', need: line.needQty, unit: line.baseUnit, shortage: null, takes: [] }
    if (!line.ingredientId || line.needQty === null) return { rowId: line.id, name: line.name, ingredientId: line.ingredientId, kind: 'UNKNOWN', need: null, unit: null, shortage: null, takes: [] }
    let left = line.needQty
    const takes: CookStep['takes'] = []
    for (const l of s.lots.filter((x) => x.ingredientId === line.ingredientId && x.qtyRemaining > 0).sort((a, b) => (a.expiresAt ?? '9999').localeCompare(b.expiresAt ?? '9999'))) {
      if (left <= 0) break
      const amount = Math.min(left, l.qtyRemaining)
      takes.push({ lotId: l.id, amount, expiresAt: l.expiresAt, usesUp: amount >= l.qtyRemaining })
      left -= amount
    }
    return { rowId: line.id, name: line.name, ingredientId: line.ingredientId, kind: 'DEDUCT', need: line.needQty, unit: line.baseUnit, shortage: left > 0 ? left : null, takes }
  })
}

function recommend(s: State): RecommendResponse {
  // 알레르기: 가구 누구라도 알레르기인 재료가 (없어도 되는 재료 포함) 든 요리는 뺀다. 기피는 남기고 경고 + 0.1 감점
  const views = s.recipes.map((r) => ({ r, v: recipeView(s, r) }))
  const candidates = views.filter(({ r }) => s.feedback.get(r.id) !== 'DISLIKE')
  const items = candidates
    .map(({ r, v }) => {
      const avoidWarnings = warnings(v.ingredients, (l) => l.avoidOf)
      const known = v.ingredients.filter((i) => i.status !== 'UNKNOWN' && !i.optional)
      const ok = known.filter((i) => i.status === 'HAVE')
      const expiring = known.filter((i) => i.ingredientId && (pantry(s).find((p) => p.ingredientId === i.ingredientId)?.daysLeft ?? 99) <= 3)
      const coverage = known.length ? ok.length / known.length : 0
      return {
        recipeId: r.id, name: r.name, cookTimeMin: r.cookTimeMin, difficulty: r.difficulty, score: Math.round((coverage + expiring.length * 0.1 - avoidWarnings.length * 0.1) * 100) / 100, coverage,
        missing: known.length - ok.length, missingNames: known.filter((i) => i.status !== 'HAVE').map((i) => i.name), expiringUsed: expiring.map((i) => i.name),
        unknownNames: v.ingredients.filter((i) => i.status === 'UNKNOWN').map((i) => i.name), liked: s.feedback.get(r.id) === 'LIKE', avoidWarnings,
        allergic: v.allergyWarnings.length > 0,
      }
    })
    // 백엔드와 같이: 부족 2개 이하 · 가진 재료를 하나라도 쓰는 요리만 후보, 그중 알레르기가 든 것을 빼고 그 수를 알린다
    .filter((i) => i.missing <= 2 && i.coverage > 0)
  const excludedForAllergy = items.filter((i) => i.allergic).length
  const shown = items.filter((i) => !i.allergic).sort((a, b) => b.score - a.score).map(({ allergic: _a, ...i }) => i)
  const expiringSoon = pantry(s).filter((p) => p.daysLeft !== null && p.daysLeft <= 3).map((p) => ({ ingredientId: p.ingredientId, name: p.ingredientName, daysLeft: p.daysLeft! }))
  return { items: shown, expiringSoon, needMore: shown.length < 5, excludedForAllergy }
}

function newJob(s: State, type: Job['type'], result: Job['result'], model = 'gemma4:26b'): JobRow {
  const job: JobRow = { id: s.id(), type, status: 'RUNNING', model, error: null, latencyMs: null, result: null, ahead: 0, estimatedWaitMs: 0, estimatedRunMs: 1500, doneAt: Date.now() + 1500 }
  job.result = result
  s.jobs.push(job)
  return job
}
function jobView(j: JobRow): Job {
  const { doneAt, dishes: _d, ...rest } = j
  return Date.now() >= doneAt ? { ...rest, status: 'DONE', latencyMs: 1500, ahead: null, estimatedWaitMs: null, estimatedRunMs: null } : { ...rest, result: null }
}

function newRecipe(s: State, dishName: string): Recipe {
  const r: Recipe = {
    id: s.id(), name: dishName, servings: 2, cookTimeMin: 20, difficulty: '쉬움', model: 'gemma4:26b', createdAt: iso(new Date()),
    rows: [{ id: s.id(), name: '양파', qty: 1, unit: '개', optional: false, ingredientId: 5 }, { id: s.id(), name: '계란', qty: 2, unit: '개', optional: false, ingredientId: 2 }, { id: s.id(), name: '소금', qty: null, unit: '약간', optional: false, ingredientId: null }],
    steps: ['재료를 손질한다.', '팬에 볶는다.', '간을 맞춰 낸다.'],
  }
  s.recipes.push(r)
  return r
}

function stats(): HouseholdStats {
  return {
    from: dateOnly(-30), to: dateOnly(0),
    pantry: { lotsAdded: 24, lotsUsedUp: 15, lotsDiscarded: 2, wasteRate: 2 / 24, discarded: [{ name: '애호박', qty: 1, unit: '개', times: 1 }, { name: '우유', qty: 300, unit: 'ml', times: 1 }] },
    receipts: { confirmed: 6, aiLines: 41, editedLines: 5, editRate: 5 / 41, userAddedLines: 2 },
    cooking: { cooks: 9, top: [{ name: '된장찌개', times: 4 }, { name: '김치볶음밥', times: 3 }, { name: '제육볶음', times: 2 }] },
  }
}
const modelStats: ModelStats[] = [
  { model: 'gemma4:26b', type: 'RECEIPT_PARSE', jobs: 7, done: 7, failed: 0, invalidOutput: 0, outputValidRate: 1, avgLatencyMs: 40100, p50LatencyMs: 39000, p90LatencyMs: 47000, receiptEditRate: 0.12 },
  { model: 'gemma4:26b', type: 'RECIPE_LOOKUP', jobs: 11, done: 10, failed: 1, invalidOutput: 1, outputValidRate: 10 / 11, avgLatencyMs: 22000, p50LatencyMs: 20500, p90LatencyMs: 31000, receiptEditRate: null },
]

function receiptConfirmable(r: Receipt) {
  r.canConfirm = r.status === 'PARSED' && r.lines.some((l) => !l.excluded && l.ingredientId && l.qty && l.unit)
}

/* ---------- 라우팅 ---------- */

class HttpError extends Error {
  readonly status: number
  readonly code: string
  constructor(status: number, code: string, message: string) {
    super(message)
    this.status = status
    this.code = code
  }
}
const notFound = (what: string) => new HttpError(404, 'NOT_FOUND', `${what}을(를) 찾을 수 없어요`)

type Ctx = { s: State; method: string; path: string; query: URLSearchParams; body: Record<string, unknown> }
type Handler = (c: Ctx, p: string[]) => unknown
const routes: [string, RegExp, Handler][] = []
const on = (method: string, pattern: string, h: Handler) => routes.push([method, new RegExp('^' + pattern.replace(/:\w+/g, '([^/]+)') + '$'), h])

on('GET', '/api/auth/csrf', () => undefined)
on('GET', '/api/auth/me', ({ s }) => {
  if (!s.loggedIn) throw new HttpError(401, 'UNAUTHORIZED', '로그인이 필요해요')
  return s.me
})
on('POST', '/api/auth/login', ({ s }) => ((s.loggedIn = true), s.me))
on('POST', '/api/auth/signup', (c) => c.s.me)
on('POST', '/api/auth/logout', ({ s }) => void (s.loggedIn = false))

on('GET', '/api/households/me', ({ s }) => s.household)
on('POST', '/api/households', ({ s, body }) => ((s.household.name = String(body.name ?? s.household.name)), (s.me.household = { id: 1, name: s.household.name }), s.household))
on('POST', '/api/households/join', ({ s }) => ((s.me.household = { id: 1, name: s.household.name }), s.household))
on('GET', '/api/households/me/ai-settings', ({ s }) => aiSettings(s))
on('PUT', '/api/households/me/ai-settings', ({ s, body }) => {
  for (const [task, modelId] of Object.entries(body)) if (task in s.aiSettings) s.aiSettings[task as keyof State['aiSettings']] = modelId as number | null
  return aiSettings(s)
})
const aiSettings = (s: State): AiSettings => ({
  models: { RECEIPT_PARSE: s.models.find((m) => m.id === s.aiSettings.RECEIPT_PARSE) ?? null, RECIPE_GEN: s.models.find((m) => m.id === s.aiSettings.RECIPE_GEN) ?? null },
})
on('GET', '/api/me/preferences', ({ s }) => prefsOf(s, s.me.id))
// 통째로 바꾼다. 같은 재료가 양쪽에 있거나 사전에 없는 재료면 400 (백엔드와 같은 코드)
on('PUT', '/api/me/preferences', ({ s, body }) => {
  const allergyIds = [...new Set((body.allergyIds as number[]) ?? [])]
  const avoidIds = [...new Set((body.avoidIds as number[]) ?? [])]
  if (allergyIds.some((i) => avoidIds.includes(i))) throw new HttpError(400, 'PREFERENCE_CONFLICT', '한 재료를 알레르기와 기피에 함께 넣을 수 없어요')
  if ([...allergyIds, ...avoidIds].some((i) => !s.ingredients.some((x) => x.id === i))) throw new HttpError(400, 'INGREDIENT_NOT_FOUND', '재료 사전에 없는 재료가 있어요')
  s.prefs = [...s.prefs.filter((p) => p.userId !== s.me.id), ...allergyIds.map((i) => ({ userId: s.me.id, ingredientId: i, kind: 'ALLERGY' as const })), ...avoidIds.map((i) => ({ userId: s.me.id, ingredientId: i, kind: 'AVOID' as const }))]
  return prefsOf(s, s.me.id)
})
on('GET', '/api/households/me/preferences', ({ s }): MemberPreferences[] => s.household.members.map((m) => ({ userId: m.userId, displayName: m.displayName, ...prefsOf(s, m.userId) })))
on('GET', '/api/ai/models', ({ s }) => s.models)
on('GET', '/api/ai/stats', () => ({ models: modelStats }))

on('GET', '/api/ingredients', ({ s, query }) => {
  const q = (query.get('q') ?? '').trim()
  return s.ingredients.filter((i) => !q || i.name.includes(q) || i.aliases.some((a) => a.includes(q))).slice(0, 20)
})
on('POST', '/api/ingredients', ({ s, body }) => {
  const ing: Ingredient = { id: s.id(), name: String(body.name), category: String(body.category ?? '기타'), unitType: (body.unitType as Ingredient['unitType']) ?? 'COUNT', baseUnit: (body.baseUnit as Unit) ?? '개', defaultShelfLifeDays: (body.defaultShelfLifeDays as number) ?? null, aliases: [] }
  s.ingredients.push(ing)
  return ing
})

on('GET', '/api/pantry', ({ s }) => pantry(s))
on('POST', '/api/pantry/lots/:id/(consume|discard)', ({ s, body, path }, [lotId]) => {
  const l = s.lots.find((x) => x.id === Number(lotId))
  if (!l) throw notFound('재료')
  const qty = typeof body.qty === 'number' ? body.qty : l.qtyRemaining
  const before = l.qtyRemaining
  l.qtyRemaining = Math.max(0, l.qtyRemaining - qty)
  const used = before - l.qtyRemaining
  const discard = path.endsWith('/discard')
  s.history.unshift({
    kind: discard ? 'DISCARD' : 'CONSUME', id: s.id(), ingredientName: s.ingredients.find((i) => i.id === l.ingredientId)?.name ?? null,
    qty: used, unit: l.unit, reason: discard ? ((body.reason as string | null) ?? null) : null, recipeName: null, userName: s.me.displayName,
    at: iso(new Date()), canceledAt: null, restore: [{ lotId: l.id, amount: used }],
  })
  return undefined
})

// 되돌리기: 백엔드 규칙을 단순하게 흉내 (24시간 안 · 한 번만 · 요리에서 나온 사용은 요리 단위)
const CANCEL_WINDOW = 24 * 3600_000
const undo = (s: State, kind: 'event' | 'cook', id: string | undefined): LotRow | undefined => {
  const h = s.history.find((x) => x.id === Number(id) && (kind === 'cook') === (x.kind === 'COOK'))
  if (!h) throw notFound('기록')
  if (h.canceledAt) throw new HttpError(409, 'ALREADY_CANCELED', '이미 취소한 기록이에요')
  if (Date.now() - Date.parse(h.at) > CANCEL_WINDOW) throw new HttpError(409, 'CANCEL_EXPIRED', '24시간이 지나 취소할 수 없어요')
  let last: LotRow | undefined
  for (const r of h.restore) {
    const l = s.lots.find((x) => x.id === r.lotId)
    if (l) {
      l.qtyRemaining += r.amount
      last = l
    }
  }
  h.canceledAt = iso(new Date())
  return last
}
/** 실제 응답(LotResponse)과 같은 모양. 가짜 데이터는 처음 양을 따로 두지 않아 qtyInitial은 되돌린 뒤의 양으로 둔다 */
const lotResponse = (s: State, l: LotRow) => ({
  id: l.id, ingredientId: l.ingredientId, ingredientName: s.ingredients.find((i) => i.id === l.ingredientId)?.name ?? null, qtyInitial: l.qtyRemaining,
  qtyRemaining: l.qtyRemaining, unit: l.unit, purchasedAt: l.purchasedAt, expiresAt: l.expiresAt, daysLeft: daysLeft(l.expiresAt), status: 'ACTIVE', source: l.source,
})
on('POST', '/api/pantry/events/:id/cancel', ({ s }, [id]) => {
  const lot = undo(s, 'event', id)
  return lot ? lotResponse(s, lot) : undefined
})
on('POST', '/api/cook-logs/:id/cancel', ({ s }, [id]) => void undo(s, 'cook', id))
on('GET', '/api/pantry/history', ({ s, query }): HistoryEntry[] =>
  s.history.slice(0, Math.min(Number(query.get('limit')) || 30, 100)).map(({ restore: _r, ...h }) => ({
    ...h, cancelable: !h.canceledAt && Date.now() - Date.parse(h.at) <= CANCEL_WINDOW,
  })))

on('GET', '/api/recipes', ({ s }) => [...s.recipes].reverse().map(({ rows: _r, steps: _s, ...r }) => r))
on('GET', '/api/recipes/:id', ({ s, query }, [rid]) => {
  const r = s.recipes.find((x) => x.id === Number(rid))
  if (!r) throw notFound('레시피')
  return recipeView(s, r, Number(query.get('servings')) || r.servings)
})
on('POST', '/api/recipes/lookup', ({ s, body }) => {
  const name = String(body.dishName ?? '').trim()
  const found = s.recipes.find((r) => r.name === name)
  if (found && !body.regenerate) return { recipeId: found.id, jobId: null }
  const r = newRecipe(s, name || '이름 없는 요리')
  return { recipeId: null, jobId: newJob(s, 'RECIPE_LOOKUP', { recipeId: r.id }).id }
})
on('GET', '/api/recipes/:id/feedback', ({ s }, [rid]) => feedbackView(s.feedback.get(Number(rid)) ?? null))
on('PUT', '/api/recipes/:id/feedback', ({ s, body }, [rid]) => (s.feedback.set(Number(rid), (body.rating as Rating | null) ?? null), feedbackView(s.feedback.get(Number(rid)) ?? null)))
const feedbackView = (mine: Rating | null): FeedbackView => ({ mine, household: mine ? [{ displayName: '데모', rating: mine, mine: true }] : [] })
on('POST', '/api/recipes/:id/ingredients/:row/link', ({ s, body, query }, [rid, rowId]) => {
  const r = s.recipes.find((x) => x.id === Number(rid))
  const row = r?.rows.find((x) => x.id === Number(rowId))
  if (!r || !row) throw notFound('재료 줄')
  row.ingredientId = Number(body.ingredientId)
  return recipeView(s, r, Number(query.get('servings')) || r.servings)
})
on('GET', '/api/recipes/:id/cook-preview', ({ s, query }, [rid]): CookPreview => {
  const r = s.recipes.find((x) => x.id === Number(rid))
  if (!r) throw notFound('레시피')
  const servings = Number(query.get('servings')) || r.servings
  return { recipeId: r.id, recipeName: r.name, servings, steps: cookSteps(s, r, servings, query.getAll('skip').map(Number)) }
})
on('POST', '/api/recipes/:id/cook', ({ s, body }, [rid]) => {
  const r = s.recipes.find((x) => x.id === Number(rid))
  if (!r) throw notFound('레시피')
  const steps = cookSteps(s, r, Number(body.servings) || r.servings, (body.skipRowIds as number[]) ?? [])
  let usedUp = 0
  const cookLogId = s.id()
  for (const t of steps.flatMap((st) => st.takes)) {
    const l = s.lots.find((x) => x.id === t.lotId)!
    l.qtyRemaining -= t.amount
    if (l.qtyRemaining <= 0) usedUp++
  }
  s.history.unshift({
    kind: 'COOK', id: cookLogId, ingredientName: null, qty: null, unit: null, reason: null, recipeName: r.name, userName: s.me.displayName,
    at: iso(new Date()), canceledAt: null, restore: steps.flatMap((st) => st.takes).map((t) => ({ lotId: t.lotId, amount: t.amount })),
  })
  return { cookLogId, ingredientsDeducted: steps.filter((st) => st.kind === 'DEDUCT').length, lotsUsedUp: usedUp, steps }
})

on('GET', '/api/recommendations', ({ s }) => recommend(s))
on('POST', '/api/recommendations/ai', ({ s }) => ({
  jobId: newJob(s, 'RECIPE_LOOKUP', { dishes: [
    { name: '두부조림', reason: '두부가 내일까지예요', uses: ['두부', '대파'] },
    { name: '계란찜', reason: '계란이 넉넉해요', uses: ['계란', '대파'] },
    { name: '돼지고기 김치찌개', reason: '돼지고기가 이틀 남았어요', uses: ['돼지고기', '김치', '양파'] },
  ] }).id,
}))
on('GET', '/api/jobs/:id', ({ s }, [jid]) => {
  const j = s.jobs.find((x) => x.id === Number(jid))
  if (!j) throw notFound('작업')
  return jobView(j)
})

on('GET', '/api/shopping-items', ({ s }) => s.shopping)
on('POST', '/api/shopping-items', ({ s, body }) => {
  const ing = body.ingredientId ? s.ingredients.find((i) => i.id === body.ingredientId) : undefined
  const item: ShoppingItem = { id: s.id(), name: ing?.name ?? String(body.name), ingredientId: ing?.id ?? null, qty: null, unit: null, sourceRecipeId: null, sourceRecipeName: null, checked: false, createdAt: iso(new Date()) }
  s.shopping.unshift(item)
  return item
})
on('DELETE', '/api/shopping-items/checked', ({ s }) => void (s.shopping = s.shopping.filter((i) => !i.checked)))
on('PATCH', '/api/shopping-items/:id', ({ s, body }, [sid]) => {
  const item = s.shopping.find((i) => i.id === Number(sid))
  if (!item) throw notFound('장보기 항목')
  if (typeof body.checked === 'boolean') item.checked = body.checked
  return item
})
on('DELETE', '/api/shopping-items/:id', ({ s }, [sid]) => void (s.shopping = s.shopping.filter((i) => i.id !== Number(sid))))
on('POST', '/api/shopping-items/from-recipe/:id', ({ s }, [rid]) => {
  const r = s.recipes.find((x) => x.id === Number(rid))
  if (!r) throw notFound('레시피')
  const lacking = recipeView(s, r).ingredients.filter((i) => i.status === 'MISSING' || i.status === 'SHORT')
  const items = lacking.map((i): ShoppingItem => ({ id: s.id(), name: i.name, ingredientId: i.ingredientId, qty: i.shortQty ?? i.needQty, unit: i.baseUnit, sourceRecipeId: r.id, sourceRecipeName: r.name, checked: false, createdAt: iso(new Date()) }))
  s.shopping.unshift(...items)
  return { added: items.length, merged: 0, skippedUnknown: recipeView(s, r).ingredients.filter((i) => i.status === 'UNKNOWN').map((i) => i.name), items }
})

on('GET', '/api/receipts', ({ s }) => s.receipts.map(({ id, status, storeName, purchasedAt, createdAt }) => ({ id, status, storeName, purchasedAt, createdAt })))
on('POST', '/api/receipts', ({ s }) => {
  const r: Receipt = {
    id: s.id(), status: 'PARSED', storeName: '새 영수증 마트', purchasedAt: dateOnly(0), totalAmount: 7470, model: 'gemma4:26b', parseMs: 1500, jobId: null, jobStatus: null, error: null,
    createdAt: iso(new Date()), confirmedAt: null, canConfirm: true,
    lines: [
      { id: s.id(), lineNo: 1, rawName: '대파 1단', rawQty: 1, rawPrice: 2490, userAdded: false, suggestion: { isIngredient: true, name: '대파', ingredientId: 4, ingredientName: '대파', qty: 1, unit: '개', expiresAt: dateOnly(10) }, ingredientId: 4, ingredientName: '대파', qty: 1, unit: '개', expiresAt: dateOnly(10), excluded: false, problems: [] },
      { id: s.id(), lineNo: 2, rawName: '국산콩두부', rawQty: 1, rawPrice: 1980, userAdded: false, suggestion: { isIngredient: true, name: '두부', ingredientId: 3, ingredientName: '두부', qty: null, unit: null, expiresAt: dateOnly(7) }, ingredientId: 3, ingredientName: '두부', qty: null, unit: null, expiresAt: dateOnly(7), excluded: false, problems: ['NO_QTY', 'NO_UNIT'] },
    ],
  }
  s.receipts.unshift(r)
  return { receiptId: r.id, jobId: newJob(s, 'RECEIPT_PARSE', null).id }
})
const receiptOf = (s: State, rid: string) => {
  const r = s.receipts.find((x) => x.id === Number(rid))
  if (!r) throw notFound('영수증')
  return r
}
on('GET', '/api/receipts/:id', ({ s }, [rid]) => receiptOf(s, rid!))
on('PATCH', '/api/receipts/:id', ({ s, body }, [rid]) => {
  const r = receiptOf(s, rid!)
  if (typeof body.purchasedAt === 'string') r.purchasedAt = body.purchasedAt
  return r
})
on('POST', '/api/receipts/:id/reparse', ({ s }, [rid]) => ({ receiptId: receiptOf(s, rid!).id, jobId: newJob(s, 'RECEIPT_PARSE', null).id }))
on('POST', '/api/receipts/:id/lines', ({ s, body }, [rid]) => {
  const r = receiptOf(s, rid!)
  const ing = s.ingredients.find((i) => i.id === body.ingredientId) ?? null
  r.lines.push({ id: s.id(), lineNo: r.lines.length + 1, rawName: null, rawQty: null, rawPrice: null, userAdded: true, suggestion: null, ingredientId: ing?.id ?? null, ingredientName: ing?.name ?? null, qty: (body.qty as number) ?? null, unit: (body.unit as Unit) ?? null, expiresAt: null, excluded: false, problems: [] })
  receiptConfirmable(r)
  return r
})
on('PATCH', '/api/receipts/:id/lines/:line', ({ s, body }, [rid, lid]) => {
  const r = receiptOf(s, rid!)
  const line = r.lines.find((l) => l.id === Number(lid))
  if (!line) throw notFound('영수증 줄')
  if (typeof body.ingredientId === 'number') {
    const ing = s.ingredients.find((i) => i.id === body.ingredientId)
    line.ingredientId = ing?.id ?? null
    line.ingredientName = ing?.name ?? null
  }
  if (typeof body.qty === 'number') line.qty = body.qty
  if (typeof body.unit === 'string') line.unit = body.unit as Unit
  if (typeof body.expiresAt === 'string') line.expiresAt = body.expiresAt
  if (typeof body.excluded === 'boolean') line.excluded = body.excluded
  line.problems = line.excluded ? [] : [...(line.ingredientId ? [] : ['NO_INGREDIENT' as const]), ...(line.qty ? [] : ['NO_QTY' as const]), ...(line.unit ? [] : ['NO_UNIT' as const])]
  receiptConfirmable(r)
  return r
})
on('DELETE', '/api/receipts/:id/lines/:line', ({ s }, [rid, lid]) => {
  const r = receiptOf(s, rid!)
  r.lines = r.lines.filter((l) => l.id !== Number(lid))
  receiptConfirmable(r)
  return undefined
})
on('POST', '/api/receipts/:id/confirm', ({ s }, [rid]) => {
  const r = receiptOf(s, rid!)
  if (!r.canConfirm) throw new HttpError(409, 'NOT_CONFIRMABLE', '확정할 수 있는 줄이 없어요')
  const ok = r.lines.filter((l) => !l.excluded && l.ingredientId && l.qty && l.unit)
  for (const l of ok) s.lots.push({ id: s.id(), ingredientId: l.ingredientId!, qtyRemaining: l.qty!, unit: l.unit!, purchasedAt: r.purchasedAt ?? dateOnly(0), expiresAt: l.expiresAt, daysLeft: daysLeft(l.expiresAt), source: 'RECEIPT' })
  r.status = 'CONFIRMED'
  r.confirmedAt = iso(new Date())
  r.canConfirm = false
  return { receiptId: r.id, lotsCreated: ok.length, editedLines: 0, totalLines: r.lines.length, aliasesLearned: [], shoppingChecked: 0 }
})
on('GET', '/api/receipts/:id/compare', ({ s }, [rid]) => ({ receiptId: receiptOf(s, rid!).id, truthLines: 0, baseline: null, results: [] }))
on('POST', '/api/receipts/:id/compare', () => undefined)

on('GET', '/api/stats', () => stats())

/* ---------- Vite 플러그인 ---------- */

function readBody(req: IncomingMessage): Promise<Record<string, unknown>> {
  return new Promise((ok) => {
    let raw = ''
    req.on('data', (c: Buffer) => (raw += c.toString('utf8')))
    req.on('end', () => {
      if (!(req.headers['content-type'] ?? '').includes('application/json')) return ok({}) // 업로드(multipart)는 내용을 보지 않는다
      try {
        ok(raw ? (JSON.parse(raw) as Record<string, unknown>) : {})
      } catch {
        ok({})
      }
    })
  })
}

function send(res: ServerResponse, status: number, data: unknown) {
  if (data === undefined) {
    res.statusCode = status === 200 ? 204 : status
    res.end()
    return
  }
  res.statusCode = status
  res.setHeader('content-type', status >= 400 ? 'application/problem+json' : 'application/json')
  res.end(JSON.stringify(data))
}

export function mockApi(): Plugin {
  const s = seed()
  return {
    name: 'pantry-mock-api',
    configureServer(server) {
      server.middlewares.use(async (req, res, next) => {
        const url = new URL(req.url ?? '/', 'http://mock')
        if (!url.pathname.startsWith('/api/')) return next()
        res.setHeader('set-cookie', 'XSRF-TOKEN=mock; Path=/')
        const method = req.method ?? 'GET'
        const route = routes.find(([m, re]) => m === method && re.test(url.pathname))
        if (!route) return send(res, 404, { code: 'MOCK_MISSING', detail: `가짜 API에 없는 주소예요: ${method} ${url.pathname} (frontend/mock/api.ts에 추가)` })
        try {
          const params = url.pathname.match(route[1])!.slice(1)
          const body = method === 'GET' ? {} : await readBody(req)
          send(res, 200, await route[2]({ s, method, path: url.pathname, query: url.searchParams, body }, params))
        } catch (e) {
          if (e instanceof HttpError) return send(res, e.status, { code: e.code, detail: e.message })
          send(res, 500, { code: 'MOCK_ERROR', detail: e instanceof Error ? e.message : String(e) })
        }
      })
      server.config.logger.info('  가짜 API 켜짐: /api는 메모리의 데모 데이터로 응답해요 (실제 백엔드에 닿지 않음)')
    },
  }
}
