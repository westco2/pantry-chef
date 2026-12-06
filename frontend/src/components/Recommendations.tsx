import { useMutation, useQuery } from '@tanstack/react-query'
import { Link, useNavigate } from 'react-router'
import { api, errorMessage } from '../api/client'
import type { RecommendResponse } from '../api/types'
import { percent } from '../lib/format'

/** "오늘 뭐 먹지": 저장된 레시피를 냉장고 기준 점수 순으로. 모자라면 AI에게 요리 이름을 제안받는다. */
export function Recommendations() {
  const navigate = useNavigate()
  const rec = useQuery({
    queryKey: ['recommendations'],
    queryFn: () => api.get<RecommendResponse>('/api/recommendations'),
  })
  const ai = useMutation({
    mutationFn: () => api.post<{ jobId: number }>('/api/recommendations/ai', {}),
    onSuccess: (res) => navigate('/recipes/suggest/' + res.jobId),
  })

  if (rec.isPending) return null
  if (rec.error) return <p className="error small">{errorMessage(rec.error)}</p>
  const { items, expiringSoon, needMore, excludedForAllergy } = rec.data

  return (
    <section className="stack">
      <h2>오늘 뭐 먹지</h2>
      {expiringSoon.length > 0 && (
        <p className="small">
          곧 끝나는 재료:{' '}
          {expiringSoon.map((e) => (
            <span key={e.ingredientId} className="chip warn" style={{ marginRight: 4 }}>
              {e.name} {e.daysLeft < 0 ? '지남' : `D-${e.daysLeft}`}
            </span>
          ))}
        </p>
      )}
      {excludedForAllergy > 0 && <p className="small muted">알레르기 재료가 있어 뺀 요리 {excludedForAllergy}개</p>}
      {items.length === 0 && <p className="muted small">가진 재료로 만들 수 있는 저장된 레시피가 아직 없어요.</p>}
      <ul className="list">
        {items.map((i) => (
          <li key={i.recipeId}>
            <Link to={`/recipes/${i.recipeId}`} className="list-row rec">
              <span>
                <b>{i.name}</b>
                {i.liked && <span className="small ok-text"> ♥</span>}
                <span className="small block muted">
                  재료 {percent(i.coverage)} 있음
                  {i.missingNames.length > 0 && ` · 살 것: ${i.missingNames.join(', ')}`}
                </span>
                {i.unknownNames.length > 0 && (
                  <span className="small block muted">확인 필요: {i.unknownNames.join(', ')}</span>
                )}
                {i.avoidWarnings.length > 0 && (
                  <span className="small block warn-text">
                    {`기피: ${i.avoidWarnings.map((w) => `${w.name} (${w.who.join(', ')})`).join(', ')}`}
                  </span>
                )}
                {i.expiringUsed.length > 0 && (
                  <span className="small block warn-text">{i.expiringUsed.join(', ')} 먼저 쓰기 좋아요</span>
                )}
              </span>
              <span className="muted small">{i.cookTimeMin ? `${i.cookTimeMin}분` : ''}</span>
            </Link>
          </li>
        ))}
      </ul>
      {(needMore || items.length < 5) && (
        <button type="button" disabled={ai.isPending} onClick={() => ai.mutate()}>
          {ai.isPending ? '요청 중…' : 'AI에게 냉장고 재료로 만들 요리 물어보기'}
        </button>
      )}
      {ai.error && <p className="error small">{errorMessage(ai.error)}</p>}
    </section>
  )
}
