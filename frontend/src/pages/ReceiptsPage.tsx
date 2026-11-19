import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { api, errorMessage } from '../api/client'
import { useDefaultReceiptModelLabel } from '../api/queries'
import type { ReceiptSummary, UploadResponse } from '../api/types'
import { ModelSelect } from '../components/ModelSelect'
import { shortDate, STATUS_LABEL } from '../lib/format'
import { shrinkForUpload } from '../lib/image'

export function ReceiptsPage() {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const [modelId, setModelId] = useState<number | null>(null)
  const cameraInput = useRef<HTMLInputElement>(null)
  const albumInput = useRef<HTMLInputElement>(null)

  const receipts = useQuery({
    queryKey: ['receipts'],
    queryFn: () => api.get<ReceiptSummary[]>('/api/receipts'),
  })
  const defaultLabel = useDefaultReceiptModelLabel()

  const upload = useMutation({
    mutationFn: async (file: File) => {
      const form = new FormData()
      form.append('image', await shrinkForUpload(file), 'receipt.jpg')
      if (modelId != null) form.append('modelId', String(modelId))
      return api.post<UploadResponse>('/api/receipts', form)
    },
    onSuccess: (res) => {
      void queryClient.invalidateQueries({ queryKey: ['receipts'] })
      navigate('/receipts/' + res.receiptId)
    },
  })

  const onFile = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    e.target.value = '' // 같은 사진을 다시 골라도 동작하게
    if (file) upload.mutate(file)
  }

  return (
    <>
      <h1>영수증</h1>
      <section className="card stack">
        <p>장 본 영수증을 찍으면 AI가 품목을 읽어요. 확인하고 고친 뒤 냉장고에 넣어요.</p>
        <div className="row">
          <button type="button" className="primary grow" disabled={upload.isPending} onClick={() => cameraInput.current?.click()}>
            {upload.isPending ? '올리는 중…' : '사진 찍기'}
          </button>
          <button type="button" className="grow" disabled={upload.isPending} onClick={() => albumInput.current?.click()}>
            앨범에서 고르기
          </button>
        </div>
        <input ref={cameraInput} type="file" accept="image/*" capture="environment" hidden onChange={onFile} />
        <input ref={albumInput} type="file" accept="image/*" hidden onChange={onFile} />
        <label className="small">
          읽을 모델
          <ModelSelect value={modelId} onChange={setModelId} needsVision defaultLabel={defaultLabel} />
        </label>
        {upload.error && <p className="error">{errorMessage(upload.error)}</p>}
      </section>

      <h2>최근 영수증</h2>
      {receipts.isPending && <p className="muted">불러오는 중…</p>}
      {receipts.error && <p className="error">{errorMessage(receipts.error)}</p>}
      {receipts.data?.length === 0 && <p className="muted">아직 올린 영수증이 없어요.</p>}
      <ul className="list">
        {receipts.data?.map((r) => (
          <li key={r.id}>
            <Link to={'/receipts/' + r.id} className="list-row">
              <span>
                <b>{r.storeName ?? '영수증 #' + r.id}</b>
                <span className="muted small"> {shortDate(r.purchasedAt ?? r.createdAt)}</span>
              </span>
              <span className={'chip ' + r.status.toLowerCase()}>{STATUS_LABEL[r.status]}</span>
            </Link>
          </li>
        ))}
      </ul>
    </>
  )
}
