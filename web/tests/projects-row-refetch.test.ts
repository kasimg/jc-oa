// 读模型三刀 K2: 详情单行重取 fetchProjectRow —— GET /api/project/{id} 壳 {rows:[单行], hiddenColumns}
// 响应行 applyProjectRow 定点重注 (写后重注同路径); mock 轨零网络; 行不可见/不存在 (PRJ-0001) 抛人话错误。
// 注意: 不静态 import 任何 data 模块 (顶层静态 import 会以全实 API 档自发预取), 全走动态 import。
import { afterEach, describe, expect, it, vi } from 'vitest'

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

const envelope = <T,>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } =>
  ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })

const failEnvelope = (code: string, message: string): { ok: boolean, json: () => Promise<{ code: string, message: string, data: null }> } =>
  ({ ok: true, json: async () => ({ code, message, data: null }) })

const row = (over: Record<string, unknown> = {}): Record<string, unknown> =>
  ({ id: 'project-20261019-2', name: '单行重取演示', createdAt: '2026-10-19 10:00', ...over })

/** 进入 proj 域 API 轨实例: /api/projects 换水给空集 (聚焦单行轨), /api/project/<id> 由 extra/default 接 */
async function importProjTrack(
  rows: Record<string, unknown>[],
  extra?: (url: string) => { ok: boolean, json: () => Promise<unknown> } | undefined,
): Promise<typeof import('@/data/projects')> {
  stubSession()
  vi.resetModules()
  vi.stubEnv('VITE_API_DOMAINS', 'proj')
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    if (url.endsWith('/api/projects')) return envelope({ rows: [], hiddenColumns: {} })
    if (url.includes('/api/project/')) {
      return extra?.(url) ?? envelope({ rows: JSON.parse(JSON.stringify(rows)), hiddenColumns: {} })
    }
    return envelope({})
  }))
  return await import('@/data/projects')
}

describe('fetchProjectRow: K2 详情单行重取', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.restoreAllMocks()
  })

  it('API 轨: 真发 /api/project/{id}, 响应行定点重注 (未命中 unshift / 命中 splice 换新)', async () => {
    const mod = await importProjTrack([row()])
    await mod.fetchProjectRow('project-20261019-2')
    const calls = vi.mocked(fetch).mock.calls.map((c) => c[0])
    expect(calls).toContain('/api/project/project-20261019-2') // 单行端点真发
    expect(mod.PROJECTS).toHaveLength(1)
    expect(mod.PROJECTS[0]!.name).toBe('单行重取演示')

    // 命中已注入的行 → 整行 splice 换新 (引用换新, 视图 computed 自然重算)
    const mod2 = await importProjTrack([row({ name: '维护后的名称' })])
    await mod2.fetchProjectRow('project-20261019-2')
    expect(mod2.PROJECTS).toHaveLength(1)
    expect(mod2.PROJECTS[0]!.name).toBe('维护后的名称')
  })

  it('壳 hiddenColumns.projects 记入 PROJ_HIDDEN_FIELDS (P3 收支卡减行数据源)', async () => {
    const mod = await importProjTrack([row()], () => envelope({
      rows: [row()],
      hiddenColumns: { projects: ['ar', 'ap'] },
    }))
    await mod.fetchProjectRow('project-20261019-2')
    expect(mod.PROJ_HIDDEN_FIELDS['project-20261019-2']).toEqual(['ar', 'ap'])
  })

  it('壳缺 hiddenColumns: 记空集 (= 全可见, mock 轨同语义)', async () => {
    const mod = await importProjTrack([row()])
    await mod.fetchProjectRow('project-20261019-2')
    expect(mod.PROJ_HIDDEN_FIELDS['project-20261019-2']).toEqual([])
  })

  it('行不可见/不存在 (PRJ-0001 envelope): 抛人话错误且不重注', async () => {
    const mod = await importProjTrack([], () => failEnvelope('PRJ-0001', '项目不存在或已删除'))
    await expect(mod.fetchProjectRow('project-404')).rejects.toThrow('项目不存在或已删除')
    expect(mod.PROJECTS).toHaveLength(0)
  })
})
