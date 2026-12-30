// 结算单撤回 (2026-11-27 门户结算单): 规则层落态/释放/留痕形状 + 数据层 mock 轨语义。
// 撤回窗口只有「待财务审批」(财务已批再撤会作废他人已做的工作); 撤回后单据留档「已退回」,
// 关联申请释放 —— pendingGeneration 立刻重新看见它们, 供应商可重新发起。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { BILL_OFF, BILL_WITHDRAW_NOTE, pendingGeneration, withdrawPatch } from '@/biz/settle'
import { SETTLE_APPLIES, SETTLE_BILLS, withdrawBill } from '@/data/settles'

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}
function snap<T>(rows: T[]): T[] {
  return JSON.parse(JSON.stringify(rows))
}
function restore<T>(rows: T[], s: T[]): void {
  rows.splice(0, rows.length, ...s)
}

describe('结算单撤回 规则层', () => {
  it('withdrawPatch: 落「已退回」、申请全释放、留痕逐字', () => {
    const b = SETTLE_BILLS.find((x) => x.id === 'SB-2608-S004')!
    const p = withdrawPatch(b, { by: 'Ramon', at: '2026-11-27 10:00' })
    expect(BILL_WITHDRAW_NOTE).toBe('供应商撤回，申请已释放，可重新发起')
    expect(p.patch).toEqual({
      state: BILL_OFF.back,
      rejectNote: BILL_WITHDRAW_NOTE,
      applies: [],
      released: ['SA-2608-004'],
    })
    expect(p.log).toEqual({ at: '2026-11-27 10:00', who: 'Ramon', acct: '', act: '撤回结算单', detail: '（1 张申请已释放，可重新发起）' })
  })
})

describe('结算单撤回 数据层 (mock 轨)', () => {
  let keepBills: typeof SETTLE_BILLS
  let keepApplies: typeof SETTLE_APPLIES
  beforeEach(() => {
    stubSession()
    keepBills = snap(SETTLE_BILLS)
    keepApplies = snap(SETTLE_APPLIES)
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    restore(SETTLE_BILLS, keepBills)
    restore(SETTLE_APPLIES, keepApplies)
  })

  it('withdrawBill: 待财务审批单 → 已退回并释放申请, 申请立刻回到可发起', async () => {
    const b = SETTLE_BILLS.find((x) => x.id === 'SB-2608-S004')!
    await withdrawBill(b, 'Ramon')
    expect(b).toMatchObject({ state: BILL_OFF.back, rejectNote: BILL_WITHDRAW_NOTE, applies: [], released: ['SA-2608-004'] })
    expect(b.logs.at(-1)).toMatchObject({ act: '撤回结算单', detail: '（1 张申请已释放，可重新发起）', who: 'Ramon' })
    expect(pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, 'S004').flatMap((g) => g.applies.map((a) => a.id))).toContain('SA-2608-004')
  })

  it('withdrawBill: 非「待财务审批」单静默不动', async () => {
    const b = SETTLE_BILLS.find((x) => x.id === 'SB-2608-S001')! // 待供应商上传确认
    await withdrawBill(b)
    expect(b).toMatchObject({ state: '待供应商上传确认', applies: ['SA-2607-003'] })
  })
})
