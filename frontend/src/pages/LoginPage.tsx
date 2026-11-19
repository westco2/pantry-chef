import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { api, errorMessage } from '../api/client'
import type { Me } from '../api/types'

export function LoginPage() {
  const [mode, setMode] = useState<'login' | 'signup'>('login')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [displayName, setDisplayName] = useState('')
  const queryClient = useQueryClient()
  const navigate = useNavigate()

  const submit = useMutation({
    mutationFn: async () => {
      if (mode === 'signup') await api.post('/api/auth/signup', { email, password, displayName })
      return api.post<Me>('/api/auth/login', { email, password })
    },
    onSuccess: (me) => {
      queryClient.clear() // 이전 사용자의 캐시를 남기지 않는다
      queryClient.setQueryData(['me'], me)
      navigate('/', { replace: true })
    },
  })

  return (
    <div className="auth">
      <h1>Pantry Chef</h1>
      <p className="muted">영수증을 찍으면 냉장고가 채워져요</p>
      <div className="segmented" role="tablist">
        <button type="button" role="tab" aria-selected={mode === 'login'} onClick={() => setMode('login')}>
          로그인
        </button>
        <button type="button" role="tab" aria-selected={mode === 'signup'} onClick={() => setMode('signup')}>
          가입
        </button>
      </div>
      <form
        className="card stack"
        onSubmit={(e) => {
          e.preventDefault()
          submit.mutate()
        }}
      >
        <label>
          이메일
          <input type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        </label>
        <label>
          비밀번호
          <input
            type="password"
            autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
            required
            minLength={mode === 'signup' ? 8 : undefined}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
        </label>
        {mode === 'signup' && (
          <label>
            이름
            <input required maxLength={50} value={displayName} onChange={(e) => setDisplayName(e.target.value)} />
          </label>
        )}
        {submit.error && <p className="error">{errorMessage(submit.error)}</p>}
        <button type="submit" className="primary" disabled={submit.isPending}>
          {mode === 'login' ? '로그인' : '가입하고 시작하기'}
        </button>
      </form>
    </div>
  )
}
