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
          { path: '/stats', element: <StatsPage /> },
        ],
      },
    ],
  },
  { path: '*', element: <Navigate to="/" replace /> },
])
