// 入职登记表自助填报数据层（2026-11-05 员工门户并入刀, 自仓根 portal/src/data/entryForm.ts 平移）—
// /entry/:token 匿名页单源。
// 契约照后端实装 (server com.jc.oa.hros.personnel.controller.PersonnelEntryPortalController):
//   GET  /api/portal/entry/{token} → data = {state, employeeName, expiresAt, submittedAt,
//        blocks[], fields{}, blockRows{}, options{}}; state = valid/submitted/expired/invalid。
//   POST /api/portal/entry/{token} → data = {submittedAt, employeeName}; 业务失败走信封 code
//        (PER-1084 无效 / PER-1085 过期 / PER-1086 已提交 / PER-1087 必填 / PER-1079 格式),
//        本层把 code≠OK 折 Error(后端原句), 视图显式上屏 (红线 A9)。
// 匿名口径: 链接 token 即凭证, 无会话 Cookie; 页面路由 meta.public = true。
import { get, post } from '@/api/http'
import { unwrap, type Envelope } from '@/data/helpers'

/** Long 键全局序列化口径 (后端 Jackson 定): 展示/比较一律吃字符串 (data 层本地样板, 同 numOr 先例) */
function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}

/** 下拉/单选项 (value 原样回传, label 供展示) */
export interface EntryOption {
  value: string
  label: string
}

/** 字段项 (后端 EntrySignFieldItemView 投影) */
export interface EntryFieldItem {
  fieldKey: string
  title: string
  fieldType: number
  required: boolean
  readonly: boolean
  placeholder: string
  order: number
}

/** 分块 (title = 中文段名; multiple = 该段可多行) */
export interface EntryFieldBlock {
  sort: number
  title: string
  multiple: boolean
  items: EntryFieldItem[]
}

/** 链接状态四态 */
type EntryState = 'valid' | 'submitted' | 'expired' | 'invalid'

/** 表单回面 (多行段键 = 段号字符串) */
export interface EntryForm {
  state: EntryState
  employeeName: string
  expiresAt: string
  submittedAt: string
  blocks: EntryFieldBlock[]
  fields: Record<string, string>
  blockRows: Record<string, Record<string, string>[]>
  options: Record<string, EntryOption[]>
}

/** 提交体 (与后端 EntrySubmitRequest 同形) */
export interface EntrySubmitPayload {
  fields: Record<string, string>
  blockRows: Record<string, Record<string, string>[]>
}

interface EntrySubmitReceipt {
  submittedAt: string
  employeeName: string
}

function strMap(raw: unknown): Record<string, string> {
  const out: Record<string, string> = {}
  if (!raw || typeof raw !== 'object') return out
  for (const [k, v] of Object.entries(raw as Record<string, unknown>)) out[k] = text(v)
  return out
}

function rowList(raw: unknown): Record<string, string>[] {
  if (!Array.isArray(raw)) return []
  return raw.map((r) => strMap(r))
}

function strMapOfRows(raw: unknown): Record<string, Record<string, string>[]> {
  const out: Record<string, Record<string, string>[]> = {}
  if (!raw || typeof raw !== 'object') return out
  for (const [k, v] of Object.entries(raw as Record<string, unknown>)) out[k] = rowList(v)
  return out
}

function optionMap(raw: unknown): Record<string, EntryOption[]> {
  const out: Record<string, EntryOption[]> = {}
  if (!raw || typeof raw !== 'object') return out
  for (const [k, v] of Object.entries(raw as Record<string, unknown>)) {
    out[k] = Array.isArray(v)
      ? v.map((o) => {
        const item = (o ?? {}) as Record<string, unknown>
        return { value: text(item.value), label: text(item.label) }
      })
      : []
  }
  return out
}

function stateOf(raw: unknown): EntryState {
  const s = text(raw)
  return s === 'submitted' || s === 'expired' || s === 'invalid' ? s : 'valid'
}

function toBlock(raw: unknown): EntryFieldBlock {
  const r = (raw ?? {}) as Record<string, unknown>
  const items = Array.isArray(r.items) ? r.items : []
  return {
    sort: Number(r.sort) || 0,
    title: text(r.title),
    multiple: r.multiple === true,
    items: items.map((it) => {
      const i = (it ?? {}) as Record<string, unknown>
      return {
        fieldKey: text(i.fieldKey),
        title: text(i.title),
        fieldType: Number(i.fieldType) || 0,
        required: i.required === true,
        readonly: i.readonly === true,
        placeholder: text(i.placeholder),
        order: Number(i.order) || 0,
      }
    }),
  }
}

function toForm(raw: Record<string, unknown>): EntryForm {
  return {
    state: stateOf(raw.state),
    employeeName: text(raw.employeeName),
    expiresAt: text(raw.expiresAt),
    submittedAt: text(raw.submittedAt),
    blocks: Array.isArray(raw.blocks) ? raw.blocks.map(toBlock) : [],
    fields: strMap(raw.fields),
    blockRows: strMapOfRows(raw.blockRows),
    options: optionMap(raw.options),
  }
}

function entryPath(token: string): string {
  return `/portal/entry/${encodeURIComponent(token)}`
}

/** 读取表单 (无效 token 也回 200 + state=invalid, 不抛) */
export async function fetchEntryForm(token: string): Promise<EntryForm> {
  const env = await get<Envelope<Record<string, unknown>>>(entryPath(token))
  return toForm(unwrap(env, '读取入职登记表'))
}

/** 提交登记表 (失败抛后端原句: 必填缺失/格式/重复提交等) */
export async function submitEntryForm(
  token: string,
  payload: EntrySubmitPayload,
): Promise<EntrySubmitReceipt> {
  const env = await post<Envelope<Record<string, unknown>>>(entryPath(token), payload)
  const data = unwrap(env, '提交入职登记表')
  return { submittedAt: text(data.submittedAt), employeeName: text(data.employeeName) }
}
