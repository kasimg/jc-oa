// 结算单成单与独立走链 (0924-01, diff-R13 §4 · F78; 取代旧的「补结算单/createSupplementBills」测)。
// 语义: 供应商拿**已结算且未挂单**的申请按「付款月 × 打款公司」成单 —— 同键已有在用单时出补结算单(号带 -B),
//       财务退回的那张作废让申请回到待发起; 每张单独立走 财务审批 → 上传材料 → 财务确认 → 付款, 互不牵连。
// 唯一键 = 供应商 × 付款月份 × 打款公司 (结算周期月跨月并入 periods); 付款月不同则不算补结算。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { BILL_OFF, pendingGeneration } from '@/biz/settle'
import { SETTLE_APPLIES, SETTLE_BILLS, URGE_LOGS, apScheduleRows, approveBill, billFinanceConfirm, billUpload, generateBillsFor, markBillFailed, nextBillCode, passApply, payTodoRows, repayBill, supName, urgeNoteSeed, urgePm, urgeRows } from '@/data/settles'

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

const files = () => ({ stamps: [{ name: 's.pdf', size: 1, type: 'application/pdf', path: 'settle/s.pdf' }], invs: [{ name: 'i.pdf', size: 1, type: 'application/pdf', path: 'settle/i.pdf' }] })

describe('结算单成单 数据层', () => {
  let keepBills: typeof SETTLE_BILLS
  let keepApplies: typeof SETTLE_APPLIES
  let keepUrges: typeof URGE_LOGS
  beforeEach(() => {
    stubSession()
    keepBills = snap(SETTLE_BILLS)
    keepApplies = snap(SETTLE_APPLIES)
    keepUrges = snap(URGE_LOGS)
  })
  afterEach(() => {
    vi.unstubAllGlobals()
    restore(SETTLE_BILLS, keepBills)
    restore(SETTLE_APPLIES, keepApplies)
    restore(URGE_LOGS, keepUrges)
  })

  it('种子演示档: S004 × 付款月 2026-08 有 1 张延期完成的已结算申请未挂单, 且该付款键已有在用单', () => {
    const gs = pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, 'S004')
    expect(gs).toHaveLength(1)
    expect(gs[0]).toMatchObject({ sup: 'S004', payMonth: '2026-08', payer: '镇江嘉创', supplement: true, amount: 18400, bonus: 0 })
    expect(gs[0]!.applies.map((a) => a.id)).toEqual(['SA-2608-007'])
    expect(gs[0]!.periods).toEqual(['2026-08']) // 该付款键已有在用单 → 只能出补结算单
  })

  it('候选只收「已结算 + 未挂任何结算单」: 在途与已挂单的都不出现; 全挂完的组回空', () => {
    const ids = SETTLE_BILLS.flatMap((b) => b.applies)
    expect(ids).toContain('SA-2608-004') // 已结算但挂在 SB-2608-S004
    const g = pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, 'S004').flatMap((x) => x.applies.map((a) => a.id))
    expect(g).not.toContain('SA-2608-004')
    expect(g).not.toContain('SA-2608-005') // 尚未结完
    expect(pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, 'S001')).toEqual([])
  })

  it('nextBillCode: 在用基号被占时补结算走 -B, 第二张补单不撞号, 非补撞号走 -2', () => {
    expect(nextBillCode('S004', '2026-08', true)).toBe('SB-2608-S004-B')
    expect(nextBillCode('S004', '2026-08', false)).toBe('SB-2608-S004-2')
    SETTLE_BILLS.push({ ...SETTLE_BILLS[0]!, id: 'SB-2608-S004-B' })
    expect(nextBillCode('S004', '2026-08', true)).toBe('SB-2608-S004-B2') // 原站 parseInt 认不出 -B 尾巴会撞号
  })

  it('generateBillsFor: 出补结算单(单号 -B / 落在首态「待财务审批」/ 账户 = 发起所选 / 发起留痕标注)', async () => {
    const { created } = await generateBillsFor('S004', { acct: '0023000000001190' })
    expect(created).toHaveLength(1)
    const b = created[0]!
    expect(b.id).toBe('SB-2608-S004-B')
    expect(b).toMatchObject({
      sup: 'S004', payer: '镇江嘉创', month: '2026-08', payMonth: '2026-08',
      supplement: true, state: '待财务审批', amount: 18400, ver: 1, released: [], rounds: [],
    })
    expect(b.applies).toEqual(['SA-2608-007'])
    expect({ bank: b.bank, acct: b.acct }).toEqual({ bank: 'BDO Unibank', acct: '0023000000001190' })
    expect(b.batchNote).toContain('月末全付') // SA-2608-007 付款方式=月末全付, 拆批在成单那一刻就算完
    expect(b.logs[0]).toMatchObject({ act: '发起结算单', who: '管理员' })
    expect(b.logs[0]!.detail).toContain('补结算')
    expect(SETTLE_BILLS.at(-1)?.id).toBe('SB-2608-S004-B')
  })

  it('发起选备用账户: 单上落所选账户 (S001 双账户档, 所选无 def 也照落)', async () => {
    const seed = SETTLE_APPLIES.find((x) => x.id === 'SA-2608-007')!
    SETTLE_APPLIES.push({ ...seed, id: 'SA-2608-T01', sup: 'S001' })
    const { created } = await generateBillsFor('S001', { acct: '7712000000003345' })
    expect(created).toHaveLength(1)
    expect({ bank: created[0]!.bank, acct: created[0]!.acct }).toEqual({ bank: '招商银行成都分行', acct: '7712000000003345' })
  })

  it('mock 轨未传 acct: 回落主档主账户 (防御回落; API 轨服务端必选, 缺账户 STL-0039 拒)', async () => {
    const { created } = await generateBillsFor('S004')
    expect({ bank: created[0]!.bank, acct: created[0]!.acct }).toEqual({ bank: 'BDO Unibank', acct: '0023000000001190' })
  })

  it('生成后再调不重复: 申请已挂单 → 候选清空', async () => {
    expect((await generateBillsFor('S004')).created).toHaveLength(1)
    expect((await generateBillsFor('S004')).created).toHaveLength(0)
    expect(SETTLE_BILLS.filter((b) => b.sup === 'S004')).toHaveLength(2)
  })

  it('补结算单独立走审批/材料/确认, 原单不受牵连', async () => {
    const b = (await generateBillsFor('S004')).created[0]!
    const origin = SETTLE_BILLS.find((x) => x.id === 'SB-2608-S004')!
    await approveBill(b, true)
    expect(b.state).toBe('待供应商上传确认')
    await billUpload(b, files())
    expect(b.state).toBe('待财务确认')
    await billFinanceConfirm(b)
    expect(b.state).toBe('待付款')
    expect([b.mid, b.end]).toEqual([0, 18400]) // 财务确认不再重算批次
    expect(origin.state).toBe('待财务审批')
  })

  it('财务审批退回: 单子作废、申请释放, 立刻回到待发起', async () => {
    const b = (await generateBillsFor('S004')).created[0]!
    await approveBill(b, false, '扣罚依据缺合同条款附件')
    expect(b).toMatchObject({ state: BILL_OFF.back, rejectNote: '扣罚依据缺合同条款附件', applies: [], released: ['SA-2608-007'] })
    expect(pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, 'S004').flatMap((g) => g.applies.map((a) => a.id))).toContain('SA-2608-007')
  })

  it('财务确认驳回: 归档本轮材料快照, 重传才算 v2', async () => {
    const b = (await generateBillsFor('S004')).created[0]!
    await approveBill(b, true)
    await billUpload(b, files())
    expect(b.stampFiles).toHaveLength(1)
    await billFinanceConfirm(b, false, '发票抬头不对')
    expect(b.state).toBe(BILL_OFF.reject)
    expect(b.rounds).toHaveLength(1)
    expect(b.rounds[0]).toMatchObject({ ver: 1, result: '已驳回', note: '发票抬头不对' })
    expect(b.rounds[0]!.stampFiles).toHaveLength(1)
    expect(b.stampFiles).toEqual([]) // 驳回归档即清空单上材料
    await billUpload(b, files()) // 驳回态可重传
    expect(b.ver).toBe(2)
    expect(b.state).toBe('待财务确认')
  })

  it('付款失败不落成本快照, 重新发起付款回「待付款」且原因必填', async () => {
    const b = (await generateBillsFor('S004')).created[0]!
    await approveBill(b, true)
    await billUpload(b, files())
    await billFinanceConfirm(b)
    await markBillFailed(b, '账户冻结')
    expect(b.state).toBe(BILL_OFF.fail)
    expect(b.costAt).toBe('') // 没打出去就不算成本
    await repayBill(b, '')
    expect(b.state).toBe(BILL_OFF.fail) // 原因没写就不动
    await repayBill(b, '换卡重发')
    expect(b.state).toBe('待付款')
    expect(b.logs.at(-1)).toMatchObject({ act: '重新发起付款', detail: '换卡重发' })
  })

  it('支付失败那张仍留在 AP 付款待办（钱没打出去就得看得见），但不能再标记 (F87)', async () => {
    const b = (await generateBillsFor('S004')).created[0]!
    await approveBill(b, true)
    await billUpload(b, files())
    await billFinanceConfirm(b)
    await markBillFailed(b, '账户冻结')
    expect(payTodoRows().find((r) => r.id === b.id)).toMatchObject({ kind: '结算付款', state: BILL_OFF.fail, canMark: false })
  })

  it('付款月份不同不算补结算: SA-2608-005 结完后并到 9 月批次, 出首张 SB-2609-S004', async () => {
    const a = SETTLE_APPLIES.find((x) => x.id === 'SA-2608-005')!
    // C4 实序: 「待财务审批」就是链尾最后一关, pass 一次即终态 (循环守卫兼容未来再改链)
    for (let i = 0; i < 4 && a.state !== '已结算'; i++) await passApply(a)
    expect(a.state).toBe('已结算')
    const gs = pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, 'S004')
    expect(gs.map((x) => x.payMonth)).toEqual(['2026-09', '2026-08'])
    expect(gs.map((x) => x.supplement)).toEqual([false, true])
    const { created } = await generateBillsFor('S004')
    expect(created.map((b) => b.id)).toEqual(['SB-2609-S004', 'SB-2608-S004-B'])
    expect(created.map((b) => b.supplement)).toEqual([false, true])
  })

  it('月报/AP 派生行透传 supplement: 应付排期即刻有, 付款待办到待付款时入场', async () => {
    const b = (await generateBillsFor('S004')).created[0]!
    expect(apScheduleRows().find((r) => r.id === b.id)).toMatchObject({ supplement: true })
    expect(payTodoRows().some((r) => r.id === b.id)).toBe(false) // 未到待付款不进 AP
    await approveBill(b, true)
    await billUpload(b, files())
    await billFinanceConfirm(b)
    expect(payTodoRows().find((r) => r.id === b.id)).toMatchObject({ kind: '结算付款', supplement: true })
    expect(payTodoRows().find((r) => r.kind === '报销付款')?.supplement).toBe(false)
    expect(apScheduleRows().find((r) => r.id === 'SB-2608-S004')?.supplement).toBe(false)
  })

  it('催促看板口径: 有牵连等待时预填说明点名在等的供应商, 说明按弹窗原值落痕 (渠道恒站内消息)', async () => {
    const r = urgeRows(SETTLE_APPLIES, '2026-08').find((x) => x.pm === '沈枭雄')! // SA-2608-005 压在财务节点
    expect(r.heldSups).toContain(supName('S004')) // heldSups 存显示名 (B6 Q-C 吃行内 supplierName); 同组里赵一凡那张已结算 → 那批的结算单在等这位
    expect(urgeNoteSeed(r)).toContain(`${supName('S004')} 的结算单生成正在等待你的申请完成`) // SRC openUrge 预填原话
    await urgePm(r, '2026-08', urgeNoteSeed(r))
    const last = URGE_LOGS.at(-1)!
    expect(last.pm).toBe('沈枭雄')
    expect(last.channels).toEqual(['站内消息'])
    expect(last.note).toContain('的结算单生成正在等待你的申请完成')
  })
  it('催促说明预填: 没有牵连等待时只有一句「请尽快完成本月结算申请」', () => {
    const r = urgeRows(SETTLE_APPLIES, '2026-12').find((x) => x.heldSups.length === 0)
    expect(r, '2026-12 该有一位没有牵连等待的 PM').toBeDefined()
    expect(urgeNoteSeed(r!)).toBe('请尽快完成本月结算申请')
  })
})
