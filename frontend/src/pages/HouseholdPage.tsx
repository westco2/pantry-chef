import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { api, errorMessage } from '../api/client'
import { useLogout } from '../api/queries'

/** 냉장고는 가구 단위. 한 사람이 만들고 다른 사람은 초대 코드로 들어온다. */
export function HouseholdPage() {
  const [name, setName] = useState('우리집')
  const [code, setCode] = useState('')
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const logout = useLogout()
  const done = () => queryClient.invalidateQueries({ queryKey: ['me'] }).then(() => navigate('/', { replace: true }))

  const create = useMutation({ mutationFn: () => api.post('/api/households', { name }), onSuccess: done })
  const join = useMutation({ mutationFn: () => api.post('/api/households/join', { inviteCode: code }), onSuccess: done })

  return (
    <div className="auth">
      <h1>냉장고 정하기</h1>
      <p className="muted">함께 쓰는 사람이 있다면 한 명이 만들고, 다른 사람은 초대 코드로 들어와요.</p>
      <form
        className="card stack"
        onSubmit={(e) => {
          e.preventDefault()
          create.mutate()
        }}
      >
        <h2>새로 만들기</h2>
        <label>
          이름
          <input required maxLength={50} value={name} onChange={(e) => setName(e.target.value)} />
        </label>
        {create.error && <p className="error">{errorMessage(create.error)}</p>}
        <button type="submit" className="primary" disabled={create.isPending}>
          만들기
        </button>
      </form>
      <form
        className="card stack"
        onSubmit={(e) => {
          e.preventDefault()
          join.mutate()
        }}
      >
        <h2>초대 코드로 참여</h2>
        <label>
          초대 코드
          <input
            required
            value={code}
            onChange={(e) => setCode(e.target.value.toUpperCase())}
            placeholder="8자리"
            autoCapitalize="characters"
            className="mono"
          />
        </label>
        {join.error && <p className="error">{errorMessage(join.error)}</p>}
        <button type="submit" disabled={join.isPending}>
          참여하기
        </button>
      </form>
      <button type="button" className="link" onClick={() => logout.mutate()}>
        다른 계정으로 로그인
      </button>
    </div>
  )
}
