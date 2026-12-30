// @vitest-environment jsdom
// 切页软刷新回归钉 (2026-11-08 刀1): visibilitychange 切回页签重拉 /me 刷权限快照 —— 后端改
// 权限最多隔一次切页即生效免 F5; 60s 节流; 失败静默保旧快照不清会话 (与冷启 refresh 的 Q4
// 语义刻意两分: 网络抖动不该把在线用户踢下线); mock 轨直通零变化。
// 事件→refreshSoft 的接线在 main.ts (挂 document listener), 胶水层不入单测 (import main.ts
// 会拉起整个 app), 词面钉保接线存在 (末 describe)。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

const SESSION_KEY = 'oa-copy.session'
/** 旧快照: can 里没有 kbfile.upload (管理员刚补的授权)
 *  非管理员 fixture: 管理员会话 (menus 含 '*') 现由 isAdmin 恒放行, 逐点 can 快照只对普通角色有意义 */
const STALE = { user: 'zhoumin', name: '周敏', role: '财务', can: ['dashboard'], menus: ['kb'], scope: 'all', money: true }
const FRESH = {
  user: { username: 'zhoumin', displayName: '周敏' },
  role: { code: 'finance', name: '财务', can: ['dashboard', 'kbfile.upload'], menus: ['kb'], scope: 'all', money: true },
}

const ok = <T>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: '成功', data }) })

async function loadStore(): Promise<ReturnType<(typeof import('@/stores/auth'))['useAuthStore']>> {
  const { useAuthStore } = await import('@/stores/auth')
  return useAuthStore()
}

describe('切页软刷新 (API 轨)', () => {
  beforeEach(() => {
    localStorage.removeItem(SESSION_KEY)
    vi.resetModules()
    vi.unstubAllEnvs()
    vi.unstubAllGlobals()
    vi.stubEnv('VITE_API_DOMAINS', 'auth')
    vi.useFakeTimers({ now: new Date('2026-11-08T10:00:00Z') })
    setActivePinia(createPinia())
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('切回页签重拉 /me: 旧 can 换新且落盘同步 —— 改权限最多隔一次切页即生效', async () => {
    localStorage.setItem(SESSION_KEY, JSON.stringify(STALE))
    const calls: string[] = []
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      calls.push(url)
      return ok(FRESH)
    }))
    const store = await loadStore()
    expect(store.hasPoint('kbfile.upload')).toBe(false)

    await store.refreshSoft()

    expect(calls).toEqual(['/api/sysadmin/me'])
    expect(store.hasPoint('kbfile.upload')).toBe(true)
    expect(JSON.parse(localStorage.getItem(SESSION_KEY) ?? '{}').can).toContain('kbfile.upload')
  })

  it('60s 节流: 落位后窗口内不重发, 过窗重发 —— 防高频 alt-tab 抖动', async () => {
    localStorage.setItem(SESSION_KEY, JSON.stringify(STALE))
    const calls: string[] = []
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      calls.push(url)
      return ok(FRESH)
    }))
    const store = await loadStore()

    await store.refreshSoft()
    expect(calls.length).toBe(1)

    vi.setSystemTime(new Date('2026-11-08T10:00:30Z')) // +30s: 窗口内
    await store.refreshSoft()
    expect(calls.length).toBe(1)

    vi.setSystemTime(new Date('2026-11-08T10:01:01Z')) // +61s: 过窗
    await store.refreshSoft()
    expect(calls.length).toBe(2)
  })

  it('失败静默保旧快照 (与冷启 refresh 的 Q4 语义两分): 不清会话, 落位不推进, 下次切页重试', async () => {
    localStorage.setItem(SESSION_KEY, JSON.stringify(STALE))
    let calls = 0
    vi.stubGlobal('fetch', vi.fn(async () => {
      calls += 1
      throw new TypeError('network down')
    }))
    const store = await loadStore()

    await store.refreshSoft()

    expect(calls).toBe(1)
    expect(store.account).not.toBeNull()
    expect(JSON.parse(localStorage.getItem(SESSION_KEY) ?? '{}')).toEqual(STALE)

    await store.refreshSoft() // 失败没推进落位时刻 → 不节流, 下次切页自然重试
    expect(calls).toBe(2)
    expect(JSON.parse(localStorage.getItem(SESSION_KEY) ?? '{}')).toEqual(STALE)
  })

  it('无会话直通: 不发请求 (登录前切页签零动作)', async () => {
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      throw new Error(`无会话不应发请求: ${url}`)
    }))
    const store = await loadStore()

    await expect(store.refreshSoft()).resolves.toBeUndefined()
  })

  it('mock 轨直通: 不发 /me, 会话原样 (该轨零变化)', async () => {
    vi.stubEnv('VITE_API_DOMAINS', 'mock')
    localStorage.setItem(SESSION_KEY, JSON.stringify(STALE))
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      throw new Error(`mock 轨不应发请求: ${url}`)
    }))
    const store = await loadStore()

    await store.refreshSoft()
    expect(JSON.parse(localStorage.getItem(SESSION_KEY) ?? '{}')).toEqual(STALE)
  })
})

describe('main.ts 接线钉 (词面)', () => {
  it('main.ts 必须挂 visibilitychange → refreshSoft 接线 (撤接线即红)', () => {
    // vitest root = web/, 相对 cwd 读 (jsdom 环境 import.meta.url 非 file 协议)
    const main = readFileSync(join(process.cwd(), 'src/main.ts'), 'utf8')
    expect(main).toContain("addEventListener('visibilitychange'")
    expect(main).toContain('refreshSoft()')
  })
})
