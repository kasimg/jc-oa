// @vitest-environment jsdom
// 刷新回灌回归钉 (权限刷新生效刀 2026-10-20): 刷新时重拉 /me 刷 can —— 权限变更刷新即生效免重登;
// 失败不分错误类一律作废会话 (拷问 Q4); mock 轨/无会话直通零变化。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

const SESSION_KEY = 'oa-copy.session'
/** 旧快照: can 里没有 kbfile.upload (补键前登录拍的照片)
 *  非管理员 fixture: 管理员会话 (menus 含 '*') 现由 isAdmin 恒放行, 逐点 can 快照只对普通角色有意义 */
const STALE = { user: 'zhoumin', name: '周敏', role: '财务', can: ['dashboard'], menus: ['kb'], scope: 'all', money: true }

const ok = <T>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: '成功', data }) })

async function loadStore(): Promise<ReturnType<(typeof import('@/stores/auth'))['useAuthStore']>> {
  const { useAuthStore } = await import('@/stores/auth')
  return useAuthStore()
}

describe('刷新回灌 (API 轨)', () => {
  beforeEach(() => {
    localStorage.removeItem(SESSION_KEY)
    vi.resetModules()
    vi.unstubAllEnvs()
    vi.unstubAllGlobals()
    vi.stubEnv('VITE_API_DOMAINS', 'auth')
    setActivePinia(createPinia())
  })

  it('刷新重拉 /me: 旧 can 换新且落盘同步 —— 权限变更刷新即生效', async () => {
    localStorage.setItem(SESSION_KEY, JSON.stringify(STALE))
    const calls: string[] = []
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      calls.push(url)
      return ok({
        user: { id: 42, username: 'zhoumin', displayName: '周敏' },
        role: { code: 'finance', name: '财务', can: ['dashboard', 'kbfile.upload'], menus: ['kb'], scope: 'all', money: true },
      })
    }))
    const store = await loadStore()
    expect(store.hasPoint('kbfile.upload')).toBe(false)

    await store.refresh()

    expect(calls).toEqual(['/api/sysadmin/me'])
    expect(store.hasPoint('kbfile.upload')).toBe(true)
    expect(store.account?.id).toBe('42')
    expect(JSON.parse(localStorage.getItem(SESSION_KEY) ?? '{}')).toMatchObject({ id: '42' })
    expect(JSON.parse(localStorage.getItem(SESSION_KEY) ?? '{}').can).toContain('kbfile.upload')
  })

  it('回灌失败 (非 401) 一律作废会话 (Q4 定案): 清本地不上抛, 守卫见空会话回登录', async () => {
    localStorage.setItem(SESSION_KEY, JSON.stringify(STALE))
    vi.stubGlobal('fetch', vi.fn(async () => {
      throw new TypeError('network down')
    }))
    const store = await loadStore()

    await expect(store.refresh()).resolves.toBeUndefined()
    expect(store.account).toBeNull()
    expect(localStorage.getItem(SESSION_KEY)).toBeNull()
  })

  it('mock 轨直通: 不发 /me, 会话原样 (该轨零变化)', async () => {
    vi.stubEnv('VITE_API_DOMAINS', 'mock')
    localStorage.setItem(SESSION_KEY, JSON.stringify(STALE))
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      throw new Error(`mock 轨不应发请求: ${url}`)
    }))
    const store = await loadStore()

    await store.refresh()
    expect(JSON.parse(localStorage.getItem(SESSION_KEY) ?? '{}')).toEqual(STALE)
  })
})
