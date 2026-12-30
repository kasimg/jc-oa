// 项目状态逆流转 (2026-12-18): 仅已收款→执行中; 权限点 status.recycle; 同月重复只提示不拦;
// 双轨测试: biz 纯函数 + mock 轨写 + API 轨请求形状/响应重注。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省=全实 API, 静态导入数据模块前显式钉 mock 轨 (照 projects-wiring.test.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { PROJECTS, type Project } from '@/data/projects'
import { recycleProject } from '@/data/projectRecycle'
import { PROJ_RECYCLE_ACT, PROJ_RECYCLE_POINT, canRecycleEdge, recycleTimesThisMonth } from '@/biz/proj'

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

describe('canRecycleEdge: 已收款 + status.recycle 才显「回到执行中」钮', () => {
  it('权限点词面与后端同源', () => {
    expect(PROJ_RECYCLE_POINT).toBe('status.recycle')
    expect(PROJ_RECYCLE_ACT).toBe('状态逆流转')
  })

  it('只放行已收款; 其余态持点也不显, 已收款无点也不显', () => {
    const hold = (pt: string): boolean => pt === 'status.recycle'
    expect(canRecycleEdge('已收款', hold)).toBe(true)
    expect(canRecycleEdge('已收款', () => false)).toBe(false)
    expect(canRecycleEdge('已终止', hold)).toBe(false)
    for (const s of ['试标中', '执行中', '已验收', '已对账', '已开票'] as const) {
      expect(canRecycleEdge(s, hold)).toBe(false)
    }
  })
})

describe('recycleTimesThisMonth: 同自然月逆流转次数 (供弹窗追加提示)', () => {
  it('只数本月 act=状态逆流转 的留痕, 跨月/其它动作不算', () => {
    const logs = [
      { at: '2026-12-18 09:00:00', act: '状态逆流转' },
      { at: '2026-12-01 09:00:00', act: '状态推进' },
      { at: '2026-11-30 23:59:59', act: '状态逆流转' },
      { at: '2026-12-20 10:00:00', act: '状态逆流转' },
    ]
    expect(recycleTimesThisMonth(logs, '2026-12')).toBe(2)
    expect(recycleTimesThisMonth(logs, '2026-11')).toBe(1)
    expect(recycleTimesThisMonth(logs, '2027-01')).toBe(0)
  })
})

describe('projects 数据层 mock 轨 recycle', () => {
  beforeEach(() => {
    stubSession()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('已收款→执行中 + 留痕; 空白原因 PRJ-0069 文案; 非已收款拒绝', async () => {
    const row = PROJECTS.find((p) => p.id === 'PRJ-D103')!
    expect(row.state).toBe('已收款')
    const logsBefore = row.logs.length
    await expect(recycleProject(row.id, '  ')).rejects.toThrow('回到执行中必须填原因')
    await recycleProject(row.id, ' 10 月结算完成 ')
    expect(row.state).toBe('执行中')
    expect(row.logs[0]).toMatchObject({
      act: '状态逆流转', who: '管理员', detail: '已收款 → 执行中（10 月结算完成）',
    })
    row.state = '已收款'
    row.logs.splice(0, row.logs.length - logsBefore)
    const running = PROJECTS.find((p) => p.id === 'PMU4WH0QV')!
    await expect(recycleProject(running.id, 'x')).rejects.toThrow('状态不能推进')
  })
})

describe('projects 数据层 API 轨 recycle', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  const apiRow = (): Project => ({
    id: 'PMU446KKY', name: '声谷·智能标注一期', pm: '沈枭雄', state: '已收款', customer: '1',
    customerName: '声谷传媒有限公司', customerShort: '声谷传媒', started: '2026-09-10', deadline: '',
    accuracy: 98, createdAt: '2026-09-16 21:06:04', parties: [], pricing: [], stages: [], tags: [],
    insiders: 4, logs: [], daily: [],
  })

  function fakeFetch(calls: Array<{ url: string; body?: unknown }>): ReturnType<typeof vi.fn> {
    const envelope = <T>(data: T): { ok: boolean; json: () => Promise<{ code: string; message: string; data: T }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/projects')) {
        return envelope({ rows: [apiRow()], hiddenColumns: {} })
      }
      if (url.endsWith('/api/project/recycle')) {
        return envelope({
          ...apiRow(), state: '执行中',
          logs: [{ at: '2026-12-18 10:00:00', act: '状态逆流转', who: '管理员', detail: '已收款 → 执行中（10 月结算完成）' }],
        })
      }
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  async function importApiTrack(
    calls: Array<{ url: string; body?: unknown }>,
  ): Promise<{ recycleProject: typeof recycleProject; PROJECTS: Project[] }> {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'proj')
    vi.stubGlobal('fetch', fakeFetch(calls))
    const mod = await import('@/data/projectRecycle')
    const projects = await import('@/data/projects')
    await projects.ensureProjectsBoot()
    return { recycleProject: mod.recycleProject, PROJECTS: projects.PROJECTS }
  }

  it('POST /api/project/recycle: 请求体去空白 + 响应行重注; 空原因本地先拦', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    await expect(mod.recycleProject('PMU446KKY', '  ')).rejects.toThrow('回到执行中必须填原因')
    expect(calls).toHaveLength(0)
    const row = await mod.recycleProject('PMU446KKY', ' 10 月结算完成 ')
    expect(calls.at(-1)).toEqual({
      url: '/api/project/recycle',
      body: { id: 'PMU446KKY', reason: '10 月结算完成' },
    })
    expect(row.state).toBe('执行中')
    expect(mod.PROJECTS[0]?.state).toBe('执行中')
  })
})