import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { api, errorMessage } from '../api/client'
import type { Lot, PantryItem, Unit } from '../api/types'
import { amount, daysLeftLabel, daysLeftTone, shortDate } from '../lib/format'

const REASONS = ['유통기한 지남', '상했어요', '남아서', '맛이 없어요']

/** 같은 종류의 단위만 고르게 (무게 · 부피 · 개수) */
function unitsFor(u: Unit): Unit[] {
  if (u === 'g' || u === 'kg') return ['g', 'kg']
  if (u === 'ml' || u === 'l') return ['ml', 'l']
  return ['개']
}

/** 구매 묶음(lot) 하나 버리기. 기본은 남은 것 전부, 일부만도 가능. 이유는 통계(버린 재료)에 남는다. */
function DiscardForm({ lot, name, onDone }: { lot: Lot; name: string; onDone: () => void }) {
  const queryClient = useQueryClient()
  const [all, setAll] = useState(true)
  const [qty, setQty] = useState('')
  const [unit, setUnit] = useState<Unit>(lot.unit)
  const [reason, setReason] = useState(lot.daysLeft != null && lot.daysLeft < 0 ? REASONS[0] : '')
  const [custom, setCustom] = useState('')

  const discard = useMutation({
    mutationFn: () =>
      api.post(`/api/pantry/lots/${lot.id}/discard`, {
        ...(all ? {} : { qty: Number(qty), unit }),
        reason: (reason === '기타' ? custom.trim() : reason) || null,
      }),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['pantry'] })
      void queryClient.invalidateQueries({ queryKey: ['stats'] })
      onDone()
    },
  })
  const partOk = all || (Number(qty) > 0 && Number.isFinite(Number(qty)))

  return (
    <form
      className="card stack discard"
      onSubmit={(e) => {
        e.preventDefault()
        discard.mutate()
      }}
    >
      <b>{name} 버리기</b>
      <div className="segmented" role="tablist">
        <button type="button" role="tab" aria-selected={all} onClick={() => setAll(true)}>
          전부 ({amount(lot.qtyRemaining, lot.unit)})
        </button>
        <button type="button" role="tab" aria-selected={!all} onClick={() => setAll(false)}>
          일부만
        </button>
      </div>
      {!all && (
        <div className="row tight">
          <input
            className="grow"
            type="number"
            inputMode="decimal"
            min="0"
            step="any"
            placeholder="버릴 양"
            value={qty}
            onChange={(e) => setQty(e.target.value)}
            aria-label="버릴 양"
          />
          <select value={unit} onChange={(e) => setUnit(e.target.value as Unit)} aria-label="단위" style={{ width: 88 }}>
            {unitsFor(lot.unit).map((u) => (
              <option key={u} value={u}>
                {u === 'l' ? 'L' : u}
              </option>
            ))}
          </select>
        </div>
      )}
      <div className="row">
        {[...REASONS, '기타'].map((r) => (
          <button
            key={r}
            type="button"
            className={'chip-button' + (reason === r ? ' on' : '')}
            aria-pressed={reason === r}
            onClick={() => setReason(reason === r ? '' : r)}
          >
            {r}
          </button>
        ))}
      </div>
      {reason === '기타' && (
        <input maxLength={200} placeholder="이유 (선택)" value={custom} onChange={(e) => setCustom(e.target.value)} />
      )}
      {discard.error && <p className="error small">{errorMessage(discard.error)}</p>}
      <div className="row tight">
        <button type="button" className="grow" onClick={onDone}>
          취소
        </button>
        <button type="submit" className="danger grow" disabled={!partOk || discard.isPending}>
          {discard.isPending ? '버리는 중…' : '버리기'}
        </button>
      </div>
    </form>
  )
}

/** 재료별 합계. 서버가 유통기한이 가까운 순으로 준다. 펼치면 구매 묶음별로 버릴 수 있다. */
export function PantryPage() {
  const pantry = useQuery({ queryKey: ['pantry'], queryFn: () => api.get<PantryItem[]>('/api/pantry') })
  const [open, setOpen] = useState<number | null>(null)
  const [discarding, setDiscarding] = useState<number | null>(null)

  return (
    <>
      <h1>냉장고</h1>
      {pantry.isPending && <p className="muted">불러오는 중…</p>}
      {pantry.error && <p className="error">{errorMessage(pantry.error)}</p>}
      {pantry.data?.length === 0 && (
        <section className="card stack center">
          <p>냉장고가 비어 있어요.</p>
          <Link to="/receipts" className="button primary">
            영수증 올리기
          </Link>
        </section>
      )}
      <ul className="list">
        {pantry.data?.map((item) => (
          <li key={item.ingredientId}>
            <button
              type="button"
              className="list-row"
              aria-expanded={open === item.ingredientId}
              onClick={() => {
                setOpen(open === item.ingredientId ? null : item.ingredientId)
                setDiscarding(null)
              }}
            >
              <span>
                <b>{item.ingredientName}</b>
                <span className="muted small"> {item.category}</span>
              </span>
              <span className="row tight">
                <span>{amount(item.totalQty, item.unit)}</span>
                <span className={'chip ' + daysLeftTone(item.daysLeft)}>{daysLeftLabel(item.daysLeft)}</span>
              </span>
            </button>
            {open === item.ingredientId && (
              <ul className="lots">
                {item.lots.map((lot) => (
                  <li key={lot.id} className="small">
                    <div className="lot-row">
                      <span className="grow">
                        {shortDate(lot.purchasedAt)} 구매 · {amount(lot.qtyRemaining, lot.unit)} 남음 ·{' '}
                        {lot.expiresAt ? shortDate(lot.expiresAt) + '까지' : '기한 없음'}
                        {lot.source === 'RECEIPT' && <span className="muted"> · 영수증</span>}
                      </span>
                      {discarding !== lot.id && (
                        <button type="button" className="ghost lot-action" onClick={() => setDiscarding(lot.id)}>
                          버리기
                        </button>
                      )}
                    </div>
                    {discarding === lot.id && (
                      <DiscardForm lot={lot} name={item.ingredientName} onDone={() => setDiscarding(null)} />
                    )}
                  </li>
                ))}
              </ul>
            )}
          </li>
        ))}
      </ul>
    </>
  )
}
