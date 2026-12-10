import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { api, errorMessage } from '../api/client'
import { useAiSettings, useLogout, useMe, useModels } from '../api/queries'
import type { AiSettings, AiTask, Household, Ingredient, MemberPreferences, Preferences } from '../api/types'
import { IngredientPicker } from '../components/IngredientPicker'
import { ModelSelect } from '../components/ModelSelect'

const TASKS: { task: AiTask; label: string; needsVision: boolean }[] = [
  { task: 'RECEIPT_PARSE', label: '영수증 읽기', needsVision: true },
  { task: 'RECIPE_GEN', label: '레시피 만들기', needsVision: false },
]

export function SettingsPage() {
  const me = useMe()
  const household = useQuery({ queryKey: ['household'], queryFn: () => api.get<Household>('/api/households/me') })
  const logout = useLogout()
  const [copied, setCopied] = useState(false)

  // 카드 사이 간격은 .stack 하나로 준다(B6239). 카드에 margin을 따로 주지 않는다. (검사: tests/block-spacing.test.mjs)
  return (
    <>
      <h1>설정</h1>
      <div className="stack">
        <section className="card stack">
          <h2>{household.data?.name ?? '가구'}</h2>
          {household.data && (
            <>
              <p className="small">
                함께 쓰는 사람: {household.data.members.map((m) => m.displayName).join(', ')}
              </p>
              <div className="row">
                <span className="small">초대 코드</span>
                <code className="mono invite">{household.data.inviteCode}</code>
                <button
                  type="button"
                  className="ghost"
                  onClick={() =>
                    navigator.clipboard?.writeText(household.data.inviteCode).then(() => {
                      setCopied(true)
                      setTimeout(() => setCopied(false), 1500)
                    })
                  }
                >
                  {copied ? '복사됨' : '복사'}
                </button>
              </div>
            </>
          )}
        </section>

        <Link to="/settings/stats" className="list-row">
          <span>
            <b>기록</b>
            <span className="small block muted">버린 재료, 영수증 고친 비율, AI 모델 성능</span>
          </span>
          <span className="muted">›</span>
        </Link>

        <PreferencesCard />

        <AiSettingsCard />

        <section className="card stack">
          <p className="small muted">{me.data?.email}</p>
          <button type="button" onClick={() => logout.mutate()} disabled={logout.isPending}>
            로그아웃
          </button>
        </section>
      </div>
    </>
  )
}

/** 작업마다 기본으로 쓸 모델. 비워 두면 시스템 기본값. */
function AiSettingsCard() {
  const queryClient = useQueryClient()
  const models = useModels()
  const settings = useAiSettings()
  const save = useMutation({
    mutationFn: (change: Partial<Record<AiTask, number | null>>) =>
      api.put<AiSettings>('/api/households/me/ai-settings', change),
    onSuccess: (data) => queryClient.setQueryData(['aiSettings'], data),
  })
  const systemDefault = models.data?.find((m) => m.isDefault)?.displayName ?? '기본 모델'

  return (
    <section className="card stack">
      <h2>AI 모델</h2>
      <p className="muted small">이 Mac mini의 Ollama에 설치된 모델이에요. 영수증을 올릴 때 따로 고를 수도 있어요.</p>
      {TASKS.map(({ task, label, needsVision }) => (
        <label key={task}>
          {label}
          <ModelSelect
            value={settings.data?.models[task]?.id ?? null}
            onChange={(id) => save.mutate({ [task]: id })}
            needsVision={needsVision}
            defaultLabel={`기본값 (${systemDefault})`}
          />
        </label>
      ))}
      {save.error && <p className="error small">{errorMessage(save.error)}</p>}
    </section>
  )
}

type PrefKind = 'allergies' | 'avoids'

/**
 * 내 알레르기 · 기피 재료. 알레르기 재료가 든 요리는 가구 전체의 추천에서 빠지고,
 * 기피 재료는 추천에 남지만 경고와 감점이 붙는다. 함께 사는 사람의 설정은 읽기만 한다.
 */
function PreferencesCard() {
  const queryClient = useQueryClient()
  const me = useMe()
  const mine = useQuery({ queryKey: ['preferences'], queryFn: () => api.get<Preferences>('/api/me/preferences') })
  const members = useQuery({
    queryKey: ['householdPreferences'],
    queryFn: () => api.get<MemberPreferences[]>('/api/households/me/preferences'),
  })
  const [adding, setAdding] = useState<PrefKind | null>(null)
  const save = useMutation({
    mutationFn: (next: Preferences) =>
      api.put<Preferences>('/api/me/preferences', {
        allergyIds: next.allergies.map((i) => i.ingredientId),
        avoidIds: next.avoids.map((i) => i.ingredientId),
      }),
    // 저장은 목록을 통째로 바꾸므로, 다음 변경이 방금 바꾼 목록 위에서 시작하도록 캐시를 먼저 고친다.
    // 실패하면 원래 목록으로 되돌린다. (저장 중에는 버튼도 막는다)
    onMutate: async (next) => {
      await queryClient.cancelQueries({ queryKey: ['preferences'] })
      const previous = queryClient.getQueryData<Preferences>(['preferences'])
      queryClient.setQueryData(['preferences'], next)
      return { previous }
    },
    onError: (_error, _next, context) => {
      if (context?.previous) queryClient.setQueryData(['preferences'], context.previous)
    },
    onSuccess: (data) => {
      queryClient.setQueryData(['preferences'], data)
      // 추천 · 레시피 화면의 제외 · 경고가 바뀐다
      void queryClient.invalidateQueries({ queryKey: ['householdPreferences'] })
      void queryClient.invalidateQueries({ queryKey: ['recommendations'] })
      void queryClient.invalidateQueries({ queryKey: ['recipe'] })
    },
  })

  const current = mine.data
  const remove = (kind: PrefKind, ingredientId: number) => {
    if (!current || save.isPending) return
    save.mutate({ ...current, [kind]: current[kind].filter((i) => i.ingredientId !== ingredientId) })
  }
  /** 한 재료는 알레르기 · 기피 중 하나라서, 다른 쪽에 있던 재료는 옮긴다. */
  const add = (kind: PrefKind, ingredient: Ingredient) => {
    if (!current || save.isPending) return
    const ref = { ingredientId: ingredient.id, name: ingredient.name }
    const withRef = (list: Preferences['allergies']) => [...list.filter((i) => i.ingredientId !== ref.ingredientId), ref]
    const without = (list: Preferences['allergies']) => list.filter((i) => i.ingredientId !== ref.ingredientId)
    save.mutate(
      kind === 'allergies'
        ? { allergies: withRef(current.allergies), avoids: without(current.avoids) }
        : { allergies: without(current.allergies), avoids: withRef(current.avoids) },
    )
    setAdding(null)
  }
  const others = members.data?.filter((m) => m.userId !== me.data?.id) ?? []

  return (
    <section className="card stack">
      <h2>알레르기 · 기피 재료</h2>
      <p className="muted small">
        알레르기 재료가 든 요리는 함께 사는 사람의 것까지 추천에서 빠져요. 기피 재료는 추천에 남지만 경고가 붙고 순서가 밀려요.
        재료 사전의 같은 재료만 알아봐요. 마요네즈 속 계란, 새우젓 속 새우처럼 들어 있는 재료는 직접 확인해 주세요.
      </p>
      {mine.isPending && <p className="muted small">불러오는 중…</p>}
      {current && (
        <>
          <PrefGroup label="알레르기" tone="bad" items={current.allergies} busy={save.isPending} onRemove={(id) => remove('allergies', id)} onAdd={() => setAdding('allergies')} />
          <PrefGroup label="기피" tone="warn" items={current.avoids} busy={save.isPending} onRemove={(id) => remove('avoids', id)} onAdd={() => setAdding('avoids')} />
        </>
      )}
      {adding && (
        <IngredientPicker
          initialQuery=""
          onPick={(i) => add(adding, i)}
          onCancel={() => setAdding(null)}
        />
      )}
      {save.error && <p className="error small">{errorMessage(save.error)}</p>}
      {others.length > 0 && (
        <div className="stack pref-others">
          {others.map((m) => (
            <p key={m.userId} className="small">
              {m.displayName}:{' '}
              {m.allergies.length + m.avoids.length === 0
                ? '설정한 것이 없어요'
                : [
                    m.allergies.length > 0 && `알레르기 ${m.allergies.map((i) => i.name).join(', ')}`,
                    m.avoids.length > 0 && `기피 ${m.avoids.map((i) => i.name).join(', ')}`,
                  ]
                    .filter(Boolean)
                    .join(' · ')}
            </p>
          ))}
        </div>
      )}
    </section>
  )
}

function PrefGroup({
  label,
  tone,
  items,
  busy,
  onRemove,
  onAdd,
}: {
  label: string
  tone: 'bad' | 'warn'
  items: Preferences['allergies']
  /** 저장 중에는 바꾸지 못하게 막는다 */
  busy: boolean
  onRemove: (ingredientId: number) => void
  onAdd: () => void
}) {
  return (
    <div className="stack pref-group">
      <b className="small">{label}</b>
      <div className="row">
        {items.length === 0 && <span className="muted small">없음</span>}
        {items.map((i) => (
          <span key={i.ingredientId} className={'chip pref-chip ' + tone}>
            {i.name}
            <button type="button" aria-label={`${i.name} 빼기`} disabled={busy} onClick={() => onRemove(i.ingredientId)}>
              ×
            </button>
          </span>
        ))}
        <button type="button" className="ghost" disabled={busy} onClick={onAdd}>
          {label} 재료 추가
        </button>
      </div>
    </div>
  )
}
