// @vitest-environment jsdom
// 客户结算 / 聚合数据层 mock 轨 (SETTLE_API_ON=false, §3.3 客户对账改版):
// 模板按 pricingKey 5 元组分组一行、按月保存覆盖与快照不变、输入校验、月份列表派生 (含早于开始月并入)、
// 执行侧派生 (仅草稿空态/已回退计入/多批取最新/有效金额/客户环节映射)、聚合两分支同构。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { PROJECTS, createProject, updateProject, type Project } from '@/data/projects'
import {
  readCustomerPriceChanges, pricingHistoryPriceText, queryMockPricingHistory,
  resetMockPricingHistory, MOCK_PRICING_HISTORY,
} from '@/data/pricingHistory'
import { SETTLE_APPLIES } from '@/data/settleStore'
import {
  readSettleCustomer,
  readSettleCustomerMonths,
  resetMockSettleCustomers,
  saveSettleCustomer,
  saveSettleCustomerCycle,
} from '@/data/settleCustomer'
import { readSettleSummary } from '@/data/settleSummary'
import { currentMonth, monthRangeOf, pricingKeyOf } from '@/biz/settleCustomer'
import type { SettleApply, SettleLine } from '@/data/settles'

const D101 = PROJECTS.find((p) => p.id === 'PRJ-D101') as Project
const pushed: string[] = []
const extraProjects: Project[] = []

function pushApply(opts: {
  id: string
  month: string
  state: string
  proj?: string
  sup?: string
  supplierName?: string
  batch?: string
  lines: SettleLine[]
}): void {
  const row = {
    id: opts.id, at: '2026-11-30 18:00', pm: '沈枭雄', sup: opts.sup ?? 'S001',
    supplierName: opts.supplierName ?? '成都云标', proj: opts.proj ?? 'PRJ-D101',
    month: opts.month, payMonth: opts.month, payer: '镇江嘉创', way: '月末全付',
    state: opts.state, ver: 1, note: '', steps: [], lines: opts.lines, attachments: [],
    ...(opts.batch ? { batch: opts.batch } : {}),
  } as unknown as SettleApply
  SETTLE_APPLIES.push(row)
  pushed.push(opts.id)
}

function line(over: Partial<SettleLine> = {}): SettleLine {
  return { type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1, amount: 100, bonus: 0, note: '', ...over }
}

function addProject(p: Partial<Project>): Project {
  const row = {
    id: 'PRJ-T', name: '测试项目', pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '客户',
    started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
    parties: [], pricing: [], pricingRows: [], lines: [], stages: [], tags: [], logs: [],
    ...p,
  } as unknown as Project
  PROJECTS.push(row)
  extraProjects.push(row)
  return row
}

function removePushed(): void {
  for (const id of pushed.splice(0)) {
    const i = SETTLE_APPLIES.findIndex((a) => a.id === id)
    if (i >= 0) SETTLE_APPLIES.splice(i, 1)
  }
}

beforeEach(() => {
  resetMockSettleCustomers()
  removePushed()
})

afterEach(() => {
  resetMockSettleCustomers()
  removePushed()
  for (const p of extraProjects.splice(0)) {
    const i = PROJECTS.findIndex((x) => x.id === p.id)
    if (i >= 0) PROJECTS.splice(i, 1)
  }
})

describe('data/settleCustomer mock 轨模板与保存', () => {
  it('模板按 pricingKey 5 元组分组一行: 同客户环节同维度两执行环节合并, 另一维度行不合并', async () => {
    addProject({
      id: 'PRJ-GRP',
      name: '分组项目',
      customerStageIds: ['1'],
      customerStageNames: ['数据采集+标注'],
      pricingRows: [
        {
          customerStageId: '1', customerStageName: '数据采集+标注', type: '内容审核', unit: '条',
          queue: 'Q-01', ar: 2, est: 100, people: 5, remark: '含返工',
          stages: [{ stage: '数据采集' }, { stage: '标注' }],
        },
        {
          customerStageId: '1', customerStageName: '数据采集+标注', type: '违规归类', unit: '条',
          queue: '', ar: null, est: 50, people: 2, remark: null,
          stages: [{ stage: '质检' }],
        },
      ],
    })
    const view = await readSettleCustomer('PRJ-GRP', '2026-11')
    expect(view.lines).toHaveLength(2)
    expect(new Set(view.lines.map((l) => l.pricingKey)).size).toBe(2)
    expect(view.lines[0]).toMatchObject({
      pricingKey: pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工' }),
      customerStageId: '1', customerStageName: '数据采集+标注', stage: '数据采集',
      type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工', ar: 2, qty: 0, amount: 0, remark: '',
    })
    expect(view.lines[1]).toMatchObject({
      pricingKey: pricingKeyOf({ customerStageId: '1', type: '违规归类', unit: '条', queue: '', pricingRemark: '' }),
      stage: '质检', ar: '', qty: 0, amount: 0,
    })
  })

  it('PRJ-D101 未录月份按计价行铺模板 (空 AR 出 ""、qty=0、amount=0); 空月保存后同月拒绝新建, 不同月独立', async () => {
    const tpl = await readSettleCustomer('PRJ-D101', '2026-11')
    expect(tpl.exists).toBe(false)
    expect(tpl.total).toBe(0)
    expect(tpl.lines).toHaveLength(2)
    expect(tpl.lines[0]?.ar).toBe(1.5)
    expect(tpl.lines[1]?.ar).toBe('')
    expect(tpl.lines.every((l) => l.qty === 0 && l.amount === 0)).toBe(true)
    const k0 = tpl.lines[0]!.pricingKey
    const k1 = tpl.lines[1]!.pricingKey

    const first = await saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [
        { pricingKey: k0, ar: 2, qty: 10, remark: '  ' },
        { pricingKey: k1, ar: null, qty: 3, remark: '备注' },
      ],
    })
    expect(first.exists).toBe(true)
    expect(first.total).toBe(20)
    expect(first.lines).toHaveLength(2)
    expect(first.lines[0]?.amount).toBe(20)
    expect(first.lines[0]?.remark).toBe('')
    expect(first.lines[1]?.ar).toBe('')
    expect(first.lines[1]?.amount).toBe(0)
    expect(first.periods).toHaveLength(1)
    const firstId = first.periods![0]!.id

    await expect(saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-11', startOn: '2026-11-11', endOn: '2026-11-20',
      lines: [
        { pricingKey: k0, ar: 4, qty: 5, remark: '再存' },
        { pricingKey: k1, ar: 1, qty: 2, remark: '' },
      ],
    })).rejects.toThrow(`该项目该归属月已有客户结算记录（记录 #${firstId}，归属月 2026-11），请更正原记录`)
    const again = await readSettleCustomer('PRJ-D101', '2026-11')
    expect(again.exists).toBe(true)
    expect(again.total).toBe(20)
    expect(again.periods).toHaveLength(1)

    const second = await saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-10', startOn: '2026-10-01', endOn: '2026-10-10',
      lines: [
        { pricingKey: k0, ar: 4, qty: 5, remark: '再存' },
        { pricingKey: k1, ar: 1, qty: 2, remark: '' },
      ],
    })
    expect(second.total).toBe(22)
    expect(second.periods).toHaveLength(1)
    expect((await readSettleCustomer('PRJ-D101', '2026-11')).total).toBe(20)
  })

  it('保存校验: 未知 pricingKey 与负数量/负 AR 拒且不落库', async () => {
    const tpl = await readSettleCustomer('PRJ-D101', '2026-11')
    const k0 = tpl.lines[0]!.pricingKey
    await expect(saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ pricingKey: '["unknown"]', ar: 1, qty: 1, remark: '' }],
    })).rejects.toThrow('表单校验失败：客户结算明细与项目计价配置不一致')
    await expect(saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ pricingKey: k0, ar: 1, qty: -1, remark: '' }],
    })).rejects.toThrow('数量不能为负数')
    await expect(saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ pricingKey: k0, ar: -2, qty: 1, remark: '' }],
    })).rejects.toThrow('AR 不能为负数')
    expect((await readSettleCustomer('PRJ-D101', '2026-11')).exists).toBe(false)
  })

  it('同项多行: 300@10 与 500@12 保存回读两行合计 9000; 同价两批也保留; 带行 id 更正只改该行', async () => {
    const tpl = await readSettleCustomer('PRJ-D101', '2026-11')
    const k0 = tpl.lines[0]!.pricingKey
    const saved = await saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [
        { pricingKey: k0, ar: 10, qty: 300, remark: '第一批' },
        { pricingKey: k0, ar: 12, qty: 500, remark: '第二批' },
      ],
    })
    expect(saved.total).toBe(9000)
    const period = saved.periods![0]!
    const sameKeyLines = (lines: typeof period.lines) => lines.filter((l) => l.pricingKey === k0)
    const two = sameKeyLines(period.lines)
    expect(two).toHaveLength(2)
    expect(two.map((l) => l.ar)).toEqual([10, 12])
    expect(two.map((l) => l.qty)).toEqual([300, 500])
    expect(two[0]!.id).toBeTruthy()
    expect(two[0]!.id).not.toBe(two[1]!.id)
    const reread = await readSettleCustomer('PRJ-D101', '2026-11')
    expect(sameKeyLines(reread.periods![0]!.lines).map((l) => l.id)).toEqual(two.map((l) => l.id))

    const id1 = two[0]!.id!
    const id2 = two[1]!.id!
    const corrected = await saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      recordId: period.id, version: period.version, reason: '第一批补录',
      lines: [
        { id: id1, pricingKey: k0, ar: 10, qty: 350, remark: '第一批' },
        { id: id2, pricingKey: k0, ar: 12, qty: 500, remark: '第二批' },
      ],
    })
    expect(corrected.total).toBe(9500)
    const after = sameKeyLines(corrected.periods![0]!.lines)
    expect(after.map((l) => [l.id, l.qty, l.ar])).toEqual([[id1, 350, 10], [id2, 500, 12]])

    const samePrice = await saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-10', startOn: '2026-10-01', endOn: '2026-10-10',
      lines: [
        { pricingKey: k0, ar: 10, qty: 100, remark: 'A' },
        { pricingKey: k0, ar: 10, qty: 100, remark: 'B' },
      ],
    })
    const batches = sameKeyLines(samePrice.periods![0]!.lines)
    expect(batches).toHaveLength(2)
    expect(batches.map((l) => l.remark)).toEqual(['A', 'B'])
    expect(batches[0]!.id).not.toBe(batches[1]!.id)
  })

  it('旧单行记录回显行 id, 不带 id 更正一律视为新建行', async () => {
    const tpl = await readSettleCustomer('PRJ-D101', '2026-11')
    const k0 = tpl.lines[0]!.pricingKey
    const saved = await saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ pricingKey: k0, ar: 2, qty: 10, remark: '' }],
    })
    const period = saved.periods![0]!
    const line = period.lines.find((l) => l.pricingKey === k0)!
    expect(line.id).toBeTruthy()
    const corrected = await saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      recordId: period.id, version: period.version, reason: '数量更正',
      lines: [{ pricingKey: k0, ar: 2, qty: 12, remark: '' }],
    })
    const next = corrected.periods![0]!.lines.filter((l) => l.pricingKey === k0)
    expect(next).toHaveLength(1)
    expect(next[0]!.id).toBeTruthy()
    expect(next[0]!.id).not.toBe(line.id)
    expect(corrected.total).toBe(24)
  })

  it('更正: 新增无 id 行排在既有带 id 行之前, 两行各自保身份与计价条件', async () => {
    addProject({
      id: 'PRJ-ID-01', name: '行身份前置', customerStageIds: ['1'], customerStageNames: ['数据采集+标注'],
      pricingRows: [{
        id: 'CP-ID-01', customerPricingId: 'CP-ID-01', customerStageId: '1',
        customerStageName: '数据采集+标注', type: '内容审核', unit: '条', queue: 'Q-01', ar: 10,
        est: 10, people: 1, remark: '含返工', stages: [{ stage: '标注' }],
      }],
    })
    const oldKey = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工' })
    const saved = await saveSettleCustomer({
      project: 'PRJ-ID-01', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ customerPricingId: 'CP-ID-01', pricingKey: oldKey, ar: 10, qty: 300, remark: '第一批' }],
    })
    const period = saved.periods![0]!
    const old = period.lines[0]!
    const row = PROJECTS.find((p) => p.id === 'PRJ-ID-01')!.pricingRows![0]!
    Object.assign(row, { queue: 'Q-02', remark: '新条件', ar: 12 })
    const corrected = await saveSettleCustomer({
      project: 'PRJ-ID-01', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      recordId: period.id, version: period.version, reason: '调整顺序并新增',
      lines: [
        { customerPricingId: 'CP-ID-01', pricingKey: oldKey, ar: 15, qty: 50, remark: '新增前置' },
        { id: old.id, customerPricingId: 'CP-ID-01', pricingKey: oldKey, ar: 10, qty: 350, remark: '第一批补录' },
      ],
    })
    expect(corrected.total).toBe(4250)
    const lines = corrected.periods![0]!.lines
    expect(lines).toHaveLength(2)
    expect(lines[0]!.id).toBeTruthy()
    expect(lines[0]!.id).not.toBe(old.id)
    expect(lines[0]).toMatchObject({
      qty: 50, ar: 15, amount: 750, remark: '新增前置', queue: 'Q-02', pricingRemark: '新条件',
      pricingKey: pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-02', pricingRemark: '新条件' }),
    })
    expect(lines[1]).toMatchObject({
      id: old.id, qty: 350, ar: 10, amount: 3500, queue: 'Q-01', pricingRemark: '含返工',
    })
  })

  it('更正: 删旧行并按同项新增无 id 行, 新行取当前条件与提交单价', async () => {
    addProject({
      id: 'PRJ-ID-02', name: '删旧建新', customerStageIds: ['1'], customerStageNames: ['数据采集+标注'],
      pricingRows: [{
        id: 'CP-ID-02', customerPricingId: 'CP-ID-02', customerStageId: '1',
        customerStageName: '数据采集+标注', type: '内容审核', unit: '条', queue: 'Q-01', ar: 10,
        est: 10, people: 1, remark: '含返工', stages: [{ stage: '标注' }],
      }],
    })
    const oldKey = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工' })
    const saved = await saveSettleCustomer({
      project: 'PRJ-ID-02', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ customerPricingId: 'CP-ID-02', pricingKey: oldKey, ar: 10, qty: 100, remark: '旧批次' }],
    })
    const period = saved.periods![0]!
    const old = period.lines[0]!
    const row = PROJECTS.find((p) => p.id === 'PRJ-ID-02')!.pricingRows![0]!
    Object.assign(row, { queue: 'Q-NEW', remark: '新备注', ar: 15 })
    const corrected = await saveSettleCustomer({
      project: 'PRJ-ID-02', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      recordId: period.id, version: period.version, reason: '删旧建新',
      lines: [{ customerPricingId: 'CP-ID-02', pricingKey: oldKey, ar: 13, qty: 40, remark: '新批次' }],
    })
    expect(corrected.total).toBe(520)
    const lines = corrected.periods![0]!.lines
    expect(lines).toHaveLength(1)
    expect(lines[0]!.id).toBeTruthy()
    expect(lines[0]!.id).not.toBe(old.id)
    expect(lines[0]).toMatchObject({
      qty: 40, ar: 13, amount: 520, remark: '新批次', queue: 'Q-NEW', pricingRemark: '新备注',
      pricingKey: pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-NEW', pricingRemark: '新备注' }),
    })
  })

  it('保存后配置改价: 同月读快照不变, 新月份模板按新配置 AR', async () => {
    const tpl = await readSettleCustomer('PRJ-D101', '2026-11')
    const k0 = tpl.lines[0]!.pricingKey
    await saveSettleCustomer({
      project: 'PRJ-D101',
      month: '2026-11',
      startOn: '2026-11-01',
      endOn: '2026-11-10',
      lines: [{ pricingKey: k0, ar: 2, qty: 10, remark: '' }],
    })
    const oldAr = D101.pricing[0]?.ar
    const target = D101.pricing[0]
    if (target) target.ar = 9
    try {
      const same = await readSettleCustomer('PRJ-D101', '2026-11')
      expect(same.lines[0]?.ar).toBe(2)
      const fresh = await readSettleCustomer('PRJ-D101', '2026-10')
      expect(fresh.exists).toBe(false)
      expect(fresh.lines[0]?.ar).toBe(9)
    } finally {
      if (target) target.ar = oldAr ?? null
    }
  })
})

describe('data/settleCustomer mock 轨月份列表与执行侧派生', () => {
  it('月份列表: 项目开始月至当月倒序, 已录 exists/total/updatedAt, 未录 false/0/""; 早于开始月的已存月份也并入', async () => {
    const tpl = await readSettleCustomer('PRJ-D101', '2026-11')
    const k0 = tpl.lines[0]!.pricingKey
    await saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ pricingKey: k0, ar: 2, qty: 10, remark: '' }],
    })
    await saveSettleCustomer({
      project: 'PRJ-D101', month: '2026-06', startOn: '2026-06-01', endOn: '2026-06-10',
      lines: [{ pricingKey: k0, ar: 1, qty: 5, remark: '' }],
    })
    const view = await readSettleCustomerMonths('PRJ-D101')
    expect(view.project).toBe('PRJ-D101')
    expect(view.projectName).toBe(D101.name)
    const months = view.months.map((r) => r.month)
    expect(months[0]).toBe(currentMonth())
    expect([...months].sort((a, b) => b.localeCompare(a))).toEqual(months)
    const range = monthRangeOf(D101.started, currentMonth())
    for (const m of range) expect(months).toContain(m)
    expect(months[months.length - 1]).toBe('2026-06')
    expect(view.customerTotal).toBe(25)
    expect(typeof view.supplierPayable).toBe('number')
    expect(view.diff).toBe(25 - (view.supplierPayable ?? 0))
    expect(view.customerCycle).toMatchObject({ projectId: 'PRJ-D101', type: 'monthly', label: '自然月结' })
    const nov = view.months.find((r) => r.month === '2026-11')
    expect(nov?.exists).toBe(true)
    expect(nov?.total).toBe(20)
    expect(nov?.updatedAt).not.toBe('')
    expect(nov?.startOn).toBe('2026-11-01')
    expect(nov?.endOn).toBe('2026-11-10')
    expect(nov?.supplierPayable).toBeGreaterThanOrEqual(0)
    expect(nov?.diff).toBe(20 - (nov?.supplierPayable ?? 0))
    const oct = view.months.find((r) => r.month === '2026-10')
    expect(oct).toEqual({
      month: '2026-10', exists: false, entered: false, total: 0, updatedAt: '',
      applyState: null, periodCount: 0, needsVerify: false,
      startOn: '2026-10-01', endOn: '2026-10-31', supplierPayable: 0, pendingTotal: 0, diff: null,
    })
  })

  it('月份列表累计/供应商应付/差额与项目周期预览: 已结算申请计入应付, 未录月差额 null; 跨月周期预览跨年', async () => {
    addProject({
      id: 'PRJ-06', name: '累计项目', started: '2026-10-01',
      customerStageIds: ['1'], customerStageNames: ['数据采集+标注'],
      pricingRows: [{
        id: 'CP-06', customerPricingId: 'CP-06', customerStageId: '1', customerStageName: '数据采集+标注',
        type: '内容审核', unit: '条', queue: 'Q-01', ar: 2, est: 10, people: 1, remark: '',
        stages: [{ stage: '标注' }],
      }],
    })
    const tpl = await readSettleCustomer('PRJ-06', '2026-11')
    const k0 = tpl.lines[0]!.pricingKey
    await saveSettleCustomer({
      project: 'PRJ-06', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ pricingKey: k0, ar: 2, qty: 10, remark: '' }],
    })
    pushApply({
      id: 'SA-2611-P1', month: '2026-11', state: '已结算', proj: 'PRJ-06',
      lines: [line({ qty: 10, price: 1, amount: 10, coef: 80, bonus: 1 })],
    })
    pushApply({
      id: 'SA-2611-P2', month: '2026-10', state: '待商务审批', proj: 'PRJ-06',
      lines: [line({ amount: 50 })],
    })
    await saveSettleCustomerCycle({ project: 'PRJ-06', type: 'custom', startDay: 21, endDay: 20 })
    const view = await readSettleCustomerMonths('PRJ-06')
    expect(view.customerTotal).toBe(20)
    expect(view.supplierPayable).toBe(9)
    expect(view.pendingTotal).toBe(50)
    expect(view.diff).toBe(11)
    expect(view.customerCycle).toMatchObject({ type: 'custom', startDay: 21, endDay: 20 })
    const nov = view.months.find((r) => r.month === '2026-11')!
    expect(nov).toMatchObject({
      startOn: '2026-11-01', endOn: '2026-11-10', supplierPayable: 9, pendingTotal: 0, diff: 11,
    })
    const oct = view.months.find((r) => r.month === '2026-10')!
    expect(oct).toMatchObject({
      exists: false, supplierPayable: 0, pendingTotal: 50, diff: null, applyState: '待商务审批',
      startOn: '2026-09-21', endOn: '2026-10-20',
    })
  })

  it('W3 月份列表 applyState: 非草稿状态词 / 仅草稿 null / 多批取最新 / 分叉批为空', async () => {
    pushApply({ id: 'SA-2611-001', month: '2026-11', state: '待商务审批', lines: [line()] })
    pushApply({ id: 'SA-2610-001', month: '2026-10', state: '草稿', lines: [line()] })
    pushApply({ id: 'SA-2609-001', month: '2026-09', state: '已结算', batch: 'BT-2609-001', lines: [line()] })
    pushApply({ id: 'SA-2609-009', month: '2026-09', state: '待财务审批', batch: 'BT-2609-002', lines: [line()] })
    pushApply({ id: 'SA-2608-001', month: '2026-08', state: '待商务审批', batch: 'BT-2608-001', lines: [line()] })
    pushApply({ id: 'SA-2608-002', month: '2026-08', state: '待总经办审批', batch: 'BT-2608-001', lines: [line()] })
    const view = await readSettleCustomerMonths('PRJ-D101')
    const by = (m: string): string | null | undefined => view.months.find((r) => r.month === m)?.applyState
    expect(by('2026-11')).toBe('待商务审批')
    expect(by('2026-10')).toBeNull()
    expect(by('2026-09')).toBe('待财务审批')
    expect(by('2026-08')).toBe('')
  })

  it('执行侧仅草稿/无申请: apply=null, supplierTotal=0, supplierLines=[]', async () => {
    pushApply({ id: 'SA-2611-D1', month: '2026-11', state: '草稿', lines: [line()] })
    const view = await readSettleCustomer('PRJ-D101', '2026-11')
    expect(view.apply).toBeNull()
    expect(view.supplierTotal).toBe(0)
    expect(view.supplierLines).toEqual([])
  })

  it('执行侧派生: 非草稿 (含已回退/多供应商批) 金额 ROUND(amount×coef/100)+bonus, 行按单号升序, stage→客户环节', async () => {
    addProject({
      id: 'PRJ-CS', name: '客户环节项目', customerStageIds: ['1'], customerStageNames: ['数据采集+标注'],
      pricingRows: [], lines: [], pricing: [],
    })
    pushApply({
      id: 'SA-2611-002', month: '2026-11', state: '已结算', proj: 'PRJ-CS',
      sup: 'S002', supplierName: '西安数联', batch: 'BT-2611-001',
      lines: [line({ type: '违规归类', unit: '条', stage: '质检', qty: 10, price: '', amount: 20, coef: 50, bonus: -5, queue: 'Q-02', pricingRemark: '含返工' })],
    })
    pushApply({
      id: 'SA-2611-001', month: '2026-11', state: '已结算', proj: 'PRJ-CS',
      sup: 'S001', supplierName: '成都云标', batch: 'BT-2611-001',
      lines: [line({ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1, amount: 100, coef: 80, bonus: 10, queue: 'Q-01', pricingRemark: '含返工' })],
    })
    const view = await readSettleCustomer('PRJ-CS', '2026-11')
    expect(view.apply?.key).toBe('BT-2611-001')
    expect(view.apply?.state).toBe('已结算')
    expect(view.apply?.supplierCount).toBe(2)
    expect(view.apply?.rows.map((r) => r.id)).toEqual(['SA-2611-001', 'SA-2611-002'])
    expect(view.supplierTotal).toBe(95)
    expect(view.pendingTotal).toBe(0)
    expect(view.supplierLines).toHaveLength(2)
    expect(view.supplierLines[0]).toEqual({
      pricingKey: pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工' }),
      customerStageId: '1', stage: '标注', sup: 'S001', supplierName: '成都云标',
      applyCode: 'SA-2611-001', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工',
      qty: 100, price: 1, coef: 80, bonus: 10, amount: 90,
    })
    expect(view.supplierLines[1]).toEqual({
      pricingKey: pricingKeyOf({ customerStageId: '', type: '违规归类', unit: '条', queue: 'Q-02', pricingRemark: '含返工' }),
      customerStageId: '', stage: '质检', sup: 'S002', supplierName: '西安数联',
      applyCode: 'SA-2611-002', type: '违规归类', unit: '条', queue: 'Q-02', pricingRemark: '含返工',
      qty: 10, price: '', coef: 50, bonus: -5, amount: 5,
    })
  })

  it('同项目同月多条非草稿批: 取单号最大行所在批, 其余批不混入不报错; 批内状态不一致 state 为空', async () => {
    pushApply({
      id: 'SA-2611-001', month: '2026-11', state: '已结算', batch: 'BT-2611-001', sup: 'S001',
      lines: [line({ amount: 10, qty: 10, price: 1 })],
    })
    pushApply({
      id: 'SA-2611-002', month: '2026-11', state: '已回退', batch: 'BT-2611-001', sup: 'S002',
      lines: [line({ amount: 20, qty: 20, price: 1 })],
    })
    pushApply({
      id: 'SA-2611-009', month: '2026-11', state: '待商务审批', batch: 'BT-2611-002', sup: 'S003',
      lines: [line({ amount: 50, qty: 50, price: 1 })],
    })
    pushApply({
      id: 'SA-2611-010', month: '2026-11', state: '待财务审批', batch: 'BT-2611-002', sup: 'S004',
      lines: [line({ amount: 60, qty: 60, price: 1 })],
    })
    const view = await readSettleCustomer('PRJ-D101', '2026-11')
    expect(view.apply?.key).toBe('BT-2611-002')
    expect(view.apply?.state).toBe('')
    expect(view.apply?.rows.map((r) => r.id)).toEqual(['SA-2611-009', 'SA-2611-010'])
    expect(view.supplierTotal).toBe(10)
    expect(view.pendingTotal).toBe(110)
    expect(view.supplierLines.map((l) => l.applyCode)).toEqual(['SA-2611-001'])
  })
})

describe('data/settleSummary mock 轨', () => {
  it('商务: 已录客户结算时含客户金额/差额/客户明细; 供应商侧含 coef+bonus 有效小计; PM 无任何客户字段', async () => {
    pushApply({ id: 'SA-M-1', month: '2026-11', state: '已结算', lines: [line({ coef: 80, bonus: 10 })] })
    const tpl = await readSettleCustomer('PRJ-D101', '2026-11')
    const k0 = tpl.lines[0]!.pricingKey
    const k1 = tpl.lines[1]!.pricingKey
    await saveSettleCustomer({
      project: 'PRJ-D101',
      month: '2026-11',
      startOn: '2026-11-01',
      endOn: '2026-11-10',
      lines: [
        { pricingKey: k0, ar: 2, qty: 10, remark: '客户核对' },
        { pricingKey: k1, ar: 1, qty: 2, remark: '' },
      ],
    })
    const biz = await readSettleSummary('PRJ-D101', '2026-11', true)
    if (!('customerEntered' in biz)) throw new Error('商务摘要缺客户字段')
    expect(biz.customerEntered).toBe(true)
    expect(biz.supplierTotal).toBe(90)
    expect(biz.customerTotal).toBe(22)
    expect(biz.diff).toBe(-68)
    // PRJ-D101 未选客户环节 → 全落未归类组
    expect(biz.groups).toHaveLength(1)
    const group = biz.groups[0]
    expect(group?.customerStageId).toBe('')
    expect(group?.customerStageName).toBe('未归类')
    expect(group?.supplierAmount).toBe(90)
    expect(group?.customerAmount).toBe(22)
    expect(group?.diff).toBe(-68)
    const stage = group?.stages.find((s) => s.stage === '标注')
    expect(stage?.supplierAmount).toBe(90)
    expect(stage?.customerAmount).toBe(20)
    expect(stage?.diff).toBe(-70)
    expect(stage?.customerLines?.[0]?.remark).toBe('客户核对')
    expect(stage?.supplierLines[0]?.amount).toBe(90)

    const pm = await readSettleSummary('PRJ-D101', '2026-11', false)
    expect('customerEntered' in pm).toBe(false)
    expect(JSON.stringify(pm)).not.toContain('customerLines')
    expect(JSON.stringify(pm)).not.toContain('customerAmount')
    expect(pm.supplierTotal).toBe(90)
    expect(pm.groups[0]?.stages[0]?.supplierAmount).toBe(90)
  })

  it('未录客户结算: customerEntered=false, 客户金额/差额 null, 客户明细空; 草稿/已回退申请不计供应商侧', async () => {
    pushApply({ id: 'SA-M-2', month: '2026-10', state: '已结算', lines: [line({ coef: 80, bonus: 10 })] })
    pushApply({ id: 'SA-M-3', month: '2026-10', state: '草稿', lines: [line({ coef: 80, bonus: 10 })] })
    pushApply({ id: 'SA-M-4', month: '2026-10', state: '已回退', lines: [line({ coef: 80, bonus: 10 })] })
    const biz = await readSettleSummary('PRJ-D101', '2026-10', true)
    if (!('customerEntered' in biz)) throw new Error('商务摘要缺客户字段')
    expect(biz.customerEntered).toBe(false)
    expect(biz.customerTotal).toBeNull()
    expect(biz.diff).toBeNull()
    expect(biz.supplierTotal).toBe(90)
    const group = biz.groups[0]
    expect(group?.customerAmount).toBeNull()
    expect(group?.diff).toBeNull()
    expect(group?.stages[0]?.customerAmount).toBeNull()
    expect(group?.stages[0]?.diff).toBeNull()
    expect(group?.stages[0]?.customerLines).toEqual([])
  })
})

describe('data/settleCustomer mock 轨 ticket 09 历史计价', () => {
  const KEY1 = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工' })
  const KEY2 = pricingKeyOf({ customerStageId: '1', type: '语音采集', unit: '小时', queue: 'Q-02', pricingRemark: '夜间' })
  const KEYX = pricingKeyOf({ customerStageId: '1', type: '其他项目', unit: '件', queue: '', pricingRemark: '' })

  function pricingRow(id: string, type: string, unit: string, queue: string, ar: number, remark: string, stage: string) {
    return {
      id, customerPricingId: id, customerStageId: '1', customerStageName: '数据采集+标注', type, unit,
      queue, ar, est: 100, people: 1, remark, stages: [{ stage }],
    }
  }

  it('停用后补行保价: 原行 100@10 配置改 12 停用后补停用项 20@5, 重开总计 1100; 手动改价与重复打开保存稳定', async () => {
    const proj = addProject({
      id: 'PRJ-H09', name: '历史计价mock',
      pricingRows: [
        pricingRow('cp1', '内容审核', '条', 'Q-01', 10, '含返工', '标注'),
        pricingRow('cp2', '语音采集', '小时', 'Q-02', 5, '夜间', '采集'),
      ],
    })
    const saved = await saveSettleCustomer({
      project: 'PRJ-H09', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ customerPricingId: 'cp1', pricingKey: KEY1, ar: 10, qty: 100, remark: '' }],
    })
    expect(saved.periods![0]!.lines).toHaveLength(1)
    const period = saved.periods![0]!
    const old = period.lines[0]!

    const rows = proj.pricingRows!
    Object.assign(rows[0]!, { ar: 12, queue: 'Q-改', remark: '备注改', disabled: true })
    rows[1]!.disabled = true
    const corrected = await saveSettleCustomer({
      project: 'PRJ-H09', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      recordId: period.id, version: period.version, reason: '补录历史工作',
      lines: [
        { id: old.id, customerPricingId: 'cp1', pricingKey: KEY1, ar: 10, qty: 100, coef: 100, bonus: 0, remark: '' },
        { customerPricingId: 'cp2', pricingKey: KEY2, ar: 5, qty: 20, remark: '补录' },
      ],
    })
    expect(corrected.total).toBe(1100)
    const lines = corrected.periods![0]!.lines
    expect(lines).toHaveLength(2)
    expect(lines[0]).toMatchObject({
      id: old.id, customerPricingId: 'cp1', pricingKey: KEY1, type: '内容审核', unit: '条',
      queue: 'Q-01', pricingRemark: '含返工', ar: 10, qty: 100, amount: 1000,
    })
    expect(lines[1]).toMatchObject({
      customerPricingId: 'cp2', pricingKey: KEY2, type: '语音采集', unit: '小时',
      queue: 'Q-02', pricingRemark: '夜间', ar: 5, qty: 20, amount: 100,
    })
    expect(rows[0]!.disabled).toBe(true)
    expect(rows[1]!.disabled).toBe(true)
    const reread = await readSettleCustomer('PRJ-H09', '2026-11')
    expect(reread.total).toBe(1100)
    expect(reread.periods![0]!.lines[0]).toMatchObject({ ar: 10, queue: 'Q-01', pricingRemark: '含返工' })
    const fresh = await readSettleCustomer('PRJ-H09', '2026-10')
    expect(fresh.lines).toHaveLength(0)
    expect(fresh.pricingOptions?.filter((o) => o.disabled).map((o) => o.customerPricingId))
      .toEqual(['cp1', 'cp2'])

    const changed = await saveSettleCustomer({
      project: 'PRJ-H09', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      recordId: period.id, version: corrected.periods![0]!.version, reason: '明确改价',
      lines: [
        { id: old.id, customerPricingId: 'cp1', pricingKey: KEY1, ar: 11, qty: 100, coef: 100, bonus: 0, remark: '' },
        { id: lines[1]!.id, customerPricingId: 'cp2', pricingKey: KEY2, ar: 5, qty: 20, coef: 100, bonus: 0, remark: '补录' },
      ],
    })
    expect(changed.total).toBe(1200)
    expect(changed.periods![0]!.lines[0]).toMatchObject({ ar: 11, amount: 1100 })
    const reopened = await readSettleCustomer('PRJ-H09', '2026-11')
    expect(reopened.periods![0]!.lines[0]).toMatchObject({ ar: 11, amount: 1100 })

    const again = await saveSettleCustomer({
      project: 'PRJ-H09', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      recordId: period.id, version: changed.periods![0]!.version,
      lines: changed.periods![0]!.lines.map((l) => ({
        id: l.id, customerPricingId: l.customerPricingId, pricingKey: l.pricingKey,
        ar: Number(l.ar), qty: l.qty, coef: 100, bonus: 0, remark: l.remark,
      })),
    })
    expect(again.total).toBe(1200)
    expect(again.periods![0]!.lines.map((l) => l.id))
      .toEqual(changed.periods![0]!.lines.map((l) => l.id))
    expect(again.periods![0]!.lines).toHaveLength(2)

    addProject({
      id: 'PRJ-H09B', name: '他项目',
      pricingRows: [pricingRow('cpx', '其他项目', '件', '', 1, '', '采集')],
    })
    await expect(saveSettleCustomer({
      project: 'PRJ-H09', month: '2026-09', startOn: '2026-09-01', endOn: '2026-09-30',
      lines: [{ customerPricingId: 'cpx', pricingKey: KEYX, ar: 1, qty: 1, remark: '' }],
    })).rejects.toThrow('表单校验失败：客户结算明细与项目计价配置不一致')
    await expect(saveSettleCustomer({
      project: 'PRJ-H09', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      recordId: period.id, version: again.periods![0]!.version, reason: '串项目',
      lines: [
        { id: old.id, customerPricingId: 'cp1', pricingKey: KEY1, ar: 11, qty: 100, coef: 100, bonus: 0, remark: '' },
        { customerPricingId: 'cpx', pricingKey: KEYX, ar: 1, qty: 1, remark: '' },
      ],
    })).rejects.toThrow('表单校验失败：客户结算明细与项目计价配置不一致')
    expect((await readSettleCustomer('PRJ-H09', '2026-11')).total).toBe(1200)
  })

  it('新录入只保存主动提交的行, 未选计价项不自动补零行; 停用项新录入被拒', async () => {
    addProject({
      id: 'PRJ-H09N', name: '新录mock',
      pricingRows: [
        pricingRow('cp1', '内容审核', '条', 'Q-01', 10, '含返工', '标注'),
        pricingRow('cp2', '语音采集', '小时', 'Q-02', 5, '夜间', '采集'),
      ],
    })
    const saved = await saveSettleCustomer({
      project: 'PRJ-H09N', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ customerPricingId: 'cp1', pricingKey: KEY1, ar: 10, qty: 5, remark: '' }],
    })
    expect(saved.total).toBe(50)
    expect(saved.periods![0]!.lines).toHaveLength(1)
    expect(saved.periods![0]!.lines[0]!.customerPricingId).toBe('cp1')

    const proj = PROJECTS.find((p) => p.id === 'PRJ-H09N')!
    proj.pricingRows![1]!.disabled = true
    await expect(saveSettleCustomer({
      project: 'PRJ-H09N', month: '2026-10', startOn: '2026-10-01', endOn: '2026-10-10',
      lines: [{ customerPricingId: 'cp2', pricingKey: KEY2, ar: 5, qty: 1, remark: '' }],
    })).rejects.toThrow('表单校验失败：客户结算明细与项目计价配置不一致')
  })
})

describe('10 客户结算调价提示 mock 轨: 调价台账与后端同规则', () => {
  const PRICING_ROW = (ar: number | null) => ({
    id: 'CP-M1', customerPricingId: 'CP-M1', customerStageId: '1', customerStageName: '数据采集+标注',
    type: '内容审核', unit: '条', queue: 'Q-01', ar, est: 10, people: 1, remark: '',
    stages: [{
      stage: '标注',
      details: [{
        id: 'D-M1', comboId: 'D-M1', type: '内容审核', unit: '条', queue: 'Q-01', remark: '',
        ap: 2, baseDone: 0, doneManual: 0, done: 0,
      }],
    }],
  })

  async function makeProject(name: string, ar: number | null): Promise<Project> {
    const created = await createProject({
      name, customer: 'C1', pm: '沈枭雄', pms: ['沈枭雄'], bizOwners: ['白慧娟'],
      started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, members: [], tags: [],
      stages: ['标注'], customerStages: ['1'], pricingRows: [PRICING_ROW(ar)],
    })
    extraProjects.push(created)
    return PROJECTS.find((x) => x.id === created.id)!
  }

  async function changeAr(p: Project, ar: number, reason?: string): Promise<void> {
    const rows = p.pricingRows!.map((r) => ({
      ...r, ar,
      stages: r.stages.map((s) => ({ ...s, details: (s.details ?? []).map((d) => ({ ...d })) })),
    }))
    await updateProject(p.id, {
      name: p.name, customer: p.customer, pm: p.pm, pms: p.pms ?? [p.pm],
      bizOwners: p.bizOwners ?? [], started: p.started, deadline: p.deadline,
      accuracy: p.accuracy, insiders: p.insiders, members: p.members ?? [], tags: p.tags,
      stages: p.stages, customerStages: p.customerStageIds ?? ['1'], pricingRows: rows,
      ...(reason ? { reason } : {}),
    })
  }

  beforeEach(() => {
    resetMockPricingHistory()
    localStorage.removeItem('oa-copy.session')
  })
  afterEach(() => {
    resetMockPricingHistory()
    localStorage.removeItem('oa-copy.session')
  })

  it('调价记录可按客户计价行读取并区分旧价新价与原因; 首次填入报价不记调价; 过滤隔离其它计价行', async () => {
    const p = await makeProject('调价提示mock项目', 10)
    await changeAr(p, 12, '客户议价上调')
    const rows = await readCustomerPriceChanges(p.id, 'CP-M1')
    expect(rows).toHaveLength(1)
    expect(rows[0]).toMatchObject({
      side: 'customer', entryKind: 'price_change', priceField: 'ar_price',
      customerPricingId: 'CP-M1', priceBefore: '10', priceAfter: '12', changeReason: '客户议价上调',
    })
    expect(rows[0]!.effectiveAt).toBeTruthy()
    expect(await readCustomerPriceChanges(p.id, 'CP-OTHER')).toEqual([])

    const fresh = await makeProject('首次报价mock项目', null)
    await changeAr(fresh, 8)
    expect(await readCustomerPriceChanges(fresh.id, 'CP-M1')).toEqual([])
  })

  it('缺失旧价保持未知; mock 种子含缺失旧价记录', async () => {
    const rows = await readCustomerPriceChanges('PRJ-D101', 'cp-1')
    expect(rows).toHaveLength(1)
    expect(rows[0]).toMatchObject({ priceBefore: '', priceAfter: '1.5' })
    expect(rows[0]!.missing).toContain('ar_price')
    expect(pricingHistoryPriceText(rows[0]!, 'priceBefore')).toBe('未知')
    expect(await readCustomerPriceChanges('PRJ-D101', 'cp-2')).toEqual([])
  })

  it('角色与侧别可见性: 项目经理/供应商看不到客户侧调价; 客户侧/执行侧过滤生效', async () => {
    const p = await makeProject('调价权限mock项目', 10)
    await changeAr(p, 13, '调价')
    localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'pm', name: 'PM', role: '项目经理' }))
    expect(await readCustomerPriceChanges(p.id, 'CP-M1')).toEqual([])
    expect(queryMockPricingHistory({ project: p.id, side: 'customer' })).toEqual([])
    localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'sup', name: '供应商', role: '供应商', base: 'supplier' }))
    expect(queryMockPricingHistory({ project: p.id, side: 'customer' })).toEqual([])
    localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' }))
    expect(MOCK_PRICING_HISTORY.some((r) => r.projectCode === p.id)).toBe(true)
    expect(queryMockPricingHistory({ project: p.id, side: 'customer', entryKind: 'price_change' })).toHaveLength(1)
    expect(queryMockPricingHistory({ project: p.id, side: 'execution' })).toEqual([])
  })
})
