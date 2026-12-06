import type { Availability, LineProblem, ReceiptStatus, RecipeUnit, Unit } from '../api/types'

export function won(n: number | null | undefined): string {
  return n == null ? '' : n.toLocaleString('ko-KR') + '원'
}

/** 123.000 → 123, 0.5 → 0.5 */
export function qty(n: number | null | undefined): string {
  return n == null ? '' : String(Number(n))
}

/**
 * 화면에 보이는 양. 소문자 l은 숫자 1과 헷갈려 L로 쓰고, 1000 이상은 큰 단위로 (2000ml → 2L, 1500g → 1.5kg).
 */
export function amount(n: number | null | undefined, unit: Unit | null | undefined): string {
  if (n == null) return ''
  const v = Number(n)
  if (unit === 'ml' && v >= 1000) return `${+(v / 1000).toFixed(2)}L`
  if (unit === 'g' && v >= 1000) return `${+(v / 1000).toFixed(2)}kg`
  return `${qty(v)}${unit === 'l' ? 'L' : (unit ?? '')}`
}

export function shortDate(iso: string | null | undefined): string {
  if (!iso) return ''
  const d = new Date(iso.length === 10 ? iso + 'T00:00:00' : iso)
  return `${d.getMonth() + 1}/${d.getDate()}`
}

export function daysLeftLabel(days: number | null): string {
  if (days == null) return '기한 없음'
  if (days < 0) return `${-days}일 지남`
  if (days === 0) return '오늘까지'
  return `D-${days}`
}

export function daysLeftTone(days: number | null): 'bad' | 'warn' | 'ok' | 'muted' {
  if (days == null) return 'muted'
  if (days < 0) return 'bad'
  if (days <= 3) return 'warn'
  return 'ok'
}

export const STATUS_LABEL: Record<ReceiptStatus, string> = {
  UPLOADED: '읽기 대기',
  PARSING: '읽는 중',
  PARSED: '확인 필요',
  CONFIRMED: '냉장고에 넣음',
  FAILED: '읽기 실패',
}

export const PROBLEM_LABEL: Record<LineProblem, string> = {
  NO_INGREDIENT: '재료를 골라 주세요',
  NO_QTY: '수량을 입력해 주세요',
  NO_UNIT: '단위를 골라 주세요',
  UNIT_MISMATCH: '이 재료에 맞지 않는 단위예요',
  INVALID_EXPIRY: '유통기한이 구매일보다 빨라요',
}

export const CATEGORIES = ['채소', '과일', '육류', '해산물', '유제품', '가공식품', '곡물', '조미료', '기타']

export const UNIT_TYPE_LABEL = { WEIGHT: '무게 (g)', VOLUME: '부피 (ml)', COUNT: '개수 (개)' } as const

/** 레시피 양: "약간", "1큰술", "300g" */
export function recipeAmount(n: number | null, unit: RecipeUnit | null): string {
  if (unit === '약간') return '약간'
  if (n == null) return ''
  if (unit === '큰술' || unit === '작은술' || unit === '컵') return `${qty(n)}${unit}`
  return amount(n, unit)
}

export const AVAILABILITY_LABEL: Record<Availability, string> = {
  HAVE: '있음',
  SHORT: '모자람',
  MISSING: '없음',
  UNKNOWN: '확인 필요',
}

export const AVAILABILITY_TONE: Record<Availability, 'ok' | 'warn' | 'bad' | 'muted'> = {
  HAVE: 'ok',
  SHORT: 'warn',
  MISSING: 'bad',
  UNKNOWN: 'muted',
}

/** 0.667 → "67%". 데이터가 없으면(null) "-" */
export function percent(r: number | null | undefined): string {
  return r == null ? '-' : `${Math.round(r * 100)}%`
}

export function seconds(ms: number | null | undefined): string {
  return ms == null ? '-' : `${(ms / 1000).toFixed(1)}초`
}

/** 기록 시각: "12/6 14:05" */
export function dateTime(iso: string | null | undefined): string {
  if (!iso) return ''
  const d = new Date(iso)
  return `${shortDate(iso)} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
}
