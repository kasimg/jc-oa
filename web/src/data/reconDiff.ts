// 逐票结算开票差异数据层 (ticket 07) — GET /api/reconInvoiceDiffs 读端点 (读键 reconInvoiceDiffs) +
// POST /api/reconcile/diff-explain|diff-confirm|diff-recheck 写端点。
// 响应壳 {rows, hiddenColumns}; 行形状 = 服务端 ReconInvoiceDiffView (状态/进度/差额/快照/历史)。
// 服务端已按角色做范围与字段脱敏; 前端只做展示与回写。mock 轨按发票台账现算并可内存演示说明/确认/重核。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { listOf, numOrNull, objOf, str, unwrap, unwrapRow, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { moneyFixed } from '@/biz/decimal'
import { moneyDiff, moneyEqual, moneySum } from '@/biz/money'
import {
  RECON_CHECK_STATES,
  RECON_PROGRESS_STATES,
} from '@/biz/state-texts.gen'
import { INVOICES, type Invoice } from './invoices'

const RECON_DIFF_API_ON: boolean = domainOn('reconDiff')

interface ReconSnapshotDoc {
  docType: string
  docTypeText: string
  docId: string
  docCode: string
  docVersion: number | null
}

interface ReconSnapshotAmount {
  label: string
  field: string
  value: unknown
  sensitivity: string
  masked: boolean
}

export interface ReconSnapshot {
  trailId: string
  occurredOn: string
  operatedAt: string
  confirmedBy: string
  confirmedAt: string
  reason: string
  conclusion: string
  diff: string
  ruleVersion: string
  documents: ReconSnapshotDoc[]
  relations: unknown
  basis: unknown
  amounts: ReconSnapshotAmount[]
}

export interface ReconDiffEvent {
  id: string
  eventType: string
  eventText: string
  fromCheckStatus: string
  toCheckStatus: string
  fromProgressStatus: string
  toProgressStatus: string
  basisVersion: number | null
  note: string
  actorName: string
  at: string
}

export interface ReconInvoiceDiff {
  id: string
  invoiceId: string
  invoiceNo: string
  invoiceVersion: number | null
  issuedOn: string
  proj: string
  projectName: string
  customer: string
  customerName: string
  customerShort: string
  invoiceAmount: string
  linkedAmount: string
  diffAmount: string
  diffSide: string
  checkStatus: string
  progressStatus: string
  basisVersion: number | null
  linkedSettleIds: string[]
  explanation: string
  explainedBy: string
  explainedAt: string
  confirmedBy: string
  confirmedAt: string
  confirmedReason: string
  confirmedConclusion: string
  confirmedDiff: string
  snapshots: ReconSnapshot[]
  events: ReconDiffEvent[]
}

interface ReconDiffQuery {
  invoice?: string
  project?: string
  checkStatus?: string
  progressStatus?: string
}

function snapshotDocOf(raw: Record<string, unknown>): ReconSnapshotDoc {
  return {
    docType: str(raw.docType), docTypeText: str(raw.docTypeText), docId: str(raw.docId),
    docCode: str(raw.docCode), docVersion: numOrNull(raw.docVersion),
  }
}

function snapshotAmountOf(raw: Record<string, unknown>): ReconSnapshotAmount {
  return {
    label: str(raw.label), field: str(raw.field), value: raw.value ?? null,
    sensitivity: str(raw.sensitivity), masked: raw.masked === true,
  }
}

function snapshotOf(raw: Record<string, unknown>): ReconSnapshot {
  return {
    trailId: str(raw.trailId), occurredOn: str(raw.occurredOn), operatedAt: str(raw.operatedAt),
    confirmedBy: str(raw.confirmedBy), confirmedAt: str(raw.confirmedAt), reason: str(raw.reason),
    conclusion: str(raw.conclusion), diff: str(raw.diff), ruleVersion: str(raw.ruleVersion),
    documents: listOf<unknown>(raw.documents).map(objOf).filter((x): x is Record<string, unknown> => x !== null)
      .map(snapshotDocOf),
    relations: raw.relations ?? null, basis: raw.basis ?? null,
    amounts: listOf<unknown>(raw.amounts).map(objOf).filter((x): x is Record<string, unknown> => x !== null)
      .map(snapshotAmountOf),
  }
}

function eventOf(raw: Record<string, unknown>): ReconDiffEvent {
  return {
    id: str(raw.id), eventType: str(raw.eventType), eventText: str(raw.eventText),
    fromCheckStatus: str(raw.fromCheckStatus), toCheckStatus: str(raw.toCheckStatus),
    fromProgressStatus: str(raw.fromProgressStatus), toProgressStatus: str(raw.toProgressStatus),
    basisVersion: numOrNull(raw.basisVersion), note: str(raw.note), actorName: str(raw.actorName),
    at: str(raw.at),
  }
}

/** 后端/回读行 → 前端行 (缺键坏值兜底, 数组桶统一为空数组) */
export function reconDiffOf(raw: Record<string, unknown>): ReconInvoiceDiff {
  return {
    id: str(raw.id), invoiceId: str(raw.invoiceId), invoiceNo: str(raw.invoiceNo),
    invoiceVersion: numOrNull(raw.invoiceVersion), issuedOn: str(raw.issuedOn),
    proj: str(raw.proj), projectName: str(raw.projectName), customer: str(raw.customer),
    customerName: str(raw.customerName), customerShort: str(raw.customerShort),
    invoiceAmount: str(raw.invoiceAmount), linkedAmount: str(raw.linkedAmount),
    diffAmount: raw.diffAmount === undefined || raw.diffAmount === null ? '' : str(raw.diffAmount),
    diffSide: str(raw.diffSide), checkStatus: str(raw.checkStatus),
    progressStatus: str(raw.progressStatus), basisVersion: numOrNull(raw.basisVersion),
    linkedSettleIds: listOf<unknown>(raw.linkedSettleIds).map(str).filter(Boolean),
    explanation: str(raw.explanation), explainedBy: str(raw.explainedBy), explainedAt: str(raw.explainedAt),
    confirmedBy: str(raw.confirmedBy), confirmedAt: str(raw.confirmedAt),
    confirmedReason: str(raw.confirmedReason), confirmedConclusion: str(raw.confirmedConclusion),
    confirmedDiff: str(raw.confirmedDiff),
    snapshots: listOf<unknown>(raw.snapshots).map(objOf)
      .filter((x): x is Record<string, unknown> => x !== null).map(snapshotOf),
    events: listOf<unknown>(raw.events).map(objOf)
      .filter((x): x is Record<string, unknown> => x !== null).map(eventOf),
  }
}

function queryString(q: ReconDiffQuery): string {
  const qs = new URLSearchParams()
  for (const key of ['invoice', 'project', 'checkStatus', 'progressStatus'] as const) {
    const v = (q[key] ?? '').trim()
    if (v) qs.set(key, v)
  }
  const s = qs.toString()
  return s ? `?${s}` : ''
}

/** 单票差异行 (发票详情抽屉用; 无行/整键不发返回 null) */
export async function readInvoiceDiff(invoiceId: string): Promise<ReconInvoiceDiff | null> {
  if (!RECON_DIFF_API_ON) return mockRowOfInvoice(invoiceId)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
    `/reconInvoiceDiffs${queryString({ invoice: invoiceId })}`), '读取结算开票差异')
  const rows = Array.isArray(shell.rows) ? shell.rows.map(reconDiffOf) : []
  return rows[0] ?? null
}

/** 逐票差异行集 (异常中心/后续读面复用) */
export async function readReconDiffs(query: ReconDiffQuery = {}): Promise<ReconInvoiceDiff[]> {
  if (!RECON_DIFF_API_ON) return mockRows(query)
  const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
    `/reconInvoiceDiffs${queryString(query)}`), '读取结算开票差异')
  return Array.isArray(shell.rows) ? shell.rows.map(reconDiffOf) : []
}

/** 填写差异说明 (商务/财务): 待确认 → 处理中 */
export async function explainReconDiff(invoiceId: string, note: string): Promise<ReconInvoiceDiff> {
  if (!RECON_DIFF_API_ON) return mockExplain(invoiceId, note)
  const env = await post<Envelope<Record<string, unknown>>>('/reconcile/diff-explain',
    { invoiceId, note })
  return reconDiffOf(unwrapRow(env, '填写差异说明', '核对记录不存在'))
}

/** 财务确认差异: 校验核对依据版本, 过期抛出提示查看最新内容并重新核对 */
export async function confirmReconDiff(invoiceId: string, basisVersion: number, reason: string,
  conclusion: string): Promise<ReconInvoiceDiff> {
  if (!RECON_DIFF_API_ON) return mockConfirm(invoiceId, basisVersion, reason, conclusion)
  const env = await post<Envelope<Record<string, unknown>>>('/reconcile/diff-confirm',
    { invoiceId, basisVersion, reason, conclusion })
  return reconDiffOf(unwrapRow(env, '确认差异', '核对记录不存在'))
}

/** 重新核对单票差异 */
export async function recheckReconDiff(invoiceId: string): Promise<ReconInvoiceDiff> {
  if (!RECON_DIFF_API_ON) return mockRecheck(invoiceId)
  const env = await post<Envelope<Record<string, unknown>>>('/reconcile/diff-recheck', { invoiceId })
  return reconDiffOf(unwrapRow(env, '重新核对', '核对记录不存在'))
}

// ───────────────────────── mock 轨 (仅 VITE_API_DOMAINS=mock 幽灵降轨) ─────────────────────────

/** mock 轨差异缓存 (发票 id/票号 → 当前状态行) */
export const MOCK_RECON_DIFFS = reactive<Record<string, ReconInvoiceDiff>>({})
const MOCK_BASIS: Record<string, string> = {}

function invoiceByIdOrNo(key: string): Invoice | undefined {
  return INVOICES.find((v) => v.dir === '销项' && (v.id === key || v.no === key))
}

function mockBasisOf(inv: Invoice): string {
  const links = [...(inv.links ?? [])].sort((a, b) => a.settleId.localeCompare(b.settleId))
  return [`I:${inv.id ?? inv.no}:v${inv.version ?? 1}:${moneyFixed(inv.amount)}`,
    ...links.map((l) => `S:${l.settleId}:${moneyFixed(l.settleAmount || l.linkAmount)}`)].join('|')
}

function mockCalc(inv: Invoice): { linked: string, diff: string, side: string, check: string, progress: string } {
  const links = inv.links ?? []
  const invoiceAmount = moneyFixed(inv.amount)
  if (!links.length) {
    return { linked: '0.00', diff: '', side: '', check: RECON_CHECK_STATES.pendingLink,
      progress: RECON_PROGRESS_STATES.todo }
  }
  const linked = moneyFixed(moneySum(links.map((l) => l.settleAmount || l.linkAmount || 0)))
  const diff = moneyDiff(linked, invoiceAmount)
  if (moneyEqual(linked, invoiceAmount)) {
    return { linked, diff, side: RECON_CHECK_STATES.matched, check: RECON_CHECK_STATES.matched,
      progress: '' }
  }
  const side = diff.startsWith('-') ? '开票较高' : '结算较高'
  return { linked, diff, side, check: RECON_CHECK_STATES.toConfirm,
    progress: RECON_PROGRESS_STATES.pending }
}

function mockDerived(inv: Invoice): ReconInvoiceDiff {
  const c = mockCalc(inv)
  const key = inv.id ?? inv.no
  return {
    id: `mock-diff-${key}`, invoiceId: key, invoiceNo: inv.no, invoiceVersion: inv.version ?? 1,
    issuedOn: inv.date, proj: inv.proj, projectName: inv.proj, customer: inv.customer,
    customerName: inv.customerShort ?? inv.customer, customerShort: inv.customerShort ?? '',
    invoiceAmount: moneyFixed(inv.amount), linkedAmount: c.linked, diffAmount: c.diff,
    diffSide: c.side, checkStatus: c.check, progressStatus: c.progress, basisVersion: 1,
    linkedSettleIds: (inv.links ?? []).map((l) => l.settleId), explanation: '', explainedBy: '',
    explainedAt: '', confirmedBy: '', confirmedAt: '', confirmedReason: '', confirmedConclusion: '',
    confirmedDiff: '', snapshots: [], events: [],
  }
}

function mockRefresh(inv: Invoice): ReconInvoiceDiff {
  const key = inv.id ?? inv.no
  const existing = MOCK_RECON_DIFFS[key]
  const basis = mockBasisOf(inv)
  if (!existing) {
    const row = mockDerived(inv)
    MOCK_BASIS[key] = basis
    MOCK_RECON_DIFFS[key] = row
    return row
  }
  if (MOCK_BASIS[key] === basis) return existing
  const derived = mockDerived(inv)
  const wasException = existing.checkStatus === RECON_CHECK_STATES.toConfirm
    || existing.checkStatus === RECON_CHECK_STATES.confirmed
  const next: ReconInvoiceDiff = {
    ...existing,
    invoiceVersion: derived.invoiceVersion, invoiceAmount: derived.invoiceAmount,
    linkedAmount: derived.linkedAmount, diffAmount: derived.diffAmount, diffSide: derived.diffSide,
    linkedSettleIds: derived.linkedSettleIds, basisVersion: (existing.basisVersion ?? 1) + 1,
    checkStatus: derived.checkStatus,
    progressStatus: derived.checkStatus === RECON_CHECK_STATES.matched
      ? (wasException ? RECON_PROGRESS_STATES.resolved : '') : derived.progressStatus,
    explanation: derived.checkStatus === RECON_CHECK_STATES.toConfirm && existing.checkStatus === RECON_CHECK_STATES.toConfirm ? existing.explanation : '',
    confirmedBy: '', confirmedAt: '', confirmedReason: '', confirmedConclusion: '', confirmedDiff: '',
  }
  MOCK_BASIS[key] = basis
  MOCK_RECON_DIFFS[key] = next
  return next
}

function mockRowOfInvoice(invoiceId: string): ReconInvoiceDiff | null {
  const inv = invoiceByIdOrNo(invoiceId)
  return inv ? mockRefresh(inv) : MOCK_RECON_DIFFS[invoiceId] ?? null
}

function mockRows(q: ReconDiffQuery): ReconInvoiceDiff[] {
  const out: ReconInvoiceDiff[] = []
  for (const inv of INVOICES) {
    if (inv.dir !== '销项') continue
    const row = mockRefresh(inv)
    if (q.invoice && row.invoiceId !== q.invoice && row.invoiceNo !== q.invoice) continue
    if (q.project && row.proj !== q.project) continue
    if (q.checkStatus && row.checkStatus !== q.checkStatus) continue
    if (q.progressStatus && row.progressStatus !== q.progressStatus) continue
    out.push(row)
  }
  return out
}

function mockRequireRow(invoiceId: string): ReconInvoiceDiff {
  const row = mockRowOfInvoice(invoiceId)
  if (!row) throw new Error('核对记录不存在，请重新核对')
  return row
}

function mockEvent(row: ReconInvoiceDiff, eventType: string, eventText: string, fromCheck: string,
  fromProgress: string, note: string, actor: string): ReconDiffEvent {
  return {
    id: `mock-ev-${Date.now()}-${row.events.length}`, eventType, eventText,
    fromCheckStatus: fromCheck, toCheckStatus: row.checkStatus, fromProgressStatus: fromProgress,
    toProgressStatus: row.progressStatus, basisVersion: row.basisVersion,
    note, actorName: actor, at: new Date().toISOString().slice(0, 19).replace('T', ' '),
  }
}

function mockExplain(invoiceId: string, note: string): ReconInvoiceDiff {
  const row = mockRequireRow(invoiceId)
  if (!note.trim()) throw new Error('请填写差异说明')
  if (row.checkStatus !== RECON_CHECK_STATES.toConfirm) {
    throw new Error('当前状态不能填写差异说明（仅待确认差异可补充说明）')
  }
  const fromProgress = row.progressStatus
  const next: ReconInvoiceDiff = {
    ...row, progressStatus: RECON_PROGRESS_STATES.inProgress, explanation: note.trim(),
    explainedBy: '演示账号', explainedAt: new Date().toISOString().slice(0, 19).replace('T', ' '),
  }
  next.events = [...row.events, mockEvent(next, 'EXPLAIN', '补充差异说明', row.checkStatus,
    fromProgress, note.trim(), '演示账号')]
  const key = row.invoiceId
  MOCK_RECON_DIFFS[key] = next
  return next
}

function mockSnapshotOf(row: ReconInvoiceDiff, reason: string, conclusion: string): ReconSnapshot {
  const now = new Date().toISOString().slice(0, 19).replace('T', ' ')
  return {
    trailId: `mock-snap-${Date.now()}`, occurredOn: now.slice(0, 10), operatedAt: now,
    confirmedBy: '演示财务', confirmedAt: now, reason, conclusion, diff: row.diffAmount,
    ruleVersion: 'RECON_DIFF_V1',
    documents: [{ docType: 'sales_invoice', docTypeText: '销项发票', docId: row.invoiceId,
      docCode: row.invoiceNo, docVersion: row.invoiceVersion }],
    relations: row.linkedSettleIds.map((id) => ({ settleId: id })),
    basis: { formula: '结算开票差额 = 关联客户结算含税金额合计 − 发票价税合计' },
    amounts: [
      { label: '发票价税合计', field: 'invoiceAmount', value: row.invoiceAmount, sensitivity: 'AMOUNT', masked: false },
      { label: '关联客户结算含税合计', field: 'linkedAmount', value: row.linkedAmount, sensitivity: 'AMOUNT', masked: false },
      { label: '结算开票差额', field: 'diffAmount', value: row.diffAmount, sensitivity: 'AMOUNT', masked: false },
    ],
  }
}

function mockConfirm(invoiceId: string, basisVersion: number, reason: string,
  conclusion: string): ReconInvoiceDiff {
  const row = mockRequireRow(invoiceId)
  if (basisVersion !== row.basisVersion) {
    throw new Error('核对依据已变化，请查看最新内容并重新核对后再确认')
  }
  if (row.checkStatus !== RECON_CHECK_STATES.toConfirm) {
    throw new Error('当前没有待确认的结算开票差异，不能确认')
  }
  if (!reason.trim()) throw new Error('请填写差异确认原因')
  const finalConclusion = conclusion.trim() || '接受差异'
  const now = new Date().toISOString().slice(0, 19).replace('T', ' ')
  const snap = mockSnapshotOf(row, reason.trim(), finalConclusion)
  const next: ReconInvoiceDiff = {
    ...row, checkStatus: RECON_CHECK_STATES.confirmed, progressStatus: RECON_PROGRESS_STATES.confirmed,
    confirmedBy: '演示财务', confirmedAt: now, confirmedReason: reason.trim(),
    confirmedConclusion: finalConclusion, confirmedDiff: row.diffAmount,
    snapshots: [...row.snapshots, snap],
  }
  next.events = [...row.events, mockEvent(next, 'CONFIRM', '财务确认差异', row.checkStatus,
    row.progressStatus, reason.trim(), '演示财务')]
  MOCK_RECON_DIFFS[row.invoiceId] = next
  return next
}

function mockRecheck(invoiceId: string): ReconInvoiceDiff {
  const inv = invoiceByIdOrNo(invoiceId)
  return inv ? mockRefresh(inv) : mockRequireRow(invoiceId)
}
