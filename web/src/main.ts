import { createPinia } from 'pinia'
import { createApp } from 'vue'
import { setUnauthorizedHandler } from './api/http'
import App from './App.vue'
import { vOaTip } from './components/oaTip'
import { syncAppParams } from './data/appParams'
import { router } from './router'
import { useAuthStore } from './stores/auth'
import { loginHref } from './utils/redirect'
import './assets/main.css'

// 仅入职登记匿名页 (/entry/:token) 豁免: 无会话读取入职登记表, 不能因预取需会话接口返回 401 被整页踢去登录页。
const isEntryFormPage = (): boolean => router.resolve(window.location.pathname).name === 'entry-form'

// 401 单点出口 (OPT-01): 只清路由闸口的会话键后整页回登录——不调 apiLogout,
// 会话本已失效, 再发登出请求会二次 401 重入本处理器
setUnauthorizedHandler(() => {
  localStorage.removeItem('oa-copy.session')
  if (isEntryFormPage()) return
  // 已在登录页时只清会话不再跳, 否则 401 重入=整页刷新死循环;
  // 带上当前站内地址 (B6b 登录回跳), 重新登录后回到掉线前那一页
  const { pathname, search, hash } = window.location
  if (pathname !== '/login') window.location.href = loginHref(`${pathname}${search}${hash}`)
})

// 刷新回灌 (权限刷新生效刀 2026-10-20): 有会话先重拉 /me 刷权限快照再挂载 —— 权限变更
// 刷新即生效免重登; 失败已在 refresh 内清会话, 守卫见空会话自动回登录页 (Q4: 不分错误类)
const pinia = createPinia()

function mountApp(): void {
  createApp(App).use(pinia).use(router).directive('oaTip', vOaTip).mount('#app')
}

if (isEntryFormPage()) {
  // 入职登记匿名页直达: 不预取需会话的 /me 与业务参数 (避免无会话 401 打断登记表渲染)
  mountApp()
} else {
  void useAuthStore(pinia).refresh().then(() => {
    // 业务参数预取 (2026-11 配置化刀): fire-and-forget, 拉不到回落 TS 常量兜底, 不阻塞挂载
    void syncAppParams()
    mountApp()
  })
}

// 切页软刷新 (2026-11-08 刀1): 切回页签重拉 /me 刷权限快照 (60s 节流在 refreshSoft 内) ——
// 后端改权限最多隔一次切页即生效免 F5; 失败静默保旧快照, 401 走上方单点出口
document.addEventListener('visibilitychange', () => {
  if (document.visibilityState !== 'visible') return
  void useAuthStore(pinia).refreshSoft()
})
