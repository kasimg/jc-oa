// 结算域双轨接线单测 (契约 docs/api-contracts/settles.md §2/§3)
// ① mock 轨 ('mock' 显式): 各写函数只改内存 (三数组原地 mutate + 审批链/留痕文案逐字), 零网络;
//    0924-01 (F78) 结算单改供应商发起后, generateBillsFor/approveBill 后端还没有端点 → 双轨同为本前端 mutate;
//    五节点链推进/驳回回退 ver+1/结算单链/付款双落点文案钉死
// ② API 轨: vi.stubEnv 换轨 + 假 fetch, 验三键换水、写端点请求体、markPaid 双端点分派
//    (结算单 id 走 /settle/mark-paid、报销 id 走 /api/reim/mark-paid)、STL-0002 上抛与预取失败可重试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { BILL_STATES, payNodeText, pendingGeneration } from '@/biz/settle'
import type { SettleCombo } from '@/biz/settle'
import { PAYROLL_PAYMENTS, SETTLE_API_ON, SETTLE_APPLIES, SETTLE_BILLS, URGE_LOGS, apScheduleRows, approveBill, billFinanceConfirm, billUpload, createApply, createApplyBatch, fundByMonth, generateBillsFor, markPaid, monthDailyQty, occupiedQty, passApply, payGroupOf, payTodoBlock, payTodoMonth, payTodoRows, payrollPaid, reimDetailKv, rejectApply, resubmitApply, setBillPayNote, settleCombos, submitDraft, submitDraftBatch, urgePm, urgePreview, urgeRows } from '@/data/settles'
import type { PayrollPay, SettleApply, SettleBill, SettleLine } from '@/data/settles'
import { applyNodeIdx } from '@/biz/settle'
import { applyBatchKey } from '@/biz/settleBatch'
import { REIMBURSEMENTS } from '@/data/reimbursements'
import { PROJECTS } from '@/data/projects'
import { accountOf } from '@/data/suppliers'
import { money } from '@/utils/format'
import { MSGS } from '@/data/messages'

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

/** 深拷贝快照 → 用例后整体还原 (mock 轨直接 mutate 共享数组, 用例间互不污染) */
function snap<T>(rows: T[]): T[] {
  return JSON.parse(JSON.stringify(rows))
}
function restore<T>(rows: T[], s: T[]): void {
  rows.splice(0, rows.length, ...s)
}

/**
 * 工资夹具行: 本仓无后端工资表, PAYROLL_PAYMENTS 出厂恒空 (演示档 2026-10-21 清理, 生产 AP 页不出假工资行),
 * 工资支路的断言一律自带夹具, 用例末 restore 还原。
 */
const payrollFixture = (): PayrollPay[] => [
  {
    id: 'PR-T01', month: '2026-01', nameCount: 22, amount: 452000, payer: '镇江嘉创', batchNote: '', note: '',
    state: '打款成功', genAt: '2026-01-05 10:00:00', paidAt: '2026-01-10 14:30:00', costNode: 'E1-1', costAt: '2026-01-10',
    logs: [
      { at: '2026-01-05 10:00:00', who: '陈璐', what: '生成代付记录 · 22 人 · 打款金额 452000.00 · 付款主体 镇江嘉创' },
      { at: '2026-01-10 14:30:00', who: '陈璐', what: '财务确认打款成功：待打款 → 打款成功，计入成本 452000.00（实发合计 + 公司五险一金），分类「工资」' },
    ],
  },
  {
    id: 'PR-T09', month: '2026-09', nameCount: 25, amount: 498600, payer: '镇江嘉创', batchNote: '', note: '',
    state: '打款成功', genAt: '2026-09-05 10:00:00', paidAt: '2026-09-10 14:30:00', costNode: 'E1-1', costAt: '2026-09-10',
    logs: [
      { at: '2026-09-05 10:00:00', who: '陈璐', what: '生成代付记录 · 25 人 · 打款金额 498600.00 · 付款主体 镇江嘉创' },
      { at: '2026-09-10 14:30:00', who: '陈璐', what: '财务确认打款成功：待打款 → 打款成功，计入成本 498600.00（实发合计 + 公司五险一金），分类「工资」' },
    ],
  },
  {
    id: 'PR-T09B', month: '2026-09', nameCount: 2, amount: 21600, payer: '镇江嘉创', batchNote: '补发', note: '',
    state: '待打款', genAt: '2026-09-28 09:20:00', paidAt: '', logs: [
      { at: '2026-09-28 09:20:00', who: '陈璐', what: '生成代付记录 · 2 人 · 打款金额 21600.00 · 付款主体 镇江嘉创' },
    ],
  },
]

describe('settle 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    stubSession()
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it("'mock' 显式开关为关, 三数组保持 mock 种子 (申请 14 / 结算单 5 / 催促 1; 付款许可整条模型已删)", () => {
    expect(SETTLE_API_ON).toBe(false)
    expect(SETTLE_APPLIES).toHaveLength(14)
    expect(SETTLE_BILLS).toHaveLength(5)
    expect(URGE_LOGS).toHaveLength(1)
  })

  it('submitDraft: 草稿 → 待商务审批, steps.unshift(PM 提交)', async () => {
    const keep = snap(SETTLE_APPLIES)
    const a = SETTLE_APPLIES.find((x) => x.id === 'SA-2609-009')! // 草稿, steps 空
    expect(a.state).toBe('草稿')
    await submitDraft(a)
    expect(a.state).toBe('待商务审批')
    expect(a.steps[0]).toMatchObject({ node: 'PM 提交', who: '管理员', role: '项目经理', ok: true })
    expect(a.steps).toHaveLength(1)
    restore(SETTLE_APPLIES, keep)
  })

  it('submitDraftBatch: 多批草稿整批到待商务审批, 每行留 PM 提交 (mock 轨)', async () => {
    const keep = snap(SETTLE_APPLIES)
    const draft = (id: string, batch: string): SettleApply => ({
      id, batch, state: '草稿', ver: 1, pm: '管理员', note: '', steps: [], at: '2026-11-01 10:00',
      sup: 'S001', proj: 'PRJ-D101', month: '2026-11', payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', lines: [],
    } as unknown as SettleApply)
    const rows = [draft('SA-B1-1', 'BT-1'), draft('SA-B1-2', 'BT-1'), draft('SA-B2-1', 'BT-2')]
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...rows)
    await submitDraftBatch(rows)
    expect(rows.every((r) => r.state === '待商务审批')).toBe(true)
    expect(rows.every((r) => r.steps.length === 1 && r.steps[0]?.node === 'PM 提交' && r.steps[0]?.who === '管理员')).toBe(true)
    restore(SETTLE_APPLIES, keep)
  })

  it('passApply: 待商务审批 → 待供应商确认并留痕(节点/角色); 已结算静默不动', async () => {
    const keep = snap(SETTLE_APPLIES)
    const a = SETTLE_APPLIES.find((x) => x.id === 'SA-2608-006')! // 待商务审批
    await passApply(a)
    expect(a.state).toBe('待供应商确认')
    expect(a.steps.at(-1)).toMatchObject({ node: '商务审批', who: '管理员', role: '商务专员', ok: true })
    const done = SETTLE_APPLIES.find((x) => x.id === 'SA-2607-001')! // 已结算
    const before = done.steps.length
    await passApply(done)
    expect(done.steps).toHaveLength(before) // 非链上态静默 (API 轨 STL-0002 上抛)
    restore(SETTLE_APPLIES, keep)
  })

  it('passApply 显式 who: 门户供应商确认语义, 留痕 who=对接人名', async () => {
    const keep = snap(SETTLE_APPLIES)
    const a = SETTLE_APPLIES.find((x) => x.id === 'SA-2609-007')! // 待供应商确认
    await passApply(a, '张云')
    expect(a.state).toBe('待总经办审批')
    expect(a.steps.at(-1)).toMatchObject({ node: '供应商确认', who: '张云', role: '供应商' })
    restore(SETTLE_APPLIES, keep)
  })

  it('rejectApply: 一律回「已回退」+ ver+1 + note 落单; ok:false 留痕', async () => {
    const keep = snap(SETTLE_APPLIES)
    const a = SETTLE_APPLIES.find((x) => x.id === 'SA-2609-007')!
    const ver = a.ver
    await rejectApply(a, '扣罚口径与合同不符')
    expect(a.state).toBe('已回退')
    expect(a.ver).toBe(ver + 1)
    expect(a.note).toBe('扣罚口径与合同不符')
    expect(a.steps.at(-1)).toMatchObject({ node: '供应商确认', ok: false, note: '扣罚口径与合同不符' })
    restore(SETTLE_APPLIES, keep)
  })

  it('resubmitApply: 已回退 → 待商务审批, 留痕「修改后重新提交」', async () => {
    const keep = snap(SETTLE_APPLIES)
    const a = SETTLE_APPLIES.find((x) => x.id === 'SA-2609-010')! // 已回退 ver2
    await resubmitApply(a)
    expect(a.state).toBe('待商务审批')
    expect(a.steps.at(-1)).toMatchObject({ node: 'PM 提交', note: '修改后重新提交' })
    restore(SETTLE_APPLIES, keep)
  })

  it('createApply: 非草稿 unshift 新申请(steps=[PM 提交]) + 项目留痕「发起结算申请 · 金额」', async () => {
    const keep = snap(SETTLE_APPLIES)
    const keepProj = snap(PROJECTS)
    const p = PROJECTS.find((x) => x.id === 'PRJ-D105')!
    const before = p.logs.length
    const r = await createApply({
      proj: 'PRJ-D105', sup: 'S001', month: '2026-09', payMonth: '2026-09',
      payer: '镇江嘉创', way: '月末全付', note: '9 月尾量',
      lines: [{ type: '录音转写', unit: '小时', stage: '标注', qty: 10, price: 55, amount: '', bonus: 0, note: '' }],
      asDraft: false,
    })
    expect(r.id).toMatch(/^SA-2609-\d{3}$/)
    expect(SETTLE_APPLIES[0]?.id).toBe(r.id) // 新单 unshift 到头部
    expect(r.state).toBe('待商务审批')
    expect(r.steps).toHaveLength(1)
    expect(r.steps[0]).toMatchObject({ node: 'PM 提交', who: '管理员' })
    expect(p.logs.length).toBe(before + 1)
    expect(p.logs[0]).toMatchObject({ act: '发起结算申请', who: '管理员', detail: '成都云标数据服务有限公司 2026-09 金额 550.00' })
    restore(SETTLE_APPLIES, keep)
    restore(PROJECTS, keepProj)
  })

  it('createApply 草稿: steps 空 + 项目留痕「存结算草稿」', async () => {
    const keep = snap(SETTLE_APPLIES)
    const keepProj = snap(PROJECTS)
    const r = await createApply({
      proj: 'PRJ-D105', sup: 'S001', month: '2026-09', payMonth: '2026-09',
      payer: '', way: '月末全付', note: '',
      lines: [{ type: '录音转写', unit: '小时', stage: '标注', qty: 1, price: '', amount: '', bonus: 0, note: '' }],
      asDraft: true,
    })
    expect(r.state).toBe('草稿')
    expect(r.steps).toHaveLength(0)
    expect(PROJECTS.find((x) => x.id === 'PRJ-D105')?.logs[0]?.act).toBe('存结算草稿')
    restore(SETTLE_APPLIES, keep)
    restore(PROJECTS, keepProj)
  })

  it('createApplyBatch mock 轨: 一次调用多家共一个 BT-NNN (列表按 applyBatchKey 聚成一批); 单张 createApply 不带 batch 自成批', async () => {
    const keep = snap(SETTLE_APPLIES)
    const keepProj = snap(PROJECTS)
    const lines: SettleLine[] = [{ type: '录音转写', unit: '小时', stage: '标注', qty: 1, price: 10, amount: '', bonus: 0, note: '' }]
    const base = { proj: 'PRJ-D105', month: '2026-09', payMonth: '2026-09', payer: '镇江嘉创', way: '月末全付', note: '', asDraft: false, lines }
    const rows = await createApplyBatch({ items: [{ ...base, sup: 'S001' }, { ...base, sup: 'S002' }] })
    expect(rows[0]!.batch).toMatch(/^BT-\d{3}$/)
    expect(rows[1]!.batch).toBe(rows[0]!.batch) // 同批共一个批次号
    const head = SETTLE_APPLIES.slice(0, 2) // createApply 逐张 unshift, 两张新行在头部
    const keys = new Set(head.map((a) => applyBatchKey(a)))
    expect([...keys]).toEqual([rows[0]!.batch]) // 两家聚成一批 (平铺刀: 批次只剩键, 分组归视图层)
    const single = await createApply({ ...base, sup: 'S001' })
    expect(single.batch).toBeUndefined() // 单张发起不带批次, 自成批
    restore(SETTLE_APPLIES, keep)
    restore(PROJECTS, keepProj)
  })

  it('generateBillsFor + approveBill: 成单落首态「待财务审批」(logs 1 条), 财务审批通过才进上传格; 再点一次候选清空', async () => {
    const keepB = snap(SETTLE_BILLS)
    const { created } = await generateBillsFor('S004')
    expect(created).toHaveLength(1)
    const b = SETTLE_BILLS.at(-1)!
    expect(b.id).toBe('SB-2608-S004-B') // 该键已有在用单 SB-2608-S004 → 撞号防重复, 出补结算单
    expect(b.supplement).toBe(true)
    expect(b.state).toBe('待财务审批')
    expect(b.genBy).toBe('管理员')
    expect(b.applies).toEqual(['SA-2608-007'])
    expect(b.logs).toHaveLength(1)
    expect(b.logs[0]).toMatchObject({ act: '发起结算单', who: '管理员' })
    expect(pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, 'S004')).toHaveLength(0) // 申请已挂单
    await approveBill(b, true)
    expect(b.state).toBe('待供应商上传确认')
    expect(b.logs.at(-1)).toMatchObject({ act: '财务审批通过', who: '管理员' })
    restore(SETTLE_BILLS, keepB)
  })

  it('billUpload 必须带真实文件: 留痕后 → 待财务确认(先过财务审批那一格); 无文件不动', async () => {
    const keep = snap(SETTLE_BILLS)
    const b = SETTLE_BILLS.find((x) => x.id === 'SB-2608-S004')!
    await approveBill(b, true) // 首态是待财务审批, 没批的单子传不了材料
    expect(b.state).toBe('待供应商上传确认')
    await billUpload(b, undefined)
    expect(b.state).toBe('待供应商上传确认') // 缺文件 (原演示件缺省已下线)
    await billUpload(b, {
      stamps: [{ name: '盖章.pdf', size: 1, type: 'application/pdf', path: 'settle/s.pdf' }],
      invs: [{ name: '专票.pdf', size: 1, type: 'application/pdf', path: 'settle/i.pdf' }],
    })
    expect(b.state).toBe('待财务确认')
    expect(b.stampFiles).toHaveLength(1)
    expect(b.stampFiles[0]?.name).toBe('盖章.pdf')
    expect(b.invFiles[0]?.by).toBe('管理员')
    expect(b.logs.at(-1)).toMatchObject({ act: '上传材料并确认', detail: '盖章件 1 份 + 发票 1 张，状态 → 待财务确认（v1）' })
    restore(SETTLE_BILLS, keep)
  })

  it('billFinanceConfirm: 批次沿用成单那一刻算好的值(不再按申请重算) → 待付款', async () => {
    const keep = snap(SETTLE_BILLS)
    const b = SETTLE_BILLS.find((x) => x.id === 'SB-2608-S004')!
    expect({ mid: b.mid, end: b.end, note: b.batchNote }).toEqual({ mid: 182000, end: 0, note: '月中全付（2026-08-15）' })
    b.state = '待财务确认' // 摆到上传确认后的状态
    await billFinanceConfirm(b)
    expect(b.state).toBe('待付款')
    expect({ mid: b.mid, end: b.end, note: b.batchNote }).toEqual({ mid: 182000, end: 0, note: '月中全付（2026-08-15）' })
    expect(b.logs.at(-1)?.act).toBe('财务确认')
    restore(SETTLE_BILLS, keep)
  })

  it('markPaid 混合 ids: 结算行 支付成功(costAt/costNode/payNoteLogs) + 报销行 已付款(payAt/留痕)', async () => {
    const keepB = snap(SETTLE_BILLS)
    const keepA = snap(SETTLE_APPLIES)
    const keepR = snap(REIMBURSEMENTS)
    const keepM = snap(MSGS)
    const b = SETTLE_BILLS.find((x) => x.id === 'SB-2608-S004')!
    b.state = '待付款'
    await markPaid(['SB-2608-S004', 'BXMU9NHRQN'], '8 月网银批次')
    expect(b.state).toBe('支付成功')
    expect(b.costAt).toMatch(/^\d{4}-\d{2}-\d{2}$/)
    expect(b.costNode).toBe('E2-4')
    expect(b.payNoteLogs.at(-1)).toMatchObject({ who: '管理员', from: '—', to: '8 月网银批次' })
    expect(b.logs.at(-1)?.detail).toContain('支付成功；成本计入「生产成本-项目成本 / 外协采购」；备注：8 月网银批次')
    // 0924-01: 付款进度不回写申请留痕(申请链上无付款节点), 要看的那一格从结算单现算
    const a = SETTLE_APPLIES.find((x) => x.id === 'SA-2608-004')!
    expect(a.steps.some((s) => s.node === '付款')).toBe(false)
    expect(payNodeText([b], a)).toBe('已付款')
    const r = REIMBURSEMENTS.find((x) => x.id === 'BXMU9NHRQN')!
    expect(r.state).toBe('已付款')
    expect(r.payAt).not.toBe('')
    expect(r.logs.at(-1)).toMatchObject({ who: '管理员', what: '支付成功，打款完成 · 计入项目支出' })
    restore(SETTLE_BILLS, keepB)
    restore(SETTLE_APPLIES, keepA)
    restore(REIMBURSEMENTS, keepR)
    restore(MSGS, keepM)
  })

  it('F135 工资行全链: 行形状照 SRC(收款方/摘要/备注) + markPaid 待打款→打款成功(成本快照+留痕) + 资金计划归月', async () => {
    const keepP = snap(PAYROLL_PAYMENTS)
    const keepM = snap(MSGS)
    PAYROLL_PAYMENTS.push(...payrollFixture())
    // 行形状: 收款方「{月} · N 人」、摘要「{月} 工资 · 批次说明」(空批次不带尾缀)、备注取 note; 待打款才可标
    const todo = payTodoRows().filter((r) => r.kind === '工资付款')
    const sup = todo.find((r) => r.id === 'PR-T09B')!
    expect(sup.payee).toBe('2026-09 · 2 人')
    expect(sup.summary).toBe('2026-09 工资 · 补发')
    expect(sup.state).toBe('待打款')
    expect(sup.canMark).toBe(true)
    const paid = todo.find((r) => r.id === 'PR-T01')!
    expect(paid.payee).toBe('2026-01 · 22 人')
    expect(paid.summary).toBe('2026-01 工资')
    expect(paid.canMark).toBe(false)
    // 资金计划: 工资归到工资月份, 不再全落「—」桶
    expect(payTodoMonth(sup)).toBe('2026-09')
    const sep = fundByMonth(payTodoRows()).find((m) => m.month === '2026-09')!
    expect(sep.payroll).toBe(498600 + 21600)
    // markPaid 工资分支: 打款成功 + paidAt + 成本挂点快照, 留痕写分类名不写节点号 (SRC markPaidPatch 工资支)
    const pr01LogsBefore = PAYROLL_PAYMENTS.find((x) => x.id === 'PR-T01')!.logs.length
    const p = PAYROLL_PAYMENTS.find((x) => x.id === 'PR-T09B')!
    await markPaid(['PR-T09B'], '9 月补发网银')
    expect(p.state).toBe('打款成功')
    expect(p.paidAt).not.toBe('')
    expect(p.costNode).toBe('E1-1')
    expect(p.costAt).toMatch(/^\d{4}-\d{2}-\d{2}$/)
    expect(p.logs[0]).toMatchObject({ who: '管理员' })
    expect(p.logs[0]!.what).toContain('确认打款成功（统一付款待办），计入成本分类「生产成本-人工成本 / 工资」')
    expect(p.logs[0]!.what).toContain('；备注：9 月补发网银')
    // 已是终态的工资 id 两不沾: 不置态不重复留痕; 工资行不发消息 (SRC paidNotices: 金额是全员合计)
    await markPaid(['PR-T01'], 'x')
    // 已付档留痕两步(生成+确认), 「不重复留痕」的真义=长度不变而非恒 1 条
    const pr01Logs = PAYROLL_PAYMENTS.find((x) => x.id === 'PR-T01')!.logs
    expect(pr01Logs.length).toBe(pr01LogsBefore)
    expect(pr01Logs.filter((l) => l.what.includes('生成代付记录')).length).toBe(1)
    expect(payrollPaid(p.state)).toBe(true)
    expect(MSGS.some((m) => m.title.includes('工资'))).toBe(false)
    restore(PAYROLL_PAYMENTS, keepP)
    restore(MSGS, keepM)
  })

  it('F135 打款通知: 结算行标记后按 pay.success 模板投递(to=该供应商门户账号), 必带金额', async () => {
    const keepB = snap(SETTLE_BILLS)
    const keepR = snap(REIMBURSEMENTS)
    const keepM = snap(MSGS)
    const b = SETTLE_BILLS.find((x) => x.id === 'SB-2608-S004')!
    b.state = '待付款'
    await markPaid(['SB-2608-S004'], '8 月网银批次')
    const notices = MSGS.filter((m) => m.title === '结算单付款成功')
    expect(notices).toHaveLength(1)
    const n = notices[0]!
    expect(n.type).toBe('结算')
    expect(n.to).toEqual([accountOf(b.sup)])
    expect(n.body).toContain(`金额 ${money(b.amount)} 元`)
    expect(n.body).toContain(b.payMonth)
    expect(n.body).not.toContain('{') // 模板变量全部填上, 不留花括号
    expect(n.link).toBe('portal/settle')
    restore(SETTLE_BILLS, keepB)
    restore(REIMBURSEMENTS, keepR)
    restore(MSGS, keepM)
  })

  it('setBillPayNote: 改备注落 payNote + 追加 payNoteLogs(from→to)，无变化不重复留痕', async () => {
    const keep = snap(SETTLE_BILLS)
    const b = SETTLE_BILLS.find((x) => x.id === 'SB-2608-S004')!
    b.payNote = ''
    b.payNoteLogs = []
    await setBillPayNote(b, '  9 月网银批次  ', '周敏')
    expect(b.payNote).toBe('9 月网银批次')
    expect(b.payNoteLogs).toHaveLength(1)
    expect(b.payNoteLogs[0]).toMatchObject({ who: '周敏', from: '—', to: '9 月网银批次' })
    await setBillPayNote(b, '9 月网银批次', '周敏') // 同值不再留痕
    expect(b.payNoteLogs).toHaveLength(1)
    restore(SETTLE_BILLS, keep)
  })

  it('urgePm: 说明去空白落留痕, 渠道恒为站内消息 (企业微信/邮件 2026-11-07 拍板不做, 调用方不再传渠道)', async () => {
    const keep = snap(URGE_LOGS)
    const rows = urgeRows(SETTLE_APPLIES, '2026-12')
    expect(rows.length).toBeGreaterThan(0)
    await urgePm(rows[0]!, '2026-12', '  请尽快完成本月结算申请  ')
    const last = URGE_LOGS.at(-1)!
    expect(last.by).toBe('管理员')
    expect(last.month).toBe('2026-12')
    expect(last.channels).toEqual(['站内消息'])
    expect(last.note).toBe('请尽快完成本月结算申请')
    restore(URGE_LOGS, keep)
  })

  it('urgePreview: mock 轨没有服务端可组装 → null (正文只由服务端组装, 前端不再现拼; 演示轨本就不发消息)', async () => {
    const r = urgeRows(SETTLE_APPLIES, '2026-12')[0]!
    expect(await urgePreview(r, '2026-12', '请尽快完成本月结算申请')).toBeNull()
  })

  it('种子自洽 (给 F79 拆单行/F82 视图兜底): 单内申请都存在且已结算、一张申请只属一张单、批次=金额、状态在枚举内', () => {
    const seen = new Set<string>()
    for (const b of SETTLE_BILLS) {
      expect(BILL_STATES, `${b.id} state=${b.state}`).toContain(b.state)
      expect(b.mid + b.end, `${b.id} 拆批不等于金额`).toBeCloseTo(b.amount, 2)
      expect(b.batchNote, `${b.id} 成单时该有拆批说明`).not.toBe('')
      expect(b.logs.length, `${b.id} 至少一条留痕`).toBeGreaterThan(0)
      expect(b.ver).toBeGreaterThan(0)
      for (const id of b.applies) {
        const a = SETTLE_APPLIES.find((x) => x.id === id)
        expect(a, `${b.id} 挂了不存在的申请 ${id}`).toBeTruthy()
        expect(a!.state, `${id} 未结完却挂在单上`).toBe('已结算')
        expect(a!.sup, `${id} 不是这家供应商的`).toBe(b.sup)
        expect(a!.payMonth, `${id} 付款月与单子不同却挂在单上`).toBe(b.payMonth)
        expect(seen.has(id), `${id} 挂在两张单上`).toBe(false)
        seen.add(id)
      }
      if (b.state === '已退回') expect(b.applies, `${b.id} 退回后申请要释放`).toHaveLength(0)
    }
    // 每张「已结算」的申请: 要么挂在一用的单上, 要么回到该供应商的待发起候选(两处都不在 = 钱结不出来)
    const liveBound = new Set(SETTLE_BILLS.filter((b) => b.state !== '已退回').flatMap((b) => b.applies))
    for (const a of SETTLE_APPLIES) {
      if (a.state !== '已结算') continue
      const pending = pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, a.sup).some((g) => g.applies.some((x) => x.id === a.id))
      expect(liveBound.has(a.id) || pending, `${a.id} 已结算却既没挂单也不在待发起`).toBe(true)
    }
  })

  it('mock 轨全程零网络', () => {
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

describe('settle 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 假后端行: 契约 §1 聚合形状 (SA-2608-006 同源) */
  const applyRow = (): {
    id: string, at: string, pm: string, sup: string, supplierName: string, proj: string, month: string, payMonth: string,
    payer: string, way: string, state: string, ver: number, note: string,
    steps: Array<{ node: string, ok: boolean, who: string, role: string, at: string, note: string }>,
    lines: Array<{ type: string, unit: string, stage: string, qty: number, price: number, amount: number, bonus: number, note: string }>,
  } => ({
    id: 'SA-2608-006', at: '2026-08-31 17:50', pm: '管理员', sup: 'S001', supplierName: '成都云标数据服务有限公司', proj: 'PMU446KKY',
    month: '2026-08', payMonth: '2026-09', payer: '镇江嘉创', way: '月中（15日）全付',
    state: '待商务审批', ver: 1, note: '',
    steps: [{ node: 'PM 提交', ok: true, who: '管理员', role: '项目经理', at: '2026-08-31 17:50', note: '' }],
    lines: [{ type: '语音转写', unit: '条', stage: '标注', qty: 100, price: 10, amount: 1000, bonus: 0, note: '' }],
  })
  const billRow = (over: Partial<SettleBill> = {}): SettleBill => ({
    id: 'SB-2608-S001', sup: 'S001', supplierName: '成都云标数据服务有限公司', payer: '镇江嘉创', month: '2026-08', payMonth: '2026-08',
    amount: 1000, bonus: 0, state: '待财务审批', mid: 0, end: 0,
    bank: '工商银行成都分行', acct: '4402****9981', applies: ['SA-2608-006'],
    genAt: '2026-09-22', genBy: '供应商', batchNote: '',
    payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-08'],
    supplement: false, ver: 1, rejectNote: '', released: [], rounds: [],
    stampFiles: [], invFiles: [],
    logs: [{ at: '2026-09-22 10:00', act: '发起结算单', who: '供应商', detail: '聚合 1 张已结算申请，待财务审批' }],
    ...over,
  })
  const urgeRow = (): Record<string, unknown> => ({ pm: '管理员', month: '2026-09', by: '管理员', at: '2026-09-22 10:00', channel: '站内消息 / 企业微信', text: '还有 1 张结算申请未完成' })
  // 服务端组装的催办站内信 (假后端回什么, 前端就原样展示/带回什么 —— 前端不拼正文)
  const URGE_TITLE = '结算申请催办：2026-09'
  const URGE_BODY = '管理员 催你尽快完成 2026-09 的结算申请：还有 1 张未完成（马尼拉数据）。请尽快完成本月结算申请'

  /** 端点壳 (B1a 端点壳约定 {rows, hiddenColumns}) */
  const shell = <T,>(rows: T[]): { ok: boolean, json: () => Promise<{ code: string, message: string, data: { rows: T[], hiddenColumns: Record<string, string[]> } }> } =>
    ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows, hiddenColumns: {} } }) })

  function fakeFetch(calls: Array<{ url: string; body?: unknown }>): ReturnType<typeof vi.fn> {
    const envelope = <T,>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/settleApplies')) {
        // 读端点壳 (B1a 端点壳约定 {rows, hiddenColumns}); 申请行 steps/lines 缺省 → 验 normalizeApply 兜底
        const sparse = { ...applyRow(), steps: undefined, lines: undefined }
        return shell([sparse])
      }
      if (url.endsWith('/api/settleBills')) {
        return shell([billRow()])
      }
      if (url.endsWith('/api/urgeLogs')) {
        return shell([urgeRow()])
      }
      if (url.endsWith('/api/settle/pass')) {
        const body = JSON.parse(String(init?.body)) as { id: string }
        if (body.id === 'STL-0002') {
          return { ok: true, json: async () => ({ code: 'STL-0002', message: '当前状态不允许该操作', data: null }) }
        }
        return envelope({ ...applyRow(), state: '待供应商确认', steps: [...applyRow().steps, { node: '商务审批', ok: true, who: '管理员', role: '商务专员', at: '2026-09-22 10:00', note: '' }] })
      }
      if (url.endsWith('/api/settle/reject')) {
        const row = applyRow()
        return envelope({ ...row, state: '已回退', ver: 2, note: '口径不符', steps: [...row.steps, { node: '商务审批', ok: false, who: '管理员', role: '商务专员', at: '2026-09-22 10:00', note: '口径不符' }] })
      }
      if (url.endsWith('/api/settle/resubmit')) {
        const row = applyRow()
        return envelope({ ...row, state: '待商务审批', steps: [...row.steps, { node: 'PM 提交', ok: true, who: '管理员', role: '项目负责人', at: '2026-09-22 10:00', note: '修改后重新提交' }] })
      }
      if (url.endsWith('/api/settle/draft-submit')) {
        const row = applyRow()
        return envelope({ ...row, state: '待商务审批' })
      }
      if (url.endsWith('/api/settle/draft-submit-batch')) {
        const body = JSON.parse(String(init?.body)) as { ids: string[] }
        if (body.ids.includes('STL-0002')) {
          return { ok: true, json: async () => ({ code: 'STL-0002', message: '当前状态不允许该操作', data: null }) }
        }
        return envelope({ updated: body.ids.length })
      }
      if (url.endsWith('/api/settle/create')) {
        return envelope({ ...applyRow(), id: 'SA-2609-014' })
      }
      if (url.endsWith('/api/settle/bill-upload')) {
        return envelope(billRow({
          state: '待财务确认', ver: 1,
          stampFiles: [{ id: 'stamp-1', name: '盖章.pdf', size: 1, type: 'application/pdf', at: '2026-09-22 10:00', by: '张云' }],
          invFiles: [{ id: 'inv-1', name: '发票.pdf', size: 1, type: 'application/pdf', at: '2026-09-22 10:00', by: '张云' }],
        }))
      }
      if (url.endsWith('/api/settle/bill-finance-confirm')) {
        const body = JSON.parse(String(init?.body)) as { id: string, pass?: boolean, note?: string }
        if (body.pass === false) return envelope(billRow({ id: body.id, state: '已驳回', rejectNote: body.note || '', ver: 2 }))
        return envelope(billRow({ id: body.id, state: '待付款', mid: 500, end: 500, batchNote: '月中月末各半 · 月中批 2026-08-15 · 月末批 2026-08-31' }))
      }
      if (url.endsWith('/api/settle/bill-paynote')) {
        // L09: 回「写后整行」(契约 §2), 假端点按 body.note 回显
        const body = JSON.parse(String(init?.body)) as { note: string }
        return envelope(billRow({ state: '待付款', payNote: body.note, payNoteLogs: [{ at: '2026-09-22 10:00', who: '管理员', from: '—', to: body.note }] }))
      }
      if (url.endsWith('/api/settle/withdraw')) {
        const row = applyRow()
        return envelope({ ...row, state: '草稿', steps: [...row.steps, { node: 'PM 撤回', ok: true, who: '管理员', role: '项目负责人', at: '2026-09-22 10:00', note: '商务审批前撤回修改' }] })
      }
      if (url.endsWith('/api/settle/bill-generate')) {
        return envelope({ created: [billRow({ id: 'SB-2607-S0005-B', state: '待财务审批', supplement: true })] })
      }
      if (url.endsWith('/api/settle/bill-approve')) {
        const body = JSON.parse(String(init?.body)) as { id: string, pass?: boolean, note?: string }
        if (body.pass === false) return envelope(billRow({ id: body.id, state: '已退回', rejectNote: body.note || '', applies: [] }))
        // 账户发起时已绑 (billRow 缺省快照), 审批不改绑 —— 假后端同服务端新口径
        return envelope(billRow({ id: body.id, state: '待供应商上传确认' }))
      }
      if (url.endsWith('/api/settle/bill-mark-result')) {
        const body = JSON.parse(String(init?.body)) as { id: string }
        return envelope(billRow({ id: body.id, state: '支付失败', costAt: '', costNode: '' }))
      }
      if (url.endsWith('/api/settle/bill-repay')) {
        const body = JSON.parse(String(init?.body)) as { id: string }
        return envelope(billRow({ id: body.id, state: '待付款' }))
      }
      if (url.endsWith('/api/settle/mark-paid')) {
        // 契约 §2: 批量端点 data={updated:n}, 无行回读
        return envelope({ updated: 1 })
      }
      if (url.endsWith('/api/reim/mark-paid')) {
        return envelope({ updated: 1 })
      }
      if (url.endsWith('/api/settle/urge-pm')) {
        // V226 起出参 = 服务端组装的站内信 + 留痕行 (preview=true 时不发不留痕, log 为 null)
        const body = JSON.parse(String(init?.body)) as { preview?: boolean }
        return envelope({ title: URGE_TITLE, body: URGE_BODY, log: body.preview ? null : urgeRow() })
      }
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  /** 换轨要靠「先设 env + 再动态 import」, 模块作用域的预取才会带着假 fetch 跑起来 */
  async function importApiTrack(calls: Array<{ url: string; body?: unknown }>): Promise<{ settles: typeof import('@/data/settles') }> {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'settle')
    vi.stubGlobal('fetch', fakeFetch(calls))
    const settles = await import('@/data/settles')
    await settles.ensureSettlesBoot() // 模块自挂的同一 promise 去重
    return { settles }
  }

  it('三读端点换水 (B6): settleApplies/settleBills/urgeLogs 分别整体替成后端行, 缺省数组键兜底为 []', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    expect(mod.settles.SETTLE_API_ON).toBe(true)
    expect(calls.map((c) => c.url)).toEqual(['/api/settleApplies', '/api/settleBills', '/api/urgeLogs']) // 三端点各 GET 一次
    expect(mod.settles.SETTLE_APPLIES[0]?.supplierName).toBe('成都云标数据服务有限公司') // Q-C 行内显示键随行
    expect(mod.settles.SETTLE_APPLIES).toHaveLength(1)
    expect(mod.settles.SETTLE_APPLIES[0]?.id).toBe('SA-2608-006')
    expect(mod.settles.SETTLE_APPLIES[0]?.steps).toEqual([])
    expect(mod.settles.SETTLE_APPLIES[0]?.lines).toEqual([])
    expect(mod.settles.SETTLE_BILLS[0]?.id).toBe('SB-2608-S001')
    expect(mod.settles.SETTLE_BILLS[0]?.logs).toHaveLength(1)
    expect((mod.settles.SETTLE_BILLS[0] as Record<string, unknown>)?.released).toEqual([]) // 后端没出的新数组键兜底, 不崩 payNodeText
    expect(mod.settles.SETTLE_BILLS[0]?.ver).toBe(1)
    expect(mod.settles.URGE_LOGS).toHaveLength(1)
  })

  it('mySettleApplies 换水: rows/mine/pending/allVisible 映射; rows=null 保持现值不清空', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    await importApiTrack(calls)
    const store = await import('@/data/settleStore') // 与 settles 同一模块实例 (未再 reset)
    const myShell = (data: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    vi.stubGlobal('fetch', vi.fn(async () => myShell({
      rows: [{ ...applyRow(), id: 'SA-2612-901', steps: undefined, lines: undefined }],
      mine: ['SA-2612-901'],
      pending: ['SA-2612-901'],
      allVisible: true,
    })))
    store.resetMySettlesBoot()
    await store.ensureMySettlesBoot()
    expect(store.MY_SETTLE_APPLIES).toHaveLength(1)
    expect(store.MY_SETTLE_APPLIES[0]?.steps).toEqual([]) // normalizeApply 兜底
    expect([...store.MY_SETTLE_MINE]).toEqual(['SA-2612-901'])
    expect([...store.MY_SETTLE_PENDING]).toEqual(['SA-2612-901'])
    expect(store.MY_SETTLE_ALL_VISIBLE.value).toBe(true)

    // rows=null (供应商会话): 行保持现值; mine/pending/allVisible 为 null 同样不动
    vi.stubGlobal('fetch', vi.fn(async () => myShell({ rows: null, mine: null, pending: null, allVisible: false })))
    store.resetMySettlesBoot()
    await store.ensureMySettlesBoot()
    expect(store.MY_SETTLE_APPLIES).toHaveLength(1)
    expect([...store.MY_SETTLE_MINE]).toEqual(['SA-2612-901'])
    expect([...store.MY_SETTLE_PENDING]).toEqual(['SA-2612-901'])
    expect(store.MY_SETTLE_ALL_VISIBLE.value).toBe(false) // allVisible 是布尔不是空值, 随响应更新
  })

  it('W3/W10 商务签桶: biz 单号数组进 MY_SETTLE_BIZ + 行进 biz 缓存; biz=null 保持现值, biz=[] 清空; 缺 biz 键不崩', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    await importApiTrack(calls)
    const store = await import('@/data/settleStore') // 与 settles 同一模块实例 (未再 reset)
    const myShell = (data: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    const rows = [{ ...applyRow(), id: 'SA-2612-931', batch: 'BT-202612-001' }, { ...applyRow(), id: 'SA-2612-932', batch: 'BT-202612-001' }]
    vi.stubGlobal('fetch', vi.fn(async () => myShell({ rows, mine: [], pending: [], biz: ['SA-2612-931', 'SA-2612-932'], allVisible: false })))
    store.resetMySettlesBoot()
    await store.ensureMySettlesBoot('biz')
    expect(store.MY_SETTLE_TAB_ROWS.biz.map((a) => a.id)).toEqual(['SA-2612-931', 'SA-2612-932'])
    expect([...store.MY_SETTLE_BIZ]).toEqual(['SA-2612-931', 'SA-2612-932'])

    // biz=null (供应商会话): 单号桶与行缓存保持现值
    vi.stubGlobal('fetch', vi.fn(async () => myShell({ rows: null, mine: null, pending: null, biz: null, allVisible: false })))
    store.resetMySettlesBoot()
    await store.ensureMySettlesBoot('biz')
    expect([...store.MY_SETTLE_BIZ]).toEqual(['SA-2612-931', 'SA-2612-932'])
    expect(store.MY_SETTLE_TAB_ROWS.biz).toHaveLength(2)

    // biz=[]: 真空态照常清空 (与 mine/pending 同口径)
    vi.stubGlobal('fetch', vi.fn(async () => myShell({ rows: [], mine: [], pending: [], biz: [], allVisible: false })))
    store.resetMySettlesBoot()
    await store.ensureMySettlesBoot('biz')
    expect([...store.MY_SETTLE_BIZ]).toEqual([])

    // 旧后端响应缺 biz 键: 不崩, mine/pending 换水照常, biz 桶保持现值
    store.MY_SETTLE_BIZ.add('SA-2612-931')
    vi.stubGlobal('fetch', vi.fn(async () => myShell({ rows: [applyRow()], mine: ['SA-2608-006'], pending: [], allVisible: false })))
    store.resetMySettlesBoot()
    await store.ensureMySettlesBoot('mine')
    expect(store.MY_SETTLE_APPLIES.map((a) => a.id)).toEqual(['SA-2608-006'])
    expect([...store.MY_SETTLE_MINE]).toEqual(['SA-2608-006'])
    expect([...store.MY_SETTLE_BIZ]).toEqual(['SA-2612-931'])
  })

  it('审批动作: 请求体形状 (默认 who 不携带 / 显式 who 携带) + 响应行 splice 重注', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    await mod.settles.passApply(mod.settles.SETTLE_APPLIES[0]!)
    expect(calls.filter((c) => c.url === '/api/settle/pass').at(-1)).toEqual({ url: '/api/settle/pass', body: { id: 'SA-2608-006' } }) // 主站默认会话人, who 不送
    expect(mod.settles.SETTLE_APPLIES[0]?.state).toBe('待供应商确认') // 写后重拉 + 回灌锚行
    // 写后重拉: settleApplies 与 mySettleApplies 都在写后真发了一次
    expect(calls.some((c) => c.url === '/api/settleApplies')).toBe(true)
    expect(calls.some((c) => c.url.startsWith('/api/mySettleApplies'))).toBe(true)

    await mod.settles.passApply(mod.settles.SETTLE_APPLIES[0]!, '张云')
    expect(calls.filter((c) => c.url === '/api/settle/pass').at(-1)?.body).toEqual({ id: 'SA-2608-006', who: '张云' }) // 门户供应商动作显式 who (A4 业务字段)

    await mod.settles.rejectApply(mod.settles.SETTLE_APPLIES[0]!, '口径不符')
    expect(calls.filter((c) => c.url === '/api/settle/reject').at(-1)).toEqual({ url: '/api/settle/reject', body: { id: 'SA-2608-006', note: '口径不符' } })
    expect(mod.settles.SETTLE_APPLIES[0]?.ver).toBe(2)

    await mod.settles.resubmitApply(mod.settles.SETTLE_APPLIES[0]!)
    expect(calls.filter((c) => c.url === '/api/settle/resubmit').at(-1)).toEqual({ url: '/api/settle/resubmit', body: { id: 'SA-2608-006' } })

    await mod.settles.submitDraft(mod.settles.SETTLE_APPLIES[0]!)
    expect(calls.filter((c) => c.url === '/api/settle/draft-submit').at(-1)).toEqual({ url: '/api/settle/draft-submit', body: { id: 'SA-2608-006' } })

    const batchRow = mod.settles.SETTLE_APPLIES[0]!
    batchRow.state = '草稿'
    batchRow.steps = []
    batchRow.batch = 'BT-T1'
    await mod.settles.submitDraftBatch([batchRow])
    expect(calls.filter((c) => c.url === '/api/settle/draft-submit-batch').at(-1)).toEqual({ url: '/api/settle/draft-submit-batch', body: { ids: ['SA-2608-006'] } })
    expect(batchRow.state).toBe('待商务审批')
    expect(batchRow.steps[0]?.node).toBe('PM 提交')
  })

  it('pass STL-0002 上抛不重注, 本地行保持原状', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    const row = { ...mod.settles.SETTLE_APPLIES[0]!, id: 'STL-0002', state: '已结算' }
    await expect(mod.settles.passApply(row)).rejects.toThrow('当前状态不允许该操作')
    expect(row.state).toBe('已结算') // 失败不动本地行
  })

  it('createApply: /settle/create 请求体形状 + data=新申请行 unshift 到头部', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    const r = await mod.settles.createApply({
      proj: 'PMU446KKY', sup: 'S001', month: '2026-09', payMonth: '2026-09',
      payer: '', way: '月中（15日）全付', note: '', lines: [], asDraft: true,
    })
    expect(calls.at(-1)?.url).toBe('/api/settle/create')
    expect(calls.at(-1)?.body).toMatchObject({ proj: 'PMU446KKY', sup: 'S001', month: '2026-09', asDraft: true })
    expect(r.id).toBe('SA-2609-014')
    expect(mod.settles.SETTLE_APPLIES[0]?.id).toBe('SA-2609-014') // 新申请行 unshift
  })

  it('L12 补单链六端点: generate/approve/confirm驳回/markFailed/repay/withdraw 的请求体形状与响应行重注', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    // generateBillsFor: 请求体 {sup, acct} (账户发起必选; 协议号/签署日期服务端读供应商档案当前值); created 逐行 normalize 后未命中 push
    const gen = await mod.settles.generateBillsFor('S001', { acct: '4402****9981' })
    expect(calls.at(-1)).toEqual({ url: '/api/settle/bill-generate', body: { sup: 'S001', acct: '4402****9981' } })
    expect(gen.created).toHaveLength(1)
    expect(gen.created[0]?.id).toBe('SB-2607-S0005-B')
    expect(gen.created[0]?.state).toBe('待财务审批')
    expect(mod.settles.SETTLE_BILLS.some((x) => x.id === 'SB-2607-S0005-B')).toBe(true)

    // applyBillRow 是 splice 重注 —— 重注后旧行引用失效, 断言一律按 id 重取 (L09 同款教训)
    const b = (): SettleBill => mod.settles.SETTLE_BILLS.find((x) => x.id === 'SB-2607-S0005-B')!
    // approveBill: 请求体 {id, pass, note?} 空值不携带, 不再带账户 (发起时已绑, 审批只读); 响应行重注
    await mod.settles.approveBill(gen.created[0]!, true)
    expect(calls.at(-1)).toEqual({ url: '/api/settle/bill-approve', body: { id: 'SB-2607-S0005-B', pass: true } })
    expect(b().state).toBe('待供应商上传确认')
    expect(b().acct).toBe('4402****9981') // 生成时绑定的账户原样保留

    // billFinanceConfirm 驳回腿: pass/note 都上行 (旧版只有「通过」语义, L12/F78③ 扩)
    await mod.settles.billFinanceConfirm(b(), false, '发票抬头不对')
    expect(calls.at(-1)).toEqual({ url: '/api/settle/bill-finance-confirm', body: { id: 'SB-2607-S0005-B', pass: false, note: '发票抬头不对' } })
    expect(b().state).toBe('已驳回')

    // markBillFailed / repayBill: 单行端点, 状态闸在服务端 (前端不再预判静默)
    await mod.settles.markBillFailed(b(), '账户冻结')
    expect(calls.at(-1)).toEqual({ url: '/api/settle/bill-mark-result', body: { id: 'SB-2607-S0005-B', ok: false, note: '账户冻结' } })
    expect(b().state).toBe('支付失败')
    expect(b().costAt).toBe('') // 失败不落成本快照

    await mod.settles.repayBill(b(), '换卡重发')
    expect(calls.at(-1)).toEqual({ url: '/api/settle/bill-repay', body: { id: 'SB-2607-S0005-B', note: '换卡重发' } })
    expect(b().state).toBe('待付款')

    // withdrawApply (F77): 整行回读重注 (splice), 断言按 id 重取
    const a = mod.settles.SETTLE_APPLIES[0]!
    await mod.settles.withdrawApply(a)
    expect(calls.filter((c) => c.url === '/api/settle/withdraw').at(-1)).toEqual({ url: '/api/settle/withdraw', body: { id: 'SA-2608-006' } })
    const a2 = mod.settles.SETTLE_APPLIES.find((x) => x.id === 'SA-2608-006')!
    expect(a2.state).toBe('草稿')
    expect(a2.steps.at(-1)).toMatchObject({ node: 'PM 撤回' })
  })

  it('billUpload / billFinanceConfirm: 请求体形状 (files 必带/who 缺省不携带) + 响应行重注', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    const uploadFiles = { stamps: [{ name: '真章.pdf', size: 9, type: 'application/pdf', path: 'settle/s.pdf' }], invs: [{ name: '真票.pdf', size: 9, type: 'application/pdf', path: 'settle/i.pdf' }] }
    await mod.settles.billUpload(mod.settles.SETTLE_BILLS[0]!, uploadFiles)
    expect(calls.at(-1)).toEqual({ url: '/api/settle/bill-upload', body: { id: 'SB-2608-S001', files: uploadFiles } })
    expect(mod.settles.SETTLE_BILLS[0]?.state).toBe('待财务确认')
    expect(mod.settles.SETTLE_BILLS[0]?.stampFiles).toHaveLength(1)

    await mod.settles.billUpload(mod.settles.SETTLE_BILLS[0]!, { stamps: [{ name: '真章.pdf', size: 9, type: 'application/pdf' }], invs: [{ name: '真票.pdf', size: 9, type: 'application/pdf' }] }, '张云')
    expect(calls.at(-1)?.body).toMatchObject({ id: 'SB-2608-S001', who: '张云' }) // 门户真实文件 + who

    await mod.settles.billFinanceConfirm(mod.settles.SETTLE_BILLS[0]!)
    expect(calls.at(-1)).toEqual({ url: '/api/settle/bill-finance-confirm', body: { id: 'SB-2608-S001', pass: true } }) // L12: pass 显式上行
    expect(mod.settles.SETTLE_BILLS[0]?.state).toBe('待付款')
    expect(mod.settles.SETTLE_BILLS[0]?.mid).toBe(500)
  })

  it('setBillPayNote (L09 接真): PATCH /settle/bill-paynote 请求体 {id,note} + 回读行重注; 同值短路零请求', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    const b = mod.settles.SETTLE_BILLS[0]!
    b.payNote = ''
    b.payNoteLogs = []

    await mod.settles.setBillPayNote(b, '月中批 8-15 网银')
    expect(calls).toHaveLength(1)
    expect(calls[0]).toEqual({ url: '/api/settle/bill-paynote', body: { id: 'SB-2608-S001', note: '月中批 8-15 网银' } })
    expect(vi.mocked(fetch).mock.calls.at(-1)?.[1]?.method).toBe('PATCH') // 全仓首枚 PATCH 形态
    const row = mod.settles.SETTLE_BILLS[0]! // 回读行整行 splice 重注 (引用已换新, 须重取下标)
    expect(row.payNote).toBe('月中批 8-15 网银')
    expect(row.payNoteLogs).toEqual([{ at: '2026-09-22 10:00', who: '管理员', from: '—', to: '月中批 8-15 网银' }])

    calls.length = 0
    await mod.settles.setBillPayNote(row, '月中批 8-15 网银') // 「—」→ 同值 = 无变化不发请求 (mock payNotePatch 回 null 同判据)
    expect(calls).toEqual([])
  })

  it('markPaid 双端点分派: 结算单 id 走 /settle/mark-paid、报销 id 走 /api/reim/mark-paid, 响应 {updated:n} 各自本地置态', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    const { REIMBURSEMENTS: reims } = await import('@/data/reimbursements') // reim 域未开开关, 保持 mock 种子
    reims.find((x) => x.id === 'BXMU9NHRQN')!.state = '待付款'
    mod.settles.SETTLE_BILLS[0]!.state = '待付款'

    await mod.settles.markPaid(['SB-2608-S001', 'BXMU9NHRQN'], '9 月网银批次')
    const urls = calls.map((c) => c.url)
    expect(urls).toContain('/api/settle/mark-paid')
    expect(urls).toContain('/api/reim/mark-paid')
    expect(calls.find((c) => c.url.endsWith('/settle/mark-paid'))?.body).toEqual({ ids: ['SB-2608-S001'], note: '9 月网银批次' })
    expect(calls.find((c) => c.url.endsWith('/reim/mark-paid'))?.body).toEqual({ ids: ['BXMU9NHRQN'], note: '9 月网银批次' })
    // 两响应都是 {updated:n} → 按 ids 逐个本地置态 (留痕照 mock), 由下次换水收敛
    expect(mod.settles.SETTLE_BILLS[0]?.state).toBe('支付成功')
    expect(mod.settles.SETTLE_BILLS[0]?.costNode).toBe('E2-4')
    expect(reims.find((x) => x.id === 'BXMU9NHRQN')?.state).toBe('已付款')
  })

  it('markPaid note 空 / 纯报销 ids: 请求体不带 note, 只调 reim 端点', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    await mod.settles.markPaid(['BXMU9NHRQN'], '')
    expect(calls.map((c) => c.url)).toEqual(['/api/reim/mark-paid']) // 不打 settle 端点
    expect(calls[0]?.body).toEqual({ ids: ['BXMU9NHRQN'] })
  })

  it('markPaid 域路由收紧 (OPT-20): 已付款结算单 id 不再外发, 只发待付款报销端点', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    mod.settles.SETTLE_BILLS[0]!.state = '支付成功' // 已过的状态, 旧补集判据会把它喂给 settle 端点(updated:0)
    const { REIMBURSEMENTS: reims } = await import('@/data/reimbursements')
    reims.find((x) => x.id === 'BXMU9NHRQN')!.state = '待付款'

    await mod.settles.markPaid(['SB-2608-S001', 'BXMU9NHRQN'], '9 月网银批次')
    expect(calls.map((c) => c.url)).toEqual(['/api/reim/mark-paid']) // 结算 id 不发任何请求
    expect(calls[0]?.body).toEqual({ ids: ['BXMU9NHRQN'], note: '9 月网银批次' })
    expect(mod.settles.SETTLE_BILLS[0]?.state).toBe('支付成功') // 已付款行不被重复置态
  })

  it('markPaid 域路由收紧 (OPT-20): 两域都不认的 id 不发请求, 待付款报销 id 正常分派', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    await mod.settles.markPaid(['SB-9999-UNKNOWN'], 'x')
    expect(calls).toEqual([]) // 旧判据会把不认识 id 全喂给 /api/reim/mark-paid (落错支出域风险)

    await mod.settles.markPaid(['SB-9999-UNKNOWN', 'BXMU9NHRQN'], 'x')
    expect(calls.map((c) => c.url)).toEqual(['/api/reim/mark-paid'])
    expect(calls[0]?.body).toEqual({ ids: ['BXMU9NHRQN'], note: 'x' }) // 只带待付款报销, 脏 id 剔除
  })

  it('urgePreview / urgePm: 预览 = 服务端组装原文 (preview=true, 不留痕); 实发带回看过的预览逐字对账 + 新催促行 push', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    const row = { pm: '管理员', undone: [], total: 1, heldSups: [] }
    const preview = await mod.settles.urgePreview(row, '2026-09', '  请尽快完成本月结算申请  ')
    expect(calls.at(-1)).toEqual({
      url: '/api/settle/urge-pm',
      body: { pm: '管理员', month: '2026-09', channels: ['站内消息'], note: '请尽快完成本月结算申请', preview: true },
    })
    expect(preview).toEqual({ note: '请尽快完成本月结算申请', title: URGE_TITLE, body: URGE_BODY })
    expect(mod.settles.URGE_LOGS).toHaveLength(1) // 预览不留痕

    await mod.settles.urgePm(row, '2026-09', '请尽快完成本月结算申请', preview)
    expect(calls.at(-1)).toEqual({
      url: '/api/settle/urge-pm',
      body: { pm: '管理员', month: '2026-09', channels: ['站内消息'], note: '请尽快完成本月结算申请', expectTitle: URGE_TITLE, expectBody: URGE_BODY },
    })
    expect(mod.settles.URGE_LOGS).toHaveLength(2)
    expect(mod.settles.URGE_LOGS.at(-1)?.month).toBe('2026-09')
  })

  it('预取失败后挂域级错误+数组保持空, 重试落位 (L23)', async () => {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'settle')
    vi.stubGlobal('fetch', vi.fn(async () => {
      throw new Error('network down')
    }))
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    const mod = await import('@/data/settles')
    await mod.ensureSettlesBoot() // 失败不回落种子, 域级错误挂 BOOT_ERRORS (L23 显式警示)
    expect(warn).toHaveBeenCalled()
    const { BOOT_ERRORS } = await import('@/data/helpers') // 同一模块实例 (resetModules 后)
    expect(BOOT_ERRORS['settles']).toContain('连不上服务器') // http 层折的人话, 域级错误挂出 (DataLoadBanner 消费)
    expect(mod.SETTLE_APPLIES).toHaveLength(0) // 真轨初始空, 失败不回落种子 (L23)
    expect(mod.SETTLE_BILLS).toHaveLength(0)

    // 换上可用的 fetch 再兜一次 → 三键换水成功
    const calls: Array<{ url: string }> = []
    vi.stubGlobal('fetch', fakeFetch(calls as Array<{ url: string; body?: unknown }>))
    await mod.ensureSettlesBoot()
    expect(mod.SETTLE_APPLIES).toHaveLength(1)
    expect(BOOT_ERRORS['settles']).toBeUndefined() // 落位清错误 (警示条消失)
    warn.mockRestore()
  })
})

describe('settle 行级口径 (F07 / F86): 发起弹窗默认量 = 结算周期当月日报 − 同月已结算/在途已占', () => {
  it('monthDailyQty 只聚合当月×该供应商×type+unit; occupiedQty 不含草稿/已回退; 默认量不为负', () => {
    const p = PROJECTS.find((x) => x.id === 'PMU446KKY')!
    const keepD = snap(p.daily ?? [])
    const keepA = snap(SETTLE_APPLIES)
    p.daily = [
      { date: '2026-09-05', sup: 'S-0001', by: 'x', quality: 98, items: [{ type: '短视频分类', unit: '条', qty: 100 }], heads: {} },
      { date: '2026-09-08', sup: 'S-0001', by: 'x', quality: '', items: [{ type: '短视频分类', unit: '条', qty: 20 }, { type: '语音转写', unit: '条', qty: 5 }], heads: {} },
      { date: '2026-08-30', sup: 'S-0001', by: 'x', quality: '', items: [{ type: '短视频分类', unit: '条', qty: 999 }], heads: {} }, // 跨月不计
      { date: '2026-09-09', sup: 'S001', by: 'x', quality: '', items: [{ type: '短视频分类', unit: '条', qty: 999 }], heads: {} }, // 跨供应商不计
    ]
    expect(monthDailyQty('PMU446KKY', 'S-0001', '2026-09', '短视频分类', '条')).toBe(120)
    expect(monthDailyQty('PMU446KKY', 'S-0001', '2026-09', '语音转写', '条')).toBe(5)

    const base = { at: '', pm: '', payMonth: '2026-09', payer: '镇江嘉创', way: '月中月末各半', ver: 1, note: '', steps: [] }
    const line = (qty: number): SettleLine[] => [{ type: '短视频分类', unit: '条', stage: '标注', qty, price: 5, amount: '' as const, bonus: 0, note: '' }]
    SETTLE_APPLIES.unshift(
      { ...base, id: 'SA-2609-901', sup: 'S-0001', proj: 'PMU446KKY', month: '2026-09', state: '已结算', lines: line(30) },
      { ...base, id: 'SA-2609-902', sup: 'S-0001', proj: 'PMU446KKY', month: '2026-09', state: '待商务审批', lines: line(50) },
      { ...base, id: 'SA-2609-903', sup: 'S-0001', proj: 'PMU446KKY', month: '2026-09', state: '草稿', lines: line(999) },
      { ...base, id: 'SA-2609-904', sup: 'S-0001', proj: 'PMU446KKY', month: '2026-09', state: '已回退', lines: line(999) },
    )
    // 已占量按组合行 id 扣：该项目的条目行是 legacy 投影行（无 comboId）、夹具行也没回填 → 两边回退 type|unit
    expect(occupiedQty('PMU446KKY', 'S-0001', '2026-09', { type: '短视频分类', unit: '条' })).toBe(80) // 草稿/已回退不占
    // 默认量走 settleCombos 那一份（F86 起它是弹窗行量的唯一出口，不再另留一枚 defaultSettleQty 的第二套口径）
    const combo = (type: string, month: string): SettleCombo | undefined => settleCombos('PMU446KKY', 'S-0001', month).find((x) => x.type === type)
    expect(combo('短视频分类', '2026-09')?.monthDone).toBe(40)
    expect(combo('短视频分类', '2026-10')?.monthDone).toBe(0) // 无日报回 0 不为负
    restore(p.daily!, keepD)
    restore(SETTLE_APPLIES, keepA)
  })
})

// —— F77 seed 换水: 演示档停在新链上, 且留痕数与「已过节点数」对齐 ——
// applyFlow / SettleDetailModal 的时间线全靠这两条: 链序改了而 seed 没跟上, 抽屉里就会
// 「已结完的单画成卡在中间」; 留痕数对不上, 按顺序兜底的那一格会指错人。
describe('settle seed 与新链自洽 (F77)', () => {
  const STEP_NODES = new Set(['PM 提交', 'PM 撤回', '商务审批', '财务审批', '供应商确认', '总经办审批', '财务驳回'])

  it('状态只取新链七态; 「待财务审批 / 待总经办审批 / 已回退」各有实例', () => {
    const states = new Set(SETTLE_APPLIES.map((a) => a.state))
    for (const s of states) {
      expect(['草稿', '待商务审批', '待财务审批', '待供应商确认', '待总经办审批', '已结算', '已回退']).toContain(s)
    }
    for (const s of ['待财务审批', '待总经办审批', '已回退']) expect(states.has(s)).toBe(true)
    expect(SETTLE_APPLIES.some((a) => a.steps.some((x) => /总经理/.test(x.node)))).toBe(false)
  })

  it('留痕节点名都在链上; 已过节点数 = 该态在链上的序号', () => {
    for (const a of SETTLE_APPLIES) {
      for (const s of a.steps) expect(STEP_NODES.has(s.node)).toBe(true)
      if (a.state === '已回退') continue
      expect(`${a.id}/${a.state}/${a.steps.filter((s) => s.ok).length}`).toBe(`${a.id}/${a.state}/${applyNodeIdx(a)}`)
    }
  })
})

describe('F136 批量标记前置与状态组映射 (SRC finance.js payTodoBlock/payGroupOf)', () => {
  const row = (over: Partial<Parameters<typeof payTodoBlock>[0]>): Parameters<typeof payTodoBlock>[0] => ({
    kind: '结算付款', id: 'SB-2609-S001', payee: 'x', summary: 'x', payNote: '', amount: 1000,
    state: '待付款', canMark: true, mid: 0, end: 0, stampCount: 1, invCount: 1, supplement: false,
    ...over,
  })

  it('结算支: 材料齐套可标 (待付款/支付中); 缺盖章或发票=材料未齐套; 其余报状态', () => {
    expect(payTodoBlock(row({}))).toBe('')
    expect(payTodoBlock(row({ state: '支付中' }))).toBe('')
    expect(payTodoBlock(row({ stampCount: 0 }))).toBe('盖章件或发票缺失，材料未齐套')
    expect(payTodoBlock(row({ invCount: 0 }))).toBe('盖章件或发票缺失，材料未齐套')
    expect(payTodoBlock(row({ state: '支付成功' }))).toBe('不是「待付款 / 支付中」状态')
    expect(payTodoBlock(row({ state: '支付失败' }))).toBe('不是「待付款 / 支付中」状态')
  })
  it('报销支: 待付款可标, 其余报状态', () => {
    expect(payTodoBlock(row({ kind: '报销付款', state: '待付款' }))).toBe('')
    expect(payTodoBlock(row({ kind: '报销付款', state: '已付款' }))).toBe('不是「待付款」状态')
  })
  it('工资支: 照 SRC 判「待打款」', () => {
    expect(payTodoBlock(row({ kind: '工资付款', state: '待打款' }))).toBe('')
    expect(payTodoBlock(row({ kind: '工资付款', state: '待付款' }))).toBe('不是「待打款」状态')
  })
  it('状态组映射: 待打款归待付款组 / 打款成功归已付款组 / 支付失败不入任何组', () => {
    expect(payGroupOf('待付款')).toBe('待付款')
    expect(payGroupOf('支付中')).toBe('待付款')
    expect(payGroupOf('待打款')).toBe('待付款')
    expect(payGroupOf('支付成功')).toBe('已付款')
    expect(payGroupOf('已付款')).toBe('已付款')
    expect(payGroupOf('打款成功')).toBe('已付款')
    expect(payGroupOf('支付失败')).toBe('')
  })
})

describe('F138 排期表与工具栏 (SRC Ap.vue:341,415,464-467,487-488 + finance.js:70-71)', () => {
  it('付款方式取 applies[0].way, 无申请回落拆批(半半/次月月中/次月月末); 已退回单不上表', () => {
    const rows = apScheduleRows()
    expect(rows.find((r) => r.id === 'SB-2608-S001')!.payWay).toBe('月末全付')
    expect(rows.find((r) => r.id === 'SB-2608-S004')!.payWay).toBe('月中（15日）全付')
    expect(rows.find((r) => r.id === 'SB-2607-S002')).toBeUndefined()
    expect(rows.find((r) => r.id === 'SB-2606-S002')!.payWay).toBe('次月月中')
    const half = { ...SETTLE_BILLS[0]!, id: 'SB-CAL-HALF', applies: [], state: '待付款', mid: 500, end: 500 } as SettleBill
    SETTLE_BILLS.push(half)
    try {
      expect(apScheduleRows().find((r) => r.id === 'SB-CAL-HALF')!.payWay).toBe('月中一半 / 月末一半')
    } finally {
      SETTLE_BILLS.pop()
    }
  })
  it('项目名称列取项目名(SRC `.name || a.proj`)、连接符「，」; 种子存量行无「、」', () => {
    expect(apScheduleRows().every((r) => !r.projs.includes('、'))).toBe(true)
    const probe = { ...SETTLE_BILLS[0]!, id: 'SB-F138-TEST', applies: ['SA-2607-001', 'SA-2607-003'], mid: 1, end: 1 } as SettleBill
    SETTLE_BILLS.push(probe)
    const row = apScheduleRows().find((r) => r.id === 'SB-F138-TEST')!
    expect(row.projs).toContain('，')
    expect(row.projs.split('，')).toHaveLength(2)
    SETTLE_BILLS.pop()
    expect(apScheduleRows().some((r) => r.id === 'SB-F138-TEST')).toBe(false)
  })
  it('月份表空态渲染条件: 无付款记录时 fundByMonth 为空(视图补「还没有付款记录」空态行)', () => {
    expect(fundByMonth([])).toEqual([])
  })
  it('已退回结算单不上应付排期表（作废单只留单据列表与审计）', () => {
    const returned = { ...SETTLE_BILLS[0]!, id: 'SB-CAL-RET', state: '已退回', applies: [] } as SettleBill
    SETTLE_BILLS.push(returned)
    try {
      expect(apScheduleRows().some((r) => r.id === 'SB-CAL-RET')).toBe(false)
    } finally {
      SETTLE_BILLS.pop()
    }
  })
})

describe('F137 详情抽屉字段补齐 (SRC Ap.vue:245-247/590-601/634-635/249)', () => {
  const row = (over: Partial<Parameters<typeof reimDetailKv>[0]>): Parameters<typeof reimDetailKv>[0] => ({
    kind: '报销付款', id: 'x', payee: 'x', summary: 'x', payNote: '办公费 RE-0001', amount: 1000,
    state: '待付款', canMark: true, mid: 0, end: 0, stampCount: 0, invCount: 0, supplement: false,
    ...over,
  })

  it('reimDetailKv 8 项: 事由/费用类型/项目/用途/打款时间从报销原档补齐', () => {
    const r = REIMBURSEMENTS.find((x) => x.proj && x.node) ?? REIMBURSEMENTS[0]
    const kv = reimDetailKv(row({ id: r.id, amount: r.amount, state: r.state }))
    expect(kv.map((x) => x[0])).toEqual(['状态', '金额', '报销事由', '费用类型', '关联项目', '用途（细目）', '网银打款备注', '打款状态'])
    expect(kv[2][1]).toBe(r.reason || '—')
    if (r.proj) expect(kv[4][1]).not.toBe('非项目费用')
    else expect(kv[4][1]).toBe('非项目费用')
    if (r.node) expect(kv[5][1]).not.toBe('未定档')
    else expect(kv[5][1]).toBe('未定档')
  })
  it('reimDetailKv: 行上查不到原档或未定档时显 — / 非项目费用，不猜', () => {
    const kv = reimDetailKv(row({ id: '不存在' }))
    expect(kv[2][1]).toBe('—')
    expect(kv[4][1]).toBe('非项目费用')
    expect(kv[5][1]).toBe('未定档')
    expect(kv[6][1]).toBe('办公费 RE-0001')
    expect(kv[7][1]).toBe('待打款')
  })
  it('工资行形态: 人数/付款主体/批次说明/留痕不恒空, logs 时间正序', () => {
    for (const p of payrollFixture()) {
      expect(p.nameCount).toBeGreaterThan(0)
      expect(p.payer).toBe('镇江嘉创')
      expect(p.logs.length).toBeGreaterThanOrEqual(1)
      expect(p.logs[0].what).toContain('生成代付记录')
      if (p.logs.length > 1) expect(p.logs[0].at < p.logs[1].at).toBe(true) // 原序=时间正序(SRC :249 不 reverse)
      // 已付档留痕两步: 生成 → 财务确认打款成功; 待打款档只有生成一条(还没打款, F135 语义)
      if (p.state === '打款成功') {
        expect(p.logs.length).toBeGreaterThanOrEqual(2)
        expect(p.logs[1].what).toContain('财务确认打款成功')
      } else {
        expect(p.logs.length).toBe(1)
      }
    }
    expect(payrollFixture().some((p) => p.batchNote === '')).toBe(true) // 批次说明空档显「—」的形态在
  })
  it('PAYROLL_PAYMENTS 出厂恒空: 无后端工资表, 演示档不得烘进 bundle (生产 AP 页假工资行 2026-10-21 清理)', () => {
    expect(PAYROLL_PAYMENTS).toHaveLength(0)
  })
})
