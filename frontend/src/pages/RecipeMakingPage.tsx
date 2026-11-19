import { useQuery } from '@tanstack/react-query'
import { Link, Navigate, useParams } from 'react-router'
import { api, errorMessage } from '../api/client'
import type { Job } from '../api/types'
import { JobProgress } from '../components/JobProgress'

/** AI가 레시피를 만드는 동안. 끝나면 레시피로 넘어간다. 새로고침해도 이어서 기다린다. */
export function RecipeMakingPage() {
  const jobId = Number(useParams().jobId)
  const job = useQuery({
    queryKey: ['job', jobId],
    queryFn: () => api.get<Job>('/api/jobs/' + jobId),
    refetchInterval: (q) => (q.state.data && ['DONE', 'FAILED'].includes(q.state.data.status) ? false : 2000),
  })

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
        <JobProgress job={job.data} doing="레시피를 쓰고 있어요" />
      )}
    </>
  )
}
