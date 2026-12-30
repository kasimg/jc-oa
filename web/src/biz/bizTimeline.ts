// 业务时间线展示口径纯函数 (ticket 02): 事件/单据类型筛选项、展示文案、脱敏值渲染、
// 原单据跳转落点与变更/快照行视图组装。规则全在 biz 层 (数据由调用方传入), 视图只做渲染。
// 选项文案与服务端 TrailKindEnum / TrailDocTypeEnum 同步 (码相同, 中文同源); 行内文案仍以服务端下发为准。
import type {
  TimelineFieldDiff,
  TimelineRow,
  TimelineSnapshotAmount,
} from '@/data/bizTimeline'

interface TimelineOption {
  v: string
  t: string
}

/** 四类留痕事件筛选项 (服务端 TrailKindEnum) */
export const TIMELINE_KIND_OPTIONS: TimelineOption[] = [
  { v: 'SOURCE_DOC', t: '原始凭证及识别结果' },
  { v: 'FIELD_CHANGE', t: '字段变更' },
  { v: 'STATUS_CHANGE', t: '状态流转' },
  { v: 'CONFIRM_SNAPSHOT', t: '对账确认快照' },
]

/** 单据类型筛选项 (服务端 TrailDocTypeEnum) */
export const TIMELINE_DOC_TYPE_OPTIONS: TimelineOption[] = [
  { v: 'customer_settlement', t: '客户结算' },
  { v: 'sales_invoice', t: '销项发票' },
  { v: 'receivable', t: '应收单' },
  { v: 'receipt', t: '客户回款' },
  { v: 'settle_apply', t: '结算申请' },
  { v: 'settle_bill', t: '结算单' },
  { v: 'settle_payment', t: '供应商付款' },
  { v: 'reconcile_diff', t: '结算开票差异' },
  { v: 'reconcile_confirm', t: '对账确认' },
]

/** 事件类型色档 (OaTable badge tone) */
export function timelineKindTone(kind: string): string {
  if (kind === 'SOURCE_DOC') return 'info'
  if (kind === 'FIELD_CHANGE') return 'warn'
  if (kind === 'STATUS_CHANGE') return 'teal'
  if (kind === 'CONFIRM_SNAPSHOT') return 'up'
  return 'mute'
}

/** 关键字段敏感分类文案 (服务端 TrailSensitivityEnum) */
export function timelineSensitivityText(code: string): string {
  if (code === 'AMOUNT') return '金额'
  if (code === 'TIME_ATTRIBUTION') return '时间归属'
  if (code === 'PROJECT_ATTRIBUTION') return '项目归属'
  if (code === 'NONE') return '非关键'
  return code
}

/** 任意值 → 可读文本 (对象/数组走缩进 JSON; 空值出 —) */
export function timelineValueText(value: unknown): string {
  if (value === null || value === undefined || value === '') return '—'
  if (typeof value === 'string') return value
  if (typeof value === 'number' || typeof value === 'boolean') return String(value)
  try {
    return JSON.stringify(value, null, 2)
  } catch {
    return '—'
  }
}

/** 脱敏值: 服务端 HIDE 置 null / MASK 置占位; masked=true 且空值显「已隐藏」 */
export function maskedValueText(value: unknown, masked: boolean): string {
  if (masked && (value === null || value === undefined || value === '')) return '已隐藏'
  return timelineValueText(value)
}

/** 业务发生日: 缺失出「待核实」(与操作时间分列) */
export function timelineOccurredText(row: Pick<TimelineRow, 'occurredOn'>): string {
  return row.occurredOn || '待核实'
}

interface DocLike {
  docType?: string
  docTypeText?: string
  docId?: string
  docCode?: string
  docVersion?: number | null
}

/** 单据身份文案: 类型 + 单号 (+ 版本) */
export function timelineDocText(row: DocLike): string {
  const type = row.docTypeText || row.docType || '单据'
  const code = row.docCode || row.docId || '—'
  return row.docVersion == null ? `${type} ${code}` : `${type} ${code}（v${row.docVersion}）`
}

/** 项目文案: 项目名（编号） */
export function timelineProjectText(row: Pick<TimelineRow, 'projectName' | 'projectCode'>): string {
  if (row.projectName && row.projectCode) return `${row.projectName}（${row.projectCode}）`
  return row.projectName || row.projectCode || ''
}

/**
 * 原单据落点 (可定位既有页面时给出; 对账差异/确认等暂无原单页返回 null, 详情仍展示原单身份)。
 * 结算申请/结算单走既有 ?id= / ?billId= 深链 (单号 = docCode, 与 /settle 消费口径一致)。
 */
export function timelineDocLink(row: Pick<TimelineRow, 'docType' | 'docCode'>): string | null {
  if (row.docType === 'sales_invoice') return '/invoices'
  if (row.docType === 'receivable' || row.docType === 'receipt') return '/ar'
  if (row.docType === 'customer_settlement') return '/projects'
  if (row.docType === 'settle_apply') {
    return row.docCode ? `/settle?id=${encodeURIComponent(row.docCode)}` : '/settle'
  }
  if (row.docType === 'settle_bill') {
    return row.docCode ? `/settle?billId=${encodeURIComponent(row.docCode)}` : '/settle?tab=bill'
  }
  if (row.docType === 'settle_payment') return '/settle?tab=bill'
  return null
}

interface TimelineChangeView {
  key: string
  label: string
  field: string
  before: string
  after: string
  sensitivity: string
  masked: boolean
}

/** 字段变更前后值视图 (脱敏字段不还原原值; sensitivity 出中文) */
export function timelineChangeViews(changes: readonly TimelineFieldDiff[]): TimelineChangeView[] {
  return changes.map((c, i) => ({
    key: `${c.field}-${i}`,
    label: c.label || c.field || '字段',
    field: c.field,
    before: maskedValueText(c.before, c.masked),
    after: maskedValueText(c.after, c.masked),
    sensitivity: timelineSensitivityText(c.sensitivity),
    masked: c.masked,
  }))
}

interface TimelineSnapshotAmountView {
  key: string
  label: string
  field: string
  value: string
  sensitivity: string
  masked: boolean
}

/** 快照金额项视图 (脱敏项显占位/已隐藏; sensitivity 出中文) */
export function timelineSnapshotAmountViews(amounts: readonly TimelineSnapshotAmount[]): TimelineSnapshotAmountView[] {
  return amounts.map((a, i) => ({
    key: `${a.field}-${i}`,
    label: a.label || a.field || '金额项',
    field: a.field,
    value: maskedValueText(a.value, a.masked),
    sensitivity: timelineSensitivityText(a.sensitivity),
    masked: a.masked,
  }))
}
