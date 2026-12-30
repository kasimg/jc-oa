// 入职登记链接数据层 — 待入职行「登记链接」抽屉单源
// 契约照后端实装 (server com.jc.oa.hros.personnel.controller.PersonnelIntentController):
//   写 POST /api/personnel/intent/entry-link {id} → {employeeId, token, path, expiresAt, submittedAt}
//     (未提交且未过期的链接复用; 已提交的也照样回, 便于 HR 回看; 仅待入职 -1 可生成, 否则 PER-1050);
//   读 GET /api/personnel/intent/entry-submission?id= → data.rows 0~1 行
//     {state: submitted, submittedAt, fields, blockRows} (未提交回空行集)。
// 登记链接地址前端拼: 入职登记页在主站公开路由 /entry/:token, 缺省同站 origin
// (VITE_ENTRY_BASE 可覆盖)。
// 失败一律 throw 后端原句 (红线 A9), 视图只经 submitWithToast/readWithToast 收口。
import { get, post } from '@/api/http'
import { assertApiOn, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'

const PERSONNEL_ENTRY_LINK_API_ON: boolean = domainOn('personnel')

/** 链接与提交状态 (LocalDateTime 原样字符串, 展示层截分钟) */
export interface EntryLink {
  employeeId: string
  token: string
  path: string
  expiresAt: string
  submittedAt: string
}

export interface EntrySubmission {
  state: string
  submittedAt: string
  fields: Record<string, string>
  blockRows: Record<string, Record<string, string>[]>
}

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}

function strMap(raw: unknown): Record<string, string> {
  const out: Record<string, string> = {}
  if (!raw || typeof raw !== 'object') return out
  for (const [k, v] of Object.entries(raw as Record<string, unknown>)) out[k] = text(v)
  return out
}

function strMapOfRows(raw: unknown): Record<string, Record<string, string>[]> {
  const out: Record<string, Record<string, string>[]> = {}
  if (!raw || typeof raw !== 'object') return out
  for (const [k, v] of Object.entries(raw as Record<string, unknown>)) {
    out[k] = Array.isArray(v)
      ? v.map((row) => strMap(row))
      : []
  }
  return out
}

/** 生成或复用登记链接 (待入职专享; 已提交也返回, 便于回看) */
export async function createOrReuseEntryLink(employeeId: string): Promise<EntryLink> {
  assertApiOn(PERSONNEL_ENTRY_LINK_API_ON, '待入职池', '生成登记链接')
  if (!employeeId) throw new Error('缺少员工 id')
  const env = await post<Envelope<Record<string, unknown>>>('/personnel/intent/entry-link', { id: employeeId })
  const raw = unwrap(env, '生成登记链接')
  return {
    employeeId: text(raw.employeeId),
    token: text(raw.token),
    path: text(raw.path),
    expiresAt: text(raw.expiresAt),
    submittedAt: text(raw.submittedAt),
  }
}

/** 读登记表提交内容 (未提交回 null) */
export async function loadEntrySubmission(employeeId: string): Promise<EntrySubmission | null> {
  assertApiOn(PERSONNEL_ENTRY_LINK_API_ON, '待入职池', '读取登记表提交内容')
  const env = await get<Envelope<Record<string, unknown>>>(
    `/personnel/intent/entry-submission?id=${encodeURIComponent(employeeId)}`,
  )
  const data = unwrap(env, '读取登记表提交内容')
  const rows = data.rows
  const first = Array.isArray(rows) ? rows[0] : rows
  if (!first || typeof first !== 'object') return null
  const row = first as Record<string, unknown>
  return {
    state: text(row.state),
    submittedAt: text(row.submittedAt),
    fields: strMap(row.fields),
    blockRows: strMapOfRows(row.blockRows),
  }
}

/** 登记链接基址 (2026-11-05 员工门户并入刀): 入职登记页已落主站公开路由 /entry/:token,
 *  缺省 = 当前站点 origin (同站直达); VITE_ENTRY_BASE 可覆盖 (跨站部署兜底)。 */
function portalBase(): string {
  const configured = String(import.meta.env.VITE_ENTRY_BASE ?? '').trim()
  if (configured) return configured.replace(/\/+$/, '')
  if (typeof window === 'undefined') return ''
  return window.location.origin
}

/** 完整登记链接 (path 由后端给, 门户基址由前端拼) */
export function entryLinkUrl(link: EntryLink): string {
  if (!link.path) return ''
  return `${portalBase()}${link.path}`
}

/** 保存二维码图片文件名 (纯二维码 PNG): 姓名非法字符换 _，无姓名回退员工编号，仍空回退「员工」 */
export function entryQrFileName(employeeName: string, employeeId: string): string {
  const clean = (value: string): string => value
    .trim()
    .replace(/[\\/:*?"<>|]+/g, '_')
    .replace(/^_+|_+$/g, '')
  const who = clean(employeeName) || clean(employeeId) || '员工'
  return `入职登记二维码-${who}.png`
}
