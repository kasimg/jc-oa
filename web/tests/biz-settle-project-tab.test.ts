// F145 项目详情「结算申请」页签本体的口径单测 —— SRC pages/ProjectDetail.vue:1136-1185。
// 三个新同位函数（settleLockReason / settledTotal / payWayText）住在 src/biz/settle.ts：
// 页签表格、发起钮封锁与表底合计都吃这一份，页内不另算（另算的那份迟早和结算页差一笔奖惩）。
import { describe, expect, it } from 'vitest'
import {
  applyPendingAfter,
  applyTotal,
  payWayText,
  settleLockReason,
  settledTotal,
} from '@/biz/settle'
import type { SettleApply, SettleLine } from '@/data/settles'

function mkLine(p: Partial<SettleLine> = {}): SettleLine {
  return { type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 0.8, amount: 80, bonus: 0, note: '', ...p } as SettleLine
}
function mkApply(p: Partial<SettleApply> = {}): SettleApply {
  return {
    id: 'SA-2609-001', at: '2026-09-01 10:00', pm: '赵一凡', sup: 'S001', proj: 'D101',
    month: '2026-09', payMonth: '2026-09', payer: '镇江嘉创', way: '月中月末各半',
    state: '待商务审批', ver: 1, note: '', steps: [], lines: [mkLine()], ...p,
  } as SettleApply
}

describe('settleLockReason 终态提示文案（ADR 0011: 不再硬禁新发起, 改作横幅提醒与二次确认）', () => {
  it('已终止 → 「已终止」措辞', () => {
    const t = settleLockReason({ name: '测试0924', state: '已终止' })
    expect(t).toBe('项目「测试0924」已终止，如需补结尾款仍可发起结算申请（点击发起时将二次确认）。')
  })
  it('已收款 → 「完结（已收款）」措辞', () => {
    expect(settleLockReason({ name: '测试0924', state: '已收款' })).toContain('已完结（已收款），如需补结尾款仍可发起结算申请')
  })
  it('未封锁 / 空项目 → 空串（不显示横幅）', () => {
    expect(settleLockReason({ name: 'x', state: '执行中' })).toBe('')
    expect(settleLockReason(null)).toBe('')
    expect(settleLockReason(undefined)).toBe('')
  })
})

describe('settledTotal 表底「已结算合计」—— 只算真正结掉的', () => {
  it('在途 / 草稿 / 已回退一概不计，已结算按 applyTotal（含系数与奖惩）累加', () => {
    const settled = mkApply({ id: 'SA-1', state: '已结算', lines: [mkLine({ amount: 80, bonus: 20 }), mkLine({ type: '数据采集', amount: 100, bonus: 0, coef: 50 })] })
    const pending = mkApply({ id: 'SA-2', state: '待总经办审批', lines: [mkLine({ amount: 9999 })] })
    const draft = mkApply({ id: 'SA-3', state: '草稿', lines: [mkLine({ amount: 9999 })] })
    // settled: 行1 = 80×100% + 20 = 100；行2 = 100×50% + 0 = 50 → 150
    expect(settledTotal([settled, pending, draft])).toBe(150)
    expect(applyTotal(settled)).toBe(150)
    expect(settledTotal([])).toBe(0)
  })
})

describe('payWayText 付款方式文案 —— 字典缺条目时回落成原值而不是显示空白', () => {
  const dict = { values: ['月中（15日）全付', '月末全付', '月中月末各半'], keys: ['MONTHLY_MID', 'MONTHLY_END', 'HALF_HALF'] }
  it('真库轨编码 → 按字典译名', () => {
    expect(payWayText(dict, 'MONTHLY_MID')).toBe('月中（15日）全付')
    expect(payWayText(dict, 'HALF_HALF')).toBe('月中月末各半')
  })
  it('mock 轨 way 已是名称文本 → 原样回落', () => {
    expect(payWayText(dict, '月中月末各半')).toBe('月中月末各半')
  })
  it('空值 / 字典缺 → 原值 / 「—」兜底', () => {
    expect(payWayText(undefined, '月末全付')).toBe('月末全付')
    expect(payWayText(dict, '已废弃的旧档')).toBe('已废弃的旧档')
    expect(payWayText(dict, '')).toBe('—')
    expect(payWayText(dict, undefined)).toBe('—')
  })
})

describe('页签「后续：…」子行 = 当前节点之后的剩余审批链（本仓 applyPendingAfter 即「不含自己」，SRC applyPending(a).slice(1) 同口径）', () => {
  it('待商务审批 → 供应商确认 → 总经办审批 → 财务审批（不含当前节点）', () => {
    const rest = applyPendingAfter(mkApply({ state: '待商务审批' })).map(n => n.n).join(' → ')
    expect(rest).toBe('供应商确认 → 总经办审批 → 财务审批')
  })
  it('待总经办审批 → 只剩财务审批；已结算 / 已回退 → 无后续', () => {
    expect(applyPendingAfter(mkApply({ state: '待总经办审批' })).map(n => n.n)).toEqual(['财务审批'])
    expect(applyPendingAfter(mkApply({ state: '已结算' }))).toEqual([])
    expect(applyPendingAfter(mkApply({ state: '已回退' }))).toEqual([])
  })
})
