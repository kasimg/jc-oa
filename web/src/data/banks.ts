// 银行账户 + 银行流水 — /bank 页单源 (2026-09-22 原站实测照抄)
// 账户 7 户余额照抄原站快照(财务看板 现金信息继续消费 name/balance); 流水 15 条为原站
// 2026-09-22 实测快照(全支出/全待核销, 合计 2,723,020 与原站统计卡一致)。解析规则/导入批次
// 同构 mock。核销悬空告警不落死数: 从 settles.ts 已打款结算单现算(支付成功超 30 天没核销上)。
// 双轨(D-fin, 契约 docs/api-contracts/fin.md §2/§3): 读侧四数组(BANK_ACCOUNTS/BANK_FLOWS/
// PARSE_RULES/IMPORT_BATCHES)由 costledger.ts 的 ensureFinBoot 换水(B7a 起 GET /api/<键>
// 四读端点; costledger → 本文件单向依赖, 换水不在这里发起);
// 写侧七枚动作(E4 五枚 + L06 手工录入/退款剔除, 无单据核销复用 writeoff)按 BANK_API_ON
// 转 /api/bank/*, 关闭时逐字走原 mock mutate 作显式回归轨。
// 钦定样板 (仓根模板映射表引用): data 写函数形状照本文件 manualAddFlow 段 (校验前置 + 双轨同文案 + unwrapRow 收口, 见该函数头注)。

import { seedRows, unwrapRow, type Envelope } from '@/data/helpers'
import { reactive } from 'vue'
import { post } from '@/api/http'
import {
  refundPairs,
} from '@/biz/bank';
import { RECON_STATES } from '@/biz/state-texts.gen';
import { REIMBURSEMENTS } from '@/data/reimbursements'
import { PAY_KINDS, SETTLE_APPLIES, SETTLE_BILLS, supName } from '@/data/settles'
import { domainOn } from '@/utils/apiDomains'
import { daysBetween, todayText } from '@/utils/format'

export interface BankAccount {
  id: string
  name: string // 账户简称(财务看板 现金信息消费键)
  entity: string // 公司主体
  bank: string // 银行
  rule: string // 解析规则名, '' = 未配
  monthIn: number // 本月收入
  monthOut: number // 本月支出
  balance: number // 余额
}

/** API 轨由后端 bankAccounts 键整组换水 (D-fin 契约 §1); reactive 包一层照 settles.ts 惯例 */
export const BANK_ACCOUNTS = reactive<BankAccount[]>(seedRows('fin', BANK_ACCOUNTS_SEED))
export function bankCashTotal(): number {
  return BANK_ACCOUNTS.reduce((s, a) => s + a.balance, 0)
}

/** 流水方向键控单源 (Q24 词表批二): 比较引键 (FLOW_DIRS.income 式); 手工录入入参同型 */
export const FLOW_DIRS = { income: '收入', expense: '支出' } as const
type FlowDir = (typeof FLOW_DIRS)[keyof typeof FLOW_DIRS]

export interface BankFlow {
  id: string
  date: string // 交易日期
  dir: FlowDir
  summary: string // 摘要原文
  corrected?: boolean // 「已校正」角标(人工校正过)
  detailNode: string // 细目节点 E 编码(存量档带出来; 未核销新流水应为空)
  source: string // 分类来源: 「附录4 关键词归类」|「自动匹配」| '' (非空时展示「存量分类」)
  state: '待核销' | '已核销' | '已剔除' // 已剔除 = 解析流程里互转/退款/贷款本金被清洗掉, 不计支出
  amount: number
  payer: string // 对方户名
  account: string // 对公账户(账户简称)
  batch?: string // 批次号 (BK-3 列+筛选; 存量/手录均无批次 → 空值渲染「手工录入」)
  proj: string // 项目归属 code(核销后由单据带出落定)
  /** 项目归属显示名 (B7a Q-C 行内字段, 服务端解析; 显示一律吃此键, 禁拉项目主档拼) */
  projName?: string
  writeOffTo: string // 核销关联单据 id; '' = 未核销
  matchNote?: string // 无单据核销的表态备注 (OPT-08, 借 SRC biz/bank.js buildMatch.note)
}

/** API 轨由后端 bankFlows 键整组换水 (D-fin 契约 §1) */
export const BANK_FLOWS = reactive<BankFlow[]>(seedRows('fin', BANK_FLOWS_SEED))
export interface ParseRule {
  id: string
  name: string // 规则名称(如 镇江-工商银行)
  format: 'csv' | 'xls' | 'xlsx'
  account: string // 适用账户(账户简称) —— 与「对公账户」对应, 一字不差才挂得上
  headerRows: number // 表头行
  enabled: boolean
}

/** API 轨由后端 bankRules 键整组换水 (D-fin 契约 §1), 写动作 POST /api/bank/rule-save */
export const PARSE_RULES = reactive<ParseRule[]>(seedRows('fin', PARSE_RULES_SEED))
export interface ImportBatch {
  id: string
  account: string // 对公账户
  file: string // 来源文件
  rows: number // 行数
  state: '待确认' | '已落表' | '已剔除'
  at: string // 导入时间
}

/** API 轨由后端 bankBatches 键整组换水, 写动作 POST /api/bank/batch-add|batch-settle; 缺省为空 (照原站抓包 0 条) */
export const IMPORT_BATCHES = reactive<ImportBatch[]>([])

// ============================== 现算 helpers ==============================

/** 流水行的第一层分类 = 细目节点编码的一级前缀; 收入不归类、未定档为空 */
export function flowL1(f: BankFlow): string {
  return f.dir === FLOW_DIRS.expense && f.detailNode ? (f.detailNode.split('-')[0] ?? '') : ''
}

/** 对账时限 (天): 口径常量 2026-10 上提 @/biz/bank (单源), 此处 re-import 供核销悬空告警用 */
import { RECON_DAYS } from '@/biz/bank'
import { REIM_STATES } from '@/biz/state-texts.gen';
import { BILL_KEYS } from '@/biz/state-texts.gen';
import { BANK_ACCOUNTS_SEED, BANK_FLOWS_SEED, PARSE_RULES_SEED } from './banks.seed'

/** 未归类池: 待核销且既无细目分类也无核销对象 —— 反查落空、不进任何看板的那批钱 */
function unsortedFlows(): BankFlow[] {
  return BANK_FLOWS.filter((f) => f.state === RECON_STATES.toWrite && !f.detailNode && !f.source)
}

interface FlowStats {
  accountsConfigured: number
  accountsTotal: number
  incomeCount: number
  incomeTotal: number
  expenseCount: number
  expenseTotal: number
  pendingCount: number // 待核销
  unsortedCount: number // 待分流(无分类无来源)
  batchesTodo: number
}

export function flowStats(): FlowStats {
  const income = BANK_FLOWS.filter((f) => f.dir === FLOW_DIRS.income)
  const expense = BANK_FLOWS.filter((f) => f.dir === FLOW_DIRS.expense && f.state !== RECON_STATES.dropped) // 已剔除 = 清洗掉的重复/退款, 不再是支出
  return {
    accountsConfigured: BANK_ACCOUNTS.filter((a) => a.rule).length,
    accountsTotal: BANK_ACCOUNTS.length,
    incomeCount: income.length,
    incomeTotal: income.reduce((s, f) => s + f.amount, 0),
    expenseCount: expense.length,
    expenseTotal: expense.reduce((s, f) => s + f.amount, 0),
    pendingCount: BANK_FLOWS.filter((f) => f.state === RECON_STATES.toWrite).length,
    unsortedCount: unsortedFlows().length,
    batchesTodo: IMPORT_BATCHES.filter((b) => b.state === RECON_STATES.pending).length,
  }
}

export interface DanglingAlert {
  kind: string // 类型(结算付款)
  docId: string // 单据
  target: string // 对象(供应商)
  amount: number
  payAt: string // 打款日
  days: number // 已过天数
}

/** 核销悬空告警: 单据侧已确认打款、超 RECON_DAYS 天仍没有流水核销上 —— 从已支付结算单现算 */
export function danglingAlerts(): DanglingAlert[] {
  const today = todayText()
  const writtenOff = new Set(BANK_FLOWS.map((f) => f.writeOffTo).filter(Boolean))
  const out: DanglingAlert[] = []
  for (const b of SETTLE_BILLS) {
    if (!b.costAt || writtenOff.has(b.id)) continue
    const days = daysBetween(b.costAt, today)
    if (days > RECON_DAYS) out.push({ kind: PAY_KINDS.settle, docId: b.id, target: supName(b.sup), amount: b.amount, payAt: b.costAt, days })
  }
  return out.sort((a, b) => b.days - a.days)
}

/** 核销候选: 反查顺序 = 结算链(对方户名→供应商→结算单) → 报销链(户名+金额+日期窗) → 落空进未归类池 */
export interface WriteOffCandidate {
  kind: typeof PAY_KINDS.settle | typeof PAY_KINDS.reim
  docId: string
  target: string
  proj: string // 候选单据的项目归属
  amount: number
  basis: string // 匹配依据
}

export function writeOffCandidates(f: BankFlow): WriteOffCandidate[] {
  const out: WriteOffCandidate[] = []
  for (const b of SETTLE_BILLS) {
    if (b.state !== BILL_KEYS.pay) continue // 反查规则: 供应商 → 待付款结算单 (已支付的不进池, 走悬空告警)
    const name = supName(b.sup)
    if (!name || (!f.payer.includes(name) && !name.includes(f.payer))) continue
    const apply = SETTLE_APPLIES.find((a) => a.id === b.applies[0])
    out.push({ kind: PAY_KINDS.settle, docId: b.id, target: name, proj: apply?.proj ?? '', amount: b.amount, basis: `对方户名匹配供应商「${name}」` })
  }
  for (const r of REIMBURSEMENTS) {
    if (r.state !== REIM_STATES.paid) continue
    const near = Math.abs(new Date(f.date).getTime() - new Date((r.payAt || '').slice(0, 10)).getTime()) <= 15 * 86400000
    if (near && Math.abs(r.amount - f.amount) < 0.01) {
      out.push({ kind: PAY_KINDS.reim, docId: r.id, target: r.person, proj: r.proj, amount: r.amount, basis: '户名 + 金额 + 日期窗命中报销单' })
    }
  }
  return out
}

// ============================== 写动作双轨 (E4, 契约 fin.md §2) ==============================
// 开关与 costledger.FIN_API_ON 同键 (本文件不反向 import costledger, 否则与换水集中成环)。
// API 轨成功后一律用后端返回行原地回灌 —— 读侧四数组只有一份真相; mock 轨保留原本地 mutate
// 作显式回归轨, 失败文案与后端 FinErrorCode 同源, 开关一开一关提示语不变。

/** 域开关: 与 costledger 同一 domainOn('fin'), 读写同档不拆 (读已换真库、写另开一档刷新即丢) */
const BANK_API_ON = domainOn('fin')

// 写动作失败一律抛 Error (2026-10-20 拷问定稿刀2: 三域写函数形状统一,
// {ok,message} 返回对象退役; 消费方唯一出口 = stores/toast 的 submitWithToast)

// 后端 FinErrorCode 文案镜像 (mock 轨同码同话)
const MSG_RULE_NOT_FOUND = '解析规则不存在或已删除'
const MSG_ACCOUNT_NOT_FOUND = '适用账户不存在 —— 账户简称要与「银行账户」里的一字不差'
const MSG_BATCH_NOT_FOUND = '导入批次不存在或已删除'
const MSG_BATCH_HANDLED = '该批次已处理 —— 落表或剔除之后不可重复确认'
const MSG_RULE_MISSING = '该账户还没有解析规则 —— 请先在「解析规则」页签为它配一条'
const MSG_FLOW_NOT_FOUND = '流水不存在或已删除'
const MSG_FLOW_MATCHED = '该流水已核销 —— 一笔支出流水最多核销一张单据'
const MSG_FLOW_EXCLUDED = '这笔流水已在解析流程中剔除 —— 剔除与核销互斥'
const MSG_FLOW_NOT_PENDING = '这笔流水已经处理过了 —— 只有待核销的支出流水能被剔除'
// MSG_NO_SESSION 随 apiFail 折法退役: 401/403 文案由 http.ts 单点出口给出 (ApiError.message),
// 业务失败文案走后端 envelope.message, 门面原样回显

// 写端点信封 = helpers.Envelope 单源, 判码收口 unwrapRow (判码收敛刀终态, 本域 2026-11-09 换齐)

/** 规则表单: id 空串 = 新增 (后端 RuleSaveRequest 同键) */
type RuleDraft = Omit<ParseRule, 'id'> & { id?: string }

/** 后端行 → 前端行: 逐字段兜底不整行 assign (缺键/数值宽度漂移不让 v-for 吃到 undefined) */
function rowToRule(raw: Partial<ParseRule>): ParseRule {
  return {
    id: String(raw.id ?? ''),
    name: String(raw.name ?? ''),
    format: raw.format === 'csv' || raw.format === 'xlsx' ? raw.format : 'xls',
    account: String(raw.account ?? ''),
    headerRows: Number(raw.headerRows ?? 0) || 0,
    enabled: raw.enabled !== false,
  }
}

function rowToBatch(raw: Partial<ImportBatch>): ImportBatch {
  return {
    id: String(raw.id ?? ''),
    account: String(raw.account ?? ''),
    file: String(raw.file ?? ''),
    rows: Number(raw.rows ?? 0) || 0,
    state: raw.state === RECON_STATES.landed || raw.state === RECON_STATES.dropped ? raw.state : '待确认',
    at: String(raw.at ?? ''),
  }
}

/** 写回灌: 命中 id 原地覆盖, 未命中按后端排序位置插入 (规则 id ASC / 批次 id DESC) */
function applyRuleRow(row: ParseRule): void {
  const found = PARSE_RULES.find((x) => x.id === row.id)
  if (found) Object.assign(found, row)
  else PARSE_RULES.push(row)
}

function applyBatchRow(row: ImportBatch): void {
  const found = IMPORT_BATCHES.find((x) => x.id === row.id)
  if (found) Object.assign(found, row)
  else IMPORT_BATCHES.unshift(row)
}

/** 核销回读只覆盖现算五键 (state/writeOffTo/proj/projName/matchNote) —— 摘要/金额/分类不由核销动作改动 */
function applyFlowWriteOff(flowId: string, raw: Partial<BankFlow>): void {
  const f = BANK_FLOWS.find((x) => x.id === flowId)
  if (!f) return
  f.state = raw.state === RECON_STATES.toWrite || raw.state === RECON_STATES.dropped ? raw.state : '已核销'
  f.writeOffTo = String(raw.writeOffTo ?? '')
  f.proj = String(raw.proj ?? '') || f.proj
  f.projName = String(raw.projName ?? '') || f.projName
  f.matchNote = String(raw.matchNote ?? '')
}

/** 后端流水行 → 前端行逐键兜底 (rowToRule 同款理由); batch 是前端专有键, 后端不回 → 保留原值;
 * matchNote 自 L13/批2·4 起后端随 bankFlows 行下发 (无单据表态才非空), 硬刷新换水后照样回显;
 * projName 自 B7a 起随行下发 (Q-C 项目显示格), mock 轨种子无此键 → 显示回落 f.proj */
function flowPatch(raw: Partial<BankFlow>): Partial<BankFlow> {
  const out: Partial<BankFlow> = {
    id: String(raw.id ?? ''),
    date: String(raw.date ?? ''),
    dir: raw.dir === FLOW_DIRS.income ? FLOW_DIRS.income : FLOW_DIRS.expense,
    summary: String(raw.summary ?? ''),
    detailNode: String(raw.detailNode ?? ''),
    source: String(raw.source ?? ''),
    // L06 起后端会出「已剔除」(excluded≠0 优先于核销态, 契约 fin.md §1)
    state: raw.state === RECON_STATES.toWrite || raw.state === RECON_STATES.dropped ? raw.state : '已核销',
    amount: Number(raw.amount ?? 0) || 0,
    payer: String(raw.payer ?? ''),
    account: String(raw.account ?? ''),
    proj: String(raw.proj ?? ''),
    projName: String(raw.projName ?? ''),
    writeOffTo: String(raw.writeOffTo ?? ''),
    matchNote: String(raw.matchNote ?? ''),
  }
  if (raw.corrected !== undefined) out.corrected = raw.corrected === true
  return out
}

/** 录入 / 剔除的回灌: 命中 id 原地覆盖, 未命中插到最前 (读侧 trade_date DESC, id DESC = 新在前) */
function applyFlowRow(raw: Partial<BankFlow>): void {
  const row = flowPatch(raw)
  if (!row.id) return
  const found = BANK_FLOWS.find((x) => x.id === row.id)
  if (found) Object.assign(found, row)
  else BANK_FLOWS.unshift(row as BankFlow)
}

/** costledger 换水入口: bankRules 整组覆盖 (与其余八键同一次 fin 读) */
export function applyBankRuleRows(rows: Partial<ParseRule>[]): void {
  PARSE_RULES.splice(0, PARSE_RULES.length, ...rows.map(rowToRule))
}

/** costledger 换水入口: bankBatches 整组覆盖 */
export function applyBankBatchRows(rows: Partial<ImportBatch>[]): void {
  IMPORT_BATCHES.splice(0, IMPORT_BATCHES.length, ...rows.map(rowToBatch))
}

/** 新增 / 编辑解析规则 (账户不存在两轨同拒: 后端 V19 bank+payer NOT NULL, 只能由账户带出) */
export async function saveRule(r: RuleDraft): Promise<void> {
  const draft: RuleDraft = { ...r, id: r.id ?? '', name: r.name.trim(), account: r.account.trim() }
  if (!BANK_API_ON) {
    if (!BANK_ACCOUNTS.some((a) => a.name === draft.account)) throw new Error(MSG_ACCOUNT_NOT_FOUND)
    if (draft.id) {
      const row = PARSE_RULES.find((x) => x.id === draft.id)
      if (!row) throw new Error(MSG_RULE_NOT_FOUND)
      Object.assign(row, draft)
      return
    }
    PARSE_RULES.push({ ...draft, id: `PR-${Date.now().toString(36)}` })
    return
  }
  const env = await post<Envelope<Partial<ParseRule>>>('/bank/rule-save', draft)
  applyRuleRow(rowToRule(unwrapRow(env, '保存解析规则', MSG_RULE_NOT_FOUND)))
}

/** 启用 / 停用规则 (只刷 enabled 单列, 后端同款补丁语义) */
export async function toggleRule(id: string): Promise<void> {
  if (!BANK_API_ON) {
    const row = PARSE_RULES.find((x) => x.id === id)
    if (!row) throw new Error(MSG_RULE_NOT_FOUND)
    row.enabled = !row.enabled
    return
  }
  const env = await post<Envelope<Partial<ParseRule>>>('/bank/rule-toggle', { id })
  applyRuleRow(rowToRule(unwrapRow(env, '规则启停', MSG_RULE_NOT_FOUND)))
}

/** 上传登记导入批次 (未确认批次不产生流水; 账户须有启用规则才挂得上) */
export async function addBatch(account: string, file: string, rows: number): Promise<void> {
  if (!BANK_API_ON) {
    if (!BANK_ACCOUNTS.some((a) => a.name === account)) throw new Error(MSG_ACCOUNT_NOT_FOUND)
    if (!PARSE_RULES.some((x) => x.account === account && x.enabled)) throw new Error(MSG_RULE_MISSING)
    IMPORT_BATCHES.unshift({ id: `IB-${Date.now().toString(36)}`, account, file, rows, state: '待确认', at: todayText() })
    return
  }
  const env = await post<Envelope<Partial<ImportBatch>>>('/bank/batch-add', { account, file, rows })
  applyBatchRow(rowToBatch(unwrapRow(env, '登记导入批次', MSG_BATCH_NOT_FOUND)))
}

/** 批次确认落表 / 剔除 —— 一次性, 已处理的不可重复确认 */
export async function settleBatch(id: string, state: '已落表' | '已剔除'): Promise<void> {
  if (!BANK_API_ON) {
    const b = IMPORT_BATCHES.find((x) => x.id === id)
    if (!b) throw new Error(MSG_BATCH_NOT_FOUND)
    if (b.state !== RECON_STATES.pending) throw new Error(MSG_BATCH_HANDLED)
    b.state = state
    return
  }
  const env = await post<Envelope<Partial<ImportBatch>>>('/bank/batch-settle', { id, state })
  applyBatchRow(rowToBatch(unwrapRow(env, '批次确认', MSG_BATCH_NOT_FOUND)))
}

/** 核销确认: 落项目归属(钱当场进收支看板的那个动作) —— 后端只插一条 live 核销关系, 流水行现算 */
export async function confirmWriteOff(flowId: string, c: WriteOffCandidate): Promise<void> {
  const f = BANK_FLOWS.find((x) => x.id === flowId)
  if (!f) throw new Error(MSG_FLOW_NOT_FOUND)
  if (f.state === RECON_STATES.written) throw new Error(MSG_FLOW_MATCHED)
  if (!BANK_API_ON) {
    f.state = '已核销'
    f.writeOffTo = c.docId
    f.proj = c.proj || f.proj
    return
  }
  const env = await post<Envelope<Partial<BankFlow>>>('/bank/writeoff', {
    flowId, kind: c.kind, docId: c.docId, proj: c.proj, basis: c.basis, amount: String(c.amount),
  })
  applyFlowWriteOff(flowId, unwrapRow(env, '核销', MSG_FLOW_NOT_FOUND))
}

// —— 手工录入 / 退款剔除 (F34 原站同步, L06 起转 API) ——
// L06 前后端各落一枚端点: POST /api/bank/flow-add 与 /api/bank/flow-exclude (契约 fin.md §2)。
// 开关开=真落库并由返回行原地回灌, 关=本地 mutate 回归轨; 必填/金额为正的文案两轨同句。

/** 手工录入单笔流水: 分类留空 (v14 语义「新导入流水分类留空, 改走未归类池」), 落「待核销」 */
export interface ManualFlowInput {
  date: string
  dir: FlowDir
  amount: number
  payer: string
  account: string
  summary: string
}

// 钦定样板 (仓根模板映射表引用): data 写函数形状照此 —— 校验前置 + 双轨同文案 + unwrapRow 收口
export async function manualAddFlow(input: ManualFlowInput): Promise<void> {
  const draft: ManualFlowInput = { ...input, payer: input.payer.trim(), summary: input.summary.trim() }
  if (!draft.date || !draft.payer || !draft.summary || !draft.account) {
    throw new Error('交易日期、对方户名、摘要与对公账户为必填')
  }
  if (!(draft.amount > 0)) throw new Error('金额必须大于 0 —— 0 元行由解析流程自动剔除，不走手工录入')
  if (!BANK_ACCOUNTS.some((a) => a.name === draft.account)) throw new Error(MSG_ACCOUNT_NOT_FOUND)
  if (!BANK_API_ON) {
    BANK_FLOWS.unshift({
      id: `BF-${Date.now().toString(36)}`,
      date: draft.date,
      dir: draft.dir,
      summary: draft.summary,
      detailNode: '',
      source: '',
      state: '待核销',
      amount: draft.amount,
      payer: draft.payer,
      account: draft.account,
      proj: '',
      writeOffTo: '',
    })
    return
  }
  const env = await post<Envelope<Partial<BankFlow>>>('/bank/flow-add', draft)
  applyFlowRow(unwrapRow(env, '手工录入流水', MSG_FLOW_NOT_FOUND))
}

/** 退款候选: 两条支出待核销流水 对方户名一致 + 金额一致 + 不同月 → 疑似一笔被退, 只给候选不自动删。
 *  配对口径(金额分桶 + 贪心)在 src/biz/bank.ts, 本函数只做「取池 + 换形状」 */
interface RefundCandidate {
  flowId: string // 确认后剔除的那笔 (较早的一笔)
  olderSummary: string
  olderDate: string
  newerSummary: string
  newerDate: string
  amount: number
  payer: string
}

export function refundCandidates(): RefundCandidate[] {
  const pool = BANK_FLOWS.filter((f) => f.dir === FLOW_DIRS.expense && f.state === RECON_STATES.toWrite)
  return refundPairs(pool).map((p) => ({
    flowId: p.olderId,
    olderSummary: p.olderSummary,
    olderDate: p.olderDate,
    newerSummary: p.newerSummary,
    newerDate: p.newerDate,
    amount: p.amount,
    payer: p.payer,
  }))
}

/** 确认为退款并剔除: 较早那笔转「已剔除」, 退出支出统计与核销池, 一次性不可撤销 */
export async function excludeRefund(flowId: string): Promise<void> {
  const f = BANK_FLOWS.find((x) => x.id === flowId)
  if (!f) throw new Error(MSG_FLOW_NOT_FOUND)
  if (f.state !== RECON_STATES.toWrite) throw new Error(MSG_FLOW_NOT_PENDING)
  if (!BANK_API_ON) {
    f.state = '已剔除'
    return
  }
  const env = await post<Envelope<Partial<BankFlow>>>('/bank/flow-exclude', { flowId })
  applyFlowRow(unwrapRow(env, '退款剔除', MSG_FLOW_NOT_FOUND))
}

// ============================== 无单据核销「强制表态」守卫 (OPT-08, 借 SRC/biz/bank.js:396-400 checkMatch) ==============================

/**
 * 核销前的强制表态 (搬 SRC 契约): 有候选却一条都不确认、也不手工指定项目、还不写理由 ——
 * 那是「什么都没判断」, 不能算核销。核销一旦落下去, 这笔钱的项目归属就锁定了。
 * 无候选 (未归类池兜底) 放行 —— SRC 同语义 (checkMatch 的 `if ((cands||[]).length && …)` 分支)。
 */
export function checkNoDocWriteOff({ cands, proj, note }: { cands: WriteOffCandidate[]; proj: string; note: string }): string {
  if (proj) return ''
  if (cands.length && !note.trim()) return '请选择一个候选，或手工指定项目 / 填写核销备注 —— 一条都不选就落账，等于没判断过'
  return ''
}

/**
 * 无单据核销: 流水不挂单据直接落「已核销」, 归属 = 手工指定项目, 未指定即「非项目支出」(SRC buildMatch 空 alloc 语义)。
 * L06 起 API 轨走同一枚 /bank/writeoff (kind=无单据、docId 出空), 服务端只插一条 live 核销关系;
 * 表态备注随 basis 落进核销关系的 note 列, L13/批2·4 起读侧对 kind=3 出 matchNote —— 返回行原地回灌、
 * 硬刷新随 bankFlows 整组换水回显 (徽章悬停 + 核销台账 CSV 同列)。守卫在动作入口做 (唯一咽喉),
 * 视图拿到的是同一个 {ok,message} 出口。
 */
export async function confirmWriteOffNoDoc(flowId: string, opts: { proj: string; note: string }): Promise<void> {
  const f = BANK_FLOWS.find((x) => x.id === flowId)
  if (!f) throw new Error(MSG_FLOW_NOT_FOUND)
  if (f.state === RECON_STATES.written) throw new Error(MSG_FLOW_MATCHED)
  if (f.state !== RECON_STATES.toWrite) throw new Error(MSG_FLOW_EXCLUDED)
  const bad = checkNoDocWriteOff({ cands: writeOffCandidates(f), proj: opts.proj, note: opts.note })
  if (bad) throw new Error(bad)
  if (!BANK_API_ON) {
    f.state = '已核销'
    f.writeOffTo = ''
    if (opts.proj) f.proj = opts.proj
    f.matchNote = opts.note.trim()
    return
  }
  const env = await post<Envelope<Partial<BankFlow>>>('/bank/writeoff', {
    flowId, kind: '无单据', docId: '', proj: opts.proj, basis: opts.note.trim(), amount: '',
  })
  applyFlowWriteOff(flowId, unwrapRow(env, '无单据核销', MSG_FLOW_NOT_FOUND))
}
