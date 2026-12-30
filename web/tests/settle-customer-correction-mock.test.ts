// @vitest-environment jsdom
// 历史结算更正与迁月 mock 轨 (ticket 07): 与真实 API 同规则 — 结算说明免原因保留创建信息、
// 独立迁月保留原实际期间/明细并追加历史, 目标月已录/过期版本/缺原因拒绝且原记录不变.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { PROJECTS, type Project } from '@/data/projects'
import { moveMonthInputError } from '@/biz/settleCustomer'
import { moveSettleCustomerMonth, readSettleCustomer, saveSettleCustomer } from '@/data/settleCustomer'
import { MOCK_PERIODS } from '@/data/settleCustomerMemory'

const CODE = 'PRJ-CORR-M1'
const extraProjects: Project[] = []

function addProject(): void {
  const p = {
    id: CODE, name: '更正要项目', pm: '沈枭雄', state: '执行中', customer: 'C-CORR', customerShort: '更正客户',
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
}

function resetMock(): void {
  MOCK_PERIODS.clear()
}

beforeEach(() => {
  resetMock()
  addProject()
})

afterEach(() => {
  resetMock()
  for (const p of extraProjects.splice(0)) {
    const i = PROJECTS.findIndex((x) => x.id === p.id)
    if (i >= 0) PROJECTS.splice(i, 1)
  }
})

describe('历史结算更正与迁月 mock 轨', () => {
  it('迁月输入校验: 目标月格式/未来月/同月/原因必填', () => {
    expect(moveMonthInputError({ fromMonth: '2026-11', month: '', reason: 'x' })).toContain('请选择目标归属月')
    expect(moveMonthInputError({ fromMonth: '2026-11', month: '2099-01', reason: 'x' }))
      .toContain('不能晚于当月')
    expect(moveMonthInputError({ fromMonth: '2026-11', month: '2026-11', reason: 'x' }))
      .toContain('不能与原归属月相同')
    expect(moveMonthInputError({ fromMonth: '2026-11', month: '2026-10', reason: ' ' }))
      .toContain('必须填写原因')
    expect(moveMonthInputError({ fromMonth: '2026-11', month: '2026-10', reason: '录错' })).toBe('')
  })

  it('结算说明免原因留痕, 创建人/创建时间保留; 独立迁月保留期间明细并同步目标月/历史', async () => {
    const tpl = (await readSettleCustomer(CODE, '2026-12')).lines[0]!
    const saved = await saveSettleCustomer({
      project: CODE, month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-07',
      remark: '首期说明', lines: [{ pricingKey: tpl.pricingKey, ar: 2, qty: 10, remark: '' }],
    })
    const p = saved.periods![0]!
    expect(p).toMatchObject({ remark: '首期说明', version: 1 })
    expect(p.createdByName).toBeTruthy()
    expect(p.createdAt).toBeTruthy()
    expect(p.history).toHaveLength(1)
    expect(p.history![0]).toMatchObject({ action: 'CREATE', reason: '新建客户结算期' })

    const renamed = await saveSettleCustomer({
      project: CODE, month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-07',
      recordId: p.id, version: 1, remark: '补充说明',
      lines: [{ pricingKey: tpl.pricingKey, ar: 2, qty: 10, remark: '' }],
    })
    const rp = renamed.periods![0]!
    expect(rp).toMatchObject({ remark: '补充说明', version: 2, createdAt: p.createdAt })
    expect(rp.createdByName).toBe(p.createdByName)
    expect(rp.history![1]).toMatchObject({ action: 'CORRECT', version: 2, reason: '' })
    expect(rp.history![1]!.changes).toContainEqual({
      field: 'remark', label: '结算说明', before: '首期说明', after: '补充说明',
    })

    const moved = await moveSettleCustomerMonth({
      project: CODE, recordId: p.id, month: '2026-10', reason: '归错月', version: rp.version,
    })
    expect(moved.month).toBe('2026-10')
    expect(moved.total).toBe(20)
    const mp = moved.periods![0]!
    expect(mp).toMatchObject({
      id: p.id, attributionMonth: '2026-10', startOn: '2026-11-01', endOn: '2026-11-07',
      remark: '补充说明', createdByName: p.createdByName, createdAt: p.createdAt, version: 3,
    })
    expect(mp.lines).toHaveLength(1)
    expect(mp.lines[0]).toMatchObject({ qty: 10, ar: 2 })
    expect(mp.history!.at(-1)).toMatchObject({ action: 'CORRECT', reason: '归错月' })
    expect(mp.history!.at(-1)!.changes).toContainEqual({
      field: 'attribution_month', label: '归属月', before: '2026-11', after: '2026-10',
    })
    expect((await readSettleCustomer(CODE, '2026-11')).exists).toBe(false)
  })

  it('迁月目标月已录/过期版本/缺原因拒绝且原记录不变', async () => {
    const tpl = (await readSettleCustomer(CODE, '2026-12')).lines[0]!
    const a = await saveSettleCustomer({
      project: CODE, month: '2026-11', startOn: '2026-11-01', endOn: '2026-11-07',
      lines: [{ pricingKey: tpl.pricingKey, ar: 2, qty: 10, remark: '' }],
    })
    await saveSettleCustomer({
      project: CODE, month: '2026-10', startOn: '2026-10-01', endOn: '2026-10-07',
      lines: [{ pricingKey: tpl.pricingKey, ar: 2, qty: 5, remark: '' }],
    })
    const id = a.periods![0]!.id
    await expect(moveSettleCustomerMonth({
      project: CODE, recordId: id, month: '2026-10', reason: '迁入已有月', version: 1,
    })).rejects.toThrow('请更正原记录')
    await expect(moveSettleCustomerMonth({
      project: CODE, recordId: id, month: '2026-09', reason: '过期版本', version: 9,
    })).rejects.toThrow('客户结算记录已被修改，请刷新后重试')
    await expect(moveSettleCustomerMonth({
      project: CODE, recordId: id, month: '2026-09', reason: '', version: 1,
    })).rejects.toThrow('更正金额、日期或归属月必须填写原因')
    const after = await readSettleCustomer(CODE, '2026-11')
    expect(after.total).toBe(20)
    expect(after.periods![0]).toMatchObject({ id, attributionMonth: '2026-11', version: 1 })
    expect((await readSettleCustomer(CODE, '2026-10')).total).toBe(10)
    expect((await readSettleCustomer(CODE, '2026-09')).exists).toBe(false)
  })
})
