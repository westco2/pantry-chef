import { useEffect, useState } from 'react'
import type { Job } from '../api/types'

/**
 * AI 작업을 기다리는 동안: 앞에 몇 건이 있는지, 언제쯤 끝날지, 지금까지 몇 초 지났는지.
 * 예상 시간은 서버가 모델 · 작업 종류별 최근 처리 시간의 중앙값으로 계산한다.
 */
export function JobProgress({ job, doing }: { job: Job | undefined; doing: string }) {
  const [seconds, setSeconds] = useState(0)
  useEffect(() => {
    const t = setInterval(() => setSeconds((s) => s + 1), 1000)
    return () => clearInterval(t)
  }, [])

  const waiting = job?.status === 'QUEUED' && (job.ahead ?? 0) > 0
  const runSec = job?.estimatedRunMs != null ? Math.max(1, Math.round(job.estimatedRunMs / 1000)) : null
  const totalSec =
    job?.estimatedWaitMs != null && job.estimatedRunMs != null
      ? Math.round((job.estimatedWaitMs + job.estimatedRunMs) / 1000)
      : null

  return (
    <section className="card center stack" aria-live="polite">
      <div className="spinner" aria-hidden />
      {waiting ? (
        <p>
          앞에 <b>{job.ahead}건</b>이 먼저 처리되고 있어요 · {seconds}초
        </p>
      ) : (
        <p>
          <b>{job?.model ?? 'AI'}</b>이(가) {doing} · {seconds}초
        </p>
      )}
      <p className="muted small">
        {waiting && totalSec != null
          ? `약 ${totalSec}초 뒤에 끝날 것 같아요. 이 화면을 나가도 계속 처리해요.`
          : runSec != null
            ? `보통 ${runSec}초쯤 걸려요. 이 화면을 나가도 계속 처리해요.`
            : '이 화면을 나가도 계속 처리해요.'}
      </p>
    </section>
  )
}
