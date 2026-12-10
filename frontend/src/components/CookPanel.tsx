import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { api, errorMessage } from '../api/client'
import type { CookPreview, CookResult, CookStep } from '../api/types'
import { amount, shortDate } from '../lib/format'

/**
 * 요리하기: 어느 묶음에서 얼마를 뺄지 먼저 보여 주고, 확인하면 뺀다. 넣지 않은 재료는 체크를 풀면 빠진다.
 * 미리 보기와 실제 차감은 서버에서 같은 계산을 쓴다.
 */
export function CookPanel({ recipeId, servings, onClose }: { recipeId: number; servings: number; onClose: () => void }) {
  const queryClient = useQueryClient()
  const [skip, setSkip] = useState<number[]>([])
  const preview = useQuery({
    queryKey: ['cook-preview', recipeId, servings, skip],
    queryFn: () =>
      api.get<CookPreview>(`/api/recipes/${recipeId}/cook-preview?servings=${servings}${skip.map((s) => '&skip=' + s).join('')}`),
    placeholderData: (prev) => prev,
  })
  const cook = useMutation({
    mutationFn: () => api.post<CookResult>(`/api/recipes/${recipeId}/cook`, { servings, skipRowIds: skip }),
    onSuccess: () => {
      for (const key of ['pantry', 'recipe', 'recommendations', 'history', 'stats']) void queryClient.invalidateQueries({ queryKey: [key] })
    },
  })

  if (cook.data) {
    return (
      <section className="card stack">
        <p>
          <b>{cook.data.ingredientsDeducted}가지 재료</b>를 냉장고에서 뺐어요
          {cook.data.lotsUsedUp > 0 && ` (다 쓴 묶음 ${cook.data.lotsUsedUp}개)`}. 맛있게 드세요!
        </p>
        <button type="button" onClick={onClose}>
          닫기
        </button>
      </section>
    )
  }
  return (
    <section className="card stack">
      <h2>요리하기 · {servings}인분</h2>
      <p className="muted small">냉장고에서 유통기한이 가까운 것부터 빼요. 넣지 않은 재료는 체크를 풀어 주세요.</p>
      {preview.error && <p className="error small">{errorMessage(preview.error)}</p>}
      <ul className="cook-steps">
        {preview.data?.steps.map((s) => (
          <li key={s.rowId}>
            <label className="check">
              <input
                type="checkbox"
                checked={s.kind !== 'SKIPPED'}
                disabled={s.kind === 'UNKNOWN' || s.kind === 'MANUAL'}
                onChange={(e) => setSkip(e.target.checked ? skip.filter((id) => id !== s.rowId) : [...skip, s.rowId])}
              />
              <span>
                <b>{s.name}</b> {s.need != null && <span className="muted small">{amount(s.need, s.unit)}</span>}
                <span className="small block muted">{describe(s)}</span>
              </span>
            </label>
          </li>
        ))}
      </ul>
      {cook.error && <p className="error small">{errorMessage(cook.error)}</p>}
      <div className="row">
        <button type="button" className="primary grow" disabled={!preview.data || cook.isPending} onClick={() => cook.mutate()}>
          만들었어요 · 재료 빼기
        </button>
        <button type="button" className="ghost" onClick={onClose}>
          취소
        </button>
      </div>
    </section>
  )
}

function describe(s: CookStep): string {
  switch (s.kind) {
    case 'SKIPPED':
      return '이번에는 넣지 않음'
    case 'UNKNOWN':
      return '재료 사전에 없어 빼지 않아요'
    case 'MANUAL':
      return '양을 알 수 없어 빼지 않아요'
    case 'DEDUCT': {
      const takes = s.takes.map(
        (t) => `${t.expiresAt ? shortDate(t.expiresAt) + '까지' : '기한 없는'} 묶음에서 ${amount(t.amount, s.unit)}${t.usesUp ? '(다 씀)' : ''}`,
      )
      const short = s.shortage && s.shortage > 0 ? `${amount(s.shortage, s.unit)} 모자람` : ''
      return [takes.join(', '), short].filter(Boolean).join(' · ') || '냉장고에 없음'
    }
  }
}
