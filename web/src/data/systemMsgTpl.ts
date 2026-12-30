// 系统域·消息模板数据层 (刀D3 自 data/system.ts 拆出, 纯搬移零行为变化)
// 覆盖: 模板定义与覆写/留痕台账 (MSG_TPLS 种子单源 + MSG_TPL_OVERRIDES/MSG_TPL_LOGS) + 读渲染
//   (msgTplOf/tplSample/renderTpl) + mock 轨写口 (saveMsgTpl/resetMsgTpl, 留痕写分类名) +
//   真轨端点接线 (fetchMsgTplRows/saveMsgTplRow/restoreMsgTplRow + VM 归一)。
// 域开关住 systemShared (单向); 字典/渠道/付款主体住 hub system.ts。
import { get as apiGet, post as apiPost } from '@/api/http'
import { unwrap, type Envelope } from '@/data/helpers'
import { nowStr, sessionName } from '@/utils/format'
import { SYSTEM_API_ON } from './systemShared'
import { MSG_TPLS_SEED } from './system.seed'

// ──── 行归一化小助手 (照仓内惯例本地一份; 原件留 hub 供字典/渠道消费) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function asList<T>(v: unknown): T[] {
  return Array.isArray(v) ? v as T[] : []
}
function asRecord(v: unknown): Record<string, unknown> {
  return v && typeof v === 'object' && !Array.isArray(v) ? v as Record<string, unknown> : {}
}

export interface MsgTplDef {
  /** 模板编码，触发侧按它取文案 */
  k: string
  name: string
  /** 消息类型 = 分类 badge: 结算 / 催收 / 催促 / 公告 */
  type: string
  /** 变量白名单，文案里只允许引用这些 */
  vars: string[]
  title: string
  body: string
}

export const MSG_TPLS: MsgTplDef[] = MSG_TPLS_SEED

/** 页面上的一张模板卡 = 定义 + 当前生效文案 + 是否已自定义 */
export interface MsgTplView extends MsgTplDef {
  /** 原站同语义：保存过一次即置位，与内容是否真的不同于默认无关 */
  custom: boolean
}

export interface MsgTplLog {
  at: string
  who: string
  what: string
  from: string
  to: string
}

/** 覆盖文案 (模板编码 → 标题/正文)，只活 mock 轨 (真轨自定义状态由 /msg/templates 回行)。
 *  出厂恒空 —— 种子那条「审批待办已自定义」是原站演示档留下的状态，不是本仓配置 */
export const MSG_TPL_OVERRIDES: Record<string, Pick<MsgTplDef, 'title' | 'body'>> = {}

/** 变更留痕 (模板编码 → 时间倒序，每码最多 20 条) */
export const MSG_TPL_LOGS: Record<string, MsgTplLog[]> = {}

const MSG_TPL_LOG_MAX = 20

export function msgTplOf(k: string): MsgTplView | null {
  const def = MSG_TPLS.find((t) => t.k === k)
  if (!def) return null
  const o = MSG_TPL_OVERRIDES[k]
  return { ...def, title: o?.title ?? def.title, body: o?.body ?? def.body, custom: o !== undefined }
}

/** 预览用示例值：每个变量渲染成 〈变量名〉 */
export function tplSample(def: MsgTplDef): Record<string, string> {
  return Object.fromEntries(def.vars.map((v) => [v, `〈${v}〉`]))
}

/** 渲染：{变量} 命中示例值才替换，匹配不上的原样保留 */
export function renderTpl(text: string | undefined, sample: Record<string, string>): string {
  return String(text ?? '').replace(/\{([^{}]+)\}/g, (raw, name: string) => (sample[name] === undefined ? raw : String(sample[name])))
}

function unknownVars(def: MsgTplDef, title: string, body: string): string[] {
  const used = [...`${title} ${body}`.matchAll(/\{([^{}]+)\}/g)].map((m) => m[1] ?? '')
  return [...new Set(used.filter((v) => !def.vars.includes(v)))]
}

function pushTplLog(k: string, log: MsgTplLog): void {
  MSG_TPL_LOGS[k] = [log, ...(MSG_TPL_LOGS[k] ?? [])].slice(0, MSG_TPL_LOG_MAX)
}

/** 保存模板：校验顺序照原站 (必填 → 变量白名单)；文案没有变化时不写覆盖、不写留痕，返回 'unchanged' */
export function saveMsgTpl(k: string, input: { title?: string, body?: string }, who = sessionName()): 'saved' | 'unchanged' {
  const def = MSG_TPLS.find((t) => t.k === k)
  if (!def) throw new Error('模板不存在')
  const title = String(input.title ?? '').trim()
  const body = String(input.body ?? '').trim()
  if (!title || !body) throw new Error('标题与正文都必填')
  const bad = unknownVars(def, title, body)
  if (bad.length) throw new Error(`不支持的变量：${bad.map((v) => `{${v}}`).join('、')} —— 只能用变量列表里的`)
  const cur = msgTplOf(k)
  if (!cur) throw new Error('模板不存在')
  if (title === cur.title && body === cur.body) return 'unchanged'
  MSG_TPL_OVERRIDES[k] = { title, body }
  pushTplLog(k, { at: nowStr(), who, what: '修改模板', from: `${cur.title} / ${cur.body}`, to: `${title} / ${body}` })
  return 'saved'
}

/** 恢复系统默认：删覆盖记录并写「恢复系统默认」留痕 */
export function resetMsgTpl(k: string, who = sessionName()): void {
  const def = MSG_TPLS.find((t) => t.k === k)
  const cur = msgTplOf(k)
  if (!def || !cur) throw new Error('模板不存在')
  delete MSG_TPL_OVERRIDES[k]
  pushTplLog(k, { at: nowStr(), who, what: '恢复系统默认', from: `${cur.title} / ${cur.body}`, to: `${def.title} / ${def.body}` })
}

// ============================================================================
// 双轨接线 (docs/api-contracts/system.md §3)
// ============================================================================
// VITE_API_DOMAINS 三种语义 (统一解析见 src/utils/apiDomains.ts): 缺省(未设置)=全部域实 API;
//   'mock'=显式全 mock (回归用); 逗号清单=并行期只开清单内域。开关开时:

export interface MsgTplVarContract {
  name: string
  label: string
  type: string
  sample: string
}

/** 模板变更留痕 (与后端 sys_msg_template_log 同形, 动作 update/restore) */
export interface MsgTplApiLog {
  action: string
  who: string
  at: string
  from: string
  to: string
}

/** 页面卡片: 兼容旧 mock 视图 (MsgTplView), 另带后端契约与可编辑标记 */
export interface MsgTplRow extends MsgTplView {
  /** 正文 (MsgTplView.body 的同值别名, 与后端 content 字段对齐) */
  content: string
  defaultTitle: string
  defaultContent: string
  varContracts: MsgTplVarContract[]
  /** 后端代码侧是否登记了该模板契约 —— 未登记的存量模板只读 */
  editable: boolean
  updatedAt: string
  apiLogs: MsgTplApiLog[]
}

interface MsgTplDto {
  msgType?: unknown
  name?: unknown
  title?: unknown
  content?: unknown
  defaultTitle?: unknown
  defaultContent?: unknown
  vars?: unknown
  editable?: unknown
  updatedAt?: unknown
  logs?: unknown
}

/** 模板分类 (卡片 badge): 结算流转模板统一归「结算」, 其余按编码前缀; 后端不存分类列 */
function msgTplType(k: string): string {
  if (k.startsWith('settle') || k.startsWith('supplier')) return '结算'
  if (k.startsWith('proj.')) return '催促'
  if (k.startsWith('dun')) return '催收'
  if (k.includes('notice')) return '公告'
  return '系统'
}

function tplVarOf(v: unknown): MsgTplVarContract {
  const r = asRecord(v)
  const name = text(r.name)
  return { name, label: text(r.label) || name, type: text(r.type) || 'text', sample: text(r.sample) || `〈${name}〉` }
}

function tplLogOf(v: unknown): MsgTplApiLog {
  const r = asRecord(v)
  return { action: text(r.action), who: text(r.who), at: text(r.at), from: text(r.from), to: text(r.to) }
}

function msgTplRowOf(dto: MsgTplDto): MsgTplRow {
  const k = text(dto.msgType)
  const title = text(dto.title)
  const content = text(dto.content)
  const defaultTitle = text(dto.defaultTitle) || title
  const defaultContent = text(dto.defaultContent) || content
  const vars = asList<unknown>(dto.vars).map(tplVarOf).filter((v) => v.name !== '')
  return {
    k,
    name: text(dto.name) || k,
    type: msgTplType(k),
    vars: vars.map((v) => v.name),
    title,
    body: content,
    content,
    defaultTitle,
    defaultContent,
    custom: title !== defaultTitle || content !== defaultContent,
    varContracts: vars,
    editable: dto.editable === true,
    updatedAt: text(dto.updatedAt),
    apiLogs: asList<unknown>(dto.logs).map(tplLogOf),
  }
}

/** mock 轨: 仍读 12 张写死定义 (单测与演示轨的既有口径), 契约按变量名兜底 */
export function mockMsgTplRows(): MsgTplRow[] {
  return MSG_TPLS.flatMap((def) => {
    const t = msgTplOf(def.k)
    if (!t) return []
    return [{
      ...t,
      content: t.body,
      defaultTitle: def.title,
      defaultContent: def.body,
      varContracts: t.vars.map((name) => ({ name, label: name, type: 'text', sample: `〈${name}〉` })),
      editable: true,
      updatedAt: '',
      apiLogs: (MSG_TPL_LOGS[def.k] ?? []).map((l) => ({ action: 'update', who: l.who, at: l.at, from: l.from, to: l.to })),
    }]
  })
}

/** 模板页数据源: API 轨 GET /msg/templates; mock 轨返回内存行 (保存/恢复只活在当前页) */
export async function fetchMsgTplRows(): Promise<MsgTplRow[]> {
  if (!SYSTEM_API_ON) return mockMsgTplRows()
  const env = await apiGet<Envelope<{ rows?: unknown }>>('/msg/templates')
  return asList<MsgTplDto>(unwrap(env, '读取消息模板').rows).map(msgTplRowOf)
}

/** 保存模板: 后端按代码登记契约校验变量集合, 成功后回读整行 */
export async function saveMsgTplRow(msgType: string, title: string, content: string): Promise<MsgTplRow> {
  const t = title.trim()
  const c = content.trim()
  if (!t || !c) throw new Error('标题与正文都必填')
  if (!SYSTEM_API_ON) {
    const def = MSG_TPLS.find((x) => x.k === msgType)
    if (!def) throw new Error('模板不存在')
    const unknown = [...`${t} ${c}`.matchAll(/\{([^{}]+)\}/g)]
      .map((m) => m[1] ?? '')
      .filter((v) => !def.vars.includes(v))
    if (unknown.length) throw new Error(`不支持的变量：${[...new Set(unknown)].map((v) => `{${v}}`).join('、')} —— 只能用变量列表里的`)
    saveMsgTpl(msgType, { title: t, body: c })
    return mockRowOf(msgType)
  }
  const env = await apiPost<Envelope<MsgTplDto>>('/msg/template-save', { msgType, title: t, content: c })
  return msgTplRowOf(unwrap(env, '保存消息模板'))
}

/** 恢复系统默认文案 */
export async function restoreMsgTplRow(msgType: string): Promise<MsgTplRow> {
  if (!SYSTEM_API_ON) {
    resetMsgTpl(msgType)
    return mockRowOf(msgType)
  }
  const env = await apiPost<Envelope<MsgTplDto>>('/msg/template-restore', { msgType })
  return msgTplRowOf(unwrap(env, '恢复默认文案'))
}

function mockRowOf(msgType: string): MsgTplRow {
  const row = mockMsgTplRows().find((x) => x.k === msgType)
  if (!row) throw new Error('模板不存在')
  return row
}

