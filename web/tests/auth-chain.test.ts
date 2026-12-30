// @vitest-environment jsdom
// 登录链双轨单测 (契约 docs/api-contracts/auth.md §1-A/§3-6)
// mock 轨: 本地表 + oa@2026, 零网络; API 轨: /api/auth/login 建会话 → /api/sysadmin/me 取中文角色名,
// 首登强制改密 (mustChangePassword) 不写会话、由登录页切改密卡。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

const SESSION_KEY = 'oa-copy.session'

async function loadStore(): Promise<ReturnType<(typeof import('@/stores/auth'))['useAuthStore']>> {
  const { useAuthStore } = await import('@/stores/auth')
  return useAuthStore()
}

describe("登录链 mock 轨 ('mock' 显式)", () => {
  beforeEach(() => {
    localStorage.removeItem(SESSION_KEY)
    setActivePinia(createPinia())
  })

  it('口令正确才写会话, 三键形状与路由闸口一致', async () => {
    const authModule = await import('@/data/auth')
    expect(authModule.AUTH_API_ON).toBe(false)
    const store = await loadStore()

    expect(store.login('admin', 'wrong')).toBeNull()
    expect(localStorage.getItem(SESSION_KEY)).toBeNull()

    const hit = store.login('admin', 'oa@2026')
    expect(hit).toEqual({ user: 'admin', name: '管理员', role: '管理员' })
    expect(JSON.parse(localStorage.getItem(SESSION_KEY) ?? '{}')).toEqual(hit)

    store.logout()
    expect(store.account).toBeNull()
    expect(localStorage.getItem(SESSION_KEY)).toBeNull()
  })
})

describe('登录链 API 轨', () => {
  const ok = <T>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: '成功', data }) })

  beforeEach(() => {
    localStorage.removeItem(SESSION_KEY)
    vi.resetModules()
    vi.unstubAllEnvs()
    vi.unstubAllGlobals()
    vi.stubEnv('VITE_API_DOMAINS', 'auth')
    setActivePinia(createPinia())
  })

  it('普通登录: 串两个接口, 会话取 /sysadmin/me 的中文角色名', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/auth/login')) {
        return ok({ id: '7', username: 'admin', nickname: '管理员', mustChangePassword: false, permissions: ['*'] })
      }
      if (url.endsWith('/api/sysadmin/me')) {
        return ok({ user: { id: 7, username: 'admin', displayName: '管理员' }, role: { code: 'admin', base: 'admin', name: '管理员' } })
      }
      throw new Error(`未预置的 URL: ${url}`)
    }))
    const store = await loadStore()
    const out = await store.loginApi('admin', 'DevSmoke123')

    expect(calls).toEqual([
      { url: '/api/auth/login', body: { username: 'admin', password: 'DevSmoke123' } },
      { url: '/api/sysadmin/me', body: undefined },
    ])
    expect(out.mustChangePassword).toBe(false)
    // id/base 采集回归钉 (2026-12-17 根目录密码刀): 会话带 user.id (行级本人判定) 与 role.base (管理员口径)
    expect(out.account).toEqual({ user: 'admin', name: '管理员', role: '管理员', id: '7', base: 'admin' })
    expect(JSON.parse(localStorage.getItem(SESSION_KEY) ?? '{}')).toEqual(out.account)
  })

  it('首登强制改密: 不写会话、不拉 /me (后端会 403), 登录页据此切卡', async () => {
    const calls: string[] = []
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      calls.push(url)
      return ok({ id: '1', username: 'demo.new', nickname: '演示新建', mustChangePassword: true, permissions: [] })
    }))
    const store = await loadStore()
    const out = await store.loginApi('demo.new', 'DevSmoke123')

    expect(out).toEqual({ account: null, mustChangePassword: true })
    expect(calls).toEqual(['/api/auth/login'])
    expect(localStorage.getItem(SESSION_KEY)).toBeNull()
  })

  it('凭证错走 envelope 文案上抛; 改密请求体照 §1-A', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/auth/password')) return ok(null)
      return { ok: true, json: async () => ({ code: 'SYS-0001', message: '账号或密码不正确', data: null }) }
    }))
    const auth = await import('@/data/auth')
    const store = await loadStore()

    await expect(store.loginApi('admin', 'bad')).rejects.toThrow('账号或密码不正确')
    await auth.apiChangePassword('DevSmoke123', 'MyNewPass1')
    expect(calls.at(-1)).toEqual({
      url: '/api/auth/password',
      body: { oldPassword: 'DevSmoke123', newPassword: 'MyNewPass1' },
    })
  })

  it('L25 兜底收紧: /me 回灌失败登录作废 —— rejects 且不写会话 (不再退登录身份)', async () => {
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      if (url.endsWith('/api/auth/login')) {
        return ok({ id: '7', username: 'admin', nickname: '管理员', mustChangePassword: false, permissions: ['*'] })
      }
      throw new TypeError('network down')
    }))
    const store = await loadStore()

    await expect(store.loginApi('admin', 'DevSmoke123')).rejects.toThrow('权限上下文读取失败')
    expect(localStorage.getItem(SESSION_KEY)).toBeNull()
  })
})
