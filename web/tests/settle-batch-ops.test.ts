// 结算申请批量操作规则 (纯函数): 状态驱动的提交/删除可用性与原因 + 选中汇总。
import { describe, expect, it } from 'vitest'
import type { SettleApply, SettleBill } from '@/data/settles'
import type { ApplyBatchRow } from '@/biz/settleBatch'
import { batchSelectionSummary, deleteApplyBlockReason, submitDraftBlockReason } from '@/biz/settleBatchOps'

function batch(key: string, state: string, over: Partial<ApplyBatchRow> = {}): ApplyBatchRow {
  return {
    key,
    rows: [{ id: `SA-${key}-1` } as SettleApply],
    sups: ['供应商甲'],
    months: ['2026-11'],
    payMonths: ['2026-12'],
    total: 100,
    state,
    pm: '张三',
    uniform: true,
    ...over,
  }
}

const can = (...points: string[]) => (p: string) => points.includes(p)

describe('结算申请批量操作规则', () => {
  it('选中汇总: 批次数 / 申请张数 / 金额合计 (十进制精确)', () => {
    const twoRows = batch('BT-1', '草稿', {
      rows: [{ id: 'SA-1' } as SettleApply, { id: 'SA-2' } as SettleApply],
      total: 100.1,
    })
    const oneRow = batch('BT-2', '草稿', { total: 50.2 })
    expect(batchSelectionSummary([twoRows, oneRow])).toEqual({
      batchCount: 2,
      applyCount: 3,
      total: '150.3',
    })
  })

  it('全草稿: 持 settle.apply 时提交、删除均可执行', () => {
    const selected = [batch('BT-1', '草稿'), batch('BT-2', '草稿')]
    expect(submitDraftBlockReason(selected, can('settle.apply'))).toBe('')
    expect(deleteApplyBlockReason(selected, can('settle.apply'))).toBe('')
  })

  it('缺权限: 提交与草稿删除都拦并给原因', () => {
    const selected = [batch('BT-1', '草稿')]
    expect(submitDraftBlockReason(selected, can())).toBe('当前账号没有提交草稿权限')
    expect(deleteApplyBlockReason(selected, can())).toBe('当前账号没有删除草稿权限')
  })

  it('全审批中/已回退: 不能提交, 持 settle.delete 时可删除', () => {
    const selected = [batch('BT-1', '待商务审批'), batch('BT-2', '已回退')]
    expect(submitDraftBlockReason(selected, can('settle.apply', 'settle.delete'))).toBe('所选含非草稿，不能批量提交')
    expect(deleteApplyBlockReason(selected, can('settle.delete'))).toBe('')
    expect(deleteApplyBlockReason(selected, can('settle.apply'))).toBe('当前账号没有删除结算申请权限')
  })

  it('草稿与非草稿混合: 不自动拆单, 删除禁用并写明分开选择', () => {
    const selected = [batch('BT-1', '草稿'), batch('BT-2', '待商务审批')]
    expect(deleteApplyBlockReason(selected, can('settle.apply', 'settle.delete'))).toBe('草稿与非草稿不能混合删除')
  })

  it('已结算 / 挂在用结算单 / 批内状态不一致: 删除禁用并给原因', () => {
    const holds = can('settle.apply', 'settle.delete')
    expect(deleteApplyBlockReason([batch('BT-1', '已结算')], holds)).toContain('已结算申请')
    const bound: SettleBill[] = [{ id: 'SB-1', state: '待付款', applies: ['SA-BT-1-1'] } as SettleBill]
    expect(deleteApplyBlockReason([batch('BT-1', '待商务审批')], holds, bound)).toBe('所选含挂在用结算单的申请，不能直接删除')
    const returned: SettleBill[] = [{ id: 'SB-2', state: '已退回', applies: ['SA-BT-1-1'] } as SettleBill]
    expect(deleteApplyBlockReason([batch('BT-1', '待商务审批')], holds, returned)).toBe('')
    const fork = batch('BT-1', '', { uniform: false })
    expect(submitDraftBlockReason([fork], holds)).toBe('所选含批内状态不一致的批次，不能批量提交')
    expect(deleteApplyBlockReason([fork], holds)).toBe('所选含批内状态不一致的批次，不能批量删除')
  })
})
