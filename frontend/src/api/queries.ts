// 여러 화면에서 쓰는 서버 데이터 훅. 쿼리 키를 한곳에 모아 캐시를 함께 갱신할 수 있게 한다.
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router'
import { api } from './client'
import type { AiModel, AiSettings, Me } from './types'

export function useMe() {
  return useQuery({ queryKey: ['me'], queryFn: () => api.get<Me>('/api/auth/me') })
}

export function useModels() {
  return useQuery({ queryKey: ['models'], queryFn: () => api.get<AiModel[]>('/api/ai/models'), staleTime: 60_000 })
}

export function useAiSettings() {
  return useQuery({
    queryKey: ['aiSettings'],
    queryFn: () => api.get<AiSettings>('/api/households/me/ai-settings'),
  })
}

/** 영수증 모델 칸의 "기본값"이 실제로 어떤 모델인지 (가구 설정 → 시스템 기본값). */
export function useDefaultReceiptModelLabel(): string {
  const models = useModels()
  const settings = useAiSettings()
  const fromHousehold = settings.data?.models.RECEIPT_PARSE
  if (fromHousehold) return `가구 설정 · ${fromHousehold.displayName}`
  const system = models.data?.find((m) => m.isDefault)
  return system ? `기본 · ${system.displayName}` : '기본 모델'
}

export function useLogout() {
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  return useMutation({
    mutationFn: () => api.post('/api/auth/logout'),
    onSettled: () => {
      queryClient.clear()
      navigate('/login', { replace: true })
    },
  })
}

/** 레시피 모델 칸의 "기본값"이 실제로 어떤 모델인지. */
export function useDefaultRecipeModelLabel(): string {
  const models = useModels()
  const settings = useAiSettings()
  const fromHousehold = settings.data?.models.RECIPE_GEN
  if (fromHousehold) return `가구 설정 · ${fromHousehold.displayName}`
  const system = models.data?.find((m) => m.isDefault)
  return system ? `기본 · ${system.displayName}` : '기본 모델'
}
