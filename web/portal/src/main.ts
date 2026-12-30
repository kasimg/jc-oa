import { createApp } from 'vue'
import { setUnauthorizedHandler } from '@/api/http'
import { vOaTip } from '@/components/oaTip'
import { loginHref } from '@/utils/redirect'
import App from './App.vue'
import { router } from './router'
import { clearSession } from './session'
import './style.css'

// 门户 401 走自己的会话键与登录页 (OPT-01); 复用主站 http.ts 通道, 出口各自接线
setUnauthorizedHandler(() => {
  clearSession()
  // 公开页(登录/邀请落地)不跳: 共享数据层 import 期自发拉 bootstrap, 未登录时 401 属预期
  // (home 首屏「兜一次换水」同款口径); 在这些页踢人=邀请链接直接弹登录页。
  // 带上当前站内地址 (2026-11-07 B6b 登录回跳, 与主站同单源), 重新登录后回到掉线前那一页
  const { pathname, search, hash } = window.location
  if (pathname !== '/login' && !pathname.startsWith('/invite/')) {
    window.location.href = loginHref(`${pathname}${search}${hash}`)
  }
})

createApp(App).use(router).directive('oaTip', vOaTip).mount('#app')
