import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { api, errorMessage } from '../api/client'
import type { HouseholdStats, ModelStats } from '../api/types'
import { amount, percent, seconds, shortDate } from '../lib/format'

const TYPE_LABEL: Record<string, string> = {
  RECEIPT_PARSE: '영수증 읽기',
  RECIPE_LOOKUP: '레시피 만들기',
  RECOMMEND: '요리 추천',
  RECEIPT_COMPARE: '모델 비교',
}

/** 최근 30일 기록: 버린 재료, 영수증을 얼마나 고쳤는지, 요리 횟수, 모델별 성능. */
export function StatsPage() {
  const stats = useQuery({ queryKey: ['stats'], queryFn: () => api.get<HouseholdStats>('/api/stats') })
  const ai = useQuery({ queryKey: ['ai-stats'], queryFn: () => api.get<{ models: ModelStats[] }>('/api/ai/stats') })

  return (
    <>
      <Link to="/settings" className="back">
        ← 설정
      </Link>
      <h1>기록</h1>
      {stats.error && <p className="error">{errorMessage(stats.error)}</p>}
      {stats.data && (
        <>
          <div className="stack">
            <p className="muted small">
              {shortDate(stats.data.from)} ~ {shortDate(stats.data.to)}
            </p>
            <div className="tiles">
              <Tile label="버린 비율" value={percent(stats.data.pantry.wasteRate)} hint={`버림 ${stats.data.pantry.lotsDiscarded} · 다 씀 ${stats.data.pantry.lotsUsedUp}`} />
              <Tile label="영수증 고친 비율" value={percent(stats.data.receipts.editRate)} hint={`${stats.data.receipts.editedLines}/${stats.data.receipts.aiLines}줄`} />
              <Tile label="요리" value={`${stats.data.cooking.cooks}번`} hint={`영수증 ${stats.data.receipts.confirmed}장`} />
            </div>
          </div>

          <h2>버린 재료</h2>
          {stats.data.pantry.discarded.length === 0 ? (
            <p className="muted small">버린 재료가 없어요.</p>
          ) : (
            <ul className="list">
              {stats.data.pantry.discarded.map((d) => (
                <li key={d.name} className="list-row static">
                  <span>{d.name}</span>
                  <span className="muted small">
                    {amount(d.qty, d.unit)} · {d.times}번
                  </span>
                </li>
              ))}
            </ul>
          )}

          {stats.data.cooking.top.length > 0 && (
            <>
              <h2>자주 만든 요리</h2>
              <ul className="list">
                {stats.data.cooking.top.map((r) => (
                  <li key={r.name} className="list-row static">
                    <span>{r.name}</span>
                    <span className="muted small">{r.times}번</span>
                  </li>
                ))}
              </ul>
            </>
          )}
        </>
      )}

      <h2>AI 모델</h2>
      <div className="stack">
        <p className="muted small">처리 시간은 모델을 메모리에 올리는 시간을 뺀 값이에요.</p>
        {ai.error && <p className="error">{errorMessage(ai.error)}</p>}
        {ai.data?.models.length === 0 && <p className="muted small">아직 기록이 없어요.</p>}
        {ai.data && ai.data.models.length > 0 && (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>모델 · 작업</th>
                  <th>횟수</th>
                  <th>형식 OK</th>
                  <th>중앙값</th>
                  <th>고친 비율</th>
                </tr>
              </thead>
              <tbody>
                {ai.data.models.map((m) => (
                  <tr key={m.model + m.type}>
                    <td>
                      {m.model}
                      <span className="block muted small">{TYPE_LABEL[m.type] ?? m.type}</span>
                    </td>
                    <td>
                      {m.done}/{m.jobs}
                    </td>
                    <td>{percent(m.outputValidRate)}</td>
                    <td>{seconds(m.p50LatencyMs)}</td>
                    <td>{m.type === 'RECEIPT_PARSE' ? percent(m.receiptEditRate) : ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </>
  )
}

function Tile({ label, value, hint }: { label: string; value: string; hint: string }) {
  return (
    <div className="tile">
      <span className="muted small">{label}</span>
      <b>{value}</b>
      <span className="muted small">{hint}</span>
    </div>
  )
}
