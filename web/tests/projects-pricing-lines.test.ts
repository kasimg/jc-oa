// V297 三层计价 (客户环节 → 执行环节一级明细 → 二级组合行) 的前端半边:
// ① 判定单源 projLinesMissing (一级行 ≥1 / stage 必填 / 有组合行必选模板 / 组合行因子逐个必填)
// ② 数据层 create/update 发 customerStage / ar / lines (缺键不发), mock 轨行形状落盘 + 计价留痕
// ③ 供应商价格区间 range-save / range-del 的 combo 带 comboId (旧 type/unit/stage 仍留作回退)
// ④ biz 口径: comboDone = baseDone + doneManual / lineDone = Σ 组合行 / projectEst 吃三层组合行
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { comboDone, comboValsText, lineDone, linesFromInputs, projectEst } from '@/biz/pricing'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { PROJECTS, createProject, projLinesMissing, updateProject, type ProjBaseInput, type Project } from '@/data/projects'

stubSession()

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

const LABELS: Record<string, string> = { data_type: '数据类型', unit: '计价单位' }
const labelOf = (code: string): string => LABELS[code] ?? code

describe('projLinesMissing 判定单源 (V297 三层)', () => {
  it('一级行零条即缺 (客户环节没带出执行环节)', () => {
    expect(projLinesMissing([], labelOf)).toEqual(['至少配置一个执行环节行'])
  })
  it('一级行 stage 空即缺', () => {
    expect(projLinesMissing([{ stage: '', templateId: '', combos: [] }], labelOf)).toEqual([
      '第 1 个执行环节行未填写执行环节',
    ])
  })
  it('有组合行未选模板: 报模板必选 (PRJ-0047 同文案); 无组合行的一级行放行', () => {
    const combo = { vals: { data_type: '文本情感', unit: '条' } }
    expect(projLinesMissing([{ stage: '标注', templateId: '', combos: [combo] }], labelOf)).toEqual([
      '第 1 个执行环节行未选择组合模板',
    ])
    expect(projLinesMissing([{ stage: '标注', templateId: '', combos: [] }], labelOf)).toEqual([])
  })
  it('组合行因子值逐个必填, 缺失项按因子文案顿号连接; 行号/条号从 1 起', () => {
    const lines = [
      { stage: '标注', templateId: '1', combos: [{ vals: { data_type: '文本情感', unit: '条' } }] },
      { stage: '质检', templateId: '1', combos: [{ vals: { data_type: '', unit: '' } }, { vals: { data_type: '文本情感', unit: '条' } }] },
    ]
    expect(projLinesMissing(lines, labelOf)).toEqual([
      '第 2 个执行环节行第 1 条组合行未填写完整：数据类型、计价单位，请完善或删除该行',
    ])
    expect(projLinesMissing(lines, labelOf).join('；')).toBe(
      '第 2 个执行环节行第 1 条组合行未填写完整：数据类型、计价单位，请完善或删除该行',
    )
  })
})

describe('biz 口径: 组合行/一级行完成量 + 因子值显示 + 预估量', () => {
  const line = {
    id: 'L1', stage: '标注', templateId: '1',
    combos: [
      { id: 'C1', vals: { data_type: '文本情感', unit: '条' }, est: 100, baseDone: 5, doneManual: 3, done: 8 },
      { id: 'C2', vals: { data_type: '语音转写', unit: '小时' }, est: 20, baseDone: 0, doneManual: 0, done: 0 },
    ],
  }
  it('组合行完成量 = baseDone + doneManual (缺键按 0)', () => {
    expect(comboDone(line.combos[0]!)).toBe(8)
    expect(comboDone({ vals: {}, est: '' })).toBe(0)
  })
  it('一级完成量 = Σ 二级 done (只读 rollup)', () => {
    expect(lineDone(line)).toBe(8)
  })
  it('因子值显示按模板因子序拼值, 空值不占位, 全空为「—」', () => {
    expect(comboValsText({ unit: '条', data_type: '文本情感' }, ['data_type', 'unit'])).toBe('文本情感 · 条')
    expect(comboValsText({ data_type: '', unit: '条' }, ['data_type', 'unit'])).toBe('条')
    expect(comboValsText({}, ['data_type', 'unit'])).toBe('—')
  })
  it('客户预估量吃三层组合行 (lines 缺省才回落 legacy pricing[])', () => {
    const p = { lines: [line], pricing: [{ est: 999, type: 'T', unit: '条', stage: '', people: 1 }] } as unknown as Project
    expect(projectEst(p)).toBe(120)
    const legacy = { pricing: [{ est: 40, type: 'T', unit: '条', stage: '', people: 1 }] } as unknown as Project
    expect(projectEst(legacy)).toBe(40)
  })
  it('linesFromInputs: 已有 id 的行/组合行保留 baseDone (冻累计不被回传抹平), 一级 done 只读 rollup', () => {
    const prev = [{ id: 'L1', stage: '标注', templateId: '1', combos: [{ id: 'C1', vals: { unit: '条' }, est: 1, baseDone: 80, doneManual: 0, done: 80 }] }]
    const next = linesFromInputs([
      { id: 'L1', stage: '标注', templateId: '1', combos: [{ id: 'C1', vals: { unit: '条' }, est: 2, ap: 3.5, doneManual: 20 }] },
    ], prev)
    expect(next[0]?.combos[0]).toMatchObject({ id: 'C1', ap: 3.5, baseDone: 80, doneManual: 20, done: 100 })
    expect(next[0]?.done).toBe(100)
    // 执行价留空 '' → null (价未定), 与后端写入口径一致
    expect(linesFromInputs([{ stage: '标注', templateId: '1', combos: [{ vals: { unit: '条' }, est: '', ap: '', doneManual: 0 }] }])[0]?.combos[0]?.ap).toBeNull()
  })
})

describe('create/update 三层提交 (mock 轨落盘)', () => {
  const fetchSpy = vi.fn()
  beforeEach(() => {
    stubSession()
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  const base = (over: Partial<ProjBaseInput> = {}): ProjBaseInput => ({
    name: '三层测试项目', customer: 'C101', pm: '沈枭雄', started: '2026-09-22', deadline: '',
    accuracy: '', insiders: 0, members: [], tags: [], stages: ['标注'], ...over,
  })
  const lines: ProjBaseInput['lines'] = [
    { stage: '标注', templateId: '1', combos: [{ vals: { data_type: '文本情感', unit: '条' }, est: 100, ap: 3.5, doneManual: 20 }] },
  ]

  it('createProject 带 customerStage / ar / lines: 行上落三层结构与项目级 ar, 留痕「创建并配置计价」', async () => {
    const before = PROJECTS.length
    const row = await createProject(base({ customerStage: '2', customerStageName: '标注+质检', ar: 12, lines }))
    expect(row.customerStageId).toBe('2')
    expect(row.customerStageName).toBe('标注+质检')
    expect(row.ar).toBe(12)
    expect(row.lines?.[0]).toMatchObject({ stage: '标注', templateId: '1', done: 20 })
    expect(row.lines?.[0]?.combos[0]).toMatchObject({ vals: { data_type: '文本情感', unit: '条' }, est: 100, ap: 3.5, doneManual: 20, done: 20 })
    expect(row.lines?.[0]?.combos[0]?.id).toBeTruthy()
    expect(row.logs[0]).toMatchObject({ act: '创建项目', detail: '创建并配置计价' })
    PROJECTS.splice(before)
  })

  it('组合行执行价 ap: 改价落盘并触发计价配置留痕, 留空清为 null (价未定)', async () => {
    const row = await createProject(base({ customerStage: '2', customerStageName: '标注+质检', ar: 12, lines }))
    const comboId = row.lines?.[0]?.combos[0]?.id
    row.logs.splice(0)
    await updateProject(row.id, base({
      customerStage: '2', customerStageName: '标注+质检',
      lines: [{ id: row.lines?.[0]?.id, stage: '标注', templateId: '1', combos: [{ id: comboId, vals: { data_type: '文本情感', unit: '条' }, est: 100, ap: 4, doneManual: 20 }] }],
    }))
    expect(row.lines?.[0]?.combos[0]?.ap).toBe(4)
    expect(row.logs[0]).toMatchObject({ act: '维护项目信息', detail: '计价配置：1 条组合行 → 1 条（含因子取值 / 预估量调整）' })
    await updateProject(row.id, base({
      customerStage: '2', customerStageName: '标注+质检',
      lines: [{ id: row.lines?.[0]?.id, stage: '标注', templateId: '1', combos: [{ id: comboId, vals: { data_type: '文本情感', unit: '条' }, est: 100, ap: '', doneManual: 20 }] }],
    }))
    expect(row.lines?.[0]?.combos[0]?.ap).toBeNull()
    PROJECTS.splice(PROJECTS.indexOf(row), 1)
  })

  it('updateProject 带 lines 改组合行: 已有组合行 id 与 baseDone 保留, 留痕记「计价配置：N 条组合行 → M 条」', async () => {
    const row = await createProject(base({ customerStage: '2', customerStageName: '标注+质检', ar: 12, lines }))
    const comboId = row.lines?.[0]?.combos[0]?.id
    row.lines![0]!.combos[0]!.baseDone = 60
    row.lines![0]!.combos[0]!.done = 80
    row.logs.splice(0)
    await updateProject(row.id, base({
      customerStage: '2', customerStageName: '标注+质检', ar: null,
      lines: [{ id: row.lines?.[0]?.id, stage: '标注', templateId: '1', combos: [{ id: comboId, vals: { data_type: '文本情感', unit: '条' }, est: 120, doneManual: 20 }] }],
    }))
    expect(row.lines?.[0]?.combos[0]).toMatchObject({ id: comboId, baseDone: 60, doneManual: 20, done: 80 })
    expect(row.ar).toBeNull()
    expect(row.logs[0]).toMatchObject({ act: '维护项目信息', detail: '计价配置：1 条组合行 → 1 条（含因子取值 / 预估量调整）' })
    PROJECTS.splice(PROJECTS.indexOf(row), 1)
  })

  it('updateProject 不带三层三键: 行上现值一字不动 (partial 语义)', async () => {
    const row = await createProject(base({ customerStage: '2', customerStageName: '标注+质检', ar: 12, lines }))
    const before = JSON.stringify({ l: row.lines, a: row.ar, s: row.customerStageId })
    await updateProject(row.id, base({ name: '三层测试项目改名' }))
    expect(JSON.stringify({ l: row.lines, a: row.ar, s: row.customerStageId })).toBe(before)
    expect(row.name).toBe('三层测试项目改名')
    PROJECTS.splice(PROJECTS.indexOf(row), 1)
  })

  it('mock 轨全程零网络', () => {
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

describe('API 轨: 请求体形状 (customerStage / ar / lines / comboId)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  const apiRow = (): Project => ({
    id: 'PMU446KKY', name: '声谷·智能标注一期', pm: '沈枭雄', state: '试标中', customer: '1',
    customerName: '声谷传媒有限公司', customerShort: '声谷传媒', started: '2026-09-10', deadline: '',
    accuracy: 98, createdAt: '2026-09-16 21:06:04',
    parties: [{ sup: 'S001', items: [{ type: '语音转写', unit: '条', stage: '标注', ap: 10, done: 0, baseDone: 0, comboId: 'C9' }] }],
    pricing: [], lines: [{ id: 'L1', stage: '标注', templateId: '1', templateName: '数据类型×单位', combos: [] }],
    stages: ['标注'], tags: [], insiders: 4, logs: [], daily: [],
  })

  function fakeFetch(calls: Array<{ url: string; body?: unknown }>): ReturnType<typeof vi.fn> {
    const envelope = (data: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/projects')) return envelope({ rows: [apiRow()], hiddenColumns: {} })
      return envelope(apiRow())
    })
  }

  async function importApiTrack(calls: Array<{ url: string; body?: unknown }>): Promise<typeof import('@/data/projects')> {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'proj')
    vi.stubGlobal('fetch', fakeFetch(calls))
    const mod = await import('@/data/projects')
    await mod.ensureProjectsBoot()
    return mod
  }

  const base = (over: Partial<ProjBaseInput> = {}): ProjBaseInput => ({
    name: '声谷·智能标注一期', customer: '1', pm: '沈枭雄', started: '2026-09-10', deadline: '',
    accuracy: 98, insiders: 4, members: [], tags: [], stages: ['标注'], ...over,
  })

  it('update 发 customerStage / ar / lines, 且不再发 legacy pricing', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    const lines: ProjBaseInput['lines'] = [
      { id: 'L1', stage: '标注', templateId: '1', combos: [{ vals: { data_type: '文本情感', unit: '条' }, est: 100, doneManual: 2 }] },
    ]
    await mod.updateProject('PMU446KKY', base({ customerStage: '2', ar: 9.5, lines }))
    expect(calls.at(-1)?.url).toBe('/api/project/update')
    const body = calls.at(-1)?.body as Record<string, unknown>
    expect(body.id).toBe('PMU446KKY')
    expect(body.customerStage).toBe('2')
    expect(body.ar).toBe(9.5)
    expect(body.lines).toEqual(lines)
    expect('pricing' in body).toBe(false)
  })

  it('update 缺三层三键时请求体不带这三个键 (不拿空值清库)', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    await mod.updateProject('PMU446KKY', base())
    const body = calls.at(-1)?.body as Record<string, unknown>
    expect('customerStage' in body).toBe(false)
    expect('ar' in body).toBe(false)
    expect('lines' in body).toBe(false)
  })

  it('range-save / range-del 的 combo 带 comboId, 同时保留 type/unit/stage 回退字段', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    await mod.saveRange('PMU446KKY', 'S001', '成都云标', 0, 'add', -1,
      { ap: 12, ar: null, from: '2026-10-01', to: '2099-12-31', note: 'x' }, '区间调价')
    expect((calls.at(-1)?.body as Record<string, unknown>).combo).toEqual({
      comboId: 'C9', type: '语音转写', unit: '条', stage: '标注',
    })
    expect((calls.at(-1)?.body as Record<string, unknown>).reason).toBe('区间调价')
    expect(((calls.at(-1)?.body as Record<string, unknown>).range as Record<string, unknown>).note).toBe('x')
    await mod.deleteRange('PMU446KKY', 'S001', '成都云标', 0, 0)
    expect(calls.at(-1)?.url).toBe('/api/project/range-del')
    expect((calls.at(-1)?.body as Record<string, unknown>).combo).toEqual({
      comboId: 'C9', type: '语音转写', unit: '条', stage: '标注',
    })
  })
})
