import { Navigate, Outlet, useLocation } from 'react-router'
import { ApiError } from '../api/client'
import { useMe } from '../api/queries'

/** 로그인하지 않았으면 로그인으로, 가구가 없으면 가구 만들기 · 참여로 보낸다. */
export function RequireAuth() {
  const me = useMe()
  const location = useLocation()

  if (me.isPending) return <p className="center muted">불러오는 중…</p>
  if (me.error) {
    if (me.error instanceof ApiError && me.error.status === 401) return <Navigate to="/login" replace />
    return <p className="center error">{me.error.message}</p>
  }
  if (!me.data.household && location.pathname !== '/household') return <Navigate to="/household" replace />
  if (me.data.household && location.pathname === '/household') return <Navigate to="/" replace />
  return <Outlet />
}
