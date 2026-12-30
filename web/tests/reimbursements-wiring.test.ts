// 报销域只读轨接线单测 (契约 docs/api-contracts/reimbursements.md §3)
// 刀3 切片②: 发起/审批六写端点退役 (引擎链回写), 本文件只剩读轨面 —— mock 轨种子形状 +
// API 轨读端点壳换水 (B8b) 与预取失败重试 (L23)。付款动作 /api/reim/mark-paid 在 settles-wiring。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  REIMBURSEMENTS,
  REIM_API_ON,
  type Reimbursement,
} from '@/data/reimbursements'

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

describe('reimbursements 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    stubSession()
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it("'mock' 显式开关为关, 且 REIMBURSEMENTS 仍是 7 行 mock 种子", () => {
    expect(REIM_API_ON).toBe(false)
    expect(REIMBURSEMENTS).toHaveLength(7)
    expect(REIMBURSEMENTS.some((r) => r.id === 'BXMU3YPI9Q')).toBe(true)
  })

  it('只读轨零网络 (写动作已随引擎链迁走, 本域只剩读端点换水)', () => {
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

describe('reimbursements 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 假后端行: 契约 §1 聚合形状 (BXMU3YPI9Q 同源) */
  const apiRow = (): Reimbursement => ({
    id: 'BXMU3YPI9Q',
    ver: 1,
    person: '演示助理乙',
    account: 'demo_pa2',
    dept: '项目部',
    proj: '',
    projName: '',
    feeType: '非项目费用',
    amount: 100,
    state: '待财务审批',
    reason: '111',
    month: '2026-09',
    payNote: '',
    payAt: '',
    node: '',
    rdCat: '',
    rdProj: '',
    logs: [{ at: '2026-09-16 18:22:25', who: '演示助理乙', what: '发起报销申请' }],
    invFiles: [],
  })

  function fakeFetch(calls: Array<{ url: string; body?: unknown }>): ReturnType<typeof vi.fn> {
    const envelope = <T>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/reimbursements')) {
        // 行包数组键缺省 → 验 normalizeRow 兜底 (B8b 端点壳 {rows, hiddenColumns})
        const sparse = { ...apiRow(), logs: undefined, invFiles: undefined }
        return envelope({ rows: [sparse], hiddenColumns: {} })
      }
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  /** 换轨要靠「先设 env + 再动态 import」, 模块作用域的预取才会带着假 fetch 跑起来 */
  async function importApiTrack(calls: Array<{ url: string; body?: unknown }>): Promise<typeof import('@/data/reimbursements')> {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'reim')
    vi.stubGlobal('fetch', fakeFetch(calls))
    const mod = await import('@/data/reimbursements')
    await mod.ensureReimsBoot()
    return mod
  }

  it('读端点换水: mock 行清空替成后端行包, 缺省数组键兜底为 []', async () => {
    const mod = await importApiTrack([])
    expect(mod.REIM_API_ON).toBe(true)
    expect(mod.REIMBURSEMENTS).toHaveLength(1)
    expect(mod.REIMBURSEMENTS[0]?.id).toBe('BXMU3YPI9Q')
    expect(mod.REIMBURSEMENTS[0]?.logs).toEqual([])
    expect(mod.REIMBURSEMENTS[0]?.invFiles).toEqual([])
  })

  it('预取失败后挂域级错误+数组保持空, 重试落位 (L23)', async () => {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'reim')
    vi.stubGlobal('fetch', vi.fn(async () => {
      throw new Error('network down')
    }))
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    const mod = await import('@/data/reimbursements')
    await mod.ensureReimsBoot() // 失败不回落种子, 域级错误挂 BOOT_ERRORS (L23 显式警示)
    expect(warn).toHaveBeenCalled()
    const { BOOT_ERRORS } = await import('@/data/helpers') // 同一模块实例 (resetModules 后)
    expect(BOOT_ERRORS['reimbursements']).toContain('连不上服务器') // http 层折的人话, 域级错误挂出 (DataLoadBanner 消费)
    expect(mod.REIMBURSEMENTS).toHaveLength(0) // 真轨初始空, 失败不回落种子 (L23)

    // 换上可用的 fetch 再兜一次 → 换水成功
    const calls: Array<{ url: string }> = []
    vi.stubGlobal('fetch', fakeFetch(calls as Array<{ url: string; body?: unknown }>))
    await mod.ensureReimsBoot()
    expect(mod.REIMBURSEMENTS).toHaveLength(1)
    expect(BOOT_ERRORS['reimbursements']).toBeUndefined() // 落位清错误 (警示条消失)
    warn.mockRestore()
  })
})
