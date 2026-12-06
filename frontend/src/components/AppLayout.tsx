import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router'
import { api } from '../api/client'
import type { PantryItem } from '../api/types'

const TABS = [
  { to: '/pantry', label: '냉장고' },
  { to: '/recipes', label: '요리' },
  { to: '/shopping', label: '장보기' },
  { to: '/receipts', label: '영수증' },
  { to: '/settings', label: '설정' },
]

/** 임박 기준: 추천의 '임박 3일'과 같다 (오늘까지 = 0일 포함). */
const SOON_DAYS = 3
const DISMISS_KEY = 'expiry-alert-dismissed'

/** 로컬 날짜 (YYYY-MM-DD). toISOString은 UTC라 한국 새벽에 어제 날짜가 된다. */
function localDate(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function dismissedToday(): boolean {
  try {
    return localStorage.getItem(DISMISS_KEY) === localDate()
  } catch {
    return false // 저장소를 못 쓰면 닫은 기억만 없는 것
  }
}

/**
 * 유통기한 알림. 어느 탭에서든 보이고, 닫으면 그날(로컬 날짜)은 다시 뜨지 않는다.
 * 냉장고 탭의 배지는 닫아도 남는다(해야 할 일이 사라진 건 아니므로).
 */
function ExpiryBanner({ soon, expired, onPantry, onClose }: { soon: PantryItem[]; expired: PantryItem[]; onPantry: boolean; onClose: () => void }) {
  const names = (items: PantryItem[]) => items.map((i) => i.ingredientName).join(' · ')
  return (
    <div className="expiry-banner" role="status" aria-label="유통기한 알림">
      <div className="expiry-text">
        {soon.length > 0 && (
          <p>
            <b>3일 안에 끝나는 재료 {soon.length}개</b>
            <span className="small"> {names(soon)}</span>
          </p>
        )}
        {expired.length > 0 && (
          <p>
            <b>기한이 지난 재료 {expired.length}개</b>
            <span className="small"> {names(expired)}</span>
          </p>
        )}
        {onPantry ? (
          <Link to="/recipes">이 재료로 요리 추천 보기</Link>
        ) : (
          <Link to="/pantry">냉장고 보기</Link>
        )}
      </div>
      <button type="button" className="ghost expiry-close" onClick={onClose}>
        알림 닫기
      </button>
    </div>
  )
}

export function AppLayout() {
  const { pathname } = useLocation()
  const pantry = useQuery({ queryKey: ['pantry'], queryFn: () => api.get<PantryItem[]>('/api/pantry') })
  const [dismissed, setDismissed] = useState(dismissedToday)

  const expired = pantry.data?.filter((i) => i.daysLeft != null && i.daysLeft < 0) ?? []
  const soon = pantry.data?.filter((i) => i.daysLeft != null && i.daysLeft >= 0 && i.daysLeft <= SOON_DAYS) ?? []
  const count = expired.length + soon.length

  return (
    <div className="app">
      <main className="page">
        {count > 0 && !dismissed && (
          <ExpiryBanner
            soon={soon}
            expired={expired}
            onPantry={pathname.startsWith('/pantry')}
            onClose={() => {
              try {
                localStorage.setItem(DISMISS_KEY, localDate())
              } catch {
                /* 저장하지 못해도 이번 화면에서는 닫는다 */
              }
              setDismissed(true)
            }}
          />
        )}
        <Outlet />
      </main>
      <nav className="tabbar" aria-label="메뉴">
        {TABS.map((t) => (
          <NavLink key={t.to} to={t.to} className={({ isActive }) => 'tab' + (isActive ? ' active' : '')}>
            {t.label}
            {t.to === '/pantry' && count > 0 && (
              <span className="tab-badge" role="img" aria-label={`임박 재료 ${count}개`}>
                {count}
              </span>
            )}
          </NavLink>
        ))}
      </nav>
    </div>
  )
}
