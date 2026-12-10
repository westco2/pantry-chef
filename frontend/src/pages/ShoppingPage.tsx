import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { api, errorMessage } from '../api/client'
import type { Ingredient, ShoppingItem } from '../api/types'
import { amount } from '../lib/format'

/** 장보기 목록. 레시피에서 담거나 직접 추가. 영수증을 확정하면 산 재료는 자동으로 체크된다. */
export function ShoppingPage() {
  const queryClient = useQueryClient()
  const key = ['shopping']
  const list = useQuery({ queryKey: key, queryFn: () => api.get<ShoppingItem[]>('/api/shopping-items') })
  const refresh = () => queryClient.invalidateQueries({ queryKey: key })

  const toggle = useMutation({
    mutationFn: (item: ShoppingItem) => api.patch<ShoppingItem>(`/api/shopping-items/${item.id}`, { checked: !item.checked }),
    onSuccess: refresh,
  })
  const remove = useMutation({ mutationFn: (id: number) => api.del(`/api/shopping-items/${id}`), onSuccess: refresh })
  const clear = useMutation({ mutationFn: () => api.del('/api/shopping-items/checked'), onSuccess: refresh })

  const items = list.data ?? []
  const toBuy = items.filter((i) => !i.checked)
  const bought = items.filter((i) => i.checked)

  return (
    <>
      <h1>장보기</h1>
      <AddItem onAdded={refresh} />
      {/* 안내 · 오류 글과 살 것 목록은 .stack 간격(12px)으로 떨어진다. 빈 목록은 그리지 않아 빈 자리가 남지 않는다 (B6871) */}
      <div className="stack">
        {list.isPending && <p className="muted">불러오는 중…</p>}
        {list.error && <p className="error">{errorMessage(list.error)}</p>}
        {(toggle.error || remove.error) && <p className="error small">{errorMessage(toggle.error ?? remove.error)}</p>}
        {list.data && items.length === 0 && (
          <p className="muted">
            목록이 비어 있어요. <Link to="/recipes">요리</Link>에서 레시피를 찾으면 부족한 재료를 담을 수 있어요.
          </p>
        )}
        {toBuy.length > 0 && (
          <ul className="list">
            {toBuy.map((i) => (
              <Row key={i.id} item={i} onToggle={() => toggle.mutate(i)} onDelete={() => remove.mutate(i.id)} />
            ))}
          </ul>
        )}
      </div>

      {bought.length > 0 && (
        <>
          <div className="row between">
            <h2>산 것 {bought.length}</h2>
            <button type="button" className="ghost" disabled={clear.isPending} onClick={() => clear.mutate()}>
              지우기
            </button>
          </div>
          <ul className="list">
            {bought.map((i) => (
              <Row key={i.id} item={i} onToggle={() => toggle.mutate(i)} onDelete={() => remove.mutate(i.id)} />
            ))}
          </ul>
        </>
      )}
    </>
  )
}

function Row({ item, onToggle, onDelete }: { item: ShoppingItem; onToggle: () => void; onDelete: () => void }) {
  return (
    <li className={'list-row static shop' + (item.checked ? ' done' : '')}>
      <label className="check">
        <input type="checkbox" checked={item.checked} onChange={onToggle} />
        <span>
          <b>{item.name}</b> {item.qty != null && <span className="muted small">{amount(item.qty, item.unit)}</span>}
          {item.sourceRecipeName && <span className="small block muted">{item.sourceRecipeName}</span>}
        </span>
      </label>
      <button type="button" className="ghost" aria-label={`${item.name} 삭제`} onClick={onDelete}>
        ×
      </button>
    </li>
  )
}

/** 이름만 입력해도 된다. 재료 사전에 같은 이름(별칭 포함)이 있으면 그 재료로 담아 영수증 자동 체크가 동작한다. */
function AddItem({ onAdded }: { onAdded: () => void }) {
  const [name, setName] = useState('')
  const add = useMutation({
    mutationFn: async () => {
      const q = name.trim()
      const found = await api.get<Ingredient[]>('/api/ingredients?q=' + encodeURIComponent(q))
      const norm = (s: string) => s.replace(/\s/g, '').toLowerCase()
      const exact = found.find((i) => norm(i.name) === norm(q) || i.aliases.includes(norm(q)))
      return api.post<ShoppingItem>('/api/shopping-items', exact ? { ingredientId: exact.id } : { name: q })
    },
    onSuccess: () => {
      setName('')
      onAdded()
    },
  })
  return (
    <form
      className="stack add-row"
      onSubmit={(e) => {
        e.preventDefault()
        if (name.trim()) add.mutate()
      }}
    >
      <div className="row tight">
        <input value={name} onChange={(e) => setName(e.target.value)} placeholder="살 것 추가 (예: 우유)" maxLength={80} aria-label="살 것" />
        <button type="submit" className="primary" disabled={!name.trim() || add.isPending}>
          추가
        </button>
      </div>
      {add.error && <p className="error small">{errorMessage(add.error)}</p>}
    </form>
  )
}
