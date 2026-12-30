// 结算申请删除规则层单测: 权限分离 / 分叉批 / 确认弹窗详情与分场景风险分级
import { describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { applyDeleteModal, canDeleteApplyBatch } from '@/biz/settleDelete'
import type { SettleApply, SettleBill } from '@/data/settles'

const ap = (id: string, state: string, over: Partial<SettleApply> = {}): SettleApply => ({
  id, at: '', pm: '沈枭雄', sup: 'S001', supplierName: '供应商甲', proj: 'PRJ-D101', month: '2026-11',
  payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', state, ver: 1, note: '', steps: [],
  lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 0.8, amount: 80, coef: 100, bonus: 0, note: '' }],
  ...over,
} as SettleApply)

const bill = (applies: string[]): SettleBill => ({
  id: 'SB-2612-S001', state: '待付款', amount: 240, paidAmount: 50, applies,
} as unknown as SettleBill)

describe('canDeleteApplyBatch', () => {
  it('草稿只认 settle.apply, 非草稿只认 settle.delete; 已结算一律不提供直接删除', () => {
    const draft = { state: '草稿', uniform: true }
    const done = { state: '已结算', uniform: true }
    expect(canDeleteApplyBatch(draft, (p) => p === 'settle.apply')).toBe(true)
    expect(canDeleteApplyBatch(draft, (p) => p === 'settle.delete')).toBe(false)
    expect(canDeleteApplyBatch(done, (p) => p === 'settle.apply')).toBe(false)
    expect(canDeleteApplyBatch(done, (p) => p === 'settle.delete')).toBe(false)
  })
  it('挂在用结算单隐藏删除; 关联已退回结算单仍可删', () => {
    const rows = [ap('SA-6', '待财务审批')]
    const batch = { state: '待财务审批', uniform: true, rows }
    expect(canDeleteApplyBatch(batch, (p) => p === 'settle.delete', [bill(['SA-6'])])).toBe(false)
    const returnedBill = { ...bill(['SA-6']), state: '已退回' } as SettleBill
    expect(canDeleteApplyBatch(batch, (p) => p === 'settle.delete', [returnedBill])).toBe(true)
  })
  it('分叉批不显示删除', () => {
    expect(canDeleteApplyBatch({ state: '', uniform: false }, () => true)).toBe(false)
  })
})

describe('applyDeleteModal 详情与风险分级', () => {
  it('草稿: 轻确认 + 逐行详情', () => {
    const m = applyDeleteModal([ap('SA-1', '草稿')])
    expect(m.title).toBe('删除草稿')
    expect(m.level).toBe('normal')
    expect(m.rows[0]).toMatchObject({ id: 'SA-1', amount: 80, state: '草稿', bill: null })
    expect(m.risks.join('')).toContain('草稿删除后不可恢复')
  })
  it('已退回: 轻确认 + 重新发起提示', () => {
    const m = applyDeleteModal([ap('SA-2', '已回退')])
    expect(m.title).toBe('删除结算申请')
    expect(m.risks.join('')).toContain('已退回单据删除后不可恢复')
  })
  it('流转中: 警告审批链中断与待办通知; 多供应商整批提示', () => {
    const m = applyDeleteModal([ap('SA-3', '待财务审批'), ap('SA-4', '待财务审批', { sup: 'S002', supplierName: '供应商乙' })])
    expect(m.level).toBe('warn')
    expect(m.risks.join('')).toContain('本批共 2 家供应商')
    expect(m.risks.join('')).toContain('审批链会中断')
    expect(m.risks.join('')).toContain('待办与通知不会自动撤回')
  })
  it('已结算未成单: 阻断并引导先走已结算后驳回', () => {
    const m = applyDeleteModal([ap('SA-5', '已结算')])
    expect(m.title).toBe('不可直接删除')
    expect(m.level).toBe('danger')
    expect(m.risks.join('')).toContain('已结算后驳回')
  })
  it('已挂在用结算单: 阻断并带结算单号/状态/金额/已付 + 引导先作废结算单', () => {
    const m = applyDeleteModal([ap('SA-5', '已结算')], [bill(['SA-5'])])
    expect(m.title).toBe('不可直接删除')
    expect(m.level).toBe('danger')
    expect(m.rows[0]!.bill).toEqual({ id: 'SB-2612-S001', state: '待付款', amount: 240, paidAmount: 50 })
    expect(m.risks.join('')).toContain('先作废结算单')
    expect(m.risks.join('')).toContain('已结算后驳回')
  })
})
