import { useMutation, useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { api, errorMessage } from '../api/client'
import type { Ingredient, UnitType } from '../api/types'
import { CATEGORIES, UNIT_TYPE_LABEL } from '../lib/format'

interface Props {
  /** 처음 검색어 (AI가 붙인 이름) */
  initialQuery: string
  onPick: (ingredient: Ingredient) => void
  onCancel: () => void
}

/** 재료 사전 검색(별칭 포함). 없으면 그 자리에서 새 재료로 등록한다. */
export function IngredientPicker({ initialQuery, onPick, onCancel }: Props) {
  const [q, setQ] = useState(initialQuery)
  const [debounced, setDebounced] = useState(initialQuery)
  const [creating, setCreating] = useState(false)

  useEffect(() => {
    const t = setTimeout(() => setDebounced(q.trim()), 200)
    return () => clearTimeout(t)
  }, [q])

  const results = useQuery({
    queryKey: ['ingredients', debounced],
    queryFn: () => api.get<Ingredient[]>('/api/ingredients?q=' + encodeURIComponent(debounced)),
    enabled: debounced.length > 0,
  })

  return (
    <div className="picker">
      <div className="row">
        <input
          autoFocus
          value={q}
          onChange={(e) => setQ(e.target.value)}
          placeholder="재료 이름 (예: 대파, 달걀)"
          aria-label="재료 검색"
        />
        <button type="button" className="ghost" onClick={onCancel}>
          닫기
        </button>
      </div>
      {results.data && results.data.length > 0 && (
        <ul className="picker-list">
          {results.data.map((i) => (
            <li key={i.id}>
              <button type="button" onClick={() => onPick(i)}>
                <b>{i.name}</b>
                <span className="muted small">
                  {i.category} · {i.baseUnit}
                  {i.aliases.length > 0 && ` · ${i.aliases.join(', ')}`}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
      {debounced && results.data?.length === 0 && <p className="muted small">사전에 없는 재료예요.</p>}
      {debounced &&
        (creating ? (
          <NewIngredientForm name={debounced} onCreated={onPick} onCancel={() => setCreating(false)} />
        ) : (
          <button type="button" className="link" onClick={() => setCreating(true)}>
            ‘{debounced}’ 새 재료로 등록
          </button>
        ))}
    </div>
  )
}

function NewIngredientForm({
  name,
  onCreated,
  onCancel,
}: {
  name: string
  onCreated: (i: Ingredient) => void
  onCancel: () => void
}) {
  const [category, setCategory] = useState('채소')
  const [unitType, setUnitType] = useState<UnitType>('COUNT')
  const [shelfLife, setShelfLife] = useState('')
  const create = useMutation({
    mutationFn: () =>
      api.post<Ingredient>('/api/ingredients', {
        name,
        category,
        unitType,
        defaultShelfLifeDays: shelfLife ? Number(shelfLife) : null,
      }),
    onSuccess: onCreated,
  })

  return (
    <form
      className="new-ingredient"
      onSubmit={(e) => {
        e.preventDefault()
        create.mutate()
      }}
    >
      <p className="small">
        <b>{name}</b> 등록
      </p>
      <div className="grid2">
        <label>
          분류
          <select value={category} onChange={(e) => setCategory(e.target.value)}>
            {CATEGORIES.map((c) => (
              <option key={c}>{c}</option>
            ))}
          </select>
        </label>
        <label>
          세는 방법
          <select value={unitType} onChange={(e) => setUnitType(e.target.value as UnitType)}>
            {(Object.keys(UNIT_TYPE_LABEL) as UnitType[]).map((t) => (
              <option key={t} value={t}>
                {UNIT_TYPE_LABEL[t]}
              </option>
            ))}
          </select>
        </label>
        <label>
          보통 며칠 가나요
          <input
            type="number"
            min={1}
            inputMode="numeric"
            value={shelfLife}
            onChange={(e) => setShelfLife(e.target.value)}
            placeholder="모르면 비움"
          />
        </label>
      </div>
      {create.error && <p className="error small">{errorMessage(create.error)}</p>}
      <div className="row">
        <button type="submit" disabled={create.isPending}>
          등록하고 고르기
        </button>
        <button type="button" className="ghost" onClick={onCancel}>
          취소
        </button>
      </div>
    </form>
  )
}
