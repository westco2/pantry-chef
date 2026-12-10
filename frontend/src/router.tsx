import { createBrowserRouter, Navigate } from 'react-router'
import { AppLayout } from './components/AppLayout'
import { RequireAuth } from './components/RequireAuth'
import { HouseholdPage } from './pages/HouseholdPage'
import { LoginPage } from './pages/LoginPage'
import { PantryPage } from './pages/PantryPage'
import { RecipeMakingPage } from './pages/RecipeMakingPage'
import { RecipePage } from './pages/RecipePage'
import { RecipesPage } from './pages/RecipesPage'
import { ShoppingPage } from './pages/ShoppingPage'
import { StatsPage } from './pages/StatsPage'
import { SuggestPage } from './pages/SuggestPage'
import { ReceiptPage } from './pages/ReceiptPage'
import { ReceiptsPage } from './pages/ReceiptsPage'
import { SettingsPage } from './pages/SettingsPage'

export const router = createBrowserRouter([
  { path: '/login', element: <LoginPage /> },
  {
    element: <RequireAuth />,
    children: [
      { path: '/household', element: <HouseholdPage /> },
      {
        element: <AppLayout />,
        children: [
          { path: '/', element: <Navigate to="/pantry" replace /> },
          { path: '/pantry', element: <PantryPage /> },
          { path: '/recipes', element: <RecipesPage /> },
          { path: '/recipes/making/:jobId', element: <RecipeMakingPage /> },
          { path: '/recipes/suggest/:jobId', element: <SuggestPage /> },
          { path: '/recipes/:id', element: <RecipePage /> },
          { path: '/shopping', element: <ShoppingPage /> },
          { path: '/receipts', element: <ReceiptsPage /> },
          { path: '/receipts/:id', element: <ReceiptPage /> },
          { path: '/settings', element: <SettingsPage /> },
          // 통계는 설정에서 들어가는 화면이라 설정 아래에 둔다: 하단 '설정' 탭이 NavLink 기본 동작으로 고른 상태가 된다 (B6594).
          // 옛 주소 /stats는 replace로 넘겨 뒤로 가기 기록에 남기지 않는다.
          { path: '/settings/stats', element: <StatsPage /> },
          { path: '/stats', element: <Navigate to="/settings/stats" replace /> },
        ],
      },
    ],
  },
  { path: '*', element: <Navigate to="/" replace /> },
])
