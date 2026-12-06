// 백엔드 DTO와 같은 모양. 바뀌면 함께 고친다.

export type Unit = 'g' | 'kg' | 'ml' | 'l' | '개'
export type UnitType = 'WEIGHT' | 'VOLUME' | 'COUNT'
export const UNITS: Unit[] = ['g', 'kg', 'ml', 'l', '개']

export interface Member {
  userId: number
  displayName: string
  role: 'OWNER' | 'MEMBER'
}

export interface Household {
  id: number
  name: string
  inviteCode: string
  members: Member[]
}

export interface Me {
  id: number
  email: string
  displayName: string
  household: { id: number; name: string } | null
}

export interface Ingredient {
  id: number
  name: string
  category: string
  unitType: UnitType
  baseUnit: Unit
  defaultShelfLifeDays: number | null
  aliases: string[]
}

export interface AiModel {
  id: number
  name: string
  displayName: string
  supportsVision: boolean
  enabled: boolean
  isDefault: boolean
}

export type AiTask = 'RECEIPT_PARSE' | 'RECIPE_GEN'

export interface AiSettings {
  models: Record<AiTask, AiModel | null>
}

export type ReceiptStatus = 'UPLOADED' | 'PARSING' | 'PARSED' | 'CONFIRMED' | 'FAILED'
export type JobStatus = 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED'
export type LineProblem = 'NO_INGREDIENT' | 'NO_QTY' | 'NO_UNIT' | 'UNIT_MISMATCH' | 'INVALID_EXPIRY'

export interface UploadResponse {
  receiptId: number
  jobId: number
}

export interface ReceiptSummary {
  id: number
  status: ReceiptStatus
  storeName: string | null
  purchasedAt: string | null
  createdAt: string
}

export interface Suggestion {
  isIngredient: boolean
  name: string | null
  ingredientId: number | null
  ingredientName: string | null
  qty: number | null
  unit: Unit | null
  expiresAt: string | null
}

export interface ReceiptLine {
  id: number
  lineNo: number
  rawName: string | null
  rawQty: number | null
  rawPrice: number | null
  userAdded: boolean
  suggestion: Suggestion | null
  ingredientId: number | null
  ingredientName: string | null
  qty: number | null
  unit: Unit | null
  expiresAt: string | null
  excluded: boolean
  problems: LineProblem[]
}

export interface Receipt {
  id: number
  status: ReceiptStatus
  storeName: string | null
  purchasedAt: string | null
  totalAmount: number | null
  model: string | null
  parseMs: number | null
  jobId: number | null
  jobStatus: JobStatus | null
  error: string | null
  createdAt: string
  confirmedAt: string | null
  canConfirm: boolean
  lines: ReceiptLine[]
}

export interface LinePatch {
  ingredientId?: number
  qty?: number
  unit?: Unit
  expiresAt?: string
  excluded?: boolean
}

export interface ConfirmResponse {
  receiptId: number
  lotsCreated: number
  editedLines: number
  totalLines: number
  aliasesLearned: string[]
  shoppingChecked: number
}

export interface Lot {
  id: number
  qtyRemaining: number
  unit: Unit
  purchasedAt: string
  expiresAt: string | null
  daysLeft: number | null
  source: 'RECEIPT' | 'MANUAL'
}

export interface PantryItem {
  ingredientId: number
  ingredientName: string
  category: string
  totalQty: number
  unit: Unit
  nearestExpiresAt: string | null
  daysLeft: number | null
  lots: Lot[]
}

export type Availability = 'HAVE' | 'SHORT' | 'MISSING' | 'UNKNOWN'
export type RecipeUnit = Unit | '큰술' | '작은술' | '컵' | '약간'

export interface LookupResponse {
  recipeId: number | null
  jobId: number | null
}

export interface RecipeSummary {
  id: number
  name: string
  servings: number
  cookTimeMin: number | null
  difficulty: string | null
  model: string | null
  createdAt: string
}

export interface RecipeIngredientLine {
  id: number
  name: string
  qty: number | null
  unit: RecipeUnit | null
  optional: boolean
  ingredientId: number | null
  ingredientName: string | null
  baseUnit: Unit | null
  status: Availability
  needQty: number | null
  haveQty: number | null
  shortQty: number | null
  /** 이 재료가 알레르기인 가구 구성원 (이름) */
  allergyOf: string[]
  /** 이 재료를 기피하는 가구 구성원 */
  avoidOf: string[]
}

export interface RecipeView {
  id: number
  name: string
  servings: number
  baseServings: number
  cookTimeMin: number | null
  difficulty: string | null
  model: string | null
  createdAt: string
  ingredients: RecipeIngredientLine[]
  steps: string[]
  summary: { have: number; shortage: number; missing: number; unknown: number }
  /** 알레르기 재료 요약 (재료 이름 + 그 재료가 알레르기인 사람) */
  allergyWarnings: PreferenceWarning[]
}

export interface Job {
  id: number
  type: 'RECEIPT_PARSE' | 'RECIPE_LOOKUP'
  status: JobStatus
  model: string | null
  error: string | null
  latencyMs: number | null
  result: { recipeId?: number; dishes?: SuggestedDish[] } | null
  /** 이 작업보다 먼저 처리될 작업 수 (기다리는 동안만) */
  ahead: number | null
  estimatedWaitMs: number | null
  estimatedRunMs: number | null
}

export interface ShoppingItem {
  id: number
  name: string
  ingredientId: number | null
  qty: number | null
  unit: Unit | null
  sourceRecipeId: number | null
  sourceRecipeName: string | null
  checked: boolean
  createdAt: string
}

export interface FromRecipeResponse {
  added: number
  merged: number
  skippedUnknown: string[]
  items: ShoppingItem[]
}

/** 알레르기 · 기피 요약 한 줄: 재료 이름과 그 재료를 가진 사람들 */
export interface PreferenceWarning {
  name: string
  who: string[]
}

export interface RecommendItem {
  recipeId: number
  name: string
  cookTimeMin: number | null
  difficulty: string | null
  score: number
  coverage: number
  missing: number
  missingNames: string[]
  expiringUsed: string[]
  unknownNames: string[]
  liked: boolean
  /** 기피 재료 (요리는 남기고 경고만, 점수는 깎임) */
  avoidWarnings: PreferenceWarning[]
}

export interface RecommendResponse {
  items: RecommendItem[]
  expiringSoon: { ingredientId: number; name: string; daysLeft: number }[]
  needMore: boolean
  /** 알레르기 재료가 있어 추천에서 뺀 요리 수 */
  excludedForAllergy: number
}

export interface SuggestedDish {
  name: string
  reason: string
  uses: string[]
}

export type Rating = 'LIKE' | 'DISLIKE'

export interface FeedbackView {
  mine: Rating | null
  household: { displayName: string; rating: Rating; mine: boolean }[]
}

export type CookKind = 'DEDUCT' | 'MANUAL' | 'UNKNOWN' | 'SKIPPED'

export interface CookStep {
  rowId: number
  name: string
  ingredientId: number | null
  kind: CookKind
  need: number | null
  unit: Unit | null
  shortage: number | null
  takes: { lotId: number; amount: number; expiresAt: string | null; usesUp: boolean }[]
}

export interface CookPreview {
  recipeId: number
  recipeName: string
  servings: number
  steps: CookStep[]
}

export interface CookResult {
  cookLogId: number
  ingredientsDeducted: number
  lotsUsedUp: number
  steps: CookStep[]
}

export interface HouseholdStats {
  from: string
  to: string
  pantry: {
    lotsAdded: number
    lotsUsedUp: number
    lotsDiscarded: number
    wasteRate: number | null
    discarded: { name: string; qty: number; unit: Unit; times: number }[]
  }
  receipts: { confirmed: number; aiLines: number; editedLines: number; editRate: number | null; userAddedLines: number }
  cooking: { cooks: number; top: { name: string; times: number }[] }
}

export interface ModelStats {
  model: string
  type: string
  jobs: number
  done: number
  failed: number
  invalidOutput: number
  outputValidRate: number | null
  avgLatencyMs: number | null
  p50LatencyMs: number | null
  p90LatencyMs: number | null
  receiptEditRate: number | null
}

export interface CompareResponse {
  receiptId: number
  truthLines: number
  baseline: { model: string; parseMs: number | null; truthLines: number; uneditedLines: number; accuracy: number } | null
  results: {
    jobId: number
    model: string
    status: JobStatus
    latencyMs: number | null
    outputValid: boolean | null
    error: string | null
    found: number | null
    ingredientCorrect: number | null
    qtyCorrect: number | null
    fullyCorrect: number | null
    accuracy: number | null
  }[]
}

export type HistoryKind = 'CONSUME' | 'DISCARD' | 'COOK'

/** 냉장고 '최근 기록' 한 줄. COOK은 ingredientName · qty · unit이 null (요리에서 쓴 재료는 따로 나오지 않는다). */
export interface HistoryEntry {
  kind: HistoryKind
  /** CONSUME · DISCARD는 이벤트 id, COOK은 요리 기록 id */
  id: number
  ingredientName: string | null
  qty: number | null
  unit: Unit | null
  reason: string | null
  recipeName: string | null
  userName: string
  at: string
  canceledAt: string | null
  /** 아직 취소되지 않았고 24시간 안인지 (서버가 계산) */
  cancelable: boolean
}

export interface IngredientRef {
  ingredientId: number
  name: string
}

/** 내 알레르기 · 기피 재료 */
export interface Preferences {
  allergies: IngredientRef[]
  avoids: IngredientRef[]
}

/** 가구 구성원별 알레르기 · 기피 (읽기 전용) */
export interface MemberPreferences extends Preferences {
  userId: number
  displayName: string
}
