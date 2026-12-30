// 统一业务时间线数据层 (ticket 02) — GET /api/bizTimeline 读端点 (读键 bizTimeline):
// 支持按项目/单据/单据类型/操作人/时间范围/事件类型筛选; 响应壳 {rows, hiddenColumns},
// 行形状 = 服务端 TimelineRowView (四类留痕: 原始凭证及识别结果 / 字段变更 / 状态流转 / 对账确认快照)。
// 服务端已按角色做可见范围与字段脱敏 (供应商白名单、客户敏感侧过滤、金额 HIDE/MASK), 前端只负责展示。
// 本域无 mock 种子 (时间线来自真实业务留痕); mock 轨零网络、初始空。失败挂 BOOT_ERRORS 由页面警示条重试;
// 并发查询用 reqSeq 只认最后一次 (晚到响应丢弃)。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { BOOT_ERRORS, bootErrorText, listOf, logHydrate, numOrNull, objOf, str, unwrap, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

const BOOT_TAG = 'bizTimeline'

export const BIZ_TIMELINE_API_ON: boolean = domainOn('bizTimeline')

/** 时间线查询条件 (空串 = 不筛选) */
export interface TimelineFilters {
  project: string
  doc: string
  docType: string
  operator: string
  from: string
  to: string
  event: string
}

export const EMPTY_TIMELINE_FILTERS: TimelineFilters = {
  project: '',
  doc: '',
  docType: '',
  operator: '',
  from: '',
  to: '',
  event: '',
}

export interface TimelineFieldDiff {
  field: string
  label: string
  sensitivity: string
  before: unknown
  after: unknown
  masked: boolean
}

interface TimelineStatus {
  fromStatus: string
  toStatus: string
}

interface TimelineAttachment {
  id: string
  name: string
  size: number | null
  type: string
  path: string
}

export interface TimelineSourceDoc {
  attachments: TimelineAttachment[]
  ocrRaw: unknown
  confirmed: unknown
  diff: unknown
}

interface TimelineSnapshotDoc {
  docType: string
  docTypeText: string
  docId: string
  docCode: string
  docVersion: number | null
}

export interface TimelineSnapshotAmount {
  label: string
  field: string
  value: unknown
  sensitivity: string
  masked: boolean
}

interface TimelineSnapshot {
  documents: TimelineSnapshotDoc[]
  relations: unknown
  basis: unknown
  ruleVersion: string
  amounts: TimelineSnapshotAmount[]
  diff: string
  conclusion: string
  confirmedBy: string
  confirmedAt: string
}

export interface TimelineRow {
  id: string
  kind: string
  kindText: string
  action: string
  actionText: string
  docType: string
  docTypeText: string
  docId: string
  docCode: string
  docVersion: number | null
  projectCode: string
  projectName: string
  projectCodes: string[]
  supplierCode: string
  supplierName: string
  occurredOn: string
  operatedAt: string
  actorName: string
  source: string
  sourceText: string
  reason: string
  changes: TimelineFieldDiff[]
  status: TimelineStatus | null
  sourceDoc: TimelineSourceDoc | null
  snapshot: TimelineSnapshot | null
}

export const BIZ_TIMELINE_ROWS = reactive<TimelineRow[]>([])

function mapObjects<T>(v: unknown, fn: (raw: Record<string, unknown>) => T): T[] {
  const out: T[] = []
  for (const item of listOf<unknown>(v)) {
    const raw = objOf(item)
    if (raw) out.push(fn(raw))
  }
  return out
}

function diffOf(raw: Record<string, unknown>): TimelineFieldDiff {
  return {
    field: str(raw.field),
    label: str(raw.label),
    sensitivity: str(raw.sensitivity),
    before: raw.before ?? null,
    after: raw.after ?? null,
    masked: raw.masked === true,
  }
}

function statusOf(raw: Record<string, unknown>): TimelineStatus {
  return { fromStatus: str(raw.fromStatus), toStatus: str(raw.toStatus) }
}

function attachOf(raw: Record<string, unknown>): TimelineAttachment {
  return {
    id: str(raw.id),
    name: str(raw.name),
    size: numOrNull(raw.size),
    type: str(raw.type),
    path: str(raw.path),
  }
}

function sourceOf(raw: Record<string, unknown>): TimelineSourceDoc {
  return {
    attachments: mapObjects(raw.attachments, attachOf),
    ocrRaw: raw.ocrRaw ?? null,
    confirmed: raw.confirmed ?? null,
    diff: raw.diff ?? null,
  }
}

function snapshotDocOf(raw: Record<string, unknown>): TimelineSnapshotDoc {
  return {
    docType: str(raw.docType),
    docTypeText: str(raw.docTypeText),
    docId: str(raw.docId),
    docCode: str(raw.docCode),
    docVersion: numOrNull(raw.docVersion),
  }
}

function snapshotAmountOf(raw: Record<string, unknown>): TimelineSnapshotAmount {
  return {
    label: str(raw.label),
    field: str(raw.field),
    value: raw.value ?? null,
    sensitivity: str(raw.sensitivity),
    masked: raw.masked === true,
  }
}

function snapshotOf(raw: Record<string, unknown>): TimelineSnapshot {
  return {
    documents: mapObjects(raw.documents, snapshotDocOf),
    relations: raw.relations ?? null,
    basis: raw.basis ?? null,
    ruleVersion: str(raw.ruleVersion),
    amounts: mapObjects(raw.amounts, snapshotAmountOf),
    diff: str(raw.diff),
    conclusion: str(raw.conclusion),
    confirmedBy: str(raw.confirmedBy),
    confirmedAt: str(raw.confirmedAt),
  }
}

/** 后端 TimelineRowView → 前端行 (逐键归一; 四类详情桶缺省为 []/null) */
export function timelineRowOf(raw: Record<string, unknown>): TimelineRow {
  const status = objOf(raw.status)
  const source = objOf(raw.sourceDoc)
  const snapshot = objOf(raw.snapshot)
  return {
    id: str(raw.id),
    kind: str(raw.kind),
    kindText: str(raw.kindText),
    action: str(raw.action),
    actionText: str(raw.actionText),
    docType: str(raw.docType),
    docTypeText: str(raw.docTypeText),
    docId: str(raw.docId),
    docCode: str(raw.docCode),
    docVersion: numOrNull(raw.docVersion),
    projectCode: str(raw.projectCode),
    projectName: str(raw.projectName),
    projectCodes: listOf<unknown>(raw.projectCodes).map(str).filter(Boolean),
    supplierCode: str(raw.supplierCode),
    supplierName: str(raw.supplierName),
    occurredOn: str(raw.occurredOn),
    operatedAt: str(raw.operatedAt),
    actorName: str(raw.actorName),
    source: str(raw.source),
    sourceText: str(raw.sourceText),
    reason: str(raw.reason),
    changes: mapObjects(raw.changes, diffOf),
    status: status ? statusOf(status) : null,
    sourceDoc: source ? sourceOf(source) : null,
    snapshot: snapshot ? snapshotOf(snapshot) : null,
  }
}

/** 查询条件 → URL 查询串 (空条件不落键; 中文字面量由 URLSearchParams 编码) */
export function timelineQueryString(filters: Partial<TimelineFilters> = {}): string {
  const qs = new URLSearchParams()
  for (const key of ['project', 'doc', 'docType', 'operator', 'from', 'to', 'event'] as const) {
    const v = (filters[key] ?? '').trim()
    if (v) qs.set(key, v)
  }
  const s = qs.toString()
  return s ? `?${s}` : ''
}

const loadSeq = reqSeq()

/** 按当前筛选拉时间线 (真轨才发请求; 失败挂 BOOT_ERRORS, 不抛; 晚到响应丢弃) */
export async function loadBizTimeline(filters: Partial<TimelineFilters> = {}): Promise<void> {
  if (!BIZ_TIMELINE_API_ON) return
  const seq = loadSeq.next()
  try {
    const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>(
      `/bizTimeline${timelineQueryString(filters)}`), '读取业务时间线')
    if (!loadSeq.isLatest(seq)) return
    delete BOOT_ERRORS[BOOT_TAG]
    if (!Array.isArray(shell.rows)) return
    BIZ_TIMELINE_ROWS.splice(0, BIZ_TIMELINE_ROWS.length, ...shell.rows.map(timelineRowOf))
  } catch (e) {
    if (!loadSeq.isLatest(seq)) return
    BOOT_ERRORS[BOOT_TAG] = bootErrorText(e)
    logHydrate(BOOT_TAG, e)
  }
}
