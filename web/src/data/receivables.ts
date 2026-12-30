// 应收(AR) mock 数据 + 后端双轨接线 — 原站 2026-09-21 快照真实单(客户/项目重映射到本仓档案, 垃圾档保留) + [演示] 补种
// 形状对齐 /api/bootstrap tables.receivables 行结构 (docs/api-samples/ar-bootstrap.json, docs/dom/ar.md)
// logs/dunLogs/settleFiles 为本仓补充留痕载体: 原站催收记录文本无回显入口, 只回写 dunning 计数
//
// 双轨 (契约 docs/api-contracts/ar.md §2/§3): C7 退役后缺省(未设置 VITE_API_DOMAINS)实 API;
// 'mock' 显式全 mock (回归用), 逗号清单只开清单内域。开关开时
// 启动即预取三读端点(GET /api/receivables 等, B5 起, 钩子 ensureArsBoot 在 invoices.ts) splice 换水 ——
// 钩子 ensureArsBoot 落在 invoices.ts(理由见彼处顶部注释), 本文件不 import invoices, 开关表达式私有复制;
// 写动作转 /api/ar/<action>, 成功回 data=重读后的该行(splice 重注本数组), 应收 id=单号(服务端生成)。
// API 轨不本地推项目: 开票/收款的项目推进由后端在 ar 域服务内 @Transactional 直写, 本域不直改 PROJECTS;
// mock 轨 arAdvanceProj 保留原样, 过渡态项目状态列短暂不一致属预期(下次换水收敛)。
import { reactive } from 'vue'
import { post } from '@/api/http'
import { seedRows, unwrap, unwrapRow, withArrayKeys, type Envelope } from '@/data/helpers'
import { arAdvanceProj, PROJECTS } from './projects'
import { PROJECT_STATES } from '@/biz/state-texts.gen';
import { daysBetween, nowStr, sessionName, todayText } from '@/utils/format'
import { domainOn } from '@/utils/apiDomains'
import { arIsOverdue, receiptBatchIssue } from '@/biz/receivables'
import { AR_STATES } from '@/biz/state-texts.gen'
import { RECEIVABLES_SEED } from './receivables.seed'

interface ArLog { at: string, who: string, what: string }
interface ArDunLog { at: string, who: string, way: string, note: string }
export interface ArFile { id: string, name: string, size: number, at: string, path?: string }

export interface Receivable {
  id: string // 单号, 如 AR-2607-01
  customer: string // 客户 id
  /** 客户显示简称 (B5 Q-C 行内字段, 服务端解析; 显示一律吃此键, 禁拉客户主档拼) */
  customerShort?: string
  proj: string // 项目 id
  amount: number // 含税金额(元)
  state: '整理中' | '已录入' | '已回款'
  due: string // 约定回款日
  gotAt: string // 实际回款日
  invoice: string // 关联发票号
  dunning: number // 催收次数
  /** 挂到的合同 id + 条款键 (SRC buildAr 建行时写入; 缺省 = 没从合同路径走过, 合同进度按未启动算) */
  contractId?: string
  termKey?: string
  remark?: string
  logs: ArLog[]
  dunLogs: ArDunLog[]
  settleFiles: ArFile[]
}

/** 催收方式词单源 —— 词面收编 C2 生成链 (state-texts.gen.ts), re-export 保原名 */

// reactive 包一层: 换水/写后回灌都是原地 mutate, 视图的 computed 自然重算 (projects.ts 同款)
export const RECEIVABLES = reactive<Receivable[]>(seedRows('ar', RECEIVABLES_SEED))

// arIsOverdue 2026-10 上提 @/biz/receivables (超期口径单源 biz, data 侧行级过滤 re-import)

/** 无约定回款日且未回款 —— 「判不出来但收不回」警示行 */
export function arNoDue(r: Receivable): boolean {
  return !r.due && r.state !== AR_STATES.paid
}

/** 超期与催收区行集: 按超期天数降序 */
export function arOverdueRows(today = todayText()): { r: Receivable, days: number }[] {
  return RECEIVABLES.filter((r) => arIsOverdue(r, today))
    .map((r) => ({ r, days: daysBetween(r.due, today) }))
    .sort((a, b) => b.days - a.days)
}

/** 新单号: AR-yymm-序号(月内递增, 不补零撞位则进位) */
export function genArId(now = new Date()): string {
  const ym = `${String(now.getFullYear()).slice(2)}${String(now.getMonth() + 1).padStart(2, '0')}`
  let n = 1
  while (RECEIVABLES.some((r) => r.id === `AR-${ym}-${String(n).padStart(2, '0')}`)) n++
  return `AR-${ym}-${String(n).padStart(2, '0')}`
}

function pushLog(r: Receivable, what: string, who = sessionName()): void {
  r.logs.push({ at: nowStr(), who, what })
}

// ════════════════════════════════════════════════════════════════════════════
// 后端双轨接线 (D-ar) —— 契约 docs/api-contracts/ar.md §2/§3
// 三条硬约束: ① 读路径零 await (视图/看板/财务分析仍直接遍历 RECEIVABLES);
// ② 开关关闭时行为与纯 mock 完全一致 (写函数本地 mutate + 校验/留痕文案逐字保留);
// ③ API 轨不本地推项目 —— 开票/收款的项目推进由后端在 ar 域服务内 @Transactional 直写
// (本域不直改 PROJECTS, 过渡态项目状态列与 AR 视图短暂不一致属预期, 下次换水收敛)
// ════════════════════════════════════════════════════════════════════════════

/** 域开关: 与 invoices.ts 导出的 AR_API_ON 同一语义 (ar 域)。
 *  此处私有取一份而不 import —— 本文件若反向 import invoices 会与之成循环依赖
 *  (invoices.ts 已 import 本文件的 arCreateFromInvoice), 见 invoices.ts 顶部注释;
 *  domainOn 无业务依赖 (utils 单件), 两边取值恒一致 */
export const AR_ON = domainOn('ar')

// envelope 形状与判码收 @/data/helpers 单源 (OPT-19); 「每域自己判 code」的调用形状不变

/** mock 轨与后端错误码文案同源 (AR-0001), 开关一开一关提示语不变 */
const MSG_AR_NOT_FOUND = '应收不存在或已删除'

/** 后端回读行 = 契约 §1 聚合形状; 十进制字符串金额转数值, 数组键兜底 */
function normalizeAr(raw: Receivable): Receivable {
  const base = withArrayKeys(raw, ['logs', 'dunLogs', 'settleFiles'])
  const amount = Number(base.amount)
  return { ...base, amount: Number.isFinite(amount) ? amount : 0, dunning: Number(base.dunning) || 0 }
}

/** 写成功后原地重注: 命中单号 splice 换行(视图 computed 自然重算), 未命中(新单)追加 —— 与 mock push 对齐 */
function applyArRow(row: Receivable): Receivable {
  const i = RECEIVABLES.findIndex((r) => r.id === row.id)
  if (i >= 0) RECEIVABLES.splice(i, 1, row)
  else RECEIVABLES.push(row)
  return row
}

/** 写端点统一走法: await post → 成功用响应 data 行重注 RECEIVABLES 并返回 */
async function apiArRow(action: string, path: string, body: Record<string, unknown>): Promise<Receivable> {
  const env = await post<Envelope<Receivable>>(path, body)
  return applyArRow(unwrapRow(env, action, MSG_AR_NOT_FOUND, normalizeAr))
}

interface ArManualInput {
  customer: string
  proj: string
  amount: number
  invoice: string
  due: string
  remark: string
}

/** AR 手动录入: 建「已录入」态 (原站无独立回显, 按录入弹窗必填齐+有回款日推断, docs/dom/ar.md 悬案②)
 *  API 轨 data=新行(单号服务端生成 AR-yymm-NN 月内递增), 未命中单号 → 追加 */
export async function arManualEntry(inp: ArManualInput): Promise<Receivable> {
  if (!AR_ON) {
    const r: Receivable = {
      id: genArId(), customer: inp.customer, customerShort: projCustShort(inp.proj), proj: inp.proj, amount: inp.amount, state: '已录入',
      due: inp.due, gotAt: '', invoice: inp.invoice, dunning: 0, remark: inp.remark,
      logs: [], dunLogs: [], settleFiles: [],
    }
    RECEIVABLES.push(r)
    pushLog(r, 'AR 手动录入')
    return r
  }
  const body: Record<string, unknown> = { customer: inp.customer, proj: inp.proj, amount: inp.amount, invoice: inp.invoice, due: inp.due }
  if (inp.remark) body.remark = inp.remark // 契约 remark?: 非空才携带
  return apiArRow('AR 手动录入', '/ar/manual-entry', body)
}

/** 开票并生成待收款的内联入口: 「已录入」+ 回款日空 + 关联发票号 (账期后补靠「录入完成」)
 *  仅 mock 轨; API 轨开票走 /ar/invoice-launch 服务端三写, 不经此函数 (见 invoices.ts launchInvoice) */
export function arCreateFromInvoice(inp: { customer: string, proj: string, amount: number, invoice: string, due?: string }): Receivable {
  const r: Receivable = {
    id: genArId(), customer: inp.customer, customerShort: projCustShort(inp.proj), proj: inp.proj, amount: inp.amount, state: '已录入',
    due: inp.due ?? '', gotAt: '', invoice: inp.invoice, dunning: 0,
    logs: [], dunLogs: [], settleFiles: [],
  }
  RECEIVABLES.push(r)
  pushLog(r, '开票并生成待收款')
  return r
}

/** mock 轨建行简称兜底: 录入弹窗项目按所选客户过滤, 项目行内 customerShort (B3) 即该客户简称 */
function projCustShort(projId: string): string | undefined {
  return PROJECTS.find((p) => p.id === projId)?.customerShort
}

/** 确认收款: 按实际到账日 →已回款, gotAt=实际到账日 (不再默认今天); mock 轨项目恰停在「已开票」
 *  则推「已收款」否则不动 (文案照抄原站); API 轨后端跨域推项目, 重复确认由 AR-0002 上抛 (不可撤回) */
export async function arConfirmPay(id: string, receivedOn: string): Promise<boolean> {
  if (!receivedOn) throw new Error('实际到账日必填')
  if (!AR_ON) {
    const r = RECEIVABLES.find((x) => x.id === id)
    if (!r || r.state === AR_STATES.paid) return false
    r.state = '已回款'
    r.gotAt = receivedOn
    pushLog(r, '确认收款到账')
    arAdvanceProj(r.proj, PROJECT_STATES.invoiced, PROJECT_STATES.paid, 'AR 确认收款')
    return true
  }
  await apiArRow('确认收款', '/ar/confirm-pay', { id, receivedOn })
  return true
}

/** 批量确认收款后端回读包 (ticket 05): 回读应收行 + 批次/回款记录 (转账总额不二次计入) */
interface ArConfirmPayBatchData {
  batchId: string
  updated: number
  receivedOn: string
  transferAmount: string
  totalAmount: string
  receivables: Receivable[]
}

/** 批量确认收款: 同一客户跨项目多张待收应收单一次实际到账日 + 合计核对本笔转账金额;
 *  API 轨 data.receivables 逐行重注; mock 轨本地置已回款并按各自项目独立推进。 */
export async function arConfirmPayBatch(
  ids: string[],
  receivedOn: string,
  transferAmount: string | number,
): Promise<Receivable[]> {
  if (!AR_ON) {
    const picked = ids.map((id) => RECEIVABLES.find((r) => r.id === id)).filter((r): r is Receivable => !!r)
    if (picked.length !== ids.length) throw new Error(MSG_AR_NOT_FOUND)
    const issue = receiptBatchIssue(picked, receivedOn, transferAmount)
    if (issue) throw new Error(issue)
    for (const r of picked) {
      r.state = '已回款'
      r.gotAt = receivedOn
      pushLog(r, '确认收款到账')
      arAdvanceProj(r.proj, PROJECT_STATES.invoiced, PROJECT_STATES.paid, 'AR 确认收款')
    }
    return picked
  }
  const data = unwrap(await post<Envelope<ArConfirmPayBatchData>>('/ar/confirm-pay-batch', {
    ids, receivedOn, transferAmount: String(transferAmount),
  }), '批量确认收款')
  const rows = Array.isArray(data.receivables) ? data.receivables.map(normalizeAr) : []
  for (const row of rows) applyArRow(row)
  return rows
}

/** 记录催收: dunning+1 + 留痕 (回显 UI 原站没有, 本仓照抄不加) */
export async function arDunning(id: string, way: string, note: string): Promise<boolean> {
  if (!AR_ON) {
    const r = RECEIVABLES.find((x) => x.id === id)
    if (!r) return false
    r.dunning += 1
    r.dunLogs.push({ at: nowStr(), who: sessionName(), way, note })
    pushLog(r, `记录催收 · ${way}`)
    return true
  }
  await apiArRow('记录催收', '/ar/dunning', { id, way, note })
  return true
}

/** 录入完成: 整理中→已录入, 补发票号与约定回款日 (API 轨非整理中由 AR-0003 上抛) */
export async function arFinishEntry(id: string, invoice: string, due: string): Promise<boolean> {
  if (!AR_ON) {
    const r = RECEIVABLES.find((x) => x.id === id)
    if (!r || r.state !== AR_STATES.pending) return false
    r.invoice = invoice
    r.due = due
    r.state = '已录入'
    pushLog(r, '录入完成, 进入回款跟踪')
    return true
  }
  await apiArRow('录入完成', '/ar/finish-entry', { id, invoice, due })
  return true
}

/** 上传客户结算单附件 (AR 侧「客户结算单」, 与供应商结算单两类单据); path = E5 落盘相对路径 */
export async function arUploadSettle(id: string, files: { name: string, size: number, path?: string }[]): Promise<boolean> {
  if (!AR_ON) {
    const r = RECEIVABLES.find((x) => x.id === id)
    if (!r || files.length === 0) return false
    for (const f of files) {
      r.settleFiles.push({ id: `AF${Date.now()}${r.settleFiles.length}`, name: f.name, size: f.size, at: nowStr() })
    }
    pushLog(r, `上传客户结算单 ${files.length} 个`)
    return true
  }
  await apiArRow('上传客户结算单', '/ar/upload-settle', { id, files: files.map((f) => ({ name: f.name, size: f.size, path: f.path ?? '' })) })
  return true
}

/** 客户累计应收 = 该客户全部 AR 单金额合计 */
export function customerAr(custId: string): number {
  return RECEIVABLES.filter((r) => r.customer === custId).reduce((s, r) => s + r.amount, 0)
}

/** 项目应收 = 该项目 AR 单中「已回款」合计 (原站口径: PMU446KKY 有 2 笔已录入 AR 但列表应收恒 0)。
 *  域边界从严刀 (2026-11-07) 自 projects.ts 迁入: 求和吃本域 RECEIVABLES, 与 customerAr 同侧 ——
 *  拆 projects⇄receivables 模块环 (项目域不反向 import 应收台账, 只剩 receivables → projects 单向) */
export function projectAr(id: string): number {
  return RECEIVABLES.filter((r) => r.proj === id && r.state === AR_STATES.paid).reduce((s, r) => s + r.amount, 0)
}
