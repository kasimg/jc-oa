// 询报价记录展示口径 (ticket 03): 状态码/文案只引 state-texts.gen (C1 单源, 不 re-export),
// 动作可用性纯函数 (真闸仍在服务端写闸与状态闸).
import { INQUIRY_STATES } from '@/biz/state-texts.gen'
import type { InquiryRow } from '@/data/inquiries'

/** 状态码 (inquiry_quote.status, V383: 0 跟进中 / 1 已成交 / 2 未成交) */
const INQUIRY_STATUS = {
  open: 0,
  won: 1,
  lost: 2,
} as const

/** 表单上限 (与后端 InquiryConstants 同值; 仅前端输入薄预检) */
export const INQUIRY_ATTACH_MAX = 5
export const INQUIRY_CONDITION_MAX = 20
export const INQUIRY_RAW_NOTE_MAX = 2000
export const INQUIRY_LOST_REASON_MAX = 500

/** 状态筛选选项 (服务端 state-texts inquiry.status 同源) */
export const INQUIRY_STATUS_OPTIONS = [
  { v: String(INQUIRY_STATUS.open), t: INQUIRY_STATES.open },
  { v: String(INQUIRY_STATUS.won), t: INQUIRY_STATES.won },
  { v: String(INQUIRY_STATUS.lost), t: INQUIRY_STATES.lost },
]

export function inquiryStatusTone(status: number): string {
  if (status === INQUIRY_STATUS.won) return 'teal'
  if (status === INQUIRY_STATUS.lost) return 'mute'
  return 'info'
}

/** 已成交(已关联项目)不可标记未成交; 其余状态允许 */
export function inquiryCanLost(row: InquiryRow): boolean {
  return row.status !== INQUIRY_STATUS.won
}

/** 只有跟进中才能成交关联项目 (未成交/已关联不可重复关联) */
export function inquiryCanLink(row: InquiryRow): boolean {
  return row.status === INQUIRY_STATUS.open
}

/** 结构化计价条件展示文案 */
export function inquiryConditionsText(row: InquiryRow): string {
  return row.conditions
    .map((c) => (c.value ? `${c.name}：${c.value}` : c.name))
    .join('；')
}

export function inquiryProjectText(row: InquiryRow): string {
  if (!row.projectCode) return '—'
  return row.projectName ? `${row.projectCode} · ${row.projectName}` : row.projectCode
}
