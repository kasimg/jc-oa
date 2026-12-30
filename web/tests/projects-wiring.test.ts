// 项目域双轨接线单测 (契约 docs/api-contracts/projects.md §2/§3)
// ① mock 轨 ('mock' 显式): 11 个写函数只改内存 (reactive 数组原地 mutate + 留痕文案与原视图逐字一致), 零网络
// ② API 轨: vi.stubEnv 换轨 + 假 fetch, 验 GET /api/projects 端点壳换水 (B3)、写端点响应行重注与 envelope 错误码上抛
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { ApiError } from '@/api/http'
import {
  PROJ_API_ON,
  PROJECTS,
  addDaily,
  addMember,
  addParty,
  advanceProject,
  createProject,
  deleteRange,
  pricingWriteError,
  saveRange,
  saveSupplierPricing,
  terminateProject,
  updateProject,
  urgeSupplier,
  type ProjBaseInput,
  type Project,
} from '@/data/projects'
import { projectDone } from '@/biz/pricing'

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

describe('projects 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    stubSession()
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it("'mock' 显式开关为关, 且 PROJECTS 仍是 mock 种子行", () => {
    expect(PROJ_API_ON).toBe(false)
    expect(PROJECTS.length).toBeGreaterThanOrEqual(12)
    expect(PROJECTS.some((p) => p.id === 'PMU446KKY')).toBe(true)
  })

  it('createProject: 本地建行 + 编号规则 + 留痕文案 (有计价=创建并配置计价, 空=创建)', async () => {
    const before = PROJECTS.length
    const row = await createProject({
      name: '测试项目甲', customer: 'C101', pm: '沈枭雄', started: '2026-09-22', deadline: '',
      accuracy: 98, insiders: 3, members: [], tags: [], stages: ['标注'],
      pricing: [{ type: '文本情感', unit: '条', stage: '标注', est: 100, ap: 2, ar: 3, done: 0, people: 0 }],
    })
    expect(row.id).toMatch(/^project-\d{8}-\d+$/)
    expect(row.state).toBe('试标中')
    expect(PROJECTS.length).toBe(before + 1)
    expect(row.logs[0]).toMatchObject({ act: '创建项目', who: '管理员', detail: '创建并配置计价' })

    const empty = await createProject({
      name: '测试项目乙', customer: 'C101', pm: '沈枭雄', started: '2026-09-22', deadline: '',
      accuracy: '', insiders: 0, members: [], tags: [], stages: [], pricing: [],
    })
    expect(empty.logs[0]?.detail).toBe('创建')
    // 校验聚合报错 (T1): 一次报齐全缺项, 「请填写:a、b」
    await expect(createProject({
      name: ' ', customer: 'C101', pm: 'x', started: '', deadline: '', accuracy: '',
      insiders: 0, members: [], tags: [], stages: [], pricing: [],
    })).rejects.toThrow('请填写：项目名称、开始时间')
    await expect(createProject({
      name: 'x', customer: '', pm: 'x', started: '', deadline: '', accuracy: '',
      insiders: 0, members: [], tags: [], stages: [], pricing: [],
    })).rejects.toThrow('请填写：客户、开始时间')
    PROJECTS.splice(before) // 清理本用例建行
  })

  it('advanceProject: 推进 + 留痕; 终态抛「状态不能推进」', async () => {
    const row = PROJECTS.find((p) => p.id === 'PMU4WH0QV')!
    const logsBefore = row.logs.length
    await advanceProject(row.id, '项目负责人手动执行')
    expect(row.state).toBe('执行中')
    expect(row.logs[0]).toMatchObject({ act: '状态推进', who: '管理员', detail: '试标中 → 执行中（项目负责人手动执行）' })
    row.state = '试标中'
    row.logs.splice(0, row.logs.length - logsBefore)

    const done = PROJECTS.find((p) => p.id === 'PRJ-D103')! // 已收款 = 链尾
    await expect(advanceProject(done.id, 'x')).rejects.toThrow('状态不能推进')
  })

  it('terminateProject: 原因必填 + 终止留痕', async () => {
    const row = PROJECTS.find((p) => p.id === 'PRJ-D102')!
    const logsBefore = row.logs.length
    await expect(terminateProject(row.id, '  ')).rejects.toThrow('终止原因为必填')
    await terminateProject(row.id, '预算砍了')
    expect(row.state).toBe('已终止')
    expect(row.logs[0]).toMatchObject({ act: '终止项目', detail: '试标中 → 已终止（预算砍了）' })
    row.state = '试标中'
    row.logs.splice(0, row.logs.length - logsBefore)
  })

  it('updateProject: 计价签名变化决定留痕文案, 未变=基础信息更新', async () => {
    const row = PROJECTS.find((p) => p.id === 'PRJ-D106')!
    const logsBefore = row.logs.length
    await updateProject(row.id, {
      name: row.name, customer: row.customer, pm: row.pm, started: row.started, deadline: row.deadline,
      accuracy: row.accuracy, insiders: row.insiders, members: [], tags: [], stages: row.stages, pricing: [],
    })
    expect(row.logs[0]?.detail).toBe('基础信息更新')
    await updateProject(row.id, {
      name: row.name, customer: row.customer, pm: row.pm, started: row.started, deadline: row.deadline,
      accuracy: row.accuracy, insiders: row.insiders, members: [], tags: [], stages: row.stages,
      pricing: [{ type: '文本情感', unit: '条', stage: '', est: '', ap: null, ar: null, done: 0, people: 0 }],
    })
    expect(row.pricing).toHaveLength(1)
    expect(row.logs[0]).toMatchObject({
      act: '维护项目信息',
      detail: '计价配置：0 行 → 1 行（含单价 / 预估量调整）',
    })
    row.pricing = []
    row.logs.splice(0, row.logs.length - logsBefore)
  })

  it('customerContacts: create 落对象名单; update 缺键保持现值, 给了名单整单换新', async () => {
    const before = PROJECTS.length
    const created = await createProject({
      name: '测试项目对接人', customer: 'C101', pm: '沈枭雄', started: '2026-09-22', deadline: '',
      accuracy: '', insiders: 0, members: [], tags: [], stages: [], pricing: [],
      customerContacts: [{ id: 'C101-1', name: '田磊' }],
    })
    expect(created.customerContacts).toEqual([{ id: 'C101-1', name: '田磊' }])
    PROJECTS.splice(before)

    const row = PROJECTS.find((p) => p.id === 'PRJ-D106')!
    row.customerContacts = [{ id: '1-1', name: '王经理' }]
    const logsBefore = row.logs.length
    const base: ProjBaseInput = {
      name: row.name, customer: row.customer, pm: row.pm, started: row.started, deadline: row.deadline,
      accuracy: row.accuracy, insiders: row.insiders, members: [], tags: [], stages: row.stages, pricing: [],
    }
    await updateProject(row.id, base)
    expect(row.customerContacts).toEqual([{ id: '1-1', name: '王经理' }])
    await updateProject(row.id, { ...base, customerContacts: [{ id: '1-2', name: '李四' }] })
    expect(row.customerContacts).toEqual([{ id: '1-2', name: '李四' }])
    row.customerContacts = undefined
    row.logs.splice(0, row.logs.length - logsBefore)
  })

  it('addParty: 建条目组 + 起始区间 + 双留痕; 价未定不建区间', async () => {
    const row = PROJECTS.find((p) => p.id === 'PRJ-D106')!
    const logsBefore = row.logs.length
    await addParty(row.id, 'S001', '成都云标数据服务有限公司', [
      { type: '文本情感', unit: '条', stage: '', ap: null },
    ])
    await addParty(row.id, 'S002', '西安数联标注科技有限公司', [
      { type: '点云 3D 框', unit: '帧', stage: '标注', ap: 4.5 },
    ])
    const [p1, p2] = row.parties
    expect(p1?.items[0]?.ranges).toEqual([])
    expect(p2?.items[0]?.ranges).toEqual([
      { ap: 4.5, ar: null, from: '2026-09-10', to: '2099-12-31', note: '新增供应商时建立的起始区间' },
    ])
    expect(row.logs[1]).toMatchObject({ act: '新增供应商', detail: '成都云标数据服务有限公司：文本情感 · 条 · - @待定' })
    expect(row.logs[0]).toMatchObject({ act: '新增供应商', detail: '西安数联标注科技有限公司：点云 3D 框 · 帧 · 标注 @4.5' })
    expect(row.pricingLogs?.[0]).toMatchObject({
      act: '新增供应商价格条目', target: '西安数联标注科技有限公司', to: '点云 3D 框 · 帧 · 标注',
    })
    row.parties = []
    row.logs.splice(0, row.logs.length - logsBefore)
    row.pricingLogs = []
  })

  it('saveSupplierPricing: 空明细拦截 + 改价抹平区间 + 留痕', async () => {
    const row = PROJECTS.find((p) => p.id === 'PRJ-D101')!
    const item = row.parties.find((q) => q.sup === 'S001')!.items[0]!
    const logsBefore = row.logs.length
    const rangesBefore = JSON.parse(JSON.stringify(item.ranges))
    await expect(saveSupplierPricing(row.id, 'S001', '成都云标', []))
      .rejects.toThrow('至少保留一条计价明细')
    await saveSupplierPricing(row.id, 'S001', '成都云标', [
      { type: '内容审核', unit: '条', stage: '标注', ap: 1.5 },
    ], '供应商调价')
    expect(item.ap).toBe(1.5)
    expect(item.ranges).toEqual([
      { ap: 1.5, ar: null, from: '2026-07-01', to: '2099-12-31', note: '计价明细弹窗改价：区间历史已抹平' },
    ])
    expect(row.logs[0]).toMatchObject({ act: '维护计价明细', detail: '成都云标：1 条价格条目' })
    item.ap = 0.9
    item.ranges = rangesBefore
    row.logs.splice(0, row.logs.length - logsBefore)
  })

  it('saveRange/deleteRange: 区间 CRUD + flat ap 随最晚区间 + 留痕; legacy 编辑视为首条真区间', async () => {
    const row = PROJECTS.find((p) => p.id === 'PRJ-D105')!
    const itemIdx = row.parties.findIndex((q) => q.sup === 'S001')
    const item = row.parties[itemIdx]!.items[0]!
    const logsBefore = row.pricingLogs?.length ?? 0
    await saveRange(row.id, 'S001', '成都云标', itemIdx, 'add', -1,
      { ap: 60, ar: null, from: '2100-01-01', to: '2105-12-31', note: '加一档' }, '新增档位')
    expect(item.ranges).toHaveLength(3)
    expect(item.ap).toBe(60) // flat ap 跟随 to 最晚的区间
    expect(row.pricingLogs?.[0]).toMatchObject({ act: '新增价格区间', target: '成都云标', to: '录音转写 · 小时 · 标注 · 2100-01-01 ~ 2105-12-31 @60.00' })
    await deleteRange(row.id, 'S001', '成都云标', itemIdx, 2, '取消区间')
    expect(item.ranges).toHaveLength(2)
    expect(item.ap).toBe(55)
    expect(row.pricingLogs?.[0]).toMatchObject({ act: '删除价格区间' })

    const legacy = PROJECTS.find((p) => p.id === 'PMU446KKY')!
      .parties.find((q) => q.sup === 'S-0002')!.items[0]! // 无区间 legacy 条目
    await saveRange('PMU446KKY', 'S-0002', 'kasim', 0, 'edit', 0,
      { ap: 8, ar: null, from: '2026-01-01', to: '2099-12-31', note: '调价' }, '首档调价')
    expect(legacy.ranges).toEqual([
      { ap: 8, ar: null, from: '2026-01-01', to: '2099-12-31', note: '调价' },
    ])
    expect(legacy.ap).toBe(8)
    // 还原
    item.ranges = item.ranges?.slice(0, 2)
    item.ap = 55
    delete legacy.ranges
    legacy.ap = null
    if (row.pricingLogs) row.pricingLogs.splice(0, row.pricingLogs.length - logsBefore)
  })

  it('addDaily: 日报行 + 留痕; 未来日期拦截; 同一天重填=覆盖 (F73, 汇总单轨)', async () => {
    const row = PROJECTS.find((p) => p.id === 'PRJ-D101')!
    const doneBefore = row.parties.map((q) => q.items.map((i) => i.done))
    const logsBefore = row.logs.length
    await expect(addDaily(row.id, '2999-01-01', '', [{ type: '内容审核', unit: '条', qty: 100 }], {}, ''))
      .rejects.toThrow('只能填今天或更早')
    await addDaily(row.id, '2026-09-21', 98, [{ type: '内容审核', unit: '条', qty: 100 }], { 标注: 5 }, '')
    expect(row.parties.map((q) => q.items.map((i) => i.done))).toEqual(doneBefore) // 汇总行不进任何供应商 done (定案8)
    expect(row.daily?.[0]).toMatchObject({
      date: '2026-09-21', sup: '__ALL__', by: '管理员', quality: 98, heads: { 标注: 5 }, remark: '',
    })
    expect(row.daily?.[0]?.items).toEqual([{ type: '内容审核', unit: '条', qty: 100 }])
    expect(row.logs[0]).toMatchObject({ act: '填写日报', detail: '汇总填写：2026-09-21 日产量 100' })
    // 修改日报: 旧行整条替换 (量与 remark 一起换), done 不动, 留痕 act 换「修改日报」
    await addDaily(row.id, '2026-09-21', 98, [{ type: '内容审核', unit: '条', qty: 30 }], { 标注: 5 }, 'S001 内容审核 30 条')
    expect(row.daily?.filter((d) => d.date === '2026-09-21')).toHaveLength(1)
    expect(row.daily?.[0]).toMatchObject({
      items: [{ type: '内容审核', unit: '条', qty: 30 }], remark: 'S001 内容审核 30 条',
    })
    expect(row.parties.map((q) => q.items.map((i) => i.done))).toEqual(doneBefore)
    expect(row.logs[0]).toMatchObject({ act: '修改日报', detail: '汇总填写：2026-09-21 日产量 30' })
    row.daily = (row.daily ?? []).filter((d) => d.date !== '2026-09-21')
    row.logs.splice(0, row.logs.length - logsBefore)
  })

  it('addDaily 汇总填写 (F73, DAILY_ALL): 不进任何供应商 done, 只进项目总量', async () => {
    const row = PROJECTS.find((p) => p.id === 'PRJ-D101')!
    const doneBefore = row.parties.map((q) => q.items.map((i) => i.done))
    const logsBefore = row.logs.length
    const projDoneBefore = projectDone(row)
    await addDaily(row.id, '2026-09-22', '', [{ type: '内容审核', unit: '条', qty: 500 }], {}, '')
    expect(row.parties.map((q) => q.items.map((i) => i.done))).toEqual(doneBefore)
    expect(row.daily?.[0]).toMatchObject({ date: '2026-09-22', sup: '__ALL__' })
    expect(row.logs[0]).toMatchObject({ act: '填写日报', detail: '汇总填写：2026-09-22 日产量 500' })
    // 口径联动: projectDone 含汇总量 (SRC projDone 加 dailyAllMap); 删除后回到原值
    expect(projectDone(row)).toBe(projDoneBefore + 500)
    row.daily = (row.daily ?? []).filter((d) => d.date !== '2026-09-22')
    expect(projectDone(row)).toBe(projDoneBefore)
    row.logs.splice(0, row.logs.length - logsBefore)
  })

  it('addMember / urgeSupplier (F73 弹窗形状): urges 新行在前 + 留痕「项目催办」', async () => {
    const row = PROJECTS.find((p) => p.id === 'PRJ-D102')!
    const logsBefore = row.logs.length
    await addMember(row.id, '周敏')
    expect(row.members).toContain('周敏')
    expect(row.logs[0]).toMatchObject({ act: '添加成员', detail: '周敏' })
    row.members = ['林川']
    row.logs.splice(0, row.logs.length - logsBefore)

    const target = PROJECTS.find((p) => p.id === 'PMU44QY45')!
    const targetLogs = target.logs.length
    await urgeSupplier(target.id, {
      sup: 'S001', supName: '成都云标数据服务有限公司', title: '催交期', body: '本周内交', to: ['s0001'],
    })
    expect(target.urges?.[0]).toMatchObject({
      sup: 'S001', supName: '成都云标数据服务有限公司', title: '催交期', body: '本周内交', by: '管理员',
    })
    expect(target.urges?.[0]?.id).toMatch(/^PU-0-/)
    expect(target.urges?.[0]?.to).toEqual(['s0001'])
    expect(target.logs[0]).toMatchObject({ act: '项目催办', detail: '催办 成都云标数据服务有限公司：催交期' })
    // 再催一家: 新行在前, 上次催办 find 即最新
    await urgeSupplier(target.id, { sup: 'S002', supName: '乙供', title: 'T2', body: 'B2', to: ['s0002'] })
    expect(target.urges?.[0]?.sup).toBe('S002')
    expect(target.urges?.find((u) => u.sup === 'S001')?.title).toBe('催交期')
    target.urges = []
    target.logs.splice(0, target.logs.length - targetLogs)
  })

  it('mock 轨全程零网络', () => {
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

/** legacy 编辑用例的说明: saveRange 按 sup + party 内条目下标定位 (S-0002 组首条=下标 0) */

describe('projects 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 假后端行: 只给契约必填键, 可选键(urges/pricingLogs)缺省 → 验 normalizeRow 兜底 */
  const apiRow = (): Project => ({
    id: 'PMU446KKY',
    name: '声谷·智能标注一期',
    pm: '沈枭雄',
    state: '试标中',
    customer: '1',
    customerName: '声谷传媒有限公司',
    customerShort: '声谷传媒',
    started: '2026-09-10',
    deadline: '',
    accuracy: 98,
    createdAt: '2026-09-16 21:06:04',
    parties: [{ sup: 'S001', items: [{ type: '语音转写', unit: '条', stage: '标注', ap: 10, done: 0, baseDone: 0 }] }],
    pricing: [],
    stages: [],
    tags: [],
    insiders: 4,
    logs: [],
    daily: [],
  })

  function fakeFetch(calls: Array<{ url: string; body?: unknown }>): ReturnType<typeof vi.fn> {
    const envelope = <T>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/projects')) {
        // B3 端点壳: {rows, hiddenColumns} (B2 样板); 断言别吃 calls[0] (预取在 importApiTrack 里已发生)
        return envelope({ rows: [apiRow()], hiddenColumns: {} })
      }
      if (url.endsWith('/api/project/advance')) {
        const body = JSON.parse(String(init?.body)) as { id: string }
        if (body.id === 'nope') {
          return { ok: true, json: async () => ({ code: 'PRJ-0001', message: '项目不存在或已删除', data: null }) }
        }
        return envelope({
          ...apiRow(),
          state: '执行中',
          logs: [{ at: '2026-09-22 10:00:00', act: '状态推进', who: '管理员', detail: '试标中 → 执行中（项目负责人手动执行）' }],
        })
      }
      if (url.endsWith('/api/project/create')) {
        return envelope({ ...apiRow(), id: 'project-20260922-9', name: '测试项目丙' })
      }
      if (url.endsWith('/api/project/range-save')) {
        const row = apiRow()
        row.parties[0]!.items[0]!.ranges = [{ ap: 12, ar: null, from: '2026-10-01', to: '2099-12-31', note: 'x' }]
        row.parties[0]!.items[0]!.ap = 12
        return envelope(row)
      }
      if (url.endsWith('/api/project/daily-add')) {
        // 汇总单轨回显: sup 恒哨兵 + remark (后端 ProjectDailyView 同形状)
        return envelope({ ...apiRow(), daily: [{ date: '2026-09-21', sup: '__ALL__', by: '管理员', quality: 98, items: [{ type: '语音转写', unit: '条', qty: 100 }], heads: { 标注: 5 }, remark: 'S001 100 条' }] })
      }
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  /** 换轨要靠「先设 env + 再动态 import」, 模块作用域的预取才会带着假 fetch 跑起来 */
  async function importApiTrack(calls: Array<{ url: string; body?: unknown }>): Promise<typeof import('@/data/projects')> {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'proj')
    vi.stubGlobal('fetch', fakeFetch(calls))
    const mod = await import('@/data/projects')
    await mod.ensureProjectsBoot()
    return mod
  }

  it('GET /api/projects 端点换水: mock 行清空替成后端行, 行内客户字段与可选键缺省兜底', async () => {
    const mod = await importApiTrack([])
    expect(mod.PROJ_API_ON).toBe(true)
    expect(mod.PROJECTS).toHaveLength(1)
    expect(mod.PROJECTS[0]?.id).toBe('PMU446KKY')
    // B3 断奶验证: 行内 customerName/customerShort 随端点行透传, 页面显示吃行字段不再 join 客户主档
    expect(mod.PROJECTS[0]?.customerName).toBe('声谷传媒有限公司')
    expect(mod.PROJECTS[0]?.customerShort).toBe('声谷传媒')
    expect(mod.PROJECTS[0]?.parties[0]?.items[0]?.ap).toBe(10)
    expect(mod.PROJECTS[0]?.urges).toEqual([])
    expect(mod.PROJECTS[0]?.pricingLogs).toEqual([])
  })

  it('写端点: 请求体形状 + 响应行重注 PROJECTS + envelope 错误码上抛', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    const row = await mod.advanceProject('PMU446KKY', '项目负责人手动执行')
    expect(row.state).toBe('执行中')
    expect(mod.PROJECTS[0]?.state).toBe('执行中') // 重读行已 splice 重注
    expect(calls.at(-1)).toEqual({
      url: '/api/project/advance',
      body: { id: 'PMU446KKY', detail: '项目负责人手动执行' },
    })

    const created = await mod.createProject({
      name: '测试项目丙', customer: 'C101', pm: '沈枭雄', started: '2026-09-22', deadline: '',
      accuracy: '', insiders: 0, members: [], tags: [], stages: [],
      pricing: [{ type: '文本情感', unit: '条', stage: '', est: '', ap: null, ar: null, done: 0, people: 0 }],
    })
    expect(created.id).toBe('project-20260922-9')
    expect(mod.PROJECTS[0]?.id).toBe('project-20260922-9') // 未命中 id → unshift 到头部
    expect(calls.at(-1)?.url).toBe('/api/project/create')

    await mod.saveRange('PMU446KKY', 'S001', '成都云标', 0, 'add', -1,
      { ap: 12, ar: null, from: '2026-10-01', to: '2099-12-31', note: 'x' }, '区间调价')
    expect(calls.at(-1)).toMatchObject({
      url: '/api/project/range-save',
      body: { reason: '区间调价', range: { note: 'x' } },
    })
    // create 已把新档 unshift 到头部, PMU446KKY 落在第 2 位
    const reloaded = mod.PROJECTS.find((p) => p.id === 'PMU446KKY')
    expect(reloaded?.parties[0]?.items[0]?.ranges).toHaveLength(1)

    await expect(mod.advanceProject('nope', 'x')).rejects.toThrow('项目不存在或已删除')
    expect(mod.PROJECTS[0]?.state).not.toBe('已终止')
  })

  it('customerContacts: 给了名单发 id 数组, 缺键不发 (编辑保持现值)', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    const base: ProjBaseInput = {
      name: '测试项目对接人', customer: 'C101', pm: '沈枭雄', started: '2026-09-22', deadline: '',
      accuracy: '', insiders: 0, members: [], tags: [], stages: [], pricing: [],
    }
    await mod.createProject({ ...base, customerContacts: [{ id: 'C101-1', name: '田磊' }, { id: 'C101-2', name: '张三' }] })
    expect(calls.at(-1)?.url).toBe('/api/project/create')
    expect((calls.at(-1)?.body as Record<string, unknown>).customerContacts).toEqual(['C101-1', 'C101-2'])

    await mod.createProject(base)
    expect('customerContacts' in (calls.at(-1)?.body as object)).toBe(false)
  })

  it('addDaily 请求形状: 无 sup 字段 (汇总单轨, 哨兵只存在于读侧回显), remark 随请求走', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    await mod.addDaily('PMU446KKY', '2026-09-21', 98, [{ type: '语音转写', unit: '条', qty: 100 }], { 标注: 5 }, 'S001 100 条')
    expect(calls.at(-1)).toEqual({
      url: '/api/project/daily-add',
      body: {
        id: 'PMU446KKY', date: '2026-09-21', quality: 98, remark: 'S001 100 条',
        items: [{ type: '语音转写', unit: '条', qty: 100 }], heads: { 标注: 5 },
      },
    })
    expect(Object.keys(calls.at(-1)?.body as object)).not.toContain('sup')
    // 响应行重注: 读侧 sup 哨兵 + remark 原样落本数组
    expect(mod.PROJECTS[0]?.daily?.[0]).toMatchObject({ sup: '__ALL__', remark: 'S001 100 条' })
  })

  it('预取失败后挂域级错误+数组保持空, 重试落位 (L23)', async () => {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'proj')
    vi.stubGlobal('fetch', vi.fn(async () => {
      throw new Error('network down')
    }))
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    const mod = await import('@/data/projects')
    await mod.ensureProjectsBoot() // 失败不回落种子, 域级错误挂 BOOT_ERRORS (L23 显式警示)
    expect(warn).toHaveBeenCalled()
    const { BOOT_ERRORS } = await import('@/data/helpers') // 同一模块实例 (resetModules 后)
    expect(BOOT_ERRORS['projects']).toContain('连不上服务器') // http 层折的人话, 域级错误挂出 (DataLoadBanner 消费)
    expect(mod.PROJECTS).toHaveLength(0) // 真轨初始空, 失败不回落种子 (L23)

    // 换上可用的 fetch 再兜一次 → 换水成功
    const calls: Array<{ url: string }> = []
    vi.stubGlobal('fetch', fakeFetch(calls as Array<{ url: string; body?: unknown }>))
    await mod.ensureProjectsBoot()
    expect(mod.PROJECTS).toHaveLength(1)
    expect(BOOT_ERRORS['projects']).toBeUndefined() // 落位清错误 (警示条消失)
    warn.mockRestore()
  })
})

// U03 · 甲方 0923-3#4「操作按钮不要灰色」的另一半: 越权照点, 后端写闸 403 拦下, 前端只把人话说全
describe('pricingWriteError 写失败回显', () => {
  it('403 → 点名缺哪一项权限 + 本次改动没落库, 不再只甩「无权访问」', () => {
    const msg = pricingWriteError(new ApiError(403, '无权访问', { code: 'AUTH-403' }))
    expect(msg).toContain('维护计价配置')
    expect(msg).toContain('没有落库')
    expect(msg).not.toBe('无权访问')
  })

  it('其余错误原样回文案 (400/业务码/普通 Error/非 Error 一律不二次加工)', () => {
    expect(pricingWriteError(new ApiError(400, '区间与既有档重叠'))).toBe('区间与既有档重叠')
    expect(pricingWriteError(new Error('项目不存在或已删除'))).toBe('项目不存在或已删除')
    expect(pricingWriteError('boom')).toBe('boom')
  })
})
