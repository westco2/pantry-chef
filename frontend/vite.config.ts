import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import { mockApi } from './mock/api.ts'

// 개발 중에는 /api를 백엔드로 넘긴다. 같은 출처가 되어 세션 쿠키 · CSRF 쿠키가 그대로 동작한다.
const apiTarget = process.env.API_URL ?? 'http://localhost:8091'
// MOCK_API=1(npm run dev:mock)이면 백엔드 대신 메모리의 데모 데이터로 응답한다 (화면 확인 · 캡처용, mock/api.ts)
const mock = process.env.MOCK_API === '1'

export default defineConfig({
  plugins: mock ? [react(), mockApi()] : [react()],
  server: {
    host: true, // 같은 Wi-Fi의 휴대폰에서 열어 볼 수 있게
    proxy: mock ? undefined : { '/api': apiTarget },
  },
})
