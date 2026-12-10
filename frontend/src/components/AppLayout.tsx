import { useQuery } from '@tanstack/react-query'
import { NavLink, Outlet } from 'react-router'
import { api } from '../api/client'
import type { PantryItem } from '../api/types'
import { daysLeftTone } from '../lib/format'

const TABS = [
  { to: '/pantry', label: '냉장고' },
  { to: '/recipes', label: '요리' },
  { to: '/shopping', label: '장보기' },
  { to: '/receipts', label: '영수증' },
  { to: '/settings', label: '설정' },
]

/**
 * 탭 막대와 페이지 자리. 유통기한 알림은 모든 탭이 아니라 냉장고 화면 제목 아래 한 줄로만 보인다(PantryPage, B6236).
 * 여기서는 냉장고 탭 배지만 센다: 목록 칩이 '지남'(bad) · '3일 안'(warn)인 재료 수. 알림을 닫아도 배지는 남는다.
 *
 * 탭은 NavLink다. NavLink는 고른 탭(하위 경로 /recipes/12 등 포함)에 aria-current="page"를 붙이고,
 * 고른 탭의 색 · 윗막대는 index.css에서 그 속성에 건다(B6237). end · aria-current를 덮어쓰지 않는다:
 * 덮어쓰면 하위 경로에서 탭이 꺼지거나 스크린리더가 현재 탭을 읽지 못한다.
 */
export function AppLayout() {
  const pantry = useQuery({ queryKey: ['pantry'], queryFn: () => api.get<PantryItem[]>('/api/pantry') })
  const count = pantry.data?.filter((i) => ['bad', 'warn'].includes(daysLeftTone(i.daysLeft))).length ?? 0

  return (
    <div className="app">
      <main className="page">
        <Outlet />
      </main>
      <nav className="tabbar" aria-label="메뉴">
        {TABS.map((t) => (
          <NavLink key={t.to} to={t.to} className="tab">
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
