// 询报价记录数据层 (ticket 03):
// 读 GET /api/inquiries (读键 inquiries; 支持 project 按项目编号追溯 / status / keyword);
// 写 POST /api/inquiry/{save,lost,link}; 服务端已做权限整键拦除与字段脱敏 (hiddenColumns 下发).
// 写后自闭环: 成功回读当前筛选 (D4①); 失败挂 BOOT_ERRORS 由页面 DataLoadBanner 警示重试.
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import type { AttachFile } from '@/biz/attach'
import {
  BOOT_ERRORS, assertApiOn, bootErrorText, listOf, logHydrate, numOrNull, str,
  unwrap, unwrapRow, type Envelope,
} from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

export const INQUIRY_API_ON: boolean = domainOn('inquiry')
const BOOT_TAG = 'inquiry'
const LIST_TAG = '/inquiries'

export interface InquiryCondition {
  name: string
  value: string
}

export interface InquiryAttach {
  id: string
  name: string
  size: number | null
  type: string
  path: string
}

export interface InquiryRow {
  id: string
  code: string
  customerId: string
  customerName: string
  bizDate: string
  stage: string
  dataType: string
  unit: string
  queue: string
  quotePrice: string
  quoteAmount: string
  conditions: InquiryCondition[]
  rawNote: string
  attachments: InquiryAttach[]
  lostReason: string
  status: number
  statusText: string
  projectId: string
  projectCode: string
  projectName: string
  source: string
  version: number
  createdBy: string
  createdAt: string
  updatedBy: string
  updatedAt: string
}

export interface InquiryQuery {
  keyword: string
  status: string
  project: string
}

export const EMPTY_INQUIRY_QUERY: InquiryQuery = { keyword: '', status: '', project: '' }

interface InquirySaveInput {
  id: string
  customerId: string
  customerName: string
  bizDate: string
  stage: string
  dataType: string
  unit: string
  queue: string
  quotePrice: string
  quoteAmount: string
  conditions: InquiryCondition[]
  rawNote: string
  attachments: InquiryAttach[]
  source: string
  reason: string
}

export const INQUIRIES = reactive<InquiryRow[]>([])
export const INQUIRY_HIDDEN = reactive<{ list: string[] }>({ list: [] })

const querySeq = reqSeq()
let lastQuery: InquiryQuery = { ...EMPTY_INQUIRY_QUERY }

function rawRecordOf(v: unknown): Record<string, unknown> {
  return v !== null && typeof v === 'object' && !Array.isArray(v) ? v as Record<string, unknown> : {}
}

function conditionOf(raw: unknown): InquiryCondition {
  const r = rawRecordOf(raw)
  return { name: str(r.name), value: str(r.value) }
}

function attachOf(raw: unknown): InquiryAttach {
  const r = rawRecordOf(raw)
  return { id: str(r.id), name: str(r.name), size: numOrNull(r.size), type: str(r.type), path: str(r.path) }
}

function inquiryRowOf(raw: Record<string, unknown>): InquiryRow {
  const status = numOrNull(raw.status) ?? 0
  return {
    id: str(raw.id),
    code: str(raw.code),
    customerId: str(raw.customerId),
    customerName: str(raw.customerName),
    bizDate: str(raw.bizDate),
    stage: str(raw.stage),
    dataType: str(raw.dataType),
    unit: str(raw.unit),
    queue: str(raw.queue),
    quotePrice: str(raw.quotePrice),
    quoteAmount: str(raw.quoteAmount),
    conditions: listOf<unknown>(raw.conditions).map(conditionOf),
    rawNote: str(raw.rawNote),
    attachments: listOf<unknown>(raw.attachments).map(attachOf),
    lostReason: str(raw.lostReason),
    status,
    statusText: str(raw.statusText),
    projectId: str(raw.projectId),
    projectCode: str(raw.projectCode),
    projectName: str(raw.projectName),
    source: str(raw.source),
    version: numOrNull(raw.version) ?? 1,
    createdBy: str(raw.createdBy),
    createdAt: str(raw.createdAt),
    updatedBy: str(raw.updatedBy),
    updatedAt: str(raw.updatedAt),
  }
}

function inquiryQueryString(query: Partial<InquiryQuery> = {}): string {
  const qs = new URLSearchParams()
  for (const key of ['keyword', 'status', 'project'] as const) {
    const v = str(query[key]).trim()
    if (v) qs.set(key, v)
  }
  const text = qs.toString()
  return text ? `?${text}` : ''
}

export async function loadInquiries(query: Partial<InquiryQuery> = {}): Promise<void> {
  lastQuery = {
    keyword: str(query.keyword).trim(),
    status: str(query.status).trim(),
    project: str(query.project).trim(),
  }
  if (!INQUIRY_API_ON) return
  const seq = querySeq.next()
  try {
    const shell = unwrap(await get<Envelope<{
      rows: unknown
      hiddenColumns?: Record<string, string[]>
    }>>(`${LIST_TAG}${inquiryQueryString(lastQuery)}`), '读取询报价记录')
    if (!querySeq.isLatest(seq)) return
    delete BOOT_ERRORS[BOOT_TAG]
    INQUIRY_HIDDEN.list = shell.hiddenColumns?.inquiries ?? []
    if (!Array.isArray(shell.rows)) {
      INQUIRIES.splice(0, INQUIRIES.length)
      return
    }
    INQUIRIES.splice(0, INQUIRIES.length,
      ...shell.rows.map((r) => inquiryRowOf(rawRecordOf(r))))
  } catch (e) {
    if (!querySeq.isLatest(seq)) return
    BOOT_ERRORS[BOOT_TAG] = bootErrorText(e)
    logHydrate(BOOT_TAG, e)
  }
}

export function inquiryAttachInputs(files: AttachFile[]): InquiryAttach[] {
  return files.map((a) => ({ id: a.id, name: a.name, size: a.size, type: a.type, path: a.path }))
}

function saveBody(input: InquirySaveInput): Record<string, unknown> {
  const body: Record<string, unknown> = {
    customerId: input.customerId,
    customerName: input.customerName,
    bizDate: input.bizDate,
    stage: input.stage,
    dataType: input.dataType,
    unit: input.unit,
    queue: input.queue,
    quotePrice: input.quotePrice,
    quoteAmount: input.quoteAmount,
    conditions: input.conditions.map((c) => ({ name: c.name, value: c.value })),
    rawNote: input.rawNote,
    attachments: input.attachments,
    source: input.source,
    reason: input.reason,
  }
  if (input.id) body.id = input.id
  return body
}

export async function saveInquiry(input: InquirySaveInput): Promise<InquiryRow> {
  assertApiOn(INQUIRY_API_ON, '询报价记录', '保存')
  const row = inquiryRowOf(rawRecordOf(unwrapRow(
    await post<Envelope<Record<string, unknown>>>('/inquiry/save', saveBody(input)),
    '保存询报价记录', '询报价记录不存在')))
  await loadInquiries(lastQuery)
  return row
}

export async function markInquiryLost(id: string, reason: string): Promise<InquiryRow> {
  assertApiOn(INQUIRY_API_ON, '询报价记录', '标记未成交')
  const row = inquiryRowOf(rawRecordOf(unwrapRow(
    await post<Envelope<Record<string, unknown>>>('/inquiry/lost', { id, reason }),
    '标记未成交', '询报价记录不存在')))
  await loadInquiries(lastQuery)
  return row
}

export async function linkInquiryProject(id: string, projectCode: string): Promise<InquiryRow> {
  assertApiOn(INQUIRY_API_ON, '询报价记录', '关联项目')
  const row = inquiryRowOf(rawRecordOf(unwrapRow(
    await post<Envelope<Record<string, unknown>>>('/inquiry/link', { id, projectCode }),
    '关联项目', '询报价记录不存在')))
  await loadInquiries(lastQuery)
  return row
}
