// 框架协议号随结算单成单落快照 (OPT-07 起; 2026-11-25 收窄为「档案当前值」单源)
// 语义: 供应商发起结算单时不再补填协议号、也不再回写供应商主档 —— 协议号与签署日期一律读
// 供应商档案当前值 (API 轨服务端现读, mock 轨 supOf 同源), 成单即快照。
// 0924-01 (diff-R13 §4, F78): 入口在供应商的成单动作 generateBillsFor(sid, {who?, acct?})。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { SETTLE_APPLIES, SETTLE_BILLS, generateBillsFor } from '@/data/settles'
import type { SettleApply, SettleBill } from '@/data/settles'
import { SUPPLIERS, type Supplier } from '@/data/suppliers'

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
/** 种子现证: S004 × 2026-08 有 1 张延期完成的已结算申请(SA-2608-007)未挂单, 且该付款键已有在用单
 *  (SB-2608-S004) → 生成的是补结算单(-B); S002 × 2026-07 的 SA-2607-002 因原单已退回而回到待发起, 出首张单 */
function lastBill(): SettleBill {
  return SETTLE_BILLS.at(-1)!
}

describe('框架协议号取供应商档案当前值', () => {
  let keepBills: SettleBill[]
  let keepApplies: SettleApply[]
  let keepSups: Supplier[]
  beforeEach(() => {
    stubSession()
    keepBills = snap(SETTLE_BILLS)
    keepApplies = snap(SETTLE_APPLIES)
    keepSups = snap(SUPPLIERS)
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    restore(SETTLE_BILLS, keepBills)
    restore(SETTLE_APPLIES, keepApplies)
    restore(SUPPLIERS, keepSups)
  })

  it('成单落档案当前号快照, 主档与留痕都不动 (不再回写)', async () => {
    const logsBefore = SUPPLIERS.find((x) => x.id === 'S004')!.logs.length
    const { created } = await generateBillsFor('S004')
    expect(created).toHaveLength(1)
    expect(lastBill().sup).toBe('S004')
    expect(lastBill().agreementNo).toBe('KJ-2026-0210')
    // 主档是另一份事实: 成单只做快照, 不改档案、不写留痕
    const after = SUPPLIERS.find((x) => x.id === 'S004')!
    expect(after.agreementNo).toBe('KJ-2026-0210')
    expect(after.logs.length).toBe(logsBefore)
  })

  it('who 显式传入时写进发起留痕 (门户代供应商发起)', async () => {
    const { created } = await generateBillsFor('S004', { who: '张云' })
    expect(created).toHaveLength(1)
    expect(created[0]!.genBy).toBe('张云')
  })

  it('补结算单同样带出档案当前号, 且单号带 -B 尾巴 (S004 × 2026-08 已有在用单)', async () => {
    const { created } = await generateBillsFor('S004')
    expect(created.length).toBeGreaterThan(0)
    expect(created[0]!.id.endsWith('-B')).toBe(true)
    expect(created[0]!.supplement).toBe(true)
    expect(created[0]!.agreementNo).toBe('KJ-2026-0210')
  })

  it('退回作废的那张单不挡重发: S002 × 2026-07 出首张(无 -B), 账户取主账户', async () => {
    const { created } = await generateBillsFor('S002')
    expect(created).toHaveLength(1)
    const b = created[0]!
    expect(b.id).toBe('SB-2607-S002-2') // 已退回的 SB-2607-S002 作废留档仍占着号位, 发号器续 -2
    expect(b.supplement).toBe(false)
    expect({ bank: b.bank, acct: b.acct }).toEqual({ bank: '建设银行西安分行', acct: '6210000000004432' })
    expect(b.applies).toEqual(['SA-2607-002'])
    expect(b.agreementNo).toBe(SUPPLIERS.find((x) => x.id === 'S002')!.agreementNo)
  })
})
