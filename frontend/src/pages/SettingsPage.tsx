import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { api, errorMessage } from '../api/client'
import { useAiSettings, useLogout, useMe, useModels } from '../api/queries'
import type { AiSettings, AiTask, Household } from '../api/types'
import { ModelSelect } from '../components/ModelSelect'

const TASKS: { task: AiTask; label: string; needsVision: boolean }[] = [
  { task: 'RECEIPT_PARSE', label: '영수증 읽기', needsVision: true },
  { task: 'RECIPE_GEN', label: '레시피 만들기', needsVision: false },
]

export function SettingsPage() {
  const me = useMe()
  const household = useQuery({ queryKey: ['household'], queryFn: () => api.get<Household>('/api/households/me') })
  const logout = useLogout()
  const [copied, setCopied] = useState(false)

  return (
    <>
      <h1>설정</h1>
      <section className="card stack">
        <h2>{household.data?.name ?? '가구'}</h2>
        {household.data && (
          <>
            <p className="small">
              함께 쓰는 사람: {household.data.members.map((m) => m.displayName).join(', ')}
            </p>
            <div className="row">
              <span className="small">초대 코드</span>
              <code className="mono invite">{household.data.inviteCode}</code>
              <button
                type="button"
                className="ghost"
                onClick={() =>
                  navigator.clipboard?.writeText(household.data.inviteCode).then(() => {
                    setCopied(true)
                    setTimeout(() => setCopied(false), 1500)
                  })
                }
              >
                {copied ? '복사됨' : '복사'}
              </button>
            </div>
          </>
        )}
      </section>

      <Link to="/stats" className="list-row">
        <span>
          <b>기록</b>
          <span className="small block muted">버린 재료, 영수증 고친 비율, AI 모델 성능</span>
        </span>
        <span className="muted">›</span>
      </Link>

      <AiSettingsCard />

      <section className="card stack">
        <p className="small muted">{me.data?.email}</p>
        <button type="button" onClick={() => logout.mutate()} disabled={logout.isPending}>
          로그아웃
        </button>
      </section>
    </>
  )
}

/** 작업마다 기본으로 쓸 모델. 비워 두면 시스템 기본값. */
function AiSettingsCard() {
  const queryClient = useQueryClient()
  const models = useModels()
  const settings = useAiSettings()
  const save = useMutation({
    mutationFn: (change: Partial<Record<AiTask, number | null>>) =>
      api.put<AiSettings>('/api/households/me/ai-settings', change),
    onSuccess: (data) => queryClient.setQueryData(['aiSettings'], data),
  })
  const systemDefault = models.data?.find((m) => m.isDefault)?.displayName ?? '기본 모델'

  return (
    <section className="card stack">
      <h2>AI 모델</h2>
      <p className="muted small">이 Mac mini의 Ollama에 설치된 모델이에요. 영수증을 올릴 때 따로 고를 수도 있어요.</p>
      {TASKS.map(({ task, label, needsVision }) => (
        <label key={task}>
          {label}
          <ModelSelect
            value={settings.data?.models[task]?.id ?? null}
            onChange={(id) => save.mutate({ [task]: id })}
            needsVision={needsVision}
            defaultLabel={`기본값 (${systemDefault})`}
          />
        </label>
      ))}
      {save.error && <p className="error small">{errorMessage(save.error)}</p>}
    </section>
  )
}
