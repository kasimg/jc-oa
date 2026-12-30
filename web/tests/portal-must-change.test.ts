// @vitest-environment jsdom
// 门户强制改密对齐主门户口径 (G1, 契约 portal.md §2): 登录 mustChangePassword=true 不写门户会话、
// 登录页就地切改密卡 (旧密码=登录框已输入值), 改密成功用新口令重登一次再进 /portal,
// 重登仍 mustChange 报错逐字照主站; 守卫锁页分支与 session mustChange 键摘除、资料页改密卡
// 整体摘除 (改密唯一入口=登录页强制卡, kasim 2026-10-18 定案) 走源钉。主站同链已钉 tests/auth-chain.test.ts。
// 2026-11-07 B6b 同挂本登录页两件: 后端子状态拒因 (SUP-0020~0022) 原样上屏; ?redirect= 站内地址登录后回跳
// (改密卡路径同一落点), 不合格地址照旧进 /portal。
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { createApp } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { changePassword, portalLogin, type PortalLoginOut } from '../portal/src/data'
import { flushPromises } from './helpers/flushPromises'

const SESSION_KEY = 'oa-copy.portal-session'
const read = (p: string): string => readFileSync(fileURLToPath(new URL(p, import.meta.url)), 'utf8')
const out = (must: boolean): PortalLoginOut => ({ user: 's0030', name: '某供应商', sid: 'S-0030', mustChangePassword: must })

// 数据层模块级 bootstrap 预取在测试环境不发请求 (照 auth-chain stubEnv 先例; portal/src/data 本身已整体 mock)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

vi.mock('../portal/src/data', () => ({
  PORTAL_API_ON: true,
  portalLogin: vi.fn(),
  changePassword: vi.fn(),
}))

interface Mounted {
  el: HTMLElement
  path: () => string
  destroy: () => void
}

/** 只挂登录组件本体 (门户 router 全量依赖太重), 跳转断言走 currentRoute; start 可带 ?redirect= 起跳 */
async function mountLogin(start = '/login'): Promise<Mounted> {
  const { default: LoginPage } = await import('../portal/src/views/login/index.vue')
  const router: Router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/login', component: LoginPage },
      { path: '/portal', component: { template: '<div>portal-home</div>' } },
      { path: '/portal/settle', component: { template: '<div>portal-settle</div>' } },
    ],
  })
  await router.push(start)
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(LoginPage)
  app.use(router)
  app.mount(el)
  return { el, path: () => router.currentRoute.value.fullPath, destroy: () => { app.unmount(); el.remove() } }
}

function setVal(root: HTMLElement, id: string, v: string): void {
  const input = root.querySelector(`#${id}`) as HTMLInputElement
  input.value = v
  input.dispatchEvent(new Event('input'))
}

async function submitForm(root: HTMLElement): Promise<void> {
  ;(root.querySelector('form') as HTMLFormElement).dispatchEvent(new Event('submit', { cancelable: true }))
  await flushPromises()
  await flushPromises()
}

beforeEach(() => {
  localStorage.clear()
  vi.clearAllMocks()
  vi.mocked(changePassword).mockResolvedValue(undefined)
})

describe('G1 登录链: mustChange 登录页就地切卡 (与主门户同口径)', () => {
  it('mustChange=true: 不写门户会话、不跳路由, 登录表单就地切成改密卡', async () => {
    vi.mocked(portalLogin).mockResolvedValue(out(true))
    const h = await mountLogin()
    setVal(h.el, 'p-user', 's0030')
    setVal(h.el, 'p-pwd', 'OldPass1')
    await submitForm(h.el)

    expect(localStorage.getItem(SESSION_KEY)).toBeNull()
    expect(h.path()).toBe('/login')
    expect(h.el.querySelector('#p-user')).toBeNull()
    expect(h.el.textContent).toContain('仍是初始密码')
    expect(h.el.querySelector('#p-new')).not.toBeNull()
    h.destroy()
  })

  it('改密成功: 旧密码取登录框已输入值调 /auth/password, 新口令重登后写会话进 /portal', async () => {
    vi.mocked(portalLogin).mockResolvedValueOnce(out(true)).mockResolvedValueOnce(out(false))
    const h = await mountLogin()
    setVal(h.el, 'p-user', 's0030')
    setVal(h.el, 'p-pwd', 'OldPass1')
    await submitForm(h.el)
    setVal(h.el, 'p-new', 'NewPass123')
    setVal(h.el, 'p-confirm', 'NewPass123')
    await submitForm(h.el)

    expect(changePassword).toHaveBeenCalledWith('OldPass1', 'NewPass123')
    expect(portalLogin).toHaveBeenNthCalledWith(2, 's0030', 'NewPass123')
    expect(JSON.parse(localStorage.getItem(SESSION_KEY) ?? 'null')).toEqual({ user: 's0030', name: '某供应商', sid: 'S-0030' })
    expect(h.path()).toBe('/portal')
    expect(h.el.querySelector('#p-new')).toBeNull()
    h.destroy()
  })

  it('普通登录 (无 mustChange): 照旧一步写会话进门户, 不出现改密卡', async () => {
    vi.mocked(portalLogin).mockResolvedValue(out(false))
    const h = await mountLogin()
    setVal(h.el, 'p-user', 's0030')
    setVal(h.el, 'p-pwd', 'OldPass1')
    await submitForm(h.el)

    expect(changePassword).not.toHaveBeenCalled()
    expect(portalLogin).toHaveBeenCalledTimes(1)
    expect(JSON.parse(localStorage.getItem(SESSION_KEY) ?? 'null')).toEqual({ user: 's0030', name: '某供应商', sid: 'S-0030' })
    expect(h.path()).toBe('/portal')
    expect(h.el.textContent).not.toContain('仍是初始密码')
    h.destroy()
  })

  it('重登仍 mustChange: 报错文案逐字照主站, 不写会话停在登录页 (防御钉, 改密清位后理论不可达)', async () => {
    vi.mocked(portalLogin).mockResolvedValue(out(true))
    const h = await mountLogin()
    setVal(h.el, 'p-user', 's0030')
    setVal(h.el, 'p-pwd', 'OldPass1')
    await submitForm(h.el)
    setVal(h.el, 'p-new', 'NewPass123')
    setVal(h.el, 'p-confirm', 'NewPass123')
    await submitForm(h.el)

    expect(h.el.textContent).toContain('改密后仍被要求修改初始密码，请联系管理员')
    expect(localStorage.getItem(SESSION_KEY)).toBeNull()
    expect(h.path()).toBe('/login')
    h.destroy()
  })
})

describe('B6b 登录页: 后端子状态拒因原样上屏 + 站内回跳', () => {
  it('密码验对后的子状态提示 (SUP-0020~0022) 逐字上屏, 不写会话不跳路由', async () => {
    for (const msg of [
      '资料还未提交或已被驳回，暂时无法登录。邀约链接只能用一次，请联系对接商务重新发送链接，打开后继续填写',
      '资料已提交，正在等待商务确认，确认后即可登录',
      '账号已停用，请联系对接商务',
    ]) {
      vi.mocked(portalLogin).mockRejectedValueOnce(new Error(msg))
      const h = await mountLogin()
      setVal(h.el, 'p-user', 's0030')
      setVal(h.el, 'p-pwd', 'RightPass1')
      await submitForm(h.el)
      expect(h.el.textContent).toContain(msg)
      expect(localStorage.getItem(SESSION_KEY)).toBeNull()
      expect(h.path()).toBe('/login')
      h.destroy()
    }
  })

  it('?redirect= 站内地址: 登录成功回原页; 改密卡路径同一落点', async () => {
    vi.mocked(portalLogin).mockResolvedValue(out(false))
    const h = await mountLogin('/login?redirect=%2Fportal%2Fsettle')
    setVal(h.el, 'p-user', 's0030')
    setVal(h.el, 'p-pwd', 'OldPass1')
    await submitForm(h.el)
    expect(h.path()).toBe('/portal/settle')
    h.destroy()

    vi.mocked(portalLogin).mockResolvedValueOnce(out(true)).mockResolvedValueOnce(out(false))
    const m = await mountLogin('/login?redirect=%2Fportal%2Fsettle')
    setVal(m.el, 'p-user', 's0030')
    setVal(m.el, 'p-pwd', 'OldPass1')
    await submitForm(m.el)
    setVal(m.el, 'p-new', 'NewPass123')
    setVal(m.el, 'p-confirm', 'NewPass123')
    await submitForm(m.el)
    expect(m.path()).toBe('/portal/settle')
    m.destroy()
  })

  it('不合格回跳 (外站 / 协议相对 / 回登录页) 照旧进 /portal', async () => {
    for (const bad of ['https://evil.example', '//evil.example', '/\\evil.example', '/login']) {
      vi.mocked(portalLogin).mockResolvedValue(out(false))
      const h = await mountLogin(`/login?redirect=${encodeURIComponent(bad)}`)
      setVal(h.el, 'p-user', 's0030')
      setVal(h.el, 'p-pwd', 'OldPass1')
      await submitForm(h.el)
      expect(h.path(), bad).toBe('/portal')
      h.destroy()
    }
  })

  it('门户守卫: 无会话访问内页 → /login?redirect=<原地址> (与主站同单源 loginRoute)', async () => {
    const { router } = await import('../portal/src/router')
    await router.push('/portal/settle?tab=bill')
    expect(router.currentRoute.value.path).toBe('/login')
    expect(router.currentRoute.value.query.redirect).toBe('/portal/settle?tab=bill')
  })
})

describe('G1 源钉: 守卫/session 键收缩 + 资料页无改密卡', () => {
  it('portal/src 全树无裸 mustChange 键残留 (后端字段名 mustChangePassword 不算)', () => {
    const files = ['router.ts', 'session.ts', 'data.ts', 'views/login/index.vue', 'views/profile/index.vue', 'views/invite/index.vue']
    for (const f of files) {
      const hits = read(`../portal/src/${f}`).match(/mustChange(?!Password)/g) ?? []
      expect(hits, f).toEqual([])
    }
  })

  it('守卫其余职责原样保留 (登录态闸/待完善钉资料页走 portalPathOff/F8 探活)', () => {
    const src = read('../portal/src/router.ts')
    expect(src).toContain('loadSession')
    expect(src).toContain('portalPathOff')
    expect(src).toContain('sessionAlive')
  })

  it('资料页无改密卡: 不再引 changePassword/警示文案, 仍挂 SupplierDetail mode=supplier', () => {
    const src = read('../portal/src/views/profile/index.vue')
    expect(src).not.toContain('changePassword')
    expect(src).not.toContain('登录密码')
    expect(src).not.toContain('更新密码')
    expect(src).toContain('<SupplierDetail')
    expect(src).toContain('mode="supplier"')
  })
})
