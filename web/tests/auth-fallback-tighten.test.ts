// @vitest-environment jsdom
// L25 (mock 清零批, diff-MOCK.md §4.4 + 裁决 5) auth 兜底收紧的单测:
//   真轨 = 缺省不设 VITE_API_DOMAINS (apiDomains.ts: 全部域实 API) —— 拿不到权限上下文
//   (can/menus 缺失) 不再放行; 老格式 localStorage 会话 (无 can/menus 键) 在路由守卫被清、
//   回 /login 不渲染内页。mock 轨 = stubEnv('mock') —— 恒放行零变化 (mock-permission/
//   suppliers-change-badge 两文件既有钉不重复, 这里只钉一条回归锚)。
// AUTH_API_ON 是模块加载期常量, 两轨各走 vi.resetModules() + 动态 import, 互不串。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

const SESSION_KEY = 'oa-copy.session'
/** 老格式会话: 只有 mock 阶段三键, 无 can/menus (真轨视为未授权的验收载体) */
const OLD_SESSION = JSON.stringify({ user: 'demo_pm1', name: '演示经理甲', role: '项目负责人' })

describe('真轨: 拿不到权限上下文不放行 (L25)', () => {
  beforeEach(() => {
    vi.unstubAllEnvs()
    vi.resetModules()
    // 每腿全新 pinia: 守卫腿 mount 过 App 后全局 activePinia 里缓存的 store 实例
    // 绑的是上一腿模块闭包的 AUTH_API_ON, 不换会让 hasPoint 读到旧轨的常量
    setActivePinia(createPinia())
    localStorage.removeItem(SESSION_KEY)
  })

  it('menuVisible(undefined) = false (menus.ts:133-159 不再放行)', async () => {
    const { menuVisible } = await import('@/menus')
    expect(menuVisible(undefined, 'sysadmin')).toBe(false)
    expect(menuVisible(undefined, 'dashboard')).toBe(false)
  })

  it('hasPoint 无 can 会话 = false (stores/auth.ts 不再放行)', async () => {
    const { useAuthStore } = await import('@/stores/auth')
    const auth = useAuthStore()
    auth.adopt({ user: 'x', name: '某', role: '' })
    expect(auth.hasPoint('supplier.edit')).toBe(false)
    expect(auth.hasPoint('dashboard.view')).toBe(false)
    // P2 按钮闸: hasAnyPoint 同律, 任一命中即真 (advance 挂 5 status 点的判据)
    expect(auth.hasAnyPoint(['status.exec', 'status.accept'])).toBe(false)
    // can 是数组时照旧按点判, 不受收紧影响
    auth.adopt({ user: 'x', name: '某', role: '', can: ['supplier.edit'] })
    expect(auth.hasPoint('supplier.edit')).toBe(true)
    expect(auth.hasPoint('dashboard.view')).toBe(false)
    expect(auth.hasAnyPoint(['status.exec', 'supplier.edit'])).toBe(true)
    expect(auth.hasAnyPoint(['status.exec', 'status.accept'])).toBe(false)
  })

  it('管理员会话 (menus 含 "*") 不看 can 逐点, hasPoint 全放行 (与后端 PointGate 同口径)', async () => {
    const { useAuthStore } = await import('@/stores/auth')
    const auth = useAuthStore()
    auth.adopt({ user: 'admin', name: '管理员', role: '管理员', menus: ['*'], can: [] })
    expect(auth.hasPoint('payroll:item:save')).toBe(true)
    expect(auth.hasPoint('任意未登记点')).toBe(true)
    expect(auth.hasAnyPoint(['status.exec', 'payroll:item:save'])).toBe(true)
    // can 整格缺失也照放行 (管理员判定只看 menus, 不依赖 can 存在)
    auth.adopt({ user: 'admin', name: '管理员', role: '管理员', menus: ['*'] })
    expect(auth.hasPoint('payroll:item:save')).toBe(true)
  })

  it('非管理员会话逐点不变: 有该点 true / 无该点 false', async () => {
    const { useAuthStore } = await import('@/stores/auth')
    const auth = useAuthStore()
    auth.adopt({ user: 'x', name: '某', role: '财务', menus: ['payroll'], can: ['payroll:item:save'] })
    expect(auth.hasPoint('payroll:item:save')).toBe(true)
    expect(auth.hasPoint('payroll:item:delete')).toBe(false)
    expect(auth.hasAnyPoint(['payroll:item:delete', 'payroll:item:save'])).toBe(true)
    expect(auth.hasAnyPoint(['payroll:item:delete'])).toBe(false)
  })

  it('can 缺失且 menus 非管理员 = 真轨 false (L25 口径保持不变)', async () => {
    const { useAuthStore } = await import('@/stores/auth')
    const auth = useAuthStore()
    auth.adopt({ user: 'x', name: '某', role: '财务', menus: ['payroll'] })
    expect(auth.hasPoint('payroll:item:save')).toBe(false)
    expect(auth.hasAnyPoint(['payroll:item:save'])).toBe(false)
  })

  it('守卫: 老格式会话访问内页 → 清会话回 /login, 不渲染任何数据', async () => {
    localStorage.setItem(SESSION_KEY, OLD_SESSION)
    const { createApp } = await import('vue')
    const App = (await import('@/App.vue')).default
    const { router } = await import('@/router')
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(App)
    app.use(createPinia())
    app.use(router)
    app.mount(el)
    await router.isReady()
    await router.replace('/login')
    await router.push('/sysadmin')

    expect(router.currentRoute.value.path).toBe('/login')
    expect(localStorage.getItem(SESSION_KEY)).toBeNull()
    app.unmount()
    el.remove()
  })
})

describe('mock 轨: 恒放行零变化 (回归锚)', () => {
  beforeEach(() => {
    vi.stubEnv('VITE_API_DOMAINS', 'mock')
    vi.resetModules()
    setActivePinia(createPinia())
    localStorage.removeItem(SESSION_KEY)
  })

  it('menuVisible(undefined)=true / hasPoint 无 can=true', async () => {
    const { menuVisible } = await import('@/menus')
    expect(menuVisible(undefined, 'sysadmin')).toBe(true)
    const { useAuthStore } = await import('@/stores/auth')
    const auth = useAuthStore()
    auth.adopt({ user: 'x', name: '某', role: '' })
    expect(auth.hasPoint('supplier.edit')).toBe(true)
  })
})
