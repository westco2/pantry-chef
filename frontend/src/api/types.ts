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
}

export interface Job {
  id: number
  type: 'RECEIPT_PARSE' | 'RECIPE_LOOKUP'
  status: JobStatus
  model: string | null
  error: string | null
  latencyMs: number | null
  result: { recipeId?: number } | null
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
