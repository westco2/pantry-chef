import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { api, errorMessage } from '../api/client'
import type { PantryItem } from '../api/types'
import { amount, daysLeftLabel, daysLeftTone, shortDate } from '../lib/format'

/** 재료별 합계. 서버가 유통기한이 가까운 순으로 준다. */
export function PantryPage() {
  const pantry = useQuery({ queryKey: ['pantry'], queryFn: () => api.get<PantryItem[]>('/api/pantry') })
  const [open, setOpen] = useState<number | null>(null)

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
              onClick={() => setOpen(open === item.ingredientId ? null : item.ingredientId)}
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
                    {shortDate(lot.purchasedAt)} 구매 · {amount(lot.qtyRemaining, lot.unit)} 남음 · {lot.expiresAt ? shortDate(lot.expiresAt) + '까지' : '기한 없음'}
                    {lot.source === 'RECEIPT' && <span className="muted"> · 영수증</span>}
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
