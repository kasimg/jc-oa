// @vitest-environment jsdom
// 客户结算期 (ticket 03/04/05): 周期/结算期纯规则 + mock 轨按月唯一
// (空月可新建, 已录月份拒绝新建并指向原记录, 改变起止日期不能新增同月第二张, 不同月份独立),
// 存量同月多笔按月汇总/逐笔更正/禁止新增, 迁月至空月与目标月冲突, 过期版本冲突, 0 与未录区分,
// 项目级结算周期隔离与跨年/闰年预览。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { PROJECTS, type Project } from '@/data/projects'
import {
  readSettleCustomer,
  readSettleCustomerMonths,
  saveSettleCustomer,
  saveSettleCustomerCycle,
} from '@/data/settleCustomer'
import { MOCK_PERIODS } from '@/data/settleCustomerMemory'
import {
  cycleInputError,
  cycleLabelOf,
  cyclePeriodOf,
  cyclePreviewRows,
  monthConflictMessage,
  monthStateOf,
  periodInputError,
} from '@/biz/settleCustomer'
import type {
  SettleCustomerLine,
  SettleCustomerPeriod,
  SettleCustomerPeriodLine,
} from '@/data/settleCustomer'

const extraProjects: Project[] = []
function addProject(id: string, customer: string): Project {
  const p = {
    id, name: `${id}项目`, pm: '沈枭雄', state: '执行中', customer, customerShort: '共用客户',
    started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
    customerStageIds: ['1'], customerStageNames: ['数据采集+标注'],
    parties: [], pricing: [], lines: [], stages: [], tags: [], logs: [],
    pricingRows: [{
      id: 'CP-1', customerPricingId: 'CP-1', customerStageId: '1', customerStageName: '数据采集+标注',
      type: '内容审核', unit: '条', queue: 'Q-01', ar: 2, est: 10, people: 1, remark: '',
      stages: [{ stage: '标注' }],
    }],
  } as unknown as Project
  PROJECTS.push(p)
  extraProjects.push(p)
  return p
}

function period(over: Partial<SettleCustomerPeriod> = {}): SettleCustomerPeriod {
  return {
    id: 'p1', attributionMonth: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
    amount: 0, lineCount: 0, legacy: false, needsVerify: false, pendingVerify: [],
    snapshot: { tags: [], owners: [] }, lines: [], version: 1, createdAt: '', updatedAt: '', ...over,
  }
}

function resetMock(): void {
  MOCK_PERIODS.clear()
  // resetMockSettleCustomers would attach module state; direct clear keeps seed helper simple
}

function seedLegacy(project: string, id: string, over: {
  month?: string
  startOn?: string
  endOn?: string
  total: number
  lines: SettleCustomerLine[]
  version?: number
  updatedAt?: string
}): void {
  const month = over.month ?? '2026-11'
  MOCK_PERIODS.set(id, {
    id, project, month, startOn: over.startOn ?? `${month}-01`, endOn: over.endOn ?? `${month}-10`,
    lines: over.lines, total: over.total, updatedAt: over.updatedAt ?? `${month}-01 09:00`,
    version: over.version ?? 1, legacy: false, pendingVerify: [],
    snapshot: { tags: [], owners: ['白慧娟'], owner: '白慧娟', projectName: `${project}项目` },
  })
}

async function templateLine(project = 'PRJ-P1'): Promise<SettleCustomerLine> {
  return (await readSettleCustomer(project, '2026-12')).lines[0]!
}

beforeEach(() => {
  resetMock()
  addProject('PRJ-P1', 'C-SHARED')
  addProject('PRJ-P2', 'C-SHARED')
})
afterEach(() => {
  resetMock()
  for (const p of extraProjects.splice(0)) {
    const i = PROJECTS.findIndex((x) => x.id === p.id)
    if (i >= 0) PROJECTS.splice(i, 1)
  }
})

describe('biz/settleCustomer 周期与结算期纯规则', () => {
  it('客户结算周期面板用 OaSelect size=md, 不再用原生 select', () => {
    const src = readFileSync(join(process.cwd(), 'src/components/SettleCustomerPeriodPanel.vue'), 'utf8')
    expect(src).toContain('<OaSelect')
    expect(src).toContain('size="md"')
    expect(src).not.toMatch(/<select\b/)
  })

  it('周期文案与校验: 仅自然月/跨月/手动指定, 取消独立周结', () => {
    expect(cycleLabelOf('manual')).toBe('手动指定')
    expect(cycleLabelOf('monthly')).toBe('自然月结')
    expect(cycleLabelOf('custom', 21, 20)).toBe('每月21日至次月20日')
    expect(cycleLabelOf('custom', 5, 5)).toBe('每月5日')
    expect(cycleInputError('monthly')).toBe('')
    expect(cycleInputError('manual')).toBe('')
    expect(cycleInputError('weekly')).toContain('请选择有效的客户结算周期')
    expect(cycleInputError('custom', null, null)).toBe('')
    expect(cycleInputError('custom', 1, 31)).toBe('')
    expect(cycleInputError('custom', 0, 20)).toContain('1~31')
    expect(cycleInputError('custom', null, 20)).toContain('1~31')
    expect(cycleInputError('yearly')).toContain('请选择有效的客户结算周期')
  })

  it('归属月占用状态: 空月 / 正常单张 / 存量原始多笔; 冲突文案指向原记录与归属月', () => {
    expect(monthStateOf(undefined)).toBe('empty')
    expect(monthStateOf([])).toBe('empty')
    expect(monthStateOf([period({ id: 'a' })])).toBe('single')
    expect(monthStateOf([period({ id: 'a' }), period({ id: 'b' })])).toBe('legacy-multi')
    expect(monthConflictMessage({ id: 'p9' }, '2026-11'))
      .toBe('该项目该归属月已有客户结算记录（记录 #p9，归属月 2026-11），请更正原记录')
  })

  it('跨年/闰年预览: 跨月默认上月21日至本月20日, 自然月覆盖闰年二月, 手动不伪造日期', () => {
    expect(cyclePeriodOf('custom', null, null, '2027-01'))
      .toEqual({ startOn: '2026-12-21', endOn: '2027-01-20' })
    expect(cyclePeriodOf('custom', 21, 20, '2027-01'))
      .toEqual({ startOn: '2026-12-21', endOn: '2027-01-20' })
    expect(cyclePeriodOf('monthly', null, null, '2028-02'))
      .toEqual({ startOn: '2028-02-01', endOn: '2028-02-29' })
    expect(cyclePeriodOf('monthly', null, null, '2027-02'))
      .toEqual({ startOn: '2027-02-01', endOn: '2027-02-28' })
    expect(cyclePeriodOf('custom', 5, 5, '2027-01'))
      .toEqual({ startOn: '2027-01-05', endOn: '2027-01-05' })
    expect(cyclePeriodOf('manual', null, null, '2027-01')).toBeNull()
    expect(cyclePreviewRows('custom', 21, 20, '2026-12', 3)).toEqual([
      { month: '2026-12', startOn: '2026-11-21', endOn: '2026-12-20' },
      { month: '2027-01', startOn: '2026-12-21', endOn: '2027-01-20' },
      { month: '2027-02', startOn: '2027-01-21', endOn: '2027-02-20' },
    ])
    expect(cyclePreviewRows('manual', null, null, '2027-01', 2)).toEqual([
      { month: '2027-01', startOn: '', endOn: '' },
      { month: '2027-02', startOn: '', endOn: '' },
    ])
  })

  it('保存前校验: 起止日期完整/顺序、更正敏感变更必填原因、存量更正可补日期', () => {
    const base = { month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10', lines: [] }
    expect(periodInputError({ ...base, startOn: '', endOn: '' })).toBe('请填写客户结算起止日期')
    expect(periodInputError({ ...base, endOn: '2026-10-31' })).toBe('结束日期不能早于开始日期')
    expect(periodInputError({ ...base, startOn: '2026-02-30', endOn: '2026-03-01' })).toBe('客户结算日期格式不正确')
    expect(periodInputError({ ...base, startOn: '2026-13-01', endOn: '2026-12-01' })).toBe('客户结算日期格式不正确')
    const existing = period({ id: 'p1', amount: 20 })
    expect(periodInputError({ ...base, recordId: 'p1', existing, startOn: '2026-11-02' }))
      .toBe('更正金额、日期或归属月必须填写原因')
    expect(periodInputError({ ...base, recordId: 'p1', existing, startOn: '2026-11-02', reason: '日期录错' })).toBe('')
    expect(periodInputError({
      month: '2026-11', startOn: '', endOn: '', recordId: 'old',
      existing: period({ id: 'old', startOn: '', endOn: '', legacy: true }), lines: [],
    })).toBe('')
    expect(periodInputError({ ...base, mode: 'gross', grossTotal: '' })).toBe('含税总额须填写大于等于 0 的金额')
    expect(periodInputError({ ...base, mode: 'gross', grossTotal: '-1' })).toBe('含税总额须填写大于等于 0 的金额')
    expect(periodInputError({ ...base, mode: 'gross', grossTotal: '0' })).toBe('')
    const grossExisting = period({ id: 'g1', mode: 'gross', amount: 400 })
    expect(periodInputError({
      ...base, mode: 'gross', grossTotal: '380', recordId: 'g1', existing: grossExisting,
    })).toBe('更正金额、日期或归属月必须填写原因')
    expect(periodInputError({
      ...base, mode: 'gross', grossTotal: '380', recordId: 'g1', existing: grossExisting, reason: '客户复核',
    })).toBe('')
    expect(periodInputError({
      ...base, mode: 'gross', grossTotal: '400', recordId: 'g1', existing: grossExisting,
    })).toBe('')
    const zeroGross = period({ id: 'g0', mode: 'gross', amount: 0 })
    expect(periodInputError({
      ...base, mode: 'gross', grossTotal: '100', recordId: 'g0', existing: zeroGross,
    })).toBe('更正金额、日期或归属月必须填写原因')
    expect(periodInputError({ ...base, mode: 'gross', grossTotal: '100000000000000' }))
      .toBe('含税总额超出金额上限')
    expect(periodInputError({ ...base, mode: 'gross', grossTotal: '99999999999999.99' })).toBe('')
    const oldLine: SettleCustomerPeriodLine = {
      pricingKey: 'k', customerStageId: '1', customerStageName: '', stage: '', type: '',
      unit: '', queue: '', pricingRemark: '', ar: 1, qty: 1, amount: 1, remark: '旧',
    }
    const noteOnly = { pricingKey: 'k', ar: 1, qty: 1, remark: '新' }
    expect(periodInputError({
      ...base, recordId: 'p1',
      existing: period({ id: 'p1', lines: [oldLine] }),
      lines: [noteOnly],
    })).toBe('更正金额、日期或归属月必须填写原因')
    expect(periodInputError({
      ...base, recordId: 'p1',
      existing: period({ id: 'p1', lines: [oldLine] }),
      lines: [noteOnly], reason: '补充明细备注',
    })).toBe('')
    expect(periodInputError({
      ...base, recordId: 'p1',
      existing: period({ id: 'p1', lines: [oldLine] }),
      lines: [],
    })).toBe('更正金额、日期或归属月必须填写原因')
  })
})

describe('data/settleCustomer mock 轨按月唯一与周期', () => {
  it('空月可新建; 已录月份改起止日期也不能新增第二张; 不同月份独立', async () => {
    const k0 = (await templateLine('PRJ-P1')).pricingKey
    const saved = await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ pricingKey: k0, ar: 2, qty: 10, remark: '' }],
    })
    const first = saved.periods![0]!
    await expect(saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-11', endOn: '2026-11-20',
      lines: [{ pricingKey: k0, ar: 1, qty: 1, remark: '' }],
    })).rejects.toThrow(`该项目该归属月已有客户结算记录（记录 #${first.id}，归属月 2026-11），请更正原记录`)
    expect((await readSettleCustomer('PRJ-P1', '2026-11')).total).toBe(20)
    const dec = await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-12', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ pricingKey: k0, ar: 2, qty: 1, remark: '' }],
    })
    expect(dec.total).toBe(2)
    expect(dec.periods).toHaveLength(1)
    expect((await readSettleCustomer('PRJ-P1', '2026-11')).periods).toHaveLength(1)
    const months = await readSettleCustomerMonths('PRJ-P1')
    expect(months.months.find((m) => m.month === '2026-11')).toMatchObject({ exists: true, periodCount: 1 })
    expect(months.months.find((m) => m.month === '2026-10')).toMatchObject({ exists: false, periodCount: 0 })
  })

  it('存量同月多笔: 按月汇总、禁止新增、逐笔更正保留其他记录; 过期版本拒绝; 迁月至空月成功, 目标月已录拒绝', async () => {
    const base = await templateLine('PRJ-P1')
    const line = (qty: number, ar: number): SettleCustomerLine => ({
      ...base, qty, ar, amount: qty * ar, coef: 100, bonus: 0, finalAmount: qty * ar, remark: '',
    })
    seedLegacy('PRJ-P1', 'p1', { total: 100, lines: [line(10, 10)], updatedAt: '2026-11-01 09:00' })
    seedLegacy('PRJ-P1', 'p2', {
      total: 120, lines: [line(12, 10)], version: 2, updatedAt: '2026-11-02 10:00',
    })
    seedLegacy('PRJ-P1', 'p3', {
      month: '2026-09', startOn: '2026-09-01', endOn: '2026-09-10', total: 50,
      lines: [line(5, 10)], updatedAt: '2026-09-01 09:00',
    })
    const view = await readSettleCustomer('PRJ-P1', '2026-11')
    expect(view.total).toBe(220)
    expect(view.periods?.map((p) => p.id)).toEqual(['p1', 'p2'])
    expect(view.periods?.[1]).toMatchObject({ id: 'p2', amount: 120, version: 2 })
    expect((await readSettleCustomerMonths('PRJ-P1')).months.find((m) => m.month === '2026-11'))
      .toMatchObject({ exists: true, total: 220, periodCount: 2 })

    await expect(saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-15', endOn: '2026-11-20',
      lines: [{ pricingKey: base.pricingKey, ar: 1, qty: 1, remark: '' }],
    })).rejects.toThrow('记录 #p1')

    const corrected = await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-08', endOn: '2026-11-15',
      recordId: 'p2', version: 2, reason: '第二笔更正',
      lines: [{ pricingKey: base.pricingKey, ar: 10, qty: 12.5, remark: '' }],
    })
    expect(corrected.total).toBe(225)
    expect(corrected.periods?.find((p) => p.id === 'p1')).toMatchObject({ amount: 100, version: 1 })
    expect(corrected.periods?.find((p) => p.id === 'p2')).toMatchObject({ amount: 125, version: 3 })
    await expect(saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-08', endOn: '2026-11-15',
      recordId: 'p2', version: 2, reason: '过期版本',
      lines: [{ pricingKey: base.pricingKey, ar: 10, qty: 99, remark: '' }],
    })).rejects.toThrow('客户结算记录已被修改，请刷新后重试')
    expect((await readSettleCustomer('PRJ-P1', '2026-11')).total).toBe(225)

    await expect(saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-09', startOn: '2026-11-08', endOn: '2026-11-15',
      recordId: 'p2', version: 3, reason: '迁入已有月份',
      lines: [{ pricingKey: base.pricingKey, ar: 10, qty: 12.5, remark: '' }],
    })).rejects.toThrow('记录 #p3')
    expect((await readSettleCustomer('PRJ-P1', '2026-09')).total).toBe(50)
    expect((await readSettleCustomer('PRJ-P1', '2026-11')).total).toBe(225)

    const moved = await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-10', startOn: '2026-11-08', endOn: '2026-11-15',
      recordId: 'p2', version: 3, reason: '归属月录错',
      lines: [{ pricingKey: base.pricingKey, ar: 10, qty: 12.5, remark: '' }],
    })
    expect(moved.month).toBe('2026-10')
    expect(moved.total).toBe(125)
    expect((await readSettleCustomer('PRJ-P1', '2026-11')).total).toBe(100)
    expect((await readSettleCustomerMonths('PRJ-P1')).months.find((m) => m.month === '2026-10'))
      .toMatchObject({ exists: true, total: 125, periodCount: 1 })
  })

  it('保存为 0 与未录区分; 同客户两个项目周期分别保存重开各自生效', async () => {
    const tpl = await readSettleCustomer('PRJ-P1', '2026-11')
    const k0 = tpl.lines[0]!.pricingKey
    await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ pricingKey: k0, ar: null, qty: 0, remark: '' }],
    })
    const zero = await readSettleCustomer('PRJ-P1', '2026-11')
    expect(zero.exists).toBe(true)
    expect(zero.entered).toBe(true)
    expect(zero.total).toBe(0)
    expect((await readSettleCustomer('PRJ-P2', '2026-11')).exists).toBe(false)

    const saved = await saveSettleCustomerCycle({ project: 'PRJ-P1', type: 'custom', startDay: 21, endDay: 20 })
    expect(saved).toMatchObject({ projectId: 'PRJ-P1', type: 'custom', label: '每月21日至次月20日', startDay: 21, endDay: 20 })
    const p1 = await readSettleCustomer('PRJ-P1', '2026-11')
    const p2 = await readSettleCustomer('PRJ-P2', '2026-11')
    expect(p1.customerCycle).toMatchObject({ projectId: 'PRJ-P1', type: 'custom', label: '每月21日至次月20日', startDay: 21, endDay: 20 })
    expect(p2.customerCycle).toMatchObject({ projectId: 'PRJ-P2', type: 'monthly', label: '自然月结', startDay: null, endDay: null })
    // 另一项目改手动指定, 第一项目保持跨月
    await saveSettleCustomerCycle({ project: 'PRJ-P2', type: 'manual' })
    expect((await readSettleCustomer('PRJ-P2', '2026-11')).customerCycle)
      .toMatchObject({ type: 'manual', label: '手动指定', startDay: null, endDay: null })
    expect((await readSettleCustomer('PRJ-P1', '2026-11')).customerCycle)
      .toMatchObject({ type: 'custom', startDay: 21, endDay: 20 })
    // 跨月缺省 21/20
    const defaulted = await saveSettleCustomerCycle({ project: 'PRJ-P1', type: 'custom' })
    expect(defaulted).toMatchObject({ type: 'custom', startDay: 21, endDay: 20 })
  })

  it('明细/含税总额/明确零元均占用当月, 未录可区分; 更正需原因, 方式切换仍只一张', async () => {
    const k0 = (await templateLine('PRJ-P1')).pricingKey
    await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-07',
      lines: [{ pricingKey: k0, ar: 2, qty: 100, remark: '' }],
    })
    await expect(saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-08', endOn: '2026-11-15',
      lines: [{ pricingKey: k0, ar: 1, qty: 1, remark: '' }],
    })).rejects.toThrow('记录 #')
    const gross = await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-10', startOn: '2026-10-21', endOn: '2026-11-20',
      mode: 'gross', grossTotal: '400000', lines: [{ pricingKey: k0, ar: 9, qty: 999, remark: '' }],
    })
    expect(gross.total).toBe(400000)
    expect(gross.periods).toHaveLength(1)
    const gp = gross.periods![0]!
    expect(gp).toMatchObject({ mode: 'gross', amount: 400000, attributionMonth: '2026-10', lineCount: 0 })
    expect(gp.lines).toEqual([])
    await expect(saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-10', startOn: '2026-10-01', endOn: '2026-10-31',
      mode: 'gross', grossTotal: '1', lines: [],
    })).rejects.toThrow('记录 #')
    const zero = await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-09', startOn: '2026-09-01', endOn: '2026-09-30',
      lines: [{ pricingKey: k0, ar: 2, qty: 0, remark: '' }],
    })
    expect(zero.total).toBe(0)
    expect(zero.exists).toBe(true)
    expect((await readSettleCustomer('PRJ-P1', '2026-08')).exists).toBe(false)
    await expect(saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-09', startOn: '2026-09-01', endOn: '2026-09-30',
      lines: [{ pricingKey: k0, ar: 2, qty: 1, remark: '' }],
    })).rejects.toThrow('记录 #')

    await expect(saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-10', startOn: '2026-10-21', endOn: '2026-11-20',
      mode: 'gross', grossTotal: '380000', lines: [], recordId: gp.id, version: gp.version,
    })).rejects.toThrow('更正金额、日期或归属月必须填写原因')
    const corrected = await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-10', startOn: '2026-10-21', endOn: '2026-11-20',
      mode: 'gross', grossTotal: '380000', lines: [], recordId: gp.id, version: gp.version,
      reason: '客户复核',
    })
    expect(corrected.total).toBe(380000)
    expect(corrected.periods).toHaveLength(1)

    const nov = await readSettleCustomer('PRJ-P1', '2026-11')
    const novP = nov.periods![0]!
    const switched = await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-07',
      mode: 'gross', grossTotal: '50', lines: [], recordId: novP.id, version: novP.version,
      reason: '改按含税总额',
    })
    expect(switched.total).toBe(50)
    expect(switched.periods).toHaveLength(1)
    expect(switched.periods![0]).toMatchObject({ id: novP.id, mode: 'gross', amount: 50, version: 2 })
  })

  it('客户明细系数/奖惩: 落行级并合计最终金额; 更正系数/奖惩必填原因; 零金额行可填奖惩; 负合计拒', async () => {
    const k0 = (await templateLine('PRJ-P1')).pricingKey
    const saved = await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      lines: [{ pricingKey: k0, ar: 2, qty: 10, coef: 90, bonus: 2, remark: '' }],
    })
    expect(saved.total).toBe(20)
    expect(saved.lines[0]).toMatchObject({ amount: 20, coef: 90, bonus: 2, finalAmount: 20 })
    const p = saved.periods![0]!
    expect(p.lines[0]).toMatchObject({ coef: 90, bonus: 2, finalAmount: 20 })
    await expect(saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      recordId: p.id, version: 1, lines: [{ pricingKey: k0, ar: 2, qty: 10, coef: 80, bonus: 4, remark: '' }],
    })).rejects.toThrow('更正金额、日期或归属月必须填写原因')
    const corrected = await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-10',
      recordId: p.id, version: 1, reason: '系数调整',
      lines: [{ pricingKey: k0, ar: 2, qty: 10, coef: 80, bonus: 4, remark: '' }],
    })
    expect(corrected.total).toBe(20)
    expect(corrected.periods![0]!.version).toBe(2)
    expect(corrected.periods![0]!.lines[0]).toMatchObject({ coef: 80, bonus: 4, finalAmount: 20 })
    await expect(saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-10', startOn: '2026-10-01', endOn: '2026-10-07',
      lines: [{ pricingKey: k0, ar: 2, qty: 1, coef: 101, bonus: 0, remark: '' }],
    })).rejects.toThrow('系数须为 0~100 的整数')
    await expect(saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-10', startOn: '2026-10-01', endOn: '2026-10-07',
      lines: [{ pricingKey: k0, ar: 2, qty: 1, coef: 100, bonus: -3, remark: '' }],
    })).rejects.toThrow('最终客户合计不能小于 0')
    const zeroBonus = await saveSettleCustomer({
      project: 'PRJ-P1', month: '2026-10', startOn: '2026-10-01', endOn: '2026-10-07',
      lines: [{ pricingKey: k0, ar: 2, qty: 0, coef: 100, bonus: 5, remark: '' }],
    })
    expect(zeroBonus.total).toBe(5)
    expect(zeroBonus.periods![0]!.lines[0]).toMatchObject({ qty: 0, amount: 0, bonus: 5, finalAmount: 5 })
  })

  it('存量同月多期不同系数聚合: coef 置 null 并保留逐期求和 finalAmount', async () => {
    const base = await templateLine('PRJ-P1')
    const line = (coef: number, finalAmount: number): SettleCustomerLine => ({
      ...base, qty: 100, ar: 1, amount: 100, coef, bonus: 0, finalAmount, remark: '',
    })
    seedLegacy('PRJ-P1', 'p1', { total: 80, lines: [line(80, 80)] })
    seedLegacy('PRJ-P1', 'p2', { total: 100, lines: [line(100, 100)] })
    const view = await readSettleCustomer('PRJ-P1', '2026-11')
    expect(view.total).toBe(180)
    expect(view.lines[0]).toMatchObject({ qty: 200, amount: 200, coef: null, bonus: 0, finalAmount: 180 })
  })
})
