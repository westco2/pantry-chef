import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { api, errorMessage } from '../api/client'
import { useModels } from '../api/queries'
import type { CompareResponse } from '../api/types'
import { percent, seconds } from '../lib/format'

/**
 * 모델 비교: 확정한 영수증(사용자가 확인한 값)을 정답으로, 같은 사진을 여러 모델로 다시 읽어 채점한다.
 * 영수증과 냉장고는 바뀌지 않는다.
 */
export function ComparePanel({ receiptId }: { receiptId: number }) {
  const queryClient = useQueryClient()
  const models = useModels()
  const vision = (models.data ?? []).filter((m) => m.enabled && m.supportsVision)
  const [picked, setPicked] = useState<number[] | null>(null)
  const selected = picked ?? vision.map((m) => m.id)
  const key = ['compare', receiptId]
  const results = useQuery({
    queryKey: key,
    queryFn: () => api.get<CompareResponse>(`/api/receipts/${receiptId}/compare`),
    refetchInterval: (q) =>
      q.state.data?.results.some((r) => r.status === 'QUEUED' || r.status === 'RUNNING') ? 3000 : false,
  })
  const start = useMutation({
    mutationFn: () => api.post(`/api/receipts/${receiptId}/compare`, { modelIds: selected }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: key }),
  })
  const data = results.data

  return (
    <details className="excluded">
      <summary>모델 비교</summary>
      <div className="stack">
        <p className="muted small">
          이 영수증을 정답으로 삼아 같은 사진을 다른 모델로 다시 읽고, 재료와 양을 몇 줄 맞혔는지 비교해요. 냉장고는 바뀌지 않아요.
          비교는 다른 모델을 쓰기 때문에 혼자서만 돌아요. 기다리는 영수증 · 레시피가 있으면 그쪽을 먼저 처리하지만,
          비교가 시작된 뒤에 들어온 요청은 비교가 끝날 때까지(모델마다 15초~2분) 기다려요.
        </p>
        <div className="row">
          {vision.map((m) => (
            <label key={m.id} className="check small">
              <input
                type="checkbox"
                checked={selected.includes(m.id)}
                onChange={(e) => setPicked(e.target.checked ? [...selected, m.id] : selected.filter((id) => id !== m.id))}
              />
              {m.displayName}
            </label>
          ))}
        </div>
        <button type="button" disabled={selected.length === 0 || start.isPending} onClick={() => start.mutate()}>
          비교 시작
        </button>
        {start.error && <p className="error small">{errorMessage(start.error)}</p>}
        {data && (data.baseline || data.results.length > 0) && (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>모델</th>
                  <th>정확도</th>
                  <th>찾은 줄</th>
                  <th>시간</th>
                </tr>
              </thead>
              <tbody>
                {data.baseline && (
                  <tr>
                    <td>
                      {data.baseline.model}
                      <span className="block muted small">처음 인식 (안 고친 줄)</span>
                    </td>
                    <td>{percent(data.baseline.accuracy)}</td>
                    <td>-</td>
                    <td>{seconds(data.baseline.parseMs)}</td>
                  </tr>
                )}
                {data.results.map((r) => (
                  <tr key={r.jobId}>
                    <td>{r.model}</td>
                    {r.status === 'DONE' ? (
                      <>
                        <td>
                          <b>{percent(r.accuracy)}</b>
                        </td>
                        <td>
                          {r.found}/{data.truthLines}
                        </td>
                        <td>{seconds(r.latencyMs)}</td>
                      </>
                    ) : (
                      <td colSpan={3} className="muted small">
                        {r.status === 'FAILED' ? '실패: ' + (r.error ?? '') : '읽는 중…'}
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </details>
  )
}
