import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { api, errorMessage } from '../api/client'
import type { ConfirmResponse, Ingredient, LinePatch, Receipt, ReceiptLine, UploadResponse, Unit } from '../api/types'
import { UNITS } from '../api/types'
import { ComparePanel } from '../components/ComparePanel'
import { IngredientPicker } from '../components/IngredientPicker'
import { ModelSelect } from '../components/ModelSelect'
import { amount, PROBLEM_LABEL, qty, STATUS_LABEL, won } from '../lib/format'
import { useDefaultReceiptModelLabel } from '../api/queries'

const WAITING = ['UPLOADED', 'PARSING']

/** 영수증 한 장: 읽는 중 → (실패면 다시 읽기) → 확인 · 수정 → 냉장고에 넣기. */
export function ReceiptPage() {
  const id = Number(useParams().id)
  const queryClient = useQueryClient()
  const key = ['receipt', id]
  const receipt = useQuery({
    queryKey: key,
    queryFn: () => api.get<Receipt>('/api/receipts/' + id),
    // 워커가 읽는 동안 2초마다 확인
    refetchInterval: (q) => (q.state.data && WAITING.includes(q.state.data.status) ? 2000 : false),
  })
  const [confirmed, setConfirmed] = useState<ConfirmResponse | null>(null)

  const setReceipt = (r: Receipt) => queryClient.setQueryData(key, r)

  if (receipt.isPending) return <p className="muted">불러오는 중…</p>
  if (receipt.error) return <p className="error">{errorMessage(receipt.error)}</p>
  const r = receipt.data

  return (
    <>
      <Link to="/receipts" className="back">
        ← 영수증
      </Link>
      <header className="receipt-head">
        <h1>{r.storeName ?? '영수증 #' + r.id}</h1>
        <span className={'chip ' + r.status.toLowerCase()}>{STATUS_LABEL[r.status]}</span>
      </header>

      {WAITING.includes(r.status) && <Waiting receipt={r} />}
      {r.status === 'FAILED' && <Failed receipt={r} />}
      {r.status === 'PARSED' && <Review receipt={r} onChange={setReceipt} onConfirmed={setConfirmed} />}
      {r.status === 'CONFIRMED' && <Confirmed receipt={r} result={confirmed} />}
    </>
  )
}

function Waiting({ receipt }: { receipt: Receipt }) {
  const [seconds, setSeconds] = useState(0)
  useEffect(() => {
    const t = setInterval(() => setSeconds((s) => s + 1), 1000)
    return () => clearInterval(t)
  }, [])
  return (
    <section className="card center stack" aria-live="polite">
      <div className="spinner" aria-hidden />
      <p>
        <b>{receipt.model}</b>이(가) 영수증을 읽고 있어요 · {seconds}초
      </p>
      <p className="muted small">보통 20초에서 2분 걸려요. 이 화면을 나가도 계속 읽어요.</p>
    </section>
  )
}

function Failed({ receipt }: { receipt: Receipt }) {
  return (
    <section className="card stack">
      <p className="error">영수증을 읽지 못했어요.</p>
      {receipt.error && <p className="muted small">{receipt.error}</p>}
      <Reparse receipt={receipt} label="다시 읽기" />
    </section>
  )
}

/** 다른 모델(또는 같은 모델)로 다시 읽기. 고친 내용은 사라진다. */
function Reparse({ receipt, label }: { receipt: Receipt; label: string }) {
  const queryClient = useQueryClient()
  const [modelId, setModelId] = useState<number | null>(null)
  const defaultLabel = useDefaultReceiptModelLabel()
  const reparse = useMutation({
    mutationFn: () => api.post<UploadResponse>(`/api/receipts/${receipt.id}/reparse`, { modelId }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['receipt', receipt.id] }),
  })
  return (
    <div className="stack">
      <label className="small">
        읽을 모델
        <ModelSelect value={modelId} onChange={setModelId} needsVision defaultLabel={defaultLabel} />
      </label>
      {reparse.error && <p className="error small">{errorMessage(reparse.error)}</p>}
      <button
        type="button"
        disabled={reparse.isPending}
        onClick={() => {
          if (receipt.status !== 'PARSED' || confirm('고친 내용이 사라져요. 다시 읽을까요?')) reparse.mutate()
        }}
      >
        {label}
      </button>
    </div>
  )
}

function Review({
  receipt,
  onChange,
  onConfirmed,
}: {
  receipt: Receipt
  onChange: (r: Receipt) => void
  onConfirmed: (c: ConfirmResponse) => void
}) {
  const queryClient = useQueryClient()
  const [adding, setAdding] = useState(false)
  const included = receipt.lines.filter((l) => !l.excluded)
  const needFix = included.filter((l) => l.problems.length > 0)
  const excluded = receipt.lines.filter((l) => l.excluded)

  const editHeader = useMutation({
    mutationFn: (purchasedAt: string) => api.patch<Receipt>('/api/receipts/' + receipt.id, { purchasedAt }),
    onSuccess: onChange,
  })
  const confirmReceipt = useMutation({
    mutationFn: () => api.post<ConfirmResponse>(`/api/receipts/${receipt.id}/confirm`),
    onSuccess: (res) => {
      onConfirmed(res)
      void queryClient.invalidateQueries({ queryKey: ['receipt', receipt.id] })
      void queryClient.invalidateQueries({ queryKey: ['receipts'] })
      void queryClient.invalidateQueries({ queryKey: ['pantry'] })
    },
  })

  return (
    <>
      <section className="card summary">
        <label>
          구매일
          <input
            type="date"
            value={receipt.purchasedAt ?? ''}
            onChange={(e) => e.target.value && editHeader.mutate(e.target.value)}
          />
        </label>
        <div>
          <span className="muted small">합계</span>
          <b>{won(receipt.totalAmount) || '-'}</b>
        </div>
        <div>
          <span className="muted small">읽은 모델</span>
          <span className="small">
            {receipt.model} · {receipt.parseMs != null ? (receipt.parseMs / 1000).toFixed(1) + '초' : ''}
          </span>
        </div>
      </section>

      <p className="muted small">
        재료 {included.length}개를 냉장고에 넣어요.{' '}
        {needFix.length > 0 ? <b className="warn-text">{needFix.length}개는 확인이 필요해요.</b> : '모두 확인됐어요.'}
      </p>

      <ul className="lines">
        {included.map((l) => (
          <LineCard key={l.id} receipt={receipt} line={l} onChange={onChange} />
        ))}
      </ul>

      {adding ? (
        <AddLine receipt={receipt} onDone={(r) => (onChange(r), setAdding(false))} onCancel={() => setAdding(false)} />
      ) : (
        <button type="button" className="ghost wide" onClick={() => setAdding(true)}>
          + 영수증에 없는 재료 추가
        </button>
      )}

      {excluded.length > 0 && (
        <details className="excluded">
          <summary>냉장고에 넣지 않을 줄 {excluded.length}개</summary>
          <ul className="lines">
            {excluded.map((l) => (
              <LineCard key={l.id} receipt={receipt} line={l} onChange={onChange} />
            ))}
          </ul>
        </details>
      )}

      <details className="excluded">
        <summary>다른 모델로 다시 읽기</summary>
        <Reparse receipt={receipt} label="다시 읽기 (고친 내용은 사라져요)" />
      </details>

      <div className="sticky-action">
        {confirmReceipt.error && <p className="error small">{errorMessage(confirmReceipt.error)}</p>}
        <button
          type="button"
          className="primary wide"
          disabled={!receipt.canConfirm || confirmReceipt.isPending}
          onClick={() => confirmReceipt.mutate()}
        >
          {needFix.length > 0 ? `${needFix.length}개를 먼저 확인해 주세요` : `냉장고에 넣기 (${included.length}개)`}
        </button>
      </div>
    </>
  )
}

function LineCard({ receipt, line, onChange }: { receipt: Receipt; line: ReceiptLine; onChange: (r: Receipt) => void }) {
  const [picking, setPicking] = useState(false)

  const patch = useMutation({
    mutationFn: (body: LinePatch) => api.patch<Receipt>(`/api/receipts/${receipt.id}/lines/${line.id}`, body),
    onSuccess: onChange,
  })
  const remove = useMutation({
    mutationFn: async () => {
      await api.del(`/api/receipts/${receipt.id}/lines/${line.id}`)
      return api.get<Receipt>('/api/receipts/' + receipt.id)
    },
    onSuccess: onChange,
  })

  const ai = line.suggestion
  const aiMissed = ai?.isIngredient && ai.ingredientId == null

  if (line.excluded) {
    return (
      <li className="line excluded-line">
        <span>
          {line.rawName}
          {ai && !ai.isIngredient && <span className="muted small"> · AI: 재료 아님</span>}
        </span>
        <button type="button" className="ghost" disabled={patch.isPending} onClick={() => patch.mutate({ excluded: false })}>
          넣기
        </button>
      </li>
    )
  }

  return (
    <li className={'line' + (line.problems.length ? ' has-problem' : '')}>
      <div className="line-top">
        <span className="raw">{line.userAdded ? '직접 추가' : line.rawName}</span>
        {line.rawPrice != null && <span className="muted small">{won(line.rawPrice)}</span>}
      </div>

      {picking ? (
        <IngredientPicker
          initialQuery={line.ingredientName ?? ai?.name ?? ''}
          onCancel={() => setPicking(false)}
          onPick={(i: Ingredient) => {
            setPicking(false)
            patch.mutate({ ingredientId: i.id })
          }}
        />
      ) : (
        <button type="button" className={'ingredient' + (line.ingredientId ? '' : ' empty')} onClick={() => setPicking(true)}>
          <span>{line.ingredientName ?? '재료 고르기'}</span>
          {line.ingredientId && <span className="small change">바꾸기</span>}
        </button>
      )}
      {aiMissed && !line.ingredientId && (
        <p className="muted small">AI는 ‘{ai.name}’(으)로 읽었어요. 고르면 다음부터 바로 연결돼요.</p>
      )}

      <div className="line-fields">
        <label>
          수량
          {/* 서버 값이 바뀌면 key가 바뀌어 입력 칸을 새로 그린다 */}
          <QtyInput key={String(line.qty)} value={line.qty} onCommit={(n) => patch.mutate({ qty: n })} />
        </label>
        <label>
          단위
          <select value={line.unit ?? ''} onChange={(e) => patch.mutate({ unit: e.target.value as Unit })}>
            {!line.unit && <option value="">-</option>}
            {UNITS.map((u) => (
              <option key={u} value={u}>
                {u === 'l' ? 'L' : u}
              </option>
            ))}
          </select>
        </label>
        <label>
          유통기한
          <input
            type="date"
            value={line.expiresAt ?? ''}
            onChange={(e) => e.target.value && patch.mutate({ expiresAt: e.target.value })}
          />
        </label>
      </div>

      {line.problems.map((p) => (
        <p key={p} className="warn-text small">
          {PROBLEM_LABEL[p]}
        </p>
      ))}
      {(patch.error || remove.error) && <p className="error small">{errorMessage(patch.error ?? remove.error)}</p>}

      <div className="line-actions">
        {line.userAdded ? (
          <button type="button" className="ghost" disabled={remove.isPending} onClick={() => remove.mutate()}>
            삭제
          </button>
        ) : (
          <button type="button" className="ghost" disabled={patch.isPending} onClick={() => patch.mutate({ excluded: true })}>
            빼기
          </button>
        )}
      </div>
    </li>
  )
}

/** 입력 중에는 서버로 보내지 않고, 칸을 벗어나거나 Enter를 누르면 보낸다. */
function QtyInput({ value, onCommit }: { value: number | null; onCommit: (n: number) => void }) {
  const [text, setText] = useState(qty(value))
  return (
    <input
      type="number"
      inputMode="decimal"
      min="0"
      step="any"
      value={text}
      onChange={(e) => setText(e.target.value)}
      onBlur={() => {
        const n = Number(text)
        if (text && n > 0 && n !== Number(value)) onCommit(n)
        else setText(qty(value))
      }}
      onKeyDown={(e) => e.key === 'Enter' && e.currentTarget.blur()}
    />
  )
}

function AddLine({ receipt, onDone, onCancel }: { receipt: Receipt; onDone: (r: Receipt) => void; onCancel: () => void }) {
  const [ingredient, setIngredient] = useState<Ingredient | null>(null)
  const [amount, setAmount] = useState('1')
  const [unit, setUnit] = useState<Unit>('개')
  const add = useMutation({
    mutationFn: () =>
      api.post<Receipt>(`/api/receipts/${receipt.id}/lines`, { ingredientId: ingredient!.id, qty: Number(amount), unit }),
    onSuccess: onDone,
  })

  if (!ingredient) {
    return (
      <div className="card">
        <IngredientPicker
          initialQuery=""
          onCancel={onCancel}
          onPick={(i) => {
            setIngredient(i)
            setUnit(i.baseUnit)
          }}
        />
      </div>
    )
  }
  return (
    <form
      className="card stack"
      onSubmit={(e) => {
        e.preventDefault()
        add.mutate()
      }}
    >
      <b>{ingredient.name}</b>
      <div className="line-fields">
        <label>
          수량
          <input type="number" inputMode="decimal" min="0" step="any" required value={amount} onChange={(e) => setAmount(e.target.value)} />
        </label>
        <label>
          단위
          <select value={unit} onChange={(e) => setUnit(e.target.value as Unit)}>
            {UNITS.map((u) => (
              <option key={u} value={u}>
                {u === 'l' ? 'L' : u}
              </option>
            ))}
          </select>
        </label>
      </div>
      {add.error && <p className="error small">{errorMessage(add.error)}</p>}
      <div className="row">
        <button type="submit" className="primary" disabled={add.isPending}>
          추가
        </button>
        <button type="button" className="ghost" onClick={onCancel}>
          취소
        </button>
      </div>
    </form>
  )
}

function Confirmed({ receipt, result }: { receipt: Receipt; result: ConfirmResponse | null }) {
  const included = receipt.lines.filter((l) => !l.excluded)
  return (
    <>
      <section className="card stack">
        <p>
          <b>{included.length}개 재료</b>를 냉장고에 넣었어요.
        </p>
        {result && result.aliasesLearned.length > 0 && (
          <p className="small">
            새로 배운 이름: {result.aliasesLearned.join(', ')}
            <br />
            <span className="muted">다음 영수증부터는 바로 연결돼요.</span>
          </p>
        )}
        {result && (
          <p className="muted small">
            AI가 읽은 {result.totalLines}줄 중 {result.editedLines}줄을 고쳤어요.
          </p>
        )}
        {result && result.shoppingChecked > 0 && (
          <p className="small">장보기 목록에서 {result.shoppingChecked}개를 산 것으로 체크했어요.</p>
        )}
        <Link to="/pantry" className="button primary">
          냉장고 보기
        </Link>
      </section>
      <ComparePanel receiptId={receipt.id} />
      <ul className="list">
        {included.map((l) => (
          <li key={l.id} className="list-row">
            <span>{l.ingredientName}</span>
            <span className="muted">{amount(l.qty, l.unit)}</span>
          </li>
        ))}
      </ul>
    </>
  )
}
