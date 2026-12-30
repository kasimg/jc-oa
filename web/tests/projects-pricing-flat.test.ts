// 计价配置回旧版 (2026-12-16): 平铺表单数据层 — biz 单源 (客户环节分块/并集/重叠/校验/平铺写链/平铺读视图/
// 行锁/自定义维度) + data 层 create/update 发 customerStages/pricingRows (API 轨 DTO 形状) 与 mock 落盘。
// 口径锚点: docs/任务计划-计价配置回旧版-2026-12-16.md §3.1/§3.2/§3.3
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  flatPricingMissing, flatPricingWrite, flatRowsOf, isCustomDimProject, pricingRowLocked,
  projectEst, projSupplierPeople, stageOverlap, unionStages,
  type CustomerStageDef,
} from '@/biz/pricing'
import { PRICING_CONFIG } from '@/data/pricingConfig'
import { PROJECTS, createProject, updateProject, type ProjBaseInput, type ProjPricingRow, type Project } from '@/data/projects'

stubSession()

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

const DEFS: CustomerStageDef[] = [
  { id: 'S1', name: '标+检', stages: ['标', '检'] },
  { id: 'S2', name: '复检', stages: ['复检'] },
  { id: 'S3', name: '共享检', stages: ['检', '验收'] },
]

/** 平铺行工厂: stages 逐格带 ap/doneManual */
function row(over: Partial<ProjPricingRow> = {}): ProjPricingRow {
  return {
    customerStageId: 'S1', customerStageName: '标+检', type: '语音', unit: '条', queue: '加急',
    ar: 10, est: 100, people: 12, remark: '备注', stages: [{ stage: '标', ap: 6, doneManual: 30 }, { stage: '检', ap: 4, doneManual: 20 }],
    ...over,
  }
}

describe('客户环节多选: 并集保序 + 重叠查重 (Q13/Q17)', () => {
  it('stages = 所选客户环节执行环节并集, 去重保序 (重复并集去重)', () => {
    expect(unionStages(['S2', 'S1'], DEFS)).toEqual(['复检', '标', '检'])
    expect(unionStages(['S1', 'S2'], DEFS)).toEqual(['标', '检', '复检'])
    expect(unionStages(['X'], [{ id: 'X', name: '重', stages: ['标', '标'] }])).toEqual(['标'])
  })
  it('共享执行环节的客户环节不能同时选: 返回冲突项与共享环节; 无冲突返回 null', () => {
    expect(stageOverlap(['S1'], DEFS)).toBeNull()
    expect(stageOverlap(['S1', 'S2'], DEFS)).toBeNull()
    expect(stageOverlap(['S1', 'S3'], DEFS)).toEqual({ aId: 'S1', aName: '标+检', bId: 'S3', bName: '共享检', stage: '检' })
  })
})

describe('flatPricingMissing 判定单源 (PRJ-0040/0043/队列过长/备注过长)', () => {
  const nameOf = (id: string): string => DEFS.find((d) => d.id === id)?.name ?? id
  it('合法行通过', () => {
    expect(flatPricingMissing([row()], nameOf)).toEqual([])
  })
  it('数据类型/单位必填', () => {
    const msgs = flatPricingMissing([row({ type: '', unit: '' })], nameOf)
    expect(msgs).toContain('第 1 条计价行未填写数据类型')
    expect(msgs).toContain('第 1 条计价行未填写计价单位')
  })
  it('同块重复按 数据类型+单位+队列+备注 判 (PRJ-0043 同口径); 队列/备注不同放行; 不同块放行', () => {
    expect(flatPricingMissing([row(), row()], nameOf)).toEqual(['客户环节「标+检」中「语音 · 条 · 队列：加急 · 备注：备注」重复'])
    expect(flatPricingMissing([row({ remark: ' 备注 ' }), row()], nameOf)).toEqual(['客户环节「标+检」中「语音 · 条 · 队列：加急 · 备注：备注」重复'])
    expect(flatPricingMissing([row(), row({ remark: '单镜头' })], nameOf)).toEqual([])
    expect(flatPricingMissing([row(), row({ remark: '多镜头' })], nameOf)).toEqual([])
    expect(flatPricingMissing([row(), row({ queue: '普通' })], nameOf)).toEqual([])
    expect(flatPricingMissing([row(), row({ customerStageId: 'S2', customerStageName: '复检' })], nameOf)).toEqual([])
  })
  it('队列超 100 字 → 队列过长; 备注超 500 字 → 备注过长', () => {
    expect(flatPricingMissing([row({ queue: 'x'.repeat(101) })], nameOf).length).toBeGreaterThan(0)
    expect(flatPricingMissing([row({ queue: 'x'.repeat(101) })], nameOf).every((m) => m === '队列过长')).toBe(true)
    expect(flatPricingMissing([row({ queue: 'x'.repeat(100) })], nameOf)).toEqual([])
    expect(flatPricingMissing([row({ remark: 'x'.repeat(501) })], nameOf).every((m) => m === '备注过长')).toBe(true)
  })
})

describe('flatPricingWrite: 平铺入参 → 三层行 (mock 轨, 服务端同口径)', () => {
  it('§3.1 例子: 客户环节 [标+检] 一行语音×条 → 标/检两执行环节行, 各映射一条组合行带 AP/done, 共用字段复制', () => {
    const r = flatPricingWrite(['S1'], DEFS, [row()])
    expect(r.stages).toEqual(['标', '检'])
    expect(r.lines.map((l) => l.stage)).toEqual(['标', '检'])
    expect(r.lines[0]?.combos[0]).toMatchObject({
      vals: { data_type: '语音', unit: '条' }, est: 0, ap: 6, doneManual: 30, done: 30,
      queue: '加急', ar: null, people: 0, remark: '备注',
    })
    expect(r.lines[1]?.combos[0]).toMatchObject({ vals: { data_type: '语音', unit: '条' }, ap: 4, doneManual: 20, done: 20 })
    // 平铺读视图: 一行带两格执行环节 (comboId 指回组合行; 明细独立)
    expect(r.pricingRows[0]?.stages[0]).toMatchObject({
      stage: '标', comboId: r.lines[0]?.combos[0]?.id, ap: 6, baseDone: 0, doneManual: 30, done: 30,
    })
    expect(r.pricingRows[0]?.stages[1]).toMatchObject({
      stage: '检', comboId: r.lines[1]?.combos[0]?.id, ap: 4, baseDone: 0, doneManual: 20, done: 20,
    })
    expect(r.pricingRows[0]?.ar).toBe(10)
    expect(r.pricingRows[0]?.est).toBe(100)
    expect(r.pricingRows[0]?.people).toBe(12)
    expect(r.lines[1]?.combos[0]?.queue).toBe('加急')
  })

  it('多块: [标+检, 复检] 块序=勾选顺序, 平铺读回两块按顺序', () => {
    const r = flatPricingWrite(['S1', 'S2'], DEFS, [row(), row({ customerStageId: 'S2', customerStageName: '复检', type: '文本', unit: '篇', ar: 5, stages: [{ stage: '复检', ap: 3, doneManual: 0 }] })])
    expect(r.stages).toEqual(['标', '检', '复检'])
    expect(r.pricingRows.map((x) => x.customerStageId)).toEqual(['S1', 'S2'])
    expect(r.pricingRows[1]?.stages.map((s) => s.stage)).toEqual(['复检'])
    expect(r.ar).toBe(10)
  })

  it('平铺保存保留已有组合行 id 与 baseDone (按 line + 因子元组匹配, id 不丢)', () => {
    const first = flatPricingWrite(['S1'], DEFS, [row()])
    first.lines[0]!.combos[0]!.baseDone = 50
    first.lines[0]!.combos[0]!.done = 80
    const next = flatPricingWrite(['S1'], DEFS, [row({ stages: [{ stage: '标', ap: 7, doneManual: 30 }, { stage: '检', ap: 4, doneManual: 20 }] })], first.lines)
    expect(next.lines[0]?.combos[0]).toMatchObject({ id: first.lines[0]?.combos[0]?.id, baseDone: 50, doneManual: 30, ap: 7, done: 80 })
    // 订单变体: 换类型 = 未命中旧组合行, baseDone 归 0
    const changed = flatPricingWrite(['S1'], DEFS, [row({ type: '文本' })], first.lines)
    expect(changed.lines[0]?.combos[0]).toMatchObject({ baseDone: 0, doneManual: 30, done: 30 })
  })

  it('改备注/队列带 comboId 原地更新: 组合行 id 与 baseDone 不丢, 平铺读回两条不合并', () => {
    const first = flatPricingWrite(['S1'], DEFS, [row({ remark: '单镜头' })])
    const id0 = first.lines[0]!.combos[0]!.id
    first.lines[0]!.combos[0]!.baseDone = 50
    const id1 = first.lines[1]!.combos[0]!.id
    const next = flatPricingWrite(['S1'], DEFS, [row({
      remark: '单镜头-4K', queue: '改队列',
      stages: [
        { stage: '标', ap: 6, doneManual: 30, comboId: id0 },
        { stage: '检', ap: 4, doneManual: 20, comboId: id1 },
      ],
    })], first.lines)
    expect(next.lines[0]?.combos[0]).toMatchObject({ id: id0, baseDone: 50, remark: '单镜头-4K', queue: '改队列' })
    expect(next.lines[1]?.combos[0]).toMatchObject({ id: id1, remark: '单镜头-4K', queue: '改队列' })
    expect(next.pricingRows).toHaveLength(1)
    expect(next.pricingRows[0]?.remark).toBe('单镜头-4K')
  })

  it('同环节同类型/单位但备注不同 (单镜头 20 / 多镜头 24): 两条合法条目, 读侧不合并', () => {
    const r = flatPricingWrite(['S1'], DEFS, [
      row({ remark: '单镜头', stages: [{ stage: '标', ap: 20, doneManual: 0 }, { stage: '检', ap: 20, doneManual: 0 }] }),
      row({ remark: '多镜头', stages: [{ stage: '标', ap: 24, doneManual: 0 }, { stage: '检', ap: 24, doneManual: 0 }] }),
    ])
    expect(r.lines[0]?.combos).toHaveLength(1)
    expect(r.lines[1]?.combos).toHaveLength(1)
    expect(r.pricingRows).toHaveLength(2)
    expect(r.pricingRows.map((x) => x.remark)).toEqual(['单镜头', '多镜头'])
    const p = { pricing: r.pricing, lines: r.lines, pricingRows: r.pricingRows } as unknown as Project
    expect(projectEst(p)).toBe(200)
  })

  it('共用字段汇总按逻辑行去重 (项目层 预估量/人数 不因环节数翻倍)', () => {
    const r = flatPricingWrite(['S1'], DEFS, [row()])
    const p = { pricing: r.pricing, lines: r.lines, pricingRows: r.pricingRows } as unknown as Project
    expect(r.lines).toHaveLength(2)
    expect(projectEst(p)).toBe(100)
    expect(projSupplierPeople(p)).toBe(12)
  })

  it('ap 留空 = 价未定 (null)', () => {
    const r = flatPricingWrite(['S1'], DEFS, [row({ stages: [{ stage: '标', ap: null, doneManual: 0 }, { stage: '检', ap: '', doneManual: 0 }] })])
    expect(r.pricingRows[0]?.stages[0]?.ap).toBeNull()
    expect(r.pricingRows[0]?.stages[1]?.ap).toBeNull()
  })
})

describe('行锁 (PRJ-0044) 与自定义维度 (PRJ-0062)', () => {
  const proj = (over: Partial<Project> = {}): Project => ({
    id: 'P1', name: 'p', pm: '', state: '执行中', customer: '', started: '', deadline: '', accuracy: '',
    createdAt: '', parties: [], pricing: [], stages: [], tags: [], insiders: 0, logs: [], ...over,
  })
  const zero = (type: string): ProjPricingRow => row({
    type, stages: [{ stage: '标', ap: 6, doneManual: 0 }, { stage: '检', ap: 4, doneManual: 0 }],
  })
  it('任一环节组合行有完成量 → 行锁', () => {
    const r = flatPricingWrite(['S1'], DEFS, [zero('语音')])
    const p = proj({ pricingRows: r.pricingRows, lines: r.lines })
    expect(pricingRowLocked(p, p.pricingRows![0]!)).toBe(false)
    // 读侧 pricingRows 的 done 已含 baseDone + 手填量 (服务端口径)
    p.pricingRows![0]!.stages[0]!.details![0]!.done = 10
    expect(pricingRowLocked(p, p.pricingRows![0]!)).toBe(true)
  })
  it('任一环节组合行已被供应商挂载 (comboId) → 行锁; 未挂载行不锁', () => {
    const r = flatPricingWrite(['S1'], DEFS, [zero('语音'), zero('文本')])
    const comboId = r.pricingRows[1]?.stages[1]?.comboId
    const p = proj({
      pricingRows: r.pricingRows, lines: r.lines,
      parties: [{ sup: 'S001', items: [{ type: '其它', unit: '件', stage: '他', ap: 1, done: 0, comboId }] }],
    })
    expect(pricingRowLocked(p, r.pricingRows[0]!)).toBe(false)
    expect(pricingRowLocked(p, r.pricingRows[1]!)).toBe(true)
  })
  it('自定义维度项目 (组合行 vals 含固定两因子之外的键) 命中; 仅 data_type/unit 不命中', () => {
    const normal = proj({ lines: [{ stage: '标', templateId: '1', combos: [{ vals: { data_type: '语音', unit: '条' }, est: 1 }] }] })
    expect(isCustomDimProject(normal)).toBe(false)
    const custom = proj({ lines: [{ stage: '标', templateId: '9', combos: [{ vals: { data_type: '语音', difficulty: '高' }, est: 1 }] }] })
    expect(isCustomDimProject(custom)).toBe(true)
  })
})

describe('flatRowsOf 读侧回退', () => {
  const base = (over: Partial<Project> = {}): Project => ({
    id: 'P1', name: 'p', pm: '', state: '执行中', customer: '', started: '', deadline: '', accuracy: '',
    createdAt: '', parties: [], pricing: [], stages: [], tags: [], insiders: 0, logs: [], ...over,
  })
  it('有 pricingRows 直接用', () => {
    const rows = [row()]
    expect(flatRowsOf(base({ pricingRows: rows }))).toEqual(rows)
  })
  it('无 pricingRows 的老项目回退旧 pricing[] (每行一格)', () => {
    const out = flatRowsOf(base({
      customerStageId: '1', customerStageName: '老环节',
      pricing: [{ type: '语音', unit: '条', stage: '标注', est: 10, ap: 5, ar: 8, done: 3, people: 2 }],
    }))
    expect(out[0]).toMatchObject({
      id: 'cp-1', customerPricingId: 'cp-1',
      customerStageId: '1', customerStageName: '老环节', type: '语音', unit: '条', queue: null, ar: 8,
      est: 10, people: 2, remark: null,
    })
    expect(out[0]?.stages[0]).toMatchObject({ stage: '标注', ap: 5, baseDone: 0, doneManual: 3, done: 3 })
  })
  it('只有三层 lines 的老行: 按 (客户环节, 类型, 单位, 队列, 备注) 维度组聚合平铺行, 逐格带执行环节', () => {
    const out = flatRowsOf(base({
      customerStageId: '1', customerStageName: '数据采集+标注',
      lines: [
        { id: 'L1', stage: '数据采集', templateId: '1', combos: [{ id: 'C1', vals: { data_type: '语音', unit: '条' }, est: 10, ap: 2, baseDone: 1, doneManual: 2, done: 3 }] },
        { id: 'L2', stage: '标注', templateId: '1', combos: [{ id: 'C2', vals: { data_type: '语音', unit: '条' }, est: 10, ap: 3, baseDone: 0, doneManual: 0, done: 0 }] },
      ],
    }))
    expect(out).toHaveLength(1)
    expect(out[0]?.stages.map((s) => s.stage)).toEqual(['数据采集', '标注'])
    const split = flatRowsOf(base({
      customerStageId: '1', customerStageName: '标注',
      lines: [{
        id: 'L1', stage: '标注', templateId: '1', combos: [
          { id: 'C1', vals: { data_type: '默认', unit: '条' }, est: 10, ap: 20, remark: '单镜头' },
          { id: 'C2', vals: { data_type: '默认', unit: '条' }, est: 10, ap: 24, remark: '多镜头' },
        ],
      }],
    }))
    expect(split.map((x) => x.remark)).toEqual(['单镜头', '多镜头'])
  })
})

describe('数据层 mock 轨: create/update 落平铺 (customerStages / pricingRows)', () => {
  beforeEach(() => {
    stubSession()
    PRICING_CONFIG.customerStages.splice(0, PRICING_CONFIG.customerStages.length,
      { id: '1', name: '数据采集+标注', stages: ['数据采集', '标注'], sortNo: 0 },
      { id: '2', name: '复检', stages: ['复检'], sortNo: 1 })
  })
  afterEach(() => {
    vi.unstubAllGlobals()
  })
  const base = (over: Partial<ProjBaseInput> = {}): ProjBaseInput => ({
    name: '平铺测试项目', customer: 'C101', pm: '沈枭雄', started: '2026-12-16', deadline: '',
    accuracy: '', insiders: 0, members: [], tags: [], stages: ['数据采集', '标注'], ...over,
  })
  const flatRow = (): ProjPricingRow => ({
    customerStageId: '1', type: '语音', unit: '条', queue: '加急', ar: 10, est: 100, people: 12, remark: '备注',
    stages: [{ stage: '数据采集', ap: 6, doneManual: 30 }, { stage: '标注', ap: 4, doneManual: 20 }],
  })

  it('§3.1 例子: 保存成功, pricingRows 两块按顺序, 共用字段两环节组合行同值, stages=并集', async () => {
    const before = PROJECTS.length
    const row2: ProjPricingRow = { customerStageId: '2', type: '文本', unit: '篇', est: 5, people: 1, stages: [{ stage: '复检', ap: 2, doneManual: 0 }] }
    const created = await createProject(base({ customerStages: ['1', '2'], pricingRows: [flatRow(), row2] }))
    expect(created.customerStageIds).toEqual(['1', '2'])
    expect(created.customerStageNames).toEqual(['数据采集+标注', '复检'])
    expect(created.customerStageId).toBe('1')
    expect(created.stages).toEqual(['数据采集', '标注', '复检'])
    expect(created.pricingRows?.map((r) => r.customerStageId)).toEqual(['1', '2'])
    expect(created.pricingRows?.[0]?.stages.map((s) => s.stage)).toEqual(['数据采集', '标注'])
    expect(created.pricingRows?.[0]?.stages[0]).toMatchObject({ ap: 6, doneManual: 30, done: 30 })
    expect(created.pricingRows?.[0]?.stages[1]).toMatchObject({ ap: 4, doneManual: 20, done: 20 })
    // 共用字段写进每个执行环节的组合行同值
    const combos = created.lines?.flatMap((l) => l.combos) ?? []
    expect(combos).toHaveLength(3)
    expect(combos.slice(0, 2).every((c) => c.queue === '加急' && c.ar === null && c.people === 0 && c.remark === '备注')).toBe(true)
    expect(created.pricingRows?.[0]).toMatchObject({ ar: 10, est: 100, people: 12 })
    // 项目 ar 取首行 AR
    expect(created.ar).toBe(10)
    expect(created.logs[0]).toMatchObject({ act: '创建项目', detail: '创建并配置计价' })
    PROJECTS.splice(before)
  })

  it('updateProject 平铺保存: 已有组合行 id/baseDone 保留, 行 AR 生效, 留痕记计价调整', async () => {
    const before = PROJECTS.length
    const created = await createProject(base({ customerStages: ['1'], pricingRows: [flatRow()] }))
    const comboId = created.lines?.[0]?.combos[0]?.id
    created.lines![0]!.combos[0]!.baseDone = 60
    created.lines![0]!.combos[0]!.done = 90
    created.logs.splice(0)
    await updateProject(created.id, base({
      customerStages: ['1'],
      pricingRows: [{ ...flatRow(), ar: 20 }],
    }))
    expect(created.ar).toBe(20)
    expect(created.lines?.[0]?.combos[0]).toMatchObject({ id: comboId, baseDone: 60, doneManual: 30, done: 90 })
    expect(created.logs[0]?.detail).toContain('计价配置')
    PROJECTS.splice(before)
  })
})

describe('API 轨: 提交体 customerStages / pricingRows (DTO: customerStage + stagePrices)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })
  const apiRow = (): Project => ({
    id: 'PMU446KKY', name: '声谷·智能标注一期', pm: '沈枭雄', state: '试标中', customer: '1',
    customerName: '声谷传媒有限公司', customerShort: '声谷传媒', started: '2026-09-10', deadline: '',
    accuracy: 98, createdAt: '2026-09-16 21:06:04', parties: [], pricing: [], customerStageIds: ['1'],
    customerStageNames: ['数据采集+标注'], pricingRows: [], stages: ['数据采集', '标注'], tags: [], insiders: 4, logs: [], daily: [],
  })
  it('update 发 customerStages / pricingRows (customerStage + stagePrices), 不再发 lines/customerStage/ar/pricing', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'proj')
    const envelope = (data: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/projects')) return envelope({ rows: [apiRow()], hiddenColumns: {} })
      return envelope(apiRow())
    }))
    const mod = await import('@/data/projects')
    await mod.ensureProjectsBoot()
    calls.length = 0
    const rows: ProjPricingRow[] = [{
      customerStageId: '1', customerStageName: '数据采集+标注', type: '语音', unit: '条', queue: '加急', ar: 10, est: 100, people: 12,
      remark: '备注', stages: [{ stage: '数据采集', ap: 6, doneManual: 30, comboId: 'C9' }, { stage: '标注', ap: null, doneManual: 20 }],
    }]
    await mod.updateProject('PMU446KKY', {
      name: '声谷·智能标注一期', customer: '1', pm: '沈枭雄', started: '2026-09-10', deadline: '',
      accuracy: 98, insiders: 4, members: [], tags: [], stages: ['数据采集', '标注'], customerStages: ['1'], pricingRows: rows,
    })
    const body = calls.at(-1)?.body as Record<string, unknown>
    expect(calls.at(-1)?.url).toBe('/api/project/update')
    expect(body.customerStages).toEqual(['1'])
    expect(body.pricingRows).toMatchObject([{
      customerStage: '1', type: '语音', unit: '条', queue: '加急', ar: 10, est: 100, people: 12, remark: '备注',
      stages: [
        { stage: '数据采集', details: [{ comboId: 'C9', type: '语音', unit: '条', ap: 6, doneManual: 30 }] },
        { stage: '标注', details: [{ comboId: null, type: '语音', unit: '条', ap: null, doneManual: 20 }] },
      ],
    }])
    for (const k of ['lines', 'customerStage', 'ar', 'pricing']) expect(k in body, k).toBe(false)
  })
})
