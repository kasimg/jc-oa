// 项目供应商解除挂载 (ADR-0014): mock 轨删挂载 + 留痕, API 轨请求形状/响应重注, 原因必填本地先拦。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { PROJECTS, type Project } from '@/data/projects'
import { removeParty } from '@/data/projectPartyRemove'

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

describe('projects 数据层 mock 轨 removeParty', () => {
  beforeEach(() => { stubSession() })
  afterEach(() => { vi.unstubAllGlobals() })

  it('原因必填; 移除挂载并写留痕; 未挂供应商报错; 其它供应商不受影响', async () => {
    const row = PROJECTS.find((p) => p.id === 'PRJ-D101') as Project
    const target = row.parties[0]!
    const keep = row.parties[1]!
    const logsBefore = row.logs.length
    try {
      await expect(removeParty(row.id, target.sup, '测试供应商', '  ')).rejects.toThrow('移除供应商原因为必填')
      await removeParty(row.id, target.sup, '测试供应商', ' 加错供应商 ')
      expect(row.parties.map((q) => q.sup)).toEqual([keep.sup])
      expect(row.logs[0]).toMatchObject({
        act: '移除供应商', who: '管理员', detail: `测试供应商：${target.items.length} 条价格条目（加错供应商）`,
      })
      await expect(removeParty(row.id, target.sup, '测试供应商', 'x')).rejects.toThrow('该供应商不在本项目')
    } finally {
      row.parties.splice(0, row.parties.length, target, keep)
      row.logs.splice(0, row.logs.length - logsBefore)
    }
  })
})

describe('projects 数据层 API 轨 removeParty', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  const apiRow = (): Project => ({
    id: 'PMU446KKY', name: '声谷·智能标注一期', pm: '沈枭雄', state: '执行中', customer: '1',
    customerName: '声谷传媒有限公司', customerShort: '声谷传媒', started: '2026-09-10', deadline: '',
    accuracy: 98, createdAt: '2026-09-16 21:06:04', parties: [], pricing: [], stages: [], tags: [],
    insiders: 4, logs: [], daily: [],
  })

  function fakeFetch(calls: Array<{ url: string; body?: unknown }>): ReturnType<typeof vi.fn> {
    const envelope = <T>(data: T): { ok: boolean; json: () => Promise<{ code: string; message: string; data: T }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/projects')) return envelope({ rows: [apiRow()], hiddenColumns: {} })
      if (url.endsWith('/api/project/party-remove')) return envelope(apiRow())
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  it('POST /api/project/party-remove: 请求体去空白 + 响应行重注; 空原因本地先拦', async () => {
    stubSession()
    const calls: Array<{ url: string; body?: unknown }> = []
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'proj')
    vi.stubGlobal('fetch', fakeFetch(calls))
    const mod = await import('@/data/projectPartyRemove')
    const projects = await import('@/data/projects')
    await projects.ensureProjectsBoot()
    calls.length = 0
    await expect(mod.removeParty('PMU446KKY', 'S-1', '供应商', ' ')).rejects.toThrow('移除供应商原因为必填')
    expect(calls).toHaveLength(0)
    const row = await mod.removeParty('PMU446KKY', 'S-1', '供应商', ' 加错供应商 ')
    expect(calls.at(-1)).toEqual({
      url: '/api/project/party-remove',
      body: { id: 'PMU446KKY', sup: 'S-1', reason: '加错供应商' },
    })
    expect(row.id).toBe('PMU446KKY')
    expect(projects.PROJECTS[0]?.id).toBe('PMU446KKY')
  })
})
