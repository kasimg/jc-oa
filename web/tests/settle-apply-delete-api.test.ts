// 结算申请删除数据层 API 轨: 草稿走 draft-delete, 非草稿走 delete; 成功后清主台账与页签缓存
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const { postMock } = vi.hoisted(() => ({ postMock: vi.fn() }))
vi.mock('@/api/http', () => ({
  get: vi.fn(async () => ({ code: 'OK', message: 'ok', data: { rows: null } })),
  post: postMock,
  patch: vi.fn(),
  fetchBlob: vi.fn(),
}))

import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settleStore'
import { MY_SETTLE_TAB_ROWS } from '@/data/settleStore'
import { deleteSettleApplies } from '@/data/settles'
import type { SettleApply, SettleBill } from '@/data/settles'

const ap = (id: string, state: string): SettleApply => ({
  id, at: '', pm: '沈枭雄', sup: 'S001', supplierName: '供应商甲', proj: 'PRJ-D101', month: '2026-11',
  payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', state, ver: 1, note: '', steps: [], lines: [],
} as unknown as SettleApply)

const pushed: SettleApply[] = []

beforeEach(() => {
  postMock.mockReset()
  postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { updated: 1 } })
})
afterEach(() => {
  for (const a of pushed.splice(0)) {
    for (const arr of [SETTLE_APPLIES, ...Object.values(MY_SETTLE_TAB_ROWS)]) {
      const i = arr.findIndex((x) => x.id === a.id)
      if (i >= 0) arr.splice(i, 1)
    }
  }
})

describe('deleteSettleApplies API 轨', () => {
  it('草稿调用 /settle/draft-delete 并清主台账、页签缓存与结算单关联缓存', async () => {
    const draft = ap('SA-DEL-D', '草稿')
    const bill = { id: 'SB-DEL-CACHE', applies: ['SA-DEL-D'], released: ['SA-DEL-D'] } as unknown as SettleBill
    pushed.push(draft)
    SETTLE_APPLIES.push(draft)
    MY_SETTLE_TAB_ROWS.mine.push(draft)
    SETTLE_BILLS.push(bill)
    try {
      await deleteSettleApplies([draft])
      expect(postMock).toHaveBeenCalledWith('/settle/draft-delete', { ids: ['SA-DEL-D'] })
      expect(SETTLE_APPLIES.some((a) => a.id === 'SA-DEL-D')).toBe(false)
      expect(MY_SETTLE_TAB_ROWS.mine.some((a) => a.id === 'SA-DEL-D')).toBe(false)
      expect(bill.applies).toEqual([])
      expect(bill.released).toEqual([])
    } finally {
      const i = SETTLE_BILLS.findIndex((b) => b.id === 'SB-DEL-CACHE')
      if (i >= 0) SETTLE_BILLS.splice(i, 1)
    }
  })
  it('非草稿调用 /settle/delete 并清主台账与页签缓存', async () => {
    const done = ap('SA-DEL-S', '待财务审批')
    pushed.push(done)
    SETTLE_APPLIES.push(done)
    MY_SETTLE_TAB_ROWS.biz.push(done)
    await deleteSettleApplies([done])
    expect(postMock).toHaveBeenCalledWith('/settle/delete', { ids: ['SA-DEL-S'] })
    expect(SETTLE_APPLIES.some((a) => a.id === 'SA-DEL-S')).toBe(false)
    expect(MY_SETTLE_TAB_ROWS.biz.some((a) => a.id === 'SA-DEL-S')).toBe(false)
  })
})
