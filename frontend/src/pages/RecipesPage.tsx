import { useMutation, useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { api, errorMessage } from '../api/client'
import { useDefaultRecipeModelLabel } from '../api/queries'
import type { LookupResponse, RecipeSummary } from '../api/types'
import { ModelSelect } from '../components/ModelSelect'
import { Recommendations } from '../components/Recommendations'

/** 요리 이름으로 찾기. 저장된 레시피가 있으면 바로, 없으면 AI가 만든다. */
export function RecipesPage() {
  const navigate = useNavigate()
  const [dish, setDish] = useState('')
  const [modelId, setModelId] = useState<number | null>(null)
  const defaultLabel = useDefaultRecipeModelLabel()
  const recipes = useQuery({ queryKey: ['recipes'], queryFn: () => api.get<RecipeSummary[]>('/api/recipes') })

  const lookup = useMutation({
    mutationFn: () => api.post<LookupResponse>('/api/recipes/lookup', { dishName: dish, modelId }),
    onSuccess: (res) => navigate(res.recipeId ? `/recipes/${res.recipeId}` : `/recipes/making/${res.jobId}`),
  })

  return (
    <>
      <h1>요리</h1>
      <form
        className="card stack"
        onSubmit={(e) => {
          e.preventDefault()
          if (dish.trim()) lookup.mutate()
        }}
      >
        <label>
          무엇을 만들까요?
          <input
            value={dish}
            onChange={(e) => setDish(e.target.value)}
            placeholder="예: 김치찌개, 제육볶음"
            maxLength={50}
            enterKeyHint="search"
          />
        </label>
        <p className="muted small">레시피와 함께 냉장고에 있는 재료, 사야 할 재료를 알려 드려요.</p>
        <details className="model-choice">
          <summary className="small muted">레시피를 만들 모델</summary>
          <ModelSelect value={modelId} onChange={setModelId} needsVision={false} defaultLabel={defaultLabel} />
        </details>
        {lookup.error && <p className="error">{errorMessage(lookup.error)}</p>}
        <button type="submit" className="primary" disabled={!dish.trim() || lookup.isPending}>
          레시피 찾기
        </button>
      </form>

      <Recommendations />

      <h2>찾아본 요리</h2>
      {recipes.isPending && <p className="muted">불러오는 중…</p>}
      {recipes.data?.length === 0 && <p className="muted">아직 찾아본 요리가 없어요.</p>}
      <ul className="list">
        {recipes.data?.map((r) => (
          <li key={r.id}>
            <Link to={`/recipes/${r.id}`} className="list-row">
              <b>{r.name}</b>
              <span className="muted small">
                {[r.cookTimeMin && `${r.cookTimeMin}분`, r.difficulty].filter(Boolean).join(' · ')}
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </>
  )
}
