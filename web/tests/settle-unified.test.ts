// 统一口径 (ADR 0003) mock 轨 —— 规格验收例 (2026-11, 客户计价行 甲/乙 各挂执行明细):
// 客户结算 甲 100min×10=1000、乙 20min×15=300; 供应商已结算 甲采集 150 (80×2 系数 90% + 奖 6)、
// 甲标注 230 (手填 240 − 罚 10)、乙标注 50 (1000×0.05); 乙另一批 70 审批中; 草稿 30 / 已回退 40 不计。
// 钉三件事: 项目级统一统计、客户对账行级差额只减本客户计价行挂的供应商应付、时间筛选落到结算月。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { APPLY_STATES } from '@/biz/state-texts.gen'
import { emptySel, finStats } from '@/data/boards'
import { PROJECTS, type ProjPricingRow, type Project } from '@/data/projects'
import { readSettleCustomer, resetMockSettleCustomers, saveSettleCustomer } from '@/data/settleCustomer'
import { SETTLE_APPLIES } from '@/data/settleStore'
import { projectUnifiedMonths, projectUnifiedStats } from '@/data/settleUnified'
import type { SettleApply, SettleLine } from '@/data/settles'

const P = 'PRJ-ACC'
const NAME = '验收例项目'
const NOV = '2026-11'
const SEL = { ...emptySel(), proj: [NAME] }

function rows(): ProjPricingRow[] {
  return [
    {
      id: 'CP-JIA', customerPricingId: 'CP-JIA', customerStageId: '1', customerStageName: '数据采集+标注',
      type: '语音转写', unit: '分钟', queue: '', ar: 10, est: 100, people: 2, remark: '甲',
      stages: [
        { stage: '数据采集', details: [{ id: 'D-JIA-CJ', comboId: 'D-JIA-CJ', customerPricingId: 'CP-JIA', type: '语音转写', unit: '分钟', queue: '', remark: '甲', ap: 2 }] },
        { stage: '标注', details: [{ id: 'D-JIA-BZ', comboId: 'D-JIA-BZ', customerPricingId: 'CP-JIA', type: '语音转写', unit: '分钟', queue: '', remark: '甲', ap: 24 }] },
      ],
    },
    {
      id: 'CP-YI', customerPricingId: 'CP-YI', customerStageId: '1', customerStageName: '数据采集+标注',
      type: '视频转写', unit: '分钟', queue: '', ar: 15, est: 20, people: 1, remark: '乙',
      stages: [
        { stage: '标注', details: [{ id: 'D-YI-BZ', comboId: 'D-YI-BZ', customerPricingId: 'CP-YI', type: '视频转写', unit: '分钟', queue: '', remark: '乙', ap: 0.05 }] },
      ],
    },
  ]
}

function pushApply(id: string, state: string, lines: Partial<SettleLine>[], month = NOV): SettleApply {
  const row = {
    id, at: '2026-11-30 18:00', pm: '沈枭雄', sup: 'S001', supplierName: '成都云标', proj: P,
    month, payMonth: month, payer: '镇江嘉创', way: '月末全付', state, ver: 1, note: '',
    steps: [], attachments: [], lines: lines.map((l) => ({ type: '语音转写', unit: '分钟', stage: '标注', qty: 0, price: '', amount: 0, bonus: 0, note: '', ...l })),
  } as unknown as SettleApply
  SETTLE_APPLIES.push(row)
  return row
}

const JIA_CJ: Partial<SettleLine> = { comboId: 'D-JIA-CJ', stage: '数据采集', qty: 80, price: 2, amount: 160, coef: 90, bonus: 6 }
const JIA_BZ: Partial<SettleLine> = { comboId: 'D-JIA-BZ', qty: 10, price: 24, amount: 240, coef: 100, bonus: -10, amountEdited: true }
const YI_BZ: Partial<SettleLine> = { comboId: 'D-YI-BZ', type: '视频转写', qty: 1000, price: 0.05, amount: 50, coef: 100, bonus: 0 }

/** 乙另一批 (batch3): 审批中 → 第 4 个用例里改成已结算 */
function seedApplies(): SettleApply[] {
  const pushed = [
    pushApply('SA-2611-001', APPLY_STATES.done, [JIA_CJ]),
    pushApply('SA-2611-002', APPLY_STATES.done, [JIA_BZ]),
    pushApply('SA-2611-003', APPLY_STATES.done, [YI_BZ]),
    pushApply('SA-2611-004', APPLY_STATES.biz, [{ comboId: 'D-YI-BZ', type: '视频转写', qty: 1000, price: 0.07, amount: 70, coef: 100, bonus: 0 }]),
    pushApply('SA-2611-005', APPLY_STATES.draft, [{ ...JIA_BZ, amount: 30, bonus: 0 }]),
    pushApply('SA-2611-006', APPLY_STATES.returned, [{ ...YI_BZ, amount: 40 }]),
  ]
  return pushed
}

let applies: SettleApply[] = []

async function saveCustomerSettle(): Promise<void> {
  const tpl = await readSettleCustomer(P, NOV)
  const keyOf = (cp: string): string => tpl.lines.find((l) => l.customerPricingId === cp)?.pricingKey ?? ''
  await saveSettleCustomer({
    project: P, month: NOV, startOn: '2026-11-01', endOn: '2026-11-30',
    lines: [
      { pricingKey: keyOf('CP-JIA'), ar: 10, qty: 100, remark: '' },
      { pricingKey: keyOf('CP-YI'), ar: 15, qty: 20, remark: '' },
    ],
  })
}

beforeEach(() => {
  resetMockSettleCustomers()
  PROJECTS.push({
    id: P, name: NAME, pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '验收客户',
    started: '2026-10-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-10-01',
    customerStageIds: ['1'], customerStageNames: ['数据采集+标注'],
    parties: [], pricing: [], pricingRows: rows(), lines: [], stages: [], tags: [], logs: [],
  } as unknown as Project)
  applies = seedApplies()
})

afterEach(() => {
  resetMockSettleCustomers()
  for (const a of applies) {
    const i = SETTLE_APPLIES.findIndex((x) => x.id === a.id)
    if (i >= 0) SETTLE_APPLIES.splice(i, 1)
  }
  const i = PROJECTS.findIndex((p) => p.id === P)
  if (i >= 0) PROJECTS.splice(i, 1)
})

describe('统一口径 mock 轨: 规格验收例 (2026-11)', () => {
  it('客户对账: 每客户计价行差额只减本行挂的供应商应付 (甲 380/620, 乙 50/250); 审批中单列, 草稿/已回退不计', async () => {
    await saveCustomerSettle()
    const view = await readSettleCustomer(P, NOV)
    expect(view.total).toBe(1300)
    expect(view.lines.map((l) => [l.customerPricingId, l.amount, l.supplierTotal, l.diff])).toEqual([
      ['CP-JIA', 1000, 380, 620],
      ['CP-YI', 300, 50, 250],
    ])
    expect(view.supplierTotal).toBe(430)
    expect(view.pendingTotal).toBe(70)
  })

  it('项目统一统计: 应收 1300 / 供应商应付 430 / 其他应付 0 / 应付 430 / 待结算 70 / 差额 870 / 结余 870', async () => {
    await saveCustomerSettle()
    expect(projectUnifiedStats(P, NOV)).toEqual({
      receivable: 1300, customerEntered: true, supplierPayable: 430, pendingTotal: 70,
      otherPayable: 0, payable: 430, internalBaseCost: 0, dualDiff: 870, balance: 870,
    })
    expect(projectUnifiedMonths(P).map((m) => m.month)).toEqual([NOV])
  })

  it('跨月审批记原结算月: 乙 batch3 批完 → 11 月应付 500 / 待结算 0 / 差额 800 / 结余 800, 12 月不增', async () => {
    await saveCustomerSettle()
    applies[3]!.state = APPLY_STATES.done
    expect(projectUnifiedStats(P, NOV)).toEqual({
      receivable: 1300, customerEntered: true, supplierPayable: 500, pendingTotal: 0,
      otherPayable: 0, payable: 500, internalBaseCost: 0, dualDiff: 800, balance: 800,
    })
    expect(projectUnifiedStats(P, '2026-12')).toEqual({
      receivable: null, customerEntered: false, supplierPayable: 0, pendingTotal: 0,
      otherPayable: 0, payable: 0, internalBaseCost: 0, dualDiff: null, balance: null,
    })
  })

  it('未录客户结算的月份: 应收与差额为 null (未结算), 不按 0 冒充', async () => {
    expect(projectUnifiedStats(P, '2026-10')).toEqual({
      receivable: null, customerEntered: false, supplierPayable: 0, pendingTotal: 0,
      otherPayable: 0, payable: 0, internalBaseCost: 0, dualDiff: null, balance: null,
    })
  })

  it('收支看板时间筛选落到结算月: 窗口内项目只计窗口内结算月的金额, 不串用全历史', async () => {
    await saveCustomerSettle()
    // 12 月另有一批已结算 100 (项目 10 月开工, 10~12 月窗口都含本项目)
    applies.push(pushApply('SA-2612-001', APPLY_STATES.done, [{ ...JIA_CJ, amount: 100, coef: 100, bonus: 0 }], '2026-12'))
    expect(finStats('2026-10-01', '2026-11-30', SEL)).toMatchObject({
      projCount: 1, income: 1300, supplierPayable: 430, pendingTotal: 70, payable: 430, dualDiff: 870, balance: 870, profit: 870,
    })
    expect(finStats('2026-10-01', '2026-12-31', SEL)).toMatchObject({
      income: 1300, supplierPayable: 530, pendingTotal: 70, payable: 530, dualDiff: 770, balance: 770,
    })
  })
})
