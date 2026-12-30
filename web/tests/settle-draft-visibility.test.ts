import { describe, expect, it } from 'vitest'
import { urgeRows, type SettleApply } from '@/data/settles'

function makeApply(partial: Partial<SettleApply>): SettleApply {
  return {
    id: 'SA-2612-001',
    proj: 'P-01',
    sup: 'S-01',
    supplierName: '测试供应商',
    month: '2026-12',
    payMonth: '2026-12',
    payer: '镇江嘉创',
    way: '月末全付',
    state: '待商务审批',
    ver: 1,
    pm: '张三',
    at: '2026-12-01 10:00',
    note: '',
    steps: [],
    lines: [],
    ...partial,
  } as SettleApply
}

describe('ADR-0022 结算申请草稿仅保存人可见 (前端侧)', () => {
  it('urgeRows 排除草稿态申请（不计入 undone 也不计入 total）', () => {
    const applies = [
      makeApply({ id: 'SA-1', state: '草稿', pm: '张三', supplierName: '草稿供应商' }),
      makeApply({ id: 'SA-2', state: '待商务审批', pm: '张三', supplierName: '在途供应商' }),
      makeApply({ id: 'SA-3', state: '草稿', pm: '李四', supplierName: '纯草稿供应商' }),
    ]
    const rows = urgeRows(applies, '2026-12')
    expect(rows).toHaveLength(1)
    expect(rows[0]!.pm).toBe('张三')
    expect(rows[0]!.total).toBe(1)
    expect(rows[0]!.undone.map((a) => a.id)).toEqual(['SA-2'])
  })
})
