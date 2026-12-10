import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { api, errorMessage } from '../api/client'
import { useDefaultRecipeModelLabel } from '../api/queries'
import type { FeedbackView, FromRecipeResponse, LookupResponse, Rating, RecipeIngredientLine, RecipeView } from '../api/types'
import { CookPanel } from '../components/CookPanel'
import { IngredientPicker } from '../components/IngredientPicker'
import { ModelSelect } from '../components/ModelSelect'
import { amount, AVAILABILITY_LABEL, AVAILABILITY_TONE, recipeAmount } from '../lib/format'

export function RecipePage() {
  const id = Number(useParams().id)
  const [servings, setServings] = useState<number | null>(null)
  const queryClient = useQueryClient()
  const key = ['recipe', id, servings]
  const recipe = useQuery({
    queryKey: key,
    queryFn: () => api.get<RecipeView>(`/api/recipes/${id}${servings ? '?servings=' + servings : ''}`),
    placeholderData: (prev) => prev, // 인분을 바꾸는 동안 이전 화면 유지
  })
  const [added, setAdded] = useState<FromRecipeResponse | null>(null)
  const [cooking, setCooking] = useState(false)

  const toShopping = useMutation({
    mutationFn: () => api.post<FromRecipeResponse>(`/api/shopping-items/from-recipe/${id}`, { servings: r?.servings }),
    onSuccess: (res) => {
      setAdded(res)
      void queryClient.invalidateQueries({ queryKey: ['shopping'] })
    },
  })

  if (recipe.isPending) return <p className="muted">불러오는 중…</p>
  if (recipe.error) return <p className="error">{errorMessage(recipe.error)}</p>
  const r = recipe.data
  const toBuy = r.ingredients.filter((i) => !i.optional && (i.status === 'SHORT' || i.status === 'MISSING')).length

  return (
    <>
      <Link to="/recipes" className="back">
        ← 요리
      </Link>
      <h1>{r.name}</h1>
      {/* 묶음 사이 간격은 .stack 하나로 준다(B6239). 안의 카드에 margin을 따로 주지 않는다. (검사: tests/block-spacing.test.mjs) */}
      <div className="stack">
        <p className="muted small">
          {[r.cookTimeMin && `${r.cookTimeMin}분`, r.difficulty, r.model].filter(Boolean).join(' · ')}
        </p>

        {r.allergyWarnings.length > 0 && (
          <section className="card alert-bad" role="alert">
            <p>{`알레르기 주의: ${r.allergyWarnings.map((w) => `${w.name} (${w.who.join(', ')})`).join(', ')}`}</p>
          </section>
        )}

        <section className="card summary-row">
          <div className="stepper" role="group" aria-label="인분">
            <button type="button" aria-label="1인분 줄이기" disabled={r.servings <= 1} onClick={() => setServings(r.servings - 1)}>
              −
            </button>
            <span>{r.servings}인분</span>
            <button type="button" aria-label="1인분 늘리기" disabled={r.servings >= 8} onClick={() => setServings(r.servings + 1)}>
              +
            </button>
          </div>
          <p className="small">
            <span className="ok-text">있음 {r.summary.have}</span> · <span className="warn-text">모자람 {r.summary.shortage}</span>{' '}
            · <span className="error">없음 {r.summary.missing}</span>
            {r.summary.unknown > 0 && <span className="muted"> · 확인 필요 {r.summary.unknown}</span>}
          </p>
        </section>
      </div>

      <h2>재료</h2>
      <ul className="list">
        {r.ingredients.map((line) => (
          <IngredientRow key={line.id} recipeId={r.id} servings={r.servings} line={line} queryKey={key} />
        ))}
      </ul>

      {/* 장보기 · 요리하기는 한 .stack 안에 둔다: 단추끼리, 펼친 카드와 단추 사이가 같은 간격 (B6239) */}
      <div className="stack" style={{ marginTop: 12 }}>
        {added ? (
          <section className="card stack">
            <p className="small">
              장보기 목록에 {added.added + added.merged}개를 담았어요
              {added.merged > 0 && ` (이미 있던 ${added.merged}개는 양을 더함)`}.
            </p>
            {added.skippedUnknown.length > 0 && (
              <p className="small muted">
                {added.skippedUnknown.join(', ')}은(는) 재료를 연결하면 담을 수 있어요.
              </p>
            )}
            <Link to="/shopping" className="button primary">
              장보기 목록 보기
            </Link>
          </section>
        ) : (
          <button type="button" className="primary wide" disabled={toBuy === 0 || toShopping.isPending} onClick={() => toShopping.mutate()}>
            {toBuy === 0 ? '사야 할 재료가 없어요' : `사야 할 재료 ${toBuy}개 장보기 목록에 담기`}
          </button>
        )}
        {toShopping.error && <p className="error small">{errorMessage(toShopping.error)}</p>}
        {cooking ? (
          <CookPanel recipeId={r.id} servings={r.servings} onClose={() => setCooking(false)} />
        ) : (
          <button type="button" className="wide" onClick={() => setCooking(true)}>
            이 요리 만들었어요 (냉장고에서 재료 빼기)
          </button>
        )}
      </div>

      <Feedback recipeId={r.id} />

      <h2>만드는 법</h2>
      <ol className="steps">
        {r.steps.map((s, i) => (
          <li key={i}>{s}</li>
        ))}
      </ol>

      <Regenerate dishName={r.name} />
    </>
  )
}

function IngredientRow({
  recipeId,
  servings,
  line,
  queryKey,
}: {
  recipeId: number
  servings: number
  line: RecipeIngredientLine
  queryKey: unknown[]
}) {
  const queryClient = useQueryClient()
  const [picking, setPicking] = useState(false)
  const link = useMutation({
    mutationFn: (ingredientId: number) =>
      api.post<RecipeView>(`/api/recipes/${recipeId}/ingredients/${line.id}/link?servings=${servings}`, { ingredientId }),
    onSuccess: (view) => {
      queryClient.setQueryData(queryKey, view)
      setPicking(false)
    },
  })

  const detail =
    line.status === 'SHORT' && line.shortQty != null
      ? `${amount(line.shortQty, line.baseUnit)} 모자람`
      : line.status === 'MISSING' && line.shortQty != null
        ? `${amount(line.shortQty, line.baseUnit)} 필요`
        : line.status === 'UNKNOWN'
          ? '재료 사전에 없어요'
          : ''

  return (
    <li className="ingredient-row">
      <div className="list-row static">
        <span>
          <b>{line.ingredientName ?? line.name}</b> <span className="muted small">{recipeAmount(line.qty, line.unit)}</span>
          {line.optional && <span className="muted small"> (없어도 됨)</span>}
          {detail && <span className="small block muted">{detail}</span>}
          {(line.allergyOf.length > 0 || line.avoidOf.length > 0) && (
            <span className="pref-tags">
              {line.allergyOf.length > 0 && <span className="chip bad">{`알레르기 · ${line.allergyOf.join(', ')}`}</span>}
              {line.avoidOf.length > 0 && <span className="chip warn">{`기피 · ${line.avoidOf.join(', ')}`}</span>}
            </span>
          )}
        </span>
        {line.status === 'UNKNOWN' ? (
          <button type="button" className="ghost" onClick={() => setPicking(!picking)}>
            연결
          </button>
        ) : (
          <span className={'chip ' + AVAILABILITY_TONE[line.status]}>{AVAILABILITY_LABEL[line.status]}</span>
        )}
      </div>
      {picking && (
        <div className="card">
          <IngredientPicker initialQuery={line.name} onCancel={() => setPicking(false)} onPick={(i) => link.mutate(i.id)} />
          {link.error && <p className="error small">{errorMessage(link.error)}</p>}
        </div>
      )}
    </li>
  )
}

/** 좋아요 · 싫어요. 가구에서 한 명이라도 싫어요하면 추천에서 빠진다. */
function Feedback({ recipeId }: { recipeId: number }) {
  const queryClient = useQueryClient()
  const key = ['feedback', recipeId]
  const fb = useQuery({ queryKey: key, queryFn: () => api.get<FeedbackView>(`/api/recipes/${recipeId}/feedback`) })
  const rate = useMutation({
    mutationFn: (rating: Rating | null) => api.put<FeedbackView>(`/api/recipes/${recipeId}/feedback`, { rating }),
    onSuccess: (v) => {
      queryClient.setQueryData(key, v)
      void queryClient.invalidateQueries({ queryKey: ['recommendations'] })
    },
  })
  const mine = fb.data?.mine
  const others = fb.data?.household.filter((h) => !h.mine) ?? []
  return (
    <div className="row feedback">
      <button type="button" className={mine === 'LIKE' ? 'primary' : ''} aria-pressed={mine === 'LIKE'}
        onClick={() => rate.mutate(mine === 'LIKE' ? null : 'LIKE')}>
        좋아요
      </button>
      <button type="button" className={mine === 'DISLIKE' ? 'danger' : ''} aria-pressed={mine === 'DISLIKE'}
        onClick={() => rate.mutate(mine === 'DISLIKE' ? null : 'DISLIKE')}>
        싫어요
      </button>
      {others.map((o) => (
        <span key={o.displayName} className="muted small">
          {o.displayName}: {o.rating === 'LIKE' ? '좋아요' : '싫어요'}
        </span>
      ))}
    </div>
  )
}

/** 다른 모델로 새로 만들기. 이전 레시피는 남고, 이 요리 이름으로는 새 레시피가 나온다. */
function Regenerate({ dishName }: { dishName: string }) {
  const navigate = useNavigate()
  const [modelId, setModelId] = useState<number | null>(null)
  const defaultLabel = useDefaultRecipeModelLabel()
  const regen = useMutation({
    mutationFn: () => api.post<LookupResponse>('/api/recipes/lookup', { dishName, modelId, regenerate: true }),
    onSuccess: (res) => navigate(res.recipeId ? `/recipes/${res.recipeId}` : `/recipes/making/${res.jobId}`),
  })
  return (
    <details className="excluded">
      <summary>다른 모델로 다시 만들기</summary>
      <div className="stack">
        <ModelSelect value={modelId} onChange={setModelId} needsVision={false} defaultLabel={defaultLabel} />
        {regen.error && <p className="error small">{errorMessage(regen.error)}</p>}
        <button type="button" disabled={regen.isPending} onClick={() => regen.mutate()}>
          새로 만들기
        </button>
      </div>
    </details>
  )
}
