// 项目管理 mock + 后端双轨接线 (契约 docs/api-contracts/projects.md §2/§3): 缺省实 API, 'mock' 显式全 mock。
// 开关开时启动预取 GET /api/projects 整体换水, 写动作转 /api/project/<action> 并以响应行原地重注。
// B3 断奶: 客户显示一律吃行内 customerName/customerShort; 唯一例外=写侧表单组件 (arch-guard 白名单)。
import { effectiveText } from '@/biz/money'
import { reactive } from 'vue'
import { ApiError, get, post } from '@/api/http'
import { DAILY_ALL } from '@/biz/daily'
import { PRICING_CONFIG } from './pricingConfig'
import {
  basePricingNeedsReason, displayRanges, flatPricingWrite, flatRowsOf, linesFromInputs, linesSig,
  PRICE_CHANGE_REASON_MSG, projectPricingNeedsReason, rangeEntryNeedsReason, stageDetails,
  supplierPricingNeedsReason,
} from '@/biz/pricing'
import { BOOT_ERRORS, seedRows, makeBoot, withArrayKeys, type Envelope, unwrap, unwrapRow } from '@/data/helpers'
import { nowStr, nameList, sessionName, todayText } from '@/utils/format'
import { domainOn } from '@/utils/apiDomains'
import { recordMockPriceChange, recordMockProjectPriceChanges } from '@/data/pricingHistory'
import { projPms, projBizOwners, projAssistants } from './projectDerived'
import { PROJECTS_SEED } from './projects.seed'

import type {
  DailyEntry,
  DailyLogEntry,
  PriceRange,
  PricingLog,
  PricingRow,
  ProjCombo,
  ProjItem,
  ProjLine,
  ProjLog,
  ProjParty,
  ProjPricingBaseMount,
  ProjPricingDetail,
  ProjCustomerUnlink,
  ProjPricingRow,
  ProjPricingStage,
  ProjState,
  ProjUrge,
  Project,
} from './projects.types'
export type {
  DailyEntry,
  DailyLogEntry,
  PriceRange,
  PricingLog,
  PricingRow,
  ProjCombo,
  ProjItem,
  ProjLine,
  ProjLog,
  ProjParty,
  ProjPricingBaseMount,
  ProjPricingDetail,
  ProjCustomerUnlink,
  ProjPricingRow,
  ProjPricingStage,
  ProjState,
  ProjUrge,
  Project,
}
/** 状态机主链: 只能按顺序往前推; 已终止为链外特殊态 */
export const PROJ_FLOW: ProjState[] = ['试标中', '执行中', '已验收', '已对账', '已开票', '已收款']
export const TERMINATED: ProjState = '已终止'
/** 下一状态; 已收款/已终止无下一步 */
export function nextState(s: ProjState): ProjState | '' {
  const i = PROJ_FLOW.indexOf(s)
  return i >= 0 && i < PROJ_FLOW.length - 1 ? PROJ_FLOW[i + 1] ?? '' : ''
}
/** AR 联动闸口: 项目恰停在 from 才推进到 to 并留痕, 否则不动 (原站口径「从别的状态硬跳会把那一步吃掉」) */
export function arAdvanceProj(projId: string, from: ProjState, to: ProjState, detail: string): boolean {
  const p = PROJECTS.find((x) => x.id === projId)
  if (!p || p.state !== from) return false
  p.state = to
  p.logs.unshift({ at: nowStr(), act: '状态推进', who: sessionName(), detail: `${from} → ${to}（${detail}）` })
  return true
}
// reactive 包一层: 换水/写后回灌都是原地 mutate, 视图的 computed 自然重算 (customers.ts 同款)
export const PROJECTS = reactive<Project[]>(seedRows('proj', PROJECTS_SEED))
// 计价区间取价 / 完成量 / 预估量 / 应付 等**口径**住在 src/biz/pricing.ts (OPT-13), 消费方直引那里 (本文件不转出)。
function custNameOf(p: Project): string {
  return p.customerName || p.customerShort || p.customer
}
/** projectChanges 的入参: 项目行 + 客户显示名 (SRC 在对象上带 custName, 本仓现取) */
export type ProjSnap = Project & { custName?: string }
/** 逐字段留痕: 原值 → 新值, 没变的不记; 空值渲染「—」 */
export function projectChanges(before: ProjSnap, after: ProjSnap): string[] {
  const out: string[] = []
  const cmp = (label: string, a: unknown, b: unknown): void => {
    if (String(a ?? '') !== String(b ?? '')) out.push(`${label}：${String(a || '—')} → ${String(b || '—')}`)
  }
  cmp('项目名称', before.name, after.name)
  cmp('客户', before.custName, after.custName)
  cmp('项目经理', projPms(before).join('、'), projPms(after).join('、'))
  cmp('商务负责人', projBizOwners(before).join('、'), projBizOwners(after).join('、'))
  cmp('项目助理', projAssistants(before).join('、'), projAssistants(after).join('、'))
  cmp('开始时间', before.started, after.started)
  cmp('结束时间', before.deadline, after.deadline)
  cmp('要求的准确率', before.accuracy, after.accuracy)
  cmp('验收环节', before.stages.join(' → '), after.stages.join(' → '))
  // 标签改动要留痕: 供应商的派生能力标签跟着它变, 回头要能查是谁改的
  cmp('项目标签', before.tags.join('、'), after.tags.join('、'))
  // SRC 整数组 JSON 比对, 本仓沿用 pricingSig: done/people 跟着日报动, 整比会造出假「计价调整」留痕
  if (pricingSig(before.pricing) !== pricingSig(after.pricing)) {
    out.push(`计价配置：${before.pricing.length} 行 → ${after.pricing.length} 行（含单价 / 预估量调整）`)
  } else if (linesSig(before.lines) !== linesSig(after.lines)) {
    out.push(`计价配置：${before.lines?.flatMap((l) => l.combos).length ?? 0} 条组合行 → ${after.lines?.flatMap((l) => l.combos).length ?? 0} 条（含因子取值 / 预估量调整）`)
  }
  return out
}
/* BR-PRO-9: 项目名不得体现客户信息 —— 别名去掉城市前缀与通用词后再比 */
export function supplierTagProjects(supId: string): Project[] {
  return PROJECTS.filter((p) => p.parties.some((q) => q.sup === supId))
}
/** 派生能力标签 = 参与项目的项目标签并集, 去重保序 (列表页 tooltip 与详情「能力标签」页签同口径) */
export function derivedCapTags(supId: string): string[] {
  const out: string[] = []
  for (const p of supplierTagProjects(supId)) {
    for (const t of p.tags) if (!out.includes(t)) out.push(t)
  }
  return out
}
/** 新编号规则: project-yyyyMMdd-序号, 按天递增、不补零 */
export function nextProjId(now = new Date()): string {
  const d = `${now.getFullYear()}${String(now.getMonth() + 1).padStart(2, '0')}${String(now.getDate()).padStart(2, '0')}`
  let n = 1
  while (PROJECTS.some((p) => p.id === `project-${d}-${n}`)) n++
  return `project-${d}-${n}`
}
/** 域开关: 统一走 domainOn (缺省实 API / 'mock' 全 mock / 清单只开清单内域) */
export const PROJ_API_ON = domainOn('proj')
// envelope 形状与判码收 @/data/helpers 单源 (OPT-19); 「每域自己判 code」的调用形状不变
/** mock 轨与后端错误码文案同源 (PRJ-0001 / PRJ-0002), 开关一开一关提示语不变 */
const MSG_NOT_FOUND = '项目不存在或已删除'
const MSG_NO_ADVANCE = '状态不能推进'
/** create/update 共用的入参 (契约 §2: update = id + 同 create 基础字段 + pricing[])。
 *  三组多人 (0924-01 / 0925-01) 是**可选**键: 没带 = 该组保持原值, 单值 `pm` 是老读者兼容位 */
export interface ProjBaseInput {
  name: string
  customer: string
  pm: string
  started: string
  deadline: string
  accuracy: number | ''
  insiders: number
  members: string[] // create 时建行; update 时 mock 轨不动 members (成员在页签维护), API 轨原样回传防清空
  tags: string[]
  stages: string[]
  pricing?: PricingRow[]
  /** 客户环节 id + 显示名 (旧单选兼容位; 带 pricingRows 时服务端走平铺写链并忽略它) */
  customerStage?: string
  customerStageName?: string
  /** 平铺表单提交键 (回旧版): 选中客户环节 id 数组 (顺序=块序) + 平铺计价行 */
  customerStages?: string[]
  pricingRows?: ProjPricingRow[]
  /** 修改已挂载且已配价执行计价明细的计价单位时, 显式确认清空供应商参考价与价格区间 (ADR 0011) */
  confirmUnitPriceReset?: boolean
  /** 本次变更原因: 修改已有报价必填, 其他计价变更选填 (ADR 0013) */
  reason?: string
  /** 项目级承接价 (客户环节级单一价); '' / null = 价未定 */
  ar?: number | '' | null
  /** 三层计价提交键 (V297): 一级行 = 执行环节行, combos = 二级组合行 (id 缺省按 stage / 因子元组匹配已有行) */
  lines?: ProjLineInput[]
  /** 项目负责人名单; 首位回写 pm */
  pms?: string[]
  /** 项目商务负责人名单 (候选=客户的商务负责人); 首位回写 bizOwner */
  bizOwners?: string[]
  /** 商务负责人单值兼容位 (传 bizOwners 时由首位覆盖) */
  bizOwner?: string
  /** 项目助理名单 */
  assistants?: string[]
  /** 客户显示名 (mock 轨建行回填用, 可选; API 轨回读行自带行字段) */
  customerName?: string
  /** 客户简称 (同上) */
  customerShort?: string
  customerContacts?: { id: string; name: string }[]
}
/** 提交侧二级组合行: 前端只送手填量, baseDone 仅服务端迁移语境回填 (回传会抹平冻累计)
 *  提交侧一级行: 读侧行形状去掉只读汇总位 (done/sortNo) 与名字回显 */
export type ProjComboInput = Omit<ProjCombo, 'baseDone' | 'done' | 'sortNo'>
export type ProjLineInput = Omit<ProjLine, 'combos' | 'done' | 'sortNo' | 'templateName'> & { combos: ProjComboInput[] }
/** 供应商条目入参 (party-add / pricing-save 共用: 契约 body items[]{comboId?,type,unit,stage,ap,preserveRanges?}) */
export interface SupItemInput {
  comboId?: string
  type: string
  unit: string
  stage: string
  ap: number | null
  /** true 时后端保留该条目既有价格区间，不因同供应商其他条目的增删改而被抹平 */
  preserveRanges?: boolean
}

/** 基地挂载条目入参 (detail-bases-save: baseId + ap 执行参考价) */
export interface BaseMountItemInput {
  baseId: string
  baseCode?: string
  baseName?: string
  ap: number | string | null
}
/** 后端回读行 = 前端 Project 聚合形状 (契约 §1); 只对可能缺省的数组键兜底, 不逐字段重映射。
 *  pms/bizOwners/assistants 缺省兜成 [] 即可 —— nameList 读到空数组会回落单值 pm/bizOwner (0921 老行形态) */
export function normalizeRow(raw: Omit<Project, 'createdAt'> & { createdAt?: string }): Project {
  return {
    ...withArrayKeys(raw, ['members', 'stages', 'tags', 'parties', 'pricing', 'lines', 'pricingRows', 'customerStageIds', 'customerStageNames', 'logs', 'daily', 'dailyLogs', 'urges', 'pricingLogs', 'pms', 'bizOwners', 'assistants', 'customerContacts', 'customerLockReasons', 'customerChangeUnlinks']),
    createdAt: raw.createdAt ?? '', deletePending: Boolean(raw.deletePending),
    customerLocked: raw.customerLocked === true, customerChangeGuide: raw.customerChangeGuide ?? '',
    customerChangeHasLinks: raw.customerChangeHasLinks === true,
  }
}
/** 平铺表单落盘公共段 (mock 轨): 三层行 + 平铺读视图 + 旧 pricing 投影; 无 pricingRows 走旧链 */
function flatFields(d: ProjBaseInput, prevLines: ProjLine[] = []): Partial<Project> {
  if (d.pricingRows === undefined) return {}
  const ids = d.customerStages ?? []
  const defs = PRICING_CONFIG.customerStages
  const r = flatPricingWrite(ids, defs, d.pricingRows, prevLines)
  const names = ids.map((id) => defs.find((c) => c.id === id)?.name ?? '')
  return {
    customerStageIds: ids, customerStageNames: names, customerStageId: ids[0] ?? '', customerStageName: names[0] ?? '',
    pricingRows: r.pricingRows, lines: r.lines, pricing: r.pricing, stages: r.stages, ar: r.ar,
  }
}
/** 重注: 命中 id 顶层 splice 换行, 未命中追加 */
function applyProjectRow(row: Project): Project {
  const i = PROJECTS.findIndex((p) => p.id === row.id)
  if (i >= 0) PROJECTS.splice(i, 1, row)
  else PROJECTS.unshift(row)
  return row
}
export function requireRow(id: string): Project {
  const raw = PROJECTS.find((p) => p.id === id)
  if (!raw) throw new Error(MSG_NOT_FOUND)
  return raw
}
/** 写端点: await post → 响应行重注 PROJECTS */
export async function apiRow(action: string, path: string, body: Record<string, unknown>): Promise<Project> {
  const env = await post<Envelope<Project>>(path, body)
  return applyProjectRow(unwrapRow(env, action, MSG_NOT_FOUND, normalizeRow))
}
/** 计价写端点失败回显: 403 翻成人话 (缺哪项权限/未落库/找谁加), 其余原样回后端文案 */
export function pricingWriteError(e: unknown): string {
  if (e instanceof ApiError && e.status === 403) {
    return '没有「维护计价配置」这一项权限，本次改动没有落库 —— 请管理员在系统管理 → 角色维护里给该角色勾上这一项，再来一次'
  }
  return e instanceof Error ? e.message : String(e)
}
/** 基础表单必填判定单源: 返回缺失项名(有序), 空数组=通过; 组件侧拼同一句聚合 toast。
 *  判定只看「这一组这次真的在写」的调用方 (数组键给了), 老调用方只改基础字段不被新规则锁死。 */
export function projBaseMissing(
  d: Pick<ProjBaseInput, 'name' | 'customer' | 'started'> & Partial<Pick<ProjBaseInput, 'pms' | 'pm' | 'bizOwners' | 'bizOwner'>>,
): string[] {
  const missing: string[] = []
  if (!d.name.trim()) missing.push('项目名称')
  if (!d.customer) missing.push('客户')
  if (!nameList(d.pms, d.pm).length) missing.push('项目负责人')
  if (d.bizOwners !== undefined && !nameList(d.bizOwners, d.bizOwner).length) {
    missing.push('商务负责人')
  }
  if (!d.started) missing.push('开始时间')
  return missing
}
function validateBase(d: ProjBaseInput): void {
  const missing = projBaseMissing(d)
  if (missing.length) throw new Error(`请填写：${missing.join('、')}`)
}
/** 三层计价必填判定单源 (V297 兼容链): 一级行 ≥1 / stage 必填 / 有组合行必选模板 (PRJ-0047 同文案) /
 *  组合行逐个因子值必填 (labelOf 译文案)。值域与元组唯一在后端, 前端不重判。 */
export function projLinesMissing(lines: ReadonlyArray<Pick<ProjLineInput, 'stage' | 'templateId'> & { combos: ReadonlyArray<{ vals: Record<string, string> }> }>, labelOf: (code: string) => string): string[] {
  if (!lines.length) return ['至少配置一个执行环节行']
  const out: string[] = []
  lines.forEach((l, i) => {
    if (!l.stage) out.push(`第 ${i + 1} 个执行环节行未填写执行环节`)
    if (l.combos.length && !l.templateId) {
      out.push(`第 ${i + 1} 个执行环节行未选择组合模板`)
      return
    }
    l.combos.forEach((c, j) => {
      const miss = Object.keys(c.vals).filter((k) => !c.vals[k]).map(labelOf)
      if (miss.length) out.push(`第 ${i + 1} 个执行环节行第 ${j + 1} 条组合行未填写完整：${miss.join('、')}，请完善或删除该行`)
    })
  })
  return out
}
/** 多人的落库归一: 带数组或单值 → 以入参为准 (去空去重); 都没带 → 保持行上现值 */
function nextNames(arr: string[] | undefined, one: string | undefined, cur: string[]): string[] {
  if (arr === undefined && one === undefined) return cur
  return nameList(arr, one)
}
/** create/update 请求体公共段: 计价/多人键缺省 = 这次不写该组; 平铺行按服务端 DTO 形状发 */
function baseBody(d: ProjBaseInput): Record<string, unknown> {
  const pms = nextNames(d.pms, d.pm, [])
  const biz = nextNames(d.bizOwners, d.bizOwner, [])
  const body: Record<string, unknown> = {
    name: d.name.trim(), customer: d.customer, pm: pms[0] ?? '', started: d.started, deadline: d.deadline,
    accuracy: d.accuracy, insiders: d.insiders, members: d.members, tags: d.tags, stages: d.stages,
  }
  if (d.pms !== undefined) body.pms = pms
  if (d.bizOwners !== undefined) {
    body.bizOwners = biz
    body.bizOwner = biz[0] ?? ''
  }
  if (d.assistants !== undefined) body.assistants = nameList(d.assistants)
  if (d.customerContacts !== undefined) body.customerContacts = d.customerContacts.map((c) => c.id)
  // 三层计价三键 (V297) + 旧 pricing[]: 缺键 = 这次不写该组 (update 保持库里现值)
  if (d.pricing !== undefined) body.pricing = d.pricing
  if (d.customerStage !== undefined) body.customerStage = d.customerStage
  if (d.ar !== undefined) body.ar = d.ar
  if (d.lines !== undefined) body.lines = d.lines
  if (d.customerStages !== undefined) body.customerStages = d.customerStages
  // 平铺双侧计价按服务端 V346 DTO 形状发: 客户计价行 + 执行环节 details[] (disabled 缺省=保持库里现值)
  if (d.pricingRows !== undefined) {
    body.pricingRows = d.pricingRows.map((r) => ({
      id: r.id ?? r.customerPricingId ?? null,
      customerStage: r.customerStageId, type: r.type, unit: r.unit, queue: r.queue ?? null, ar: r.ar ?? null,
      est: r.est, people: r.people, remark: r.remark ?? null,
      ...(r.disabled === undefined ? {} : { disabled: r.disabled === true }),
      stages: r.stages.map((s) => ({
        stage: s.stage,
        details: stageDetails(r, s).map((x) => ({
          id: x.id ?? x.comboId ?? null, comboId: x.comboId ?? x.id ?? null,
          type: x.type, unit: x.unit, queue: x.queue ?? null, remark: x.remark ?? null,
          ap: x.ap ?? null, doneManual: x.doneManual ?? 0,
          ...(x.disabled === undefined ? {} : { disabled: x.disabled === true }),
        })),
      })),
    }))
  }
  if (d.confirmUnitPriceReset === true) body.confirmUnitPriceReset = true
  if (d.reason !== undefined && d.reason.trim() !== '') body.reason = d.reason.trim()
  return body
}
/** 计价配置签名: 值有变才算「计价调整」(原视图 pricingSig 的数据层搬迁; remark 在内, 改备注也算计价调整) */
function pricingSig(rows: PricingRow[]): string {
  return rows.filter((r) => r.type).map((r) => `${r.type}|${r.unit}|${r.stage}|${r.ar == null ? '' : r.ar}|${r.ap == null ? '' : r.ap}|${r.est === '' ? '' : r.est}|${r.remark ?? ''}`).join(';')
}
/** 保存后 flat ap 跟随 to 最晚的区间, 与时间线口径一致 (原 ProjPricingTab.syncAp 搬迁) */
function syncAp(item: ProjItem): void {
  const last = [...(item.ranges ?? [])].sort((a, b) => b.to.localeCompare(a.to))[0]
  if (last) item.ap = last.ap
}
/** 价格区间留痕 (原 ProjPricingTab.logRange 搬迁) */
function logRange(raw: Project, supName: string, act: string, to: string): void {
  raw.pricingLogs ??= []
  raw.pricingLogs.unshift({ at: nowStr(), act, who: sessionName(), target: supName, to })
}
/** '' / null = 价未定 (落行统一 null) */
const arOf = (ar: ProjBaseInput['ar']): number | null => (ar === '' || ar == null ? null : ar)
/** 主档字段归一 (cur = update 现值行; 缺键 = 保持现值) */
function mainFields(d: ProjBaseInput, cur: Project | null): Omit<Project, 'id' | 'state' | 'createdAt' | 'parties' | 'pricing' | 'lines' | 'logs'> {
  const pms = nextNames(d.pms, cur && d.pm === cur.pm ? undefined : d.pm, cur ? projPms(cur) : [])
  const biz = nextNames(d.bizOwners, d.bizOwner, cur ? projBizOwners(cur) : [])
  return {
    name: d.name.trim(), customer: d.customer, pm: pms[0] ?? '', pms, bizOwner: biz[0] ?? '', bizOwners: biz,
    customerName: d.customerName ?? cur?.customerName ?? '', customerShort: d.customerShort ?? cur?.customerShort ?? '',
    customerContacts: d.customerContacts ?? cur?.customerContacts,
    assistants: d.assistants === undefined ? (cur ? projAssistants(cur) : []) : nameList(d.assistants),
    started: d.started, deadline: d.deadline, accuracy: d.accuracy, insiders: d.insiders,
    members: [...d.members], tags: [...d.tags], stages: [...d.stages],
  }
}
/** 新建项目 (原 ProjNewModal.create 的 mutate 段搬迁; 编号 nextProjId 服务端生成时由响应带回) */
export async function createProject(d: ProjBaseInput): Promise<Project> {
  validateBase(d)
  const pricing = d.pricing ?? [] // 全量行提交: type 空行静默丢弃已退役 (行必填由组件 projLinesMissing 前置拦 + 后端 PRJ-0029 兜底)
  if (!PROJ_API_ON) {
    const at = nowStr()
    const flat = flatFields(d)
    const lines = flat.lines ?? linesFromInputs(d.lines ?? [])
    const shown = flat.pricing ?? pricing
    const row: Project = {
      ...mainFields(d, null), ...flat,
      id: nextProjId(), state: '试标中', createdAt: at, parties: [], pricing: shown, lines,
      customerContacts: d.customerContacts ?? [], customerStageId: flat.customerStageId ?? d.customerStage ?? '', customerStageName: flat.customerStageName ?? d.customerStageName ?? '', ar: flat.ar !== undefined ? flat.ar : arOf(d.ar),
      logs: [{ at, act: '创建项目', who: sessionName(), detail: shown.length || lines.length ? '创建并配置计价' : '创建' }],
      daily: [], urges: [], pricingLogs: [],
    }
    PROJECTS.push(row)
    return row
  }
  return apiRow('创建项目', '/project/create', baseBody(d))
}
/** 维护项目信息 (原 ProjEditDrawer.save 的 mutate 段搬迁; pricing/lines 按传入全量重建) */
export async function updateProject(id: string, d: ProjBaseInput): Promise<Project> {
  validateBase(d)
  const pricing = d.pricing ?? [] // 同 create: 全量行提交, 不再静默丢 type 空行
  if (!PROJ_API_ON) {
    const raw = requireRow(id)
    if (d.pricingRows !== undefined && projectPricingNeedsReason(raw, d.pricingRows)
      && !(d.reason ?? '').trim()) throw new Error(PRICE_CHANGE_REASON_MSG)
    const before: ProjSnap = { ...raw, custName: custNameOf(raw) }
    const oldPricingRows = flatRowsOf(raw)
    const flat = flatFields(d, raw.lines)
    // 三层/平铺键缺省 = 这次不写该组 (update 的 partial 语义); 旧调用方 (F69 前的抽屉) 只认单值 pm 由 mainFields 兼容
    const patch: Partial<Project> = {
      ...mainFields(d, raw), ...flat,
      ...(d.pricing === undefined ? {} : { pricing: flat.pricing ?? pricing }),
      ...(d.customerStage === undefined ? {} : { customerStageId: d.customerStage, customerStageName: d.customerStageName ?? '' }),
      ...(d.ar === undefined ? {} : { ar: flat.ar !== undefined ? flat.ar : arOf(d.ar) }),
      ...(d.lines === undefined ? {} : { lines: flat.lines ?? linesFromInputs(d.lines, raw.lines) }),
      ...(d.customer === raw.customer ? {} : { customerChangeHasLinks: false, customerChangeUnlinks: [] }),
    }
    const after: ProjSnap = { ...before, ...patch, custName: custNameOf({ ...before, ...patch }) }
    const changes = projectChanges(before, after)
    Object.assign(raw, patch)
    recordMockProjectPriceChanges(raw, oldPricingRows, flatRowsOf(raw), (d.reason ?? '').trim())
    raw.logs.unshift({ at: nowStr(), act: '维护项目信息', who: sessionName(), detail: changes.length ? changes.join('；') : '基础信息更新' })
    return raw
  }
  return apiRow('维护项目信息', '/project/update', { id, ...baseBody(d) })
}
/** 状态推进 (原详情页 confirmAdvance 搬迁; API 轨由服务端算下一态) */
export async function advanceProject(id: string, detail: string): Promise<Project> {
  if (!PROJ_API_ON) {
    const raw = requireRow(id)
    const nx = nextState(raw.state)
    if (!nx) throw new Error(MSG_NO_ADVANCE)
    const from = raw.state
    raw.state = nx
    raw.logs.unshift({ at: nowStr(), act: '状态推进', who: sessionName(), detail: `${from} → ${nx}（${detail}）` })
    return raw
  }
  return apiRow('状态推进', '/project/advance', { id, detail })
}

/** 终止项目 (原详情页 confirmTerminate 搬迁; 原因必填 = PRJ-0003) */
export async function terminateProject(id: string, reason: string): Promise<Project> {
  const why = reason.trim()
  if (!why) throw new Error('终止原因为必填')
  if (!PROJ_API_ON) {
    const raw = requireRow(id)
    const from = raw.state
    raw.state = TERMINATED
    raw.logs.unshift({ at: nowStr(), act: '终止项目', who: sessionName(), detail: `${from} → 已终止（${why}）` })
    return raw
  }
  return apiRow('终止项目', '/project/terminate', { id, reason: why })
}

/** 供应商条目提交行 → 挂载行/上送体公共段:
 *  comboId 原样带回 (V297 组合行 id), 缺键 = legacy 三键行 (服务端与 mock 轨都吃三键回退) */
const supItemFields = (r: SupItemInput): Pick<ProjItem, 'comboId' | 'type' | 'unit' | 'stage' | 'ap'> =>
  ({ comboId: r.comboId, type: r.type, unit: r.unit, stage: r.stage, ap: r.ap })

const supItemSavePayload = (r: SupItemInput): Record<string, unknown> => ({
  ...supItemFields(r),
  ...(r.preserveRanges ? { preserveRanges: true } : {}),
})

/** 新增供应商 (原 ProjAddSupplierModal.add 搬迁; ap 非 null 建「新增供应商时建立的起始区间」) */
export async function addParty(id: string, sup: string, supName: string, rows: SupItemInput[]): Promise<Project> {
  if (!sup) throw new Error('请选择供应商')
  if (!rows.length) throw new Error('至少一条计价明细需要选择计价组合')
  if (!PROJ_API_ON) {
    const raw = requireRow(id)
    const at = nowStr()
    const who = sessionName()
    const items: ProjItem[] = rows.map((r) => ({
      ...supItemFields(r), done: 0,
      ranges: r.ap == null
        ? []
        : [{ ap: r.ap, ar: null, from: raw.started || at.slice(0, 10), to: '2099-12-31', note: '新增供应商时建立的起始区间' }],
      baseDone: 0,
    }))
    raw.parties.push({ sup, items })
    for (const i of items) {
      raw.logs.unshift({ at, act: '新增供应商', who, detail: `${supName}：${i.type} · ${i.unit} · ${i.stage || '-'} @${i.ap ?? '待定'}` })
      raw.pricingLogs?.unshift({ at, act: '新增供应商价格条目', who, target: supName, to: `${i.type} · ${i.unit} · ${i.stage || '-'}` })
    }
    return raw
  }
  return apiRow('新增供应商', '/project/party-add', { id, sup, items: rows.map(supItemFields) })
}

/** 维护计价明细 (原 ProjSupplierPricingModal.save 搬迁; 组合同名条目保留 done, 改价抹平区间) */
export async function saveSupplierPricing(
  id: string, sup: string, supName: string, rows: SupItemInput[], reason = '',
): Promise<Project> {
  if (!rows.length) throw new Error('至少保留一条计价明细')
  if (!PROJ_API_ON) {
    const raw = requireRow(id)
    const party = raw.parties.find((q) => q.sup === sup)
    if (!party) throw new Error(MSG_NOT_FOUND)
    if (supplierPricingNeedsReason(party.items, rows) && !reason.trim()) throw new Error(PRICE_CHANGE_REASON_MSG)
    const at = nowStr()
    const comboOf = (t: string, u: string, s: string): string => `${t} · ${u} · ${s || '-'}`
    const oldByCombo = new Map(party.items.map((i) => [comboOf(i.type, i.unit, i.stage), i]))
    // 已有挂载行匹配: comboId 优先 (V297 组合行 id), 缺键/未命中回退三键拼串 (legacy 投影行)
    const oldByComboId = new Map(party.items.filter((i) => i.comboId).map((i) => [i.comboId, i]))
    party.items = rows.map((d) => {
      const prev = oldByComboId.get(d.comboId ?? '') ?? oldByCombo.get(comboOf(d.type, d.unit, d.stage))
      if (prev) {
        if (d.preserveRanges) {
          prev.comboId = d.comboId ?? prev.comboId
          return prev
        }
        const changed = prev.ap !== d.ap
        prev.ap = d.ap
        prev.comboId = d.comboId ?? prev.comboId
        // 脚注的抹平语义: 在明细弹窗改一次价, 整条区间历史塌成一个数
        if (changed && prev.ranges?.length) {
          const minFrom = prev.ranges.reduce((m, r) => (r.from < m ? r.from : m), prev.ranges[0]?.from ?? '')
          prev.ranges = d.ap == null
            ? []
            : [{ ap: d.ap, ar: null, from: minFrom, to: '2099-12-31', note: '计价明细弹窗改价：区间历史已抹平' }]
        }
        return prev
      }
      return {
        ...supItemFields(d), done: 0,
        ranges: d.ap == null
          ? []
          : [{ ap: d.ap, ar: null, from: at.slice(0, 10), to: '2099-12-31', note: '计价明细新增行建立的起始区间' }],
        baseDone: 0,
      }
    })
    raw.logs.unshift({ at, act: '维护计价明细', who: sessionName(), detail: `${supName}：${party.items.length} 条价格条目` })
    return raw
  }
  return apiRow('维护计价明细', '/project/pricing-save', {
    id, sup, items: rows.map(supItemSavePayload),
    ...(reason.trim() ? { reason: reason.trim() } : {}),
  })
}

/** 保存执行计价明细挂载基地与各基地执行参考价 (ticket 03: detail-bases-save) */
export async function saveDetailBases(
  id: string, detailId: string, items: BaseMountItemInput[], reason = '',
): Promise<Project> {
  if (!PROJ_API_ON) {
    const raw = requireRow(id)
    let targetDetail: ProjPricingDetail | undefined
    let targetStage = ''
    for (const r of raw.pricingRows ?? []) {
      for (const s of r.stages) {
        const hit = stageDetails(r, s).find((d) => (d.id ?? d.comboId) === detailId)
        if (hit) {
          targetDetail = hit
          targetStage = s.stage
          break
        }
      }
      if (targetDetail) break
    }
    if (!targetDetail) throw new Error('计价条目不存在')
    const prev = targetDetail.baseMounts ?? []
    if (basePricingNeedsReason(prev, items) && !reason.trim()) throw new Error(PRICE_CHANGE_REASON_MSG)
    const nextMounts: ProjPricingBaseMount[] = items.map((it) => ({
      baseId: it.baseId,
      baseCode: it.baseCode ?? '',
      baseName: it.baseName ?? PRICING_CONFIG.operatingBases?.find((b) => b.id === it.baseId)?.name ?? it.baseId,
      ap: it.ap,
    }))
    for (const m of nextMounts) {
      const old = prev.find((p) => p.baseId === m.baseId)
      if (old && old.ap != null && String(old.ap) !== String(m.ap ?? '')) {
        recordMockPriceChange({
          projectId: raw.id, projectName: raw.name, customerId: raw.customer, customerName: raw.customerName,
          side: 'execution', executionDetailId: detailId, baseId: m.baseId, baseName: m.baseName,
          priceField: 'exec_ref_price', priceBefore: old.ap, priceAfter: m.ap, changeReason: reason.trim(),
          stage: targetStage, dataType: targetDetail.type, unit: targetDetail.unit, queue: String(targetDetail.queue ?? ''),
        })
      }
    }
    targetDetail.baseMounts = nextMounts
    targetDetail.mountedBases = nextMounts.map((m) => m.baseName)
    targetDetail.pricedBases = nextMounts.filter((m) => m.ap != null && m.ap !== '').map((m) => m.baseName)
    targetDetail.deleteLocked = targetDetail.keyLocked === true || nextMounts.length > 0
      || (targetDetail.mountedSuppliers?.length ?? 0) > 0
    return raw
  }
  return apiRow('挂载基地与参考价', '/project/detail-bases-save', {
    id, detailId,
    items: items.map((i) => ({ baseId: i.baseId, ap: i.ap })),
    ...(reason.trim() ? { reason: reason.trim() } : {}),
  })
}

/**
 * 新增/编辑价格区间 (原 ProjPricingTab.onRangeSaved 搬迁)。
 * edit 且条目还是 legacy 单一价时视为首条真区间; API 轨此情形不传 idx (= 后端按新增落)。
 */
export async function saveRange(
  id: string, sup: string, supName: string, itemIdx: number,
  mode: 'add' | 'edit', idx: number, rg: PriceRange, reason = '',
): Promise<Project> {
  const raw = requireRow(id)
  const item = raw.parties.find((q) => q.sup === sup)?.items[itemIdx]
  if (!item) throw new Error(MSG_NOT_FOUND)
  const combo = `${item.type} · ${item.unit} · ${item.stage || '-'}`
  const price = rg.ap == null ? '价未定' : effectiveText(rg.ap)
  if (!PROJ_API_ON) {
    if (rangeEntryNeedsReason(item) && !reason.trim()) throw new Error(PRICE_CHANGE_REASON_MSG)
    if (mode === 'edit') {
      if (!item.ranges?.length) item.ranges = [rg]
      else item.ranges[idx] = rg
      logRange(raw, supName, '编辑价格区间', `${combo} · ${rg.from} ~ ${rg.to} @${price}`)
    } else {
      item.ranges = [...(item.ranges ?? []), rg]
      logRange(raw, supName, '新增价格区间', `${combo} · ${rg.from} ~ ${rg.to} @${price}`)
    }
    syncAp(item)
    return raw
  }
  const body: Record<string, unknown> = {
    id, sup,
    combo: { comboId: item.comboId, type: item.type, unit: item.unit, stage: item.stage },
    range: rg,
    reason: reason.trim(),
  }
  if (mode === 'edit' && item.ranges?.length) body.idx = idx
  return apiRow(mode === 'edit' ? '编辑价格区间' : '新增价格区间', '/project/range-save', body)
}

/** 删除价格区间 (原 ProjPricingTab.confirmDel 搬迁; 删空 ap=null = 回到价未定) */
export async function deleteRange(
  id: string, sup: string, supName: string, itemIdx: number, rgIdx: number, reason = '',
): Promise<Project> {
  const raw = requireRow(id)
  const item = raw.parties.find((q) => q.sup === sup)?.items[itemIdx]
  if (!item) throw new Error(MSG_NOT_FOUND)
  if (!PROJ_API_ON) {
    if (rangeEntryNeedsReason(item) && !reason.trim()) throw new Error(PRICE_CHANGE_REASON_MSG)
    const rg = displayRanges(item)[rgIdx] ?? null
    if (!rg) throw new Error(MSG_NOT_FOUND)
    const combo = `${item.type} · ${item.unit} · ${item.stage || '-'}`
    if (item.ranges?.length) {
      item.ranges.splice(rgIdx, 1)
      if (!item.ranges.length) item.ap = null
      else syncAp(item)
    } else {
      item.ap = null
    }
    logRange(raw, supName, '删除价格区间', `${combo} · ${rg.from} ~ ${rg.to}`)
    return raw
  }
  return apiRow('删除价格区间', '/project/range-del', {
    id, sup,
    combo: { comboId: item.comboId, type: item.type, unit: item.unit, stage: item.stage },
    idx: rgIdx,
    reason: reason.trim(),
  })
}

/** 填写日报 (原 ProjDailyModal.save 搬迁)。日报汇总单轨 (2026-10-18 定案): 恒「汇总填写」
 *  (sup=DAILY_ALL), 只进项目总量 (biz/daily 的 dailyAllQty), 不累计进任何供应商 done ——
 *  也就不会被带进结算默认数量; 同一天再填 = 覆盖 (mock 轨删旧插新, 后端 daily-add 同语义)。
 *  供应商明细等信息走 remark (自由文本、不强制; 后端存 qty JSONB remark 键)。 */
export async function addDaily(
  id: string, date: string, quality: number | '',
  items: { type: string; unit: string; qty: number }[],
  heads: Record<string, number>, remark: string,
): Promise<Project> {
  if (!date) throw new Error('日期为必填，且只能填今天或更早')
  const today = todayText()
  if (date > today) throw new Error('只能填今天或更早')
  const raw = requireRow(id)
  const rows = items.map((i) => ({ type: i.type, unit: i.unit, qty: Number(i.qty) || 0 }))
  const total = rows.reduce((s, i) => s + i.qty, 0)
  if (!PROJ_API_ON) {
    // 同一天再填是**覆盖** (SRC dfExist「保存即覆盖」): 旧行整条替换 (含 remark);
    // 汇总行从不进任何供应商 done (定案8), done 记账分支随按供应商填报一并停用
    const old = (raw.daily ?? []).find((d) => d.date === date && d.sup === DAILY_ALL) ?? null
    raw.daily = (raw.daily ?? []).filter((d) => !(d.date === date && d.sup === DAILY_ALL))
    raw.daily.unshift({ date, sup: DAILY_ALL, by: sessionName(), quality, items: rows, heads, remark })
    raw.logs.unshift({
      at: nowStr(),
      act: old ? '修改日报' : '填写日报',
      who: sessionName(),
      detail: `汇总填写：${date} 日产量 ${total}`, // 名位与后端留痕 (ProjectConstants「汇总填写」) 同口径
    })
    return raw
  }
  // 哨兵 '__ALL__' 只存在于读侧回显 (后端 ProjectDailyView.sup), 请求无 sup 字段 (D1 起 DTO 已砍)
  return apiRow('填写日报', '/project/daily-add', { id, date, quality, remark, items: rows, heads })
}

/** 添加项目成员 (原 ProjMembersTab.add 搬迁; 留痕 detail=成员名) */
export async function addMember(id: string, name: string): Promise<Project> {
  if (!PROJ_API_ON) {
    const raw = requireRow(id)
    raw.members = [...(raw.members ?? []), name]
    raw.logs.unshift({ at: nowStr(), act: '添加成员', who: sessionName(), detail: name })
    return raw
  }
  return apiRow('添加成员', '/project/member-add', { id, name })
}

/** 移出项目成员: 走 /project/update 整行换 members (API 轨后端 update 不写该列, 已登记 S 线缺口) */
export async function removeMember(id: string, name: string): Promise<Project> {
  const raw = requireRow(id)
  const members = (raw.members ?? []).filter((m) => m !== name)
  if (!PROJ_API_ON) {
    raw.members = members
    raw.logs.unshift({ at: nowStr(), act: '移除成员', who: sessionName(), detail: name })
    return raw
  }
  const d: ProjBaseInput = {
    name: raw.name, customer: raw.customer, pm: raw.pm, started: raw.started, deadline: raw.deadline,
    accuracy: raw.accuracy, insiders: raw.insiders, members, tags: [...raw.tags], stages: [...raw.stages],
    pricing: raw.pricing.map((r) => ({ ...r })), pms: projPms(raw), bizOwners: projBizOwners(raw), assistants: projAssistants(raw),
  }
  return apiRow('移除成员', '/project/update', { id, ...baseBody(d) })
}

/** 催办 (BR-PRO-20: 纯通知不改流程状态, 新行在前); API 轨后端 urges 不持久化 (S 线缺口同 F71) */
export async function urgeSupplier(
  id: string, input: { sup: string, supName: string, title: string, body: string, to: string[] },
): Promise<Project> {
  const raw = requireRow(id)
  const urges = raw.urges ?? []
  const at = nowStr()
  const row: ProjUrge = { id: `PU-${urges.length}-${at}`, at, by: sessionName(), ...input }
  if (!PROJ_API_ON) {
    raw.urges = [row, ...urges]
    raw.logs.unshift({ at, act: '项目催办', who: row.by, detail: `催办 ${input.supName}：${input.title}` })
    return raw
  }
  return apiRow('项目催办', '/project/urge', { ...row, id })
}

// —— GET /api/projects 读端点换水 (B3, bootstrap 退役): 聚合行直发 ——
/**
 * 触发一次换水 (已开启域开关才有意义)。
 * 模块 import 时自动跑一次; 视图 onMounted 再兜一次 —— 首屏未登录导致的失败在这里重试。
 * rows=null (denyBases/scope 整键不发): 保持现值不清空; [] 合法真空态照常清空 (OPT-18)。
 */
/** 字段 ACL 消费 (P3 收支卡): 详情壳 hiddenColumns 读键切片记录 (形如 {projects:['ar','ap']}),
 *  详情页按行键减行渲染 —— 「字段被裁」不渲染 0.00 行; 缺省无记录 = 全可见 (mock 轨自然全可见)。 */
export const PROJ_HIDDEN_FIELDS = reactive<Record<string, string[]>>({})

export const { boot: ensureProjectsBoot, reset: resetProjectsBoot } = makeBoot(PROJ_API_ON, async () => {
  const d = unwrap(await get<Envelope<{ rows?: Project[] | null }>>('/projects'), '读取项目')
  if (!d.rows) return
  PROJECTS.splice(0, PROJECTS.length, ...d.rows.map(normalizeRow))
}, 'projects')

void ensureProjectsBoot()

/**
 * 手动重取 (读模型 K1): 作废 boot 备忘 + 立即重拉换水。
 * 成功静默返回; 失败抛人话错误 (取自 BOOT_ERRORS) 由调用方 toast —— 重拉期间旧数据保持展示,
 * 失败槽位为 null 可再次点钮真发。
 */
export async function refreshProjects(): Promise<void> {
  resetProjectsBoot()
  await ensureProjectsBoot()
  const err = BOOT_ERRORS['projects']
  if (err) throw new Error(err)
}

// —— GET /api/project/{id} 详情单行 (读模型三刀 K2): 壳 {rows:[单行], hiddenColumns} 同列表 ——
/**
 * 后台单行重取: 响应行 applyProjectRow 定点重注 (与写后重注同一落点), 详情页内存有行 0 等待
 * 不变, 行内嵌套段照后端权威刷新。mock 轨不发音; 行不可见/不存在 (PRJ-0001) 抛人话错误 ——
 * 调用方静默 (后台刷新是锦上添花, 旧数据照显示, 空态由 boot 兜底链路说话)。
 */
export async function fetchProjectRow(id: string): Promise<void> {
  if (!PROJ_API_ON) return
  const d = unwrap(
    await get<Envelope<{ rows?: Project[] | null; hiddenColumns?: Record<string, string[]> }>>(
      `/project/${encodeURIComponent(id)}`,
    ),
    '读取项目',
  )
  if (d.rows?.[0]) applyProjectRow(normalizeRow(d.rows[0]))
  PROJ_HIDDEN_FIELDS[id] = d.hiddenColumns?.projects ?? []
}

// ──── 子模块转发 (刀D3 拆分: 同域子模块转发是常驻域入口形态, arch-guard EXEMPT 已带理由登记;
//      与生成链 facade 清欠对象〔跨域借道〕不同类, 转手导出专刀不在其射程) ────

export {
  itemDoneDerived, portalReconRows, portalReconTotal,
  CUSTOMER_DANGLING, NO_PRICING_NOTICE, PROJ_UNITS, PROJ_DATA_TYPES,
  projPms, projBizOwners, projAssistants, isProjPm, pmText, projShownMembers,
  projNameWarn, projNameIssue,
} from './projectDerived'
export type { PortalReconRow } from './projectDerived'
