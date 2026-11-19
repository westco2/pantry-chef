import { NavLink, Outlet } from 'react-router'

const TABS = [
  { to: '/pantry', label: '냉장고' },
  { to: '/recipes', label: '요리' },
  { to: '/shopping', label: '장보기' },
  { to: '/receipts', label: '영수증' },
  { to: '/settings', label: '설정' },
]

export function AppLayout() {
  return (
    <div className="app">
      <main className="page">
        <Outlet />
      </main>
      <nav className="tabbar" aria-label="메뉴">
        {TABS.map((t) => (
          <NavLink key={t.to} to={t.to} className={({ isActive }) => 'tab' + (isActive ? ' active' : '')}>
            {t.label}
          </NavLink>
        ))}
      </nav>
    </div>
  )
}
