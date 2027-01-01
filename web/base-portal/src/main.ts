import { createPinia } from 'pinia'
import { createApp } from 'vue'
import { setUnauthorizedHandler } from '@/api/http'
import { vOaTip } from '@/components/oaTip'
import { useAuthStore } from '@/stores/auth'
import { loginHref } from '@/utils/redirect'
import App from './App.vue'
import { resetPortalContext } from './context'
import { router } from './router'
import './style.css'

const pinia = createPinia()

// 基地门户与主 OA 共享 Cookie Session，401 统一清本地状态并回跳基地门户登录页
setUnauthorizedHandler(() => {
  resetPortalContext()
  useAuthStore(pinia).logout()
  const { pathname, search, hash } = window.location
  if (pathname !== '/login') {
    window.location.href = loginHref(`${pathname}${search}${hash}`)
  }
})

createApp(App).use(pinia).use(router).directive('oaTip', vOaTip).mount('#app')
