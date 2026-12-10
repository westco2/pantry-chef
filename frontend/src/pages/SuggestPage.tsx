import { useMutation, useQuery } from '@tanstack/react-query'
import { Link, useNavigate, useParams } from 'react-router'
import { api, errorMessage } from '../api/client'
import type { Job, LookupResponse } from '../api/types'
import { JobProgress } from '../components/JobProgress'

/** AI가 제안한 요리 이름들. 고르면 보통의 "요리 이름으로 찾기"로 레시피가 된다. */
export function SuggestPage() {
  const jobId = Number(useParams().jobId)
  const navigate = useNavigate()
  const job = useQuery({
    queryKey: ['job', jobId],
    queryFn: () => api.get<Job>('/api/jobs/' + jobId),
    refetchInterval: (q) => (q.state.data && ['DONE', 'FAILED'].includes(q.state.data.status) ? false : 2000),
  })
  const lookup = useMutation({
    mutationFn: (dishName: string) => api.post<LookupResponse>('/api/recipes/lookup', { dishName }),
    onSuccess: (res) => navigate(res.recipeId ? `/recipes/${res.recipeId}` : `/recipes/making/${res.jobId}`),
  })

  const done = job.data?.status === 'DONE'
  return (
    <>
      <Link to="/recipes" className="back">
        ← 요리
      </Link>
      <h1>AI 추천</h1>
      {/* 오류 글과 기다림 카드 · 요리 목록은 .stack 간격(12px)으로 떨어진다 (B6871) */}
      <div className="stack">
        {job.error && <p className="error">{errorMessage(job.error)}</p>}
        {job.data?.status === 'FAILED' && <p className="error">추천을 받지 못했어요. {job.data.error}</p>}
        {!done && job.data?.status !== 'FAILED' && (
          <JobProgress job={job.data} doing="냉장고를 보고 있어요" />
        )}
        {done && (
          <ul className="list">
            {job.data?.result?.dishes?.map((d) => (
              <li key={d.name}>
                <button type="button" className="list-row" disabled={lookup.isPending} onClick={() => lookup.mutate(d.name)}>
                  <span>
                    <b>{d.name}</b>
                    <span className="small block muted">{d.reason}</span>
                    {d.uses.length > 0 && <span className="small block">쓰는 재료: {d.uses.join(', ')}</span>}
                  </span>
                  <span className="ghost small">레시피 →</span>
                </button>
              </li>
            ))}
          </ul>
        )}
        {lookup.error && <p className="error small">{errorMessage(lookup.error)}</p>}
      </div>
    </>
  )
}
