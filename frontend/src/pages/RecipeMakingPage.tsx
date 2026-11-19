import { useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { Link, Navigate, useParams } from 'react-router'
import { api, errorMessage } from '../api/client'
import type { Job } from '../api/types'

/** AI가 레시피를 만드는 동안. 끝나면 레시피로 넘어간다. 새로고침해도 이어서 기다린다. */
export function RecipeMakingPage() {
  const jobId = Number(useParams().jobId)
  const job = useQuery({
    queryKey: ['job', jobId],
    queryFn: () => api.get<Job>('/api/jobs/' + jobId),
    refetchInterval: (q) => (q.state.data && ['DONE', 'FAILED'].includes(q.state.data.status) ? false : 2000),
  })
  const [seconds, setSeconds] = useState(0)
  useEffect(() => {
    const t = setInterval(() => setSeconds((s) => s + 1), 1000)
    return () => clearInterval(t)
  }, [])

  if (job.data?.status === 'DONE' && job.data.result?.recipeId) {
    return <Navigate to={`/recipes/${job.data.result.recipeId}`} replace />
  }
  return (
    <>
      <Link to="/recipes" className="back">
        ← 요리
      </Link>
      {job.error && <p className="error">{errorMessage(job.error)}</p>}
      {job.data?.status === 'FAILED' ? (
        <section className="card stack">
          <p className="error">레시피를 만들지 못했어요.</p>
          {job.data.error && <p className="small muted">{job.data.error}</p>}
          <Link to="/recipes" className="button">
            다시 찾기
          </Link>
        </section>
      ) : (
        <section className="card center stack" aria-live="polite">
          <div className="spinner" aria-hidden />
          <p>
            <b>{job.data?.model ?? 'AI'}</b>이(가) 레시피를 쓰고 있어요 · {seconds}초
          </p>
          <p className="muted small">한 번 만든 레시피는 저장돼서 다음에는 바로 나와요.</p>
        </section>
      )}
    </>
  )
}
