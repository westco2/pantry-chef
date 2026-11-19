import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// 개발 중에는 /api를 백엔드로 넘긴다. 같은 출처가 되어 세션 쿠키 · CSRF 쿠키가 그대로 동작한다.
const apiTarget = process.env.API_URL ?? 'http://localhost:8091'

export default defineConfig({
  plugins: [react()],
  server: {
    host: true, // 같은 Wi-Fi의 휴대폰에서 열어 볼 수 있게
    proxy: { '/api': apiTarget },
  },
})
