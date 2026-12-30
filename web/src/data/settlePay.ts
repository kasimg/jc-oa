// 结算域·付款待办与资金聚合数据层 (刀D2 自 data/settles.ts 拆出, 纯搬移零行为变化)
// 覆盖: 付款方词表 (payerShorts/payerFull/payerProfile, 单源 = 字典 payer 行) + 工资代付 (PayrollPay 恒空台账, S 线缺口) +
//   AP 付款待办三类合一 (PAY_KINDS 键控词表 + 行形状 + 标记前置判定 + 组映射) + 报销详情键值 +
//   应付排期 + 每月资金计划 (按类型/月份/打款公司三维聚合) + 进项发票合成 + 项目已付(现金) +
//   AP「标记支付成功」三域分派 (结算/报销端点 + 工资本地置态 + 打款通知投递)。
// 台账 SETTLE_APPLIES/SETTLE_BILLS 与接线件 (unwrap/bodyOf/applyBillPatch/supName/projName) 住
// settleStore 单向消费; 报销/发票/工资支付态词吃各域与 biz 单源 (比较一律引键)。
import { post } from '@/api/http'
import type { Envelope } from '@/data/helpers'
import {
  BILL_OFF,
  BILL_PAY_FROM,
  BILL_REVERSE_FROM,
  PAY_GROUPS,
  PAYROLL_STATES,
  applyTotal,
  billPaid,
  billPaySplit,
  billUnpaid,
  canReversePayment,
  checkBillReverse,
  isDiffAccountHolder,
  payRegisterPatch,
  reverseBillPayPatch,
} from '@/biz/settle';
import type { BillState } from '@/biz/settle';
import { BILL_KEYS } from '@/biz/state-texts.gen';
import { REIM_FEE_TYPES } from '@/biz/state-texts.gen';
import { REIM_STATES } from '@/biz/state-texts.gen';
import { money, nowStr, sessionName, sessionUser } from '@/utils/format'
import { cents, centsAdd, centsSub, centsSum } from '@/biz/money'
import { INVOICES } from './invoices'
import { EXP_TREE, expPathText, hookNode } from './exptree'
import { expNodeName, REIMBURSEMENTS, type Reimbursement } from './reimbursements'
import { accountOf } from './suppliers'
import { PAY_COMPANIES, msgTplOf, renderTpl } from './system'
import { SETTLE_API_ON, SETTLE_APPLIES, SETTLE_BILLS, applyBillPatch, applyBillRow, bodyOf, normalizeBill, projName, sessionAcct, supName, unwrap } from './settleStore'
import type { BillPayment, SettleBill } from './settles'

// —— 付款方词表 (打款主体; 甲方落款信息: 结算单详情弹窗甲乙方块用) ——
// 单源 = 字典 payer 行 (系统管理 → 字典管理 → 「打款公司」卡 / GET /DICT 的 payerInfo, 见 data/system 的
// PAY_COMPANIES): 本域不再自带名单 —— 字典加一家, 结算申请下拉/月报筛选/单据甲方信息一起有。
// 短名口径 = 字典 dict_label; 全称/地址/电话 = 字典 ext_json (full/addr/tel)。

/** 打款公司短名词表 (字典顺序, 空字典 = 空数组, 不回落任何演示值) */
export function payerShorts(): string[] {
  return PAY_COMPANIES.map((c) => c.short)
}

/** 短名 → 工商全称 (字典无此行时回落短名本身) */
export function payerFull(short: string): string {
  return PAY_COMPANIES.find((c) => c.short === short)?.full || short
}

/** 短名 → 甲方落款地址/电话 (字典无此行 → undefined, 调用方不显示那行小字) */
export function payerProfile(short: string): { addr: string, phone: string } | undefined {
  const c = PAY_COMPANIES.find((p) => p.short === short)
  return c ? { addr: c.addr, phone: c.tel } : undefined
}


/** 结算行本地置「付清」(mock 轨与 API 轨共用: /mark-paid 批量响应无行回读, 按语义本地置态、由换水收敛)。
 *  V319: 批量 = 登记一笔「日期=今天、金额=全部待付」, 与分次登记同一 payRegisterPatch 单点 */
function markBillPaidLocal(b: SettleBill, note: string): void {
  const by = sessionName()
  const at = nowStr()
  const unpaid = billUnpaid(b)
  applyBillPatch(b, payRegisterPatch(b, { by, byAcct: sessionUser(), at, date: at.slice(0, 10), amount: unpaid, note }))
  // 0924-01：付款进度不写回申请（原先在这里给每张挂单申请 push 一条「付款」留痕）。
  // 申请链上没有付款节点了 —— 两处各存一份就会出现「申请说已付款、结算单说付款失败」，
  // 明细里要看的那一格由 payNodeText 从结算单现算（src/biz/settle.ts）。
}

/** 报销行本地置「已付款」(mock 轨与 API 轨共用, 留痕文案与 D-reim 契约逐字) */
function markReimPaidLocal(r: Reimbursement): void {
  r.state = '已付款'
  r.payAt = nowStr()
  r.logs.push({ at: r.payAt, who: sessionName(), what: '支付成功，打款完成 · 计入项目支出' })
}

/**
 * 工资行本地置「打款成功」(双轨本地 mutate: 后端无工资域表, 缺口登记 S 线)。
 * 照 SRC finance.js markPaidPatch 工资支: 打款成功 + paidAt + 成本挂点快照(costNode/costAt);
 * 留痕写**分类名**不写节点号 —— 「计入 E1-1」对财务什么都不说明 (SRC Ap.vue pathOf 同义)。
 */
function markPayrollPaidLocal(p: PayrollPay, note: string): void {
  const by = sessionName()
  const at = nowStr()
  p.state = '打款成功'
  p.paidAt = at
  const node = p.costNode || hookNode('salary')
  p.costNode = node
  p.costAt = at.slice(0, 10)
  p.logs.unshift({
    at,
    who: by,
    what: `确认打款成功（统一付款待办），计入成本分类「${expPathText(EXP_TREE, node) || node}」${note ? `；备注：${note}` : ''}`,
  })
}

/**
 * 打款通知 (F135 连带, SRC biz/notify.js paidNotices): 结算→该供应商门户账号、报销→报销人、
 * 工资→不发 (SRC 逐字: 金额是全员合计, 发给个人会让人以为那是自己那一笔)。
 * 收件人判定: 报销支本仓人事域裁剪无员工通讯录、解析不到恒不发 (SRC「查无此人→不出」同款守卫, S 线缺口);
 * 供应商账号照 accountOf mock 规则现算。文案走消息模板「结算单付款成功」(BR-MSG-13 必须带金额)。
 * 投递照 flows.deliverUrgeMsgs 同款: 惰性 import 避开 messages↔settles 环、失败不挡标记;
 * 只在 mock 轨落 —— 站内消息服务端只有公告广播端点, 定向投递缺口登记 S 线。
 */
function deliverPaidMsgs(ids: string[]): void {
  void import('@/data/messages')
    .then(({ MSGS }) => {
      for (const id of ids) {
        const b = SETTLE_BILLS.find((x) => x.id === id)
        if (b) {
          const to = accountOf(b.sup)
          if (!to) continue
          const tpl = msgTplOf('pay.success')
          const vars = {
            结算单号: id,
            供应商: supName(b.sup),
            打款公司: b.payer || '—',
            付款月份: b.payMonth || '—',
            金额: money(b.amount),
            收款账户: `${b.bank || '—'} · ${b.acct || '—'}`,
          }
          MSGS.push({
            id: Date.now() + Math.floor(Math.random() * 1e3),
            type: tpl?.type ?? '结算',
            title: tpl ? renderTpl(tpl.title, vars) : '结算单付款成功',
            body: tpl ? renderTpl(tpl.body, vars) : `${id} 已付款成功，金额 ${money(b.amount)} 元`,
            link: 'portal/settle',
            to: [to],
            at: nowStr(),
            createdAt: nowStr(),
            read: false,
          })
        }
        // 报销付款: 收件人=报销人(person), 无通讯录解析不到 → 照 SRC「查无此人不出」不发;
        // 工资付款: 不发 (SRC paidNotices 工资支注释逐字)
      }
    })
    .catch(() => { /* 消息投递失败不影响标记本身 (SRC Ap.vue .catch 同义) */ })
}

/** AP「标记支付成功」(终态, 现金口径落成本): 结算行按下挂申请同步付款节点; 报销行置已付款;
 *  工资行置「打款成功」(F135)。API 轨拆分(契约 §2/§3): 结算单 id 走 /settle/mark-paid, 报销 id 走
 *  /api/reim/mark-paid(D-reim 端点, settle 端点内不跨域写 reim 表); 两端点响应都是 {updated:n},
 *  按 ids 逐个本地置态(留痕照 mock), 换水收敛。工资域无后端表: 双轨同构本地 mutate(S 线缺口),
 *  mock 轨另按 SRC paidNotices 投递打款通知(API 轨不发, 服务端投递缺口同登 S 线) */
export async function markPaid(ids: string[], note: string): Promise<void> {
  if (!SETTLE_API_ON) {
    const done: string[] = []
    for (const id of ids) {
      const b = SETTLE_BILLS.find((x) => x.id === id && BILL_PAY_FROM.includes(x.state as BillState))
      if (b) {
        markBillPaidLocal(b, note)
        done.push(id)
        continue
      }
      // 报销行: API 轨随 D-reim /api/reim/mark-paid 分派(结算单优先匹配语义)
      const r = REIMBURSEMENTS.find((x) => x.id === id && x.state === REIM_STATES.pay)
      if (r) {
        markReimPaidLocal(r)
        done.push(id)
        continue
      }
      // 工资行: 待打款 → 打款成功 (SRC payTodoBlock 工资判据; 与抽屉 block 判据同词)
      const p = PAYROLL_PAYMENTS.find((x) => x.id === id && x.state === PAYROLL_STATES.pending)
      if (p) {
        markPayrollPaidLocal(p, note)
        done.push(id)
      }
    }
    if (done.length) deliverPaidMsgs(done)
    return
  }
  // 域路由按「各域付款待办态」正向判定, 结算优先匹配 (质量对比 §2.3「markPaid 成员判定路由」条:
  // 旧补集判据「不在结算表即报销」会把已付款结算单 id、两域都不认的 id 一并喂给报销端点, 有落错支出域的风险);
  // 两不沾 / 状态已过的 id 不外发请求, 与 mock 轨「找不到就不置态」同构
  const billIds = ids.filter((id) => SETTLE_BILLS.some((x) => x.id === id && BILL_PAY_FROM.includes(x.state as BillState)))
  const reimIds = ids.filter((id) => !billIds.includes(id) && REIMBURSEMENTS.some((x) => x.id === id && x.state === REIM_STATES.pay))
  // 工资路: 后端无工资域表, 双轨同构本地置态(不外发请求, S 线缺口); API 轨不投递消息
  // (结算/报销的服务端通知与工资域表同属后端缺口, 登记在 docs/backend-plan.md S 线)
  const payrollIds = ids.filter((id) => !billIds.includes(id) && !reimIds.includes(id) && PAYROLL_PAYMENTS.some((x) => x.id === id && x.state === PAYROLL_STATES.pending))
  for (const id of payrollIds) {
    const p = PAYROLL_PAYMENTS.find((x) => x.id === id && x.state === PAYROLL_STATES.pending)
    if (p) markPayrollPaidLocal(p, note)
  }
  const tasks: Promise<void>[] = []
  if (billIds.length) {
    tasks.push((async () => {
      unwrap(await post<Envelope<{ updated: number }>>('/settle/mark-paid', bodyOf({ ids: billIds, note })), '标记付款')
      for (const id of billIds) {
        const b = SETTLE_BILLS.find((x) => x.id === id && BILL_PAY_FROM.includes(x.state as BillState))
        if (b) markBillPaidLocal(b, note)
      }
    })())
  }
  if (reimIds.length) {
    tasks.push((async () => {
      unwrap(await post<Envelope<{ updated: number }>>('/reim/mark-paid', bodyOf({ ids: reimIds, note })), '标记付款')
      for (const id of reimIds) {
        const r = REIMBURSEMENTS.find((x) => x.id === id && x.state === REIM_STATES.pay)
        if (r) markReimPaidLocal(r)
      }
    })())
  }
  await Promise.all(tasks)
}

/**
 * 分次付款登记 (V319): 日期+金额, 部分 → 支付中、付清 → 支付成功 (成本落该笔付款日)。
 * 支付中已付/待付按净已付 (已扣红冲) 滚动.
 * 超额/日期判据在 checkPayRegister, 弹窗当堂显示; 服务端 STL-0037/STL-0005 同闸。
 * L12 接真：API 轨 POST /settle/bill-pay-register {id, date, amount, note?} 写后整行回读重注;
 * mock 轨 payRegisterPatch 本地 mutate。(住付款执行面子模块, settles 转发保原名)
 */
export async function registerBillPay(b: SettleBill, date: string, amount: number, note = '', who = ''): Promise<void> {
  const by = who || sessionName()
  if (!SETTLE_API_ON) {
    if (!BILL_PAY_FROM.includes(b.state as BillState)) return
    applyBillPatch(b, payRegisterPatch(b, { by, byAcct: sessionAcct(by), at: nowStr(), date, amount, note }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-pay-register', bodyOf({ id: b.id, date, amount, note })),
    '登记付款',
  )))
}

/**
 * 红冲付款登记 (V345): 对未付清单上一条未冲的原始登记行追加等额负数行, 原行标已冲反,
 * 已付合计回减; 归零回待付款否则支付中。原因必填 (checkBillReverse)。
 * API 轨 POST /settle/bill-pay-reverse {id, paymentId, note} 写后整行回读重注。
 */
export async function reverseBillPay(b: SettleBill, payment: BillPayment, note: string, who = ''): Promise<void> {
  const by = who || sessionName()
  if (!SETTLE_API_ON) {
    if (!BILL_REVERSE_FROM.includes(b.state as BillState)) return
    if (!canReversePayment(b, payment)) return
    if (checkBillReverse(note)) return
    applyBillPatch(b, reverseBillPayPatch(b, payment, note, { by, byAcct: sessionAcct(by), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-pay-reverse',
      bodyOf({ id: b.id, paymentId: payment.id, note })),
    '冲正付款登记',
  )))
}

/** 工资代付的留痕行(同 ReimLog 形状; F137 起导出供 AP 详情抽屉留痕区共用类型) */
export interface PayrollLog { at: string, who: string, what: string }
/**
 * 工资代付: 月度工资单代付记录, 喂收支看板「人员工资」与财务分析成本台账。
 * 行形状照 SRC biz/payroll.js buildPayrollPay (F135): 打款金额=勾选员工实发合计(本仓收 nameCount
 * 计数, SRC payrollPeople 的 names.length||nameCount 同口径); 状态机 待打款⇄打款失败→打款成功
 * (BR-SAL-17/18), 失败状态不计入收支看板; 打款成功那一刻把工资挂点快照到记录上(costNode/costAt),
 * 挂点以后再改, 已计入的成本分类不跟着变。人事域裁剪后本仓无工资模块页, 纯前端 mock 无后端表(缺口 S 线)。
 * nameCount/payer/batchNote/logs 供 AP 详情抽屉工资 7 行(F137, SRC Ap.vue:245-247)与留痕区。
 */
export interface PayrollPay {
  id: string
  month: string
  nameCount: number // 打款人数(SRC names.length, 不存明细)
  amount: number
  payer: string // 付款主体(SRC account.payer)
  batchNote: string // 批次说明(进付款待办摘要; 空=抽屉显「—」, SRC p.batchNote || '—')
  note: string // 网银打款备注(标记时可填)
  state: string // 待打款 / 打款成功 / 打款失败
  genAt: string
  paidAt: string
  costNode?: string
  costAt?: string
  logs: PayrollLog[]
}
/** 工资行已付终态 (SRC payGroupOf 已付款组; 「支付成功」= 本仓历史种子旧词, 兼容不拆) */
export const payrollPaid = (s: string): boolean => s === PAYROLL_STATES.paid || s === BILL_KEYS.paid
/** 恒空：本仓无后端工资表可换水，演示档曾直接烘进 bundle 导致生产 AP 页显示假工资行（2026-10-21 清理）。
 *  下方工资支路（payTodoRows/markPaid/看板与成本台账取数）保留，接真后端时由换水灌入。 */
export const PAYROLL_PAYMENTS: PayrollPay[] = []

/** 付款待办业务类型 (Q24 词表批二): 键控单源, 比较引键 (PAY_KINDS.settle 式); banks 核销候选/悬空告警共用 */
export const PAY_KINDS = { settle: '结算付款', reim: '报销付款', salary: '工资付款' } as const
export type PayKind = (typeof PAY_KINDS)[keyof typeof PAY_KINDS]
export const PAY_KIND_LIST: PayKind[] = Object.values(PAY_KINDS)

/** AP 付款待办行(三类合一); 入场券 = 各自付款待办生成时点, 审批中不进 */
export interface PayTodoRow {
  kind: PayKind
  id: string
  payee: string // 收款方
  summary: string // 摘要
  payNote: string // 付款备注: 结算=网银打款备注 / 报销={用途} {单号}
  amount: number
  /** 结算单净已付 (分次付款/红冲后已付合计; 仅结算行有值) */
  paidAmount?: number
  state: string
  canMark: boolean
  mid: number // 拆批·月中(仅结算行有值, 其余 0)
  end: number // 拆批·月末
  stampCount: number // 材料·盖章件份数(仅结算行)
  invCount: number // 材料·发票张数(仅结算行)
  supplement: boolean // 补结算单(延期完成再生成, 独立盖章与付款)
}
/** 标记付款前置判定(SRC biz/finance.js payTodoBlock 逐字): 返回空串=可标, 否则=卡在哪(批量弹窗 bad 段的 why)。
 *  材料齐套 = 盖章件与发票都有(本仓行上是份数, SRC 判 stampFiles/invFiles 数组非空, 同判据);
 *  工资支照 SRC 判「待打款」—— 本仓种子工资代付记录全是「支付成功」、暂无待办工资行, F135 落地「待打款」待办态后自洽 */
export function payTodoBlock(row: PayTodoRow): string {
  if (row.kind === PAY_KINDS.settle) {
    if (!BILL_PAY_FROM.includes(row.state as BillState)) return '不是「待付款 / 支付中」状态'
    if (!(row.stampCount > 0 && row.invCount > 0)) return '盖章件或发票缺失，材料未齐套'
    return ''
  }
  if (row.kind === PAY_KINDS.reim) return row.state === REIM_STATES.pay ? '' : '不是「待付款」状态'
  return row.state === PAYROLL_STATES.pending ? '' : '不是「待打款」状态'
}
/** 状态组映射(SRC biz/finance.js payGroupOf): 各类型状态值保真展示, 只有分组筛选才做跨类型映射;
 *  「支付失败」不入任何组(两组筛选都筛不到它, 只在「全部」下可见), 与 SRC finance.js:107 入场券三态并存 */
export function payGroupOf(state: string): (typeof PAY_GROUPS)[keyof typeof PAY_GROUPS] | '' {
  if (state === BILL_KEYS.pay || state === BILL_KEYS.paying || state === PAYROLL_STATES.pending) return PAY_GROUPS.pending
  if (state === BILL_KEYS.paid || state === REIM_STATES.paid || state === PAYROLL_STATES.paid) return PAY_GROUPS.paid
  return ''
}
export function payTodoRows(): PayTodoRow[] {
  const rows: PayTodoRow[] = []
  for (const b of SETTLE_BILLS) {
    if (!BILL_PAY_FROM.includes(b.state as BillState) && !billPaid(b) && b.state !== BILL_OFF.fail) continue // 未到待付款的结算单不进本页; 支付中(分次未付清)与支付失败那笔钱还没出去, 留在表上
    const projs = [...new Set(b.applies.map((id) => SETTLE_APPLIES.find((a) => a.id === id)?.proj ?? '').filter(Boolean))]
    rows.push({
      kind: PAY_KINDS.settle, id: b.id, payee: b.supplierName || b.sup,
      summary: projs.length ? `${b.month} · ${projs.join('、')}` : b.month,
      payNote: b.payNote || '未定档',
      amount: b.amount, paidAmount: billPaySplit(b).paid,
      state: b.state, canMark: BILL_PAY_FROM.includes(b.state as BillState),
      mid: b.mid, end: b.end, stampCount: b.stampFiles.length, invCount: b.invFiles.length,
      supplement: b.supplement,
    })
  }
  for (const r of REIMBURSEMENTS) {
    if (r.state !== REIM_STATES.pay && r.state !== REIM_STATES.paid) continue
    rows.push({
      kind: PAY_KINDS.reim, id: r.id, payee: r.person, summary: r.reason,
      payNote: r.payNote ? `${r.payNote} ${r.id}` : '未定档',
      amount: r.amount, state: r.state, canMark: r.state === REIM_STATES.pay,
      mid: 0, end: 0, stampCount: 0, invCount: 0, supplement: false,
    })
  }
  for (const p of PAYROLL_PAYMENTS) {
    // 行形状照 SRC biz/finance.js payTodoRows 工资支: 收款方「{月} · N 人」、摘要「{月} 工资 · 批次说明」、
    // 备注取 note; 待办判据照 payTodoBlock = state=== PAYROLL_STATES.pending (结算/报销才是「待付款」词)
    rows.push({
      kind: PAY_KINDS.salary, id: p.id,
      payee: `${p.month} · ${p.nameCount} 人`,
      summary: `${p.month} 工资${p.batchNote ? ' · ' + p.batchNote : ''}`,
      payNote: p.note || '未定档',
      amount: p.amount, state: p.state, canMark: p.state === PAYROLL_STATES.pending,
      mid: 0, end: 0, stampCount: 0, invCount: 0, supplement: false,
    })
  }
  return rows
}
/** 报销付款详情键值 8 项(SRC Ap.vue:226-233 detailKv 报销支): 详情抽屉与单条标记弹窗(F137 前置 KvList)
 *  两处共用同一份口径, 行上只有付款视角字段, 事由/费用类型/项目/用途/打款时间从报销原档补齐 */
export function reimDetailKv(r: PayTodoRow): Array<[string, string]> {
  const x = REIMBURSEMENTS.find((t) => t.id === r.id)
  return [
    ['状态', r.state],
    ['金额', `${money(r.amount)} 元`],
    ['报销事由', x?.reason || '—'],
    ['费用类型', x?.feeType || REIM_FEE_TYPES.nonProj],
    // B8b 断奶: 关联项目显示吃报销行内 projName (服务端解析), 不拉项目主档拼
    ['关联项目', x?.proj ? (x.projName || REIM_FEE_TYPES.nonProj) : REIM_FEE_TYPES.nonProj],
    ['用途（细目）', x?.node ? expNodeName(x.node) : '未定档'],
    ['网银打款备注', r.payNote || '未定档'],
    ['打款状态', x?.payAt ? `已付款 · ${x.payAt.slice(0, 10)}` : '待打款'],
  ]
}
/** 标记弹窗概要: 按类型小计 */
export function payMarkSummary(rows: PayTodoRow[]): { kind: string, count: number, amount: number }[] {
  const map = new Map<string, { kind: string, count: number, amount: number }>()
  for (const r of rows) {
    let g = map.get(r.kind)
    if (!g) {
      g = { kind: r.kind, count: 0, amount: 0 }
      map.set(r.kind, g)
    }
    g.count += 1
    g.amount = centsAdd(g.amount, r.amount)
  }
  return [...map.values()]
}

/** 应付排期表行: 按结算单汇总(全部状态都上表) */
export interface ApScheduleRow {
  id: string
  payee: string
  bank: string
  bankNo: string
  acct: string
  holder: string
  diffHolder: boolean
  projs: string
  amount: number
  mid: number
  end: number
  payer: string
  payWay: string
  state: string
  supplement: boolean
}
export function apScheduleRows(): ApScheduleRow[] {
  return SETTLE_BILLS.filter((b) => b.state !== BILL_OFF.back).map((b) => {
    // 项目名称列取项目名(取不到回落 proj id, SRC apSummary `.name || a.proj` 同口径); 连接符「，」照 SRC
    const projs = [...new Set(b.applies.map((id) => SETTLE_APPLIES.find((a) => a.id === id)?.proj ?? '').filter(Boolean).map((p) => projName(p)))]
    // 付款方式取申请上的那一个（applies[0].way）；没有申请时按拆批金额反推，而不是留空（SRC biz/finance.js:70-71）
    const firstWay = b.applies.map((id) => SETTLE_APPLIES.find((a) => a.id === id)).find(Boolean)?.way
    const supName = b.supplierName || b.sup
    const holder = b.holder || ''
    return {
      id: b.id, payee: supName,
      bank: b.bank || '', bankNo: b.bankNo || '', acct: b.acct || '',
      holder, diffHolder: isDiffAccountHolder(b),
      projs: projs.length ? projs.join('，') : '—',
      amount: b.amount, mid: b.mid, end: b.end, payer: b.payer,
      payWay: firstWay || (b.mid > 0 && b.end > 0 ? '月中一半 / 月末一半' : b.mid > 0 ? '次月月中' : '次月月末'),
      state: b.state,
      supplement: b.supplement,
    }
  })
}

// —— 每月资金计划(只统计, 不做付款动作; 口径与付款待办完全一致) ——
/** 待办行已付口径: 结算行按 billPaySplit (支付成功全额 / 其余净已付); 报销/工资仅终态全额 */
function todoPaid(r: PayTodoRow): number {
  if (r.kind === PAY_KINDS.settle) return billPaySplit({ state: r.state, amount: r.amount, paidAmount: r.paidAmount }).paid
  return r.state === BILL_KEYS.paid || r.state === REIM_STATES.paid || payrollPaid(r.state) ? r.amount : 0
}
export interface FundTypeRow { type: string, count: number, total: number, paid: number, due: number }
export function fundByType(rows: PayTodoRow[]): FundTypeRow[] {
  const kinds: PayKind[] = PAY_KIND_LIST
  const out = kinds.map((k): FundTypeRow => {
    const g = rows.filter((r) => r.kind === k)
    const paid = centsSum(g.map(todoPaid))
    const total = centsSum(g.map((r) => r.amount))
    return { type: k, count: g.length, total, paid, due: Math.max(0, centsSub(total, paid)) }
  })
  // 合计行照 SRC 走 <tfoot>（Ap.vue:464-467）：tbody 只渲染三类，视图 tfoot 取这行（F138）
  out.push({ type: '合计', count: out.reduce((s, r) => s + r.count, 0), total: centsSum(out.map((r) => r.total)), paid: centsSum(out.map((r) => r.paid)), due: centsSum(out.map((r) => r.due)) })
  return out
}
/** 业务月份: 结算=付款月份 / 报销=单据月 / 工资=工资月份 —— 三口径互不借用 (F135: 工资不再全落「—」桶) */
export function payTodoMonth(r: PayTodoRow): string {
  if (r.kind === PAY_KINDS.settle) return SETTLE_BILLS.find((b) => b.id === r.id)?.payMonth ?? ''
  if (r.kind === PAY_KINDS.reim) return REIMBURSEMENTS.find((x) => x.id === r.id)?.month ?? ''
  return PAYROLL_PAYMENTS.find((x) => x.id === r.id)?.month ?? ''
}
export interface FundMonthRow { month: string, settle: number, reim: number, payroll: number, total: number, paid: number, due: number }
export function fundByMonth(rows: PayTodoRow[]): FundMonthRow[] {
  const map = new Map<string, FundMonthRow>()
  for (const r of rows) {
    const m = payTodoMonth(r)
    let row = map.get(m)
    if (!row) {
      row = { month: m, settle: 0, reim: 0, payroll: 0, total: 0, paid: 0, due: 0 }
      map.set(m, row)
    }
    if (r.kind === PAY_KINDS.settle) row.settle = centsAdd(row.settle, r.amount)
    else if (r.kind === PAY_KINDS.reim) row.reim = centsAdd(row.reim, r.amount)
    else row.payroll = centsAdd(row.payroll, r.amount)
    row.total = centsAdd(row.total, r.amount)
    row.paid = centsAdd(row.paid, todoPaid(r))
  }
  for (const row of map.values()) {
    row.total = cents(row.total)
    row.paid = cents(row.paid)
    row.due = Math.max(0, centsSub(row.total, row.paid))
  }
  return [...map.values()].sort((a, b) => b.month.localeCompare(a.month))
}
export interface FundPayerRow { payer: string, billCount: number, total: number, mid: number, end: number, paid: number, due: number }
export function fundByPayer(): FundPayerRow[] {
  return payerShorts().map((p): FundPayerRow => {
    const bs = SETTLE_BILLS.filter((b) => b.payer === p && b.state !== BILL_OFF.back)
    const splits = bs.map((b) => billPaySplit(b))
    return {
      payer: p, billCount: bs.length,
      total: centsSum(bs.map((b) => b.amount)),
      mid: centsSum(bs.map((b) => b.mid)),
      end: centsSum(bs.map((b) => b.end)),
      paid: centsSum(splits.map((x) => x.paid)),
      due: centsSum(splits.map((x) => x.inFlight)),
    }
  })
}

// —— 进项发票: 读 invoices.ts 单源(dir=进项) + 结算单上传附件合成(一张票只有一个来源) ——

export interface InInvRow {
  key: string
  no: string
  from: string // 合成行的副注
  date: string
  type: string
  seller: string
  amount: number
  tax: string
  deduct: string
  pay: string
  file: string // 票面文件名, '' = 无附件
  proj: string // 关联项目: 合成行取首个在架申请 (SRC finance.js supplierInvoices 同口径), '' = 无
}
export function inputInvoiceRows(): InInvRow[] {
  const rows: InInvRow[] = INVOICES.filter((v) => v.dir === '进项').map((v) => ({
    key: v.no, no: v.no, from: '', date: v.date, type: v.type, seller: supName(v.customer),
    amount: v.amount, tax: v.tax, deduct: v.deduct, pay: v.pay, file: '', proj: v.proj,
  }))
  for (const b of SETTLE_BILLS) {
    b.invFiles.forEach((f, i) => {
      rows.push({
        key: f.id, no: f.name, from: `来自结算单 ${b.id} · ${b.month}`, date: f.at.slice(0, 10), type: '专票', seller: b.supplierName || b.sup,
        amount: i === 0 ? b.amount : 0, tax: '6%', deduct: '待认证', pay: b.state === BILL_KEYS.paid ? '已收款' : '未收款', file: f.name,
        proj: (b.applies.map((id) => SETTLE_APPLIES.find((a) => a.id === id)).find(Boolean)?.proj) ?? '',
      })
    })
  }
  return rows.sort((a, b) => b.date.localeCompare(a.date))
}

// —— 项目「已付（现金）」: 支付成功结算单按下挂申请归属; 遗留空挂单不摊 ——
export interface ProjPaidRow { billId: string, sup: string, payMonth: string, amount: number, paidAt: string }
export function projPaidRows(projId: string): ProjPaidRow[] {
  const out: ProjPaidRow[] = []
  for (const b of SETTLE_BILLS) {
    if (b.state !== BILL_KEYS.paid) continue
    const amt = centsSum(b.applies.map((id) => {
      const a = SETTLE_APPLIES.find((x) => x.id === id)
      return a && a.proj === projId ? applyTotal(a) : 0
    }))
    if (amt > 0) out.push({ billId: b.id, sup: b.supplierName || b.sup, payMonth: b.payMonth, amount: amt, paidAt: b.costAt })
  }
  return out.sort((a, b) => b.payMonth.localeCompare(a.payMonth))
}
export function projPaidCash(projId: string): number {
  return centsSum(projPaidRows(projId).map((r) => r.amount))
}
