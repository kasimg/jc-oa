// 审批域·自定义审批类型数据层 (刀D1 自 approval.ts 拆出, 纯搬移零行为变化)
// 覆盖: 自定义类型码基线 (formType 2000+, 表 hros_approval_custom_type, 写点 approval.flowdef.edit)
//   + 类型行形状 (V172 controls, 刀3 meta, 控件化刀1 component/preset/fields) + 发起渲染清单
//   + 双缓存台账 (APPROVAL_CUSTOM_TYPES 用户自建 / APPROVAL_TEMPLATES 全量含 19 预设) +
//   读端点 loadCustomTypes + 写动作 (create/rename/toggle/delete, 失败一律 throw 后端原句)。
// 组件/控件词表住 approvalComponents (本模块单向消费), 流程定义缓存住 approvalFlowShape
//   (deleteCustomType 清缓存单向消费)。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { assertApiOn, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { reqSeq } from '@/utils/reqSeq'
import { APPROVAL_API_ON } from './approvalShared'
import {
  CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_LEAVE_TYPE, ctrlInstanceName,
  type ApprovalComponentField, type ApprovalCtrlMeta,
} from './approvalComponents'
import { APPROVAL_FLOW_DEFS } from './approvalFlowShape'

// ──── 自定义审批类型 (本刀; formType 2000+, 表 hros_approval_custom_type, 写点 approval.flowdef.edit) ────

/** 自定义审批类型码基线 (本刀; 内置 1~103 不动, 自定义型 2000 起后端 hros_approval_custom_type 发号) */
export const CUSTOM_TYPE_BASE = 2000

/** 是否自定义审批类型 (2000+; 通用表单 = 事由必填 + 金额选填 + 附件, 条件维度 部门+金额) */
export function isCustomFormType(formType: number | null | undefined): boolean {
  return formType !== null && formType !== undefined && formType >= CUSTOM_TYPE_BASE
}

/** 自定义类型行 (ApprovalCustomTypeView; V172 controls, 刀3 meta, 控件化刀1 component/preset/fields) */
export interface ApprovalCustomTypeRow {
  id: string
  formType: number
  name: string
  remark: string
  enabled: boolean
  controls: string[]
  meta: Record<string, ApprovalCtrlMeta>
  /** 业务组件键 (NULL = 纯自定义; 预设行才有) */
  component?: string | null
  /** 系统预设行 (内置 19 组件, 缓存已滤除) */
  preset?: boolean
  /** 组件字段能力表 (仅 preset 行注入; 服务端 ApprovalComponentEnum 单源) */
  fields?: ApprovalComponentField[]
  /** 列表手工排序 (刀3; NULL = 未排过排尾部, 读序 sort 升 NULL 尾随 + formType 升序) */
  sort?: number | null
  /** 控件区排在业务字段组之前 (ext 缺键/false = 字段组在上, 存量口径) */
  controlsFirst: boolean
  /** 发起清单判据 (V269 服务端单源: 自建型看 enabled, 预设型看 apply_hidden 取反; V279 退役恒 false) */
  launchable: boolean
  /** 流程退役 (V279 服务端单源): 只影响流程设计清单与发起下拉可见性; 提交口不读 (历史单/模块入口照旧) */
  retired: boolean
  /** 结束日期必填 (ApprovalTypeEnum 单源; 纯自定义型恒 false) */
  endRequired: boolean
}

/**
 * 发起渲染清单 (条件维刀薄片): 池控件清单为底; 绑 leave 组件且池未挂 leaveType 时头部
 * 插入组件假期类型字段 (服务端发起闸同口径放行, 其余组件字段仍后置)。池内已挂 = 池序
 * 优先 (设计器排序), 不重复插。
 */
export function customCtrlRenderList(row: ApprovalCustomTypeRow | undefined): string[] {
  const controls = row?.controls ?? []
  if (row?.component === 'leave' && !controls.includes(CUSTOM_CONTROL_LEAVE_TYPE)) {
    return [CUSTOM_CONTROL_LEAVE_TYPE, ...controls]
  }
  return controls
}

/** 自定义类型缓存 (键 = formType 字符串; 2000+ 段全部行, 表哥单形状/金额控件读它;
 *  停用型也留缓存 —— 画布/详情/历史名回显仍要) */
export const APPROVAL_CUSTOM_TYPES = reactive<Record<string, ApprovalCustomTypeRow>>({})

/** 流程模板缓存 (键 = formType 字符串; 全量行含 19 预设 —— 设计器列表/编辑 + 发起清单
 *  (launchable 投影) 单源; 两缓存同源灌装不双请求) */
export const APPROVAL_TEMPLATES = reactive<Record<string, ApprovalCustomTypeRow>>({})

// ──── 行归一化 (照 org/personnel 先例: 后端行按 unknown 收, 逐键落形状, 缺键出空串/null) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function numOpt(v: unknown): number | null {
  if (v === null || v === undefined || v === '') return null
  const n = Number(v)
  return Number.isFinite(n) ? n : null
}
function intOr(v: unknown, fallback: number): number {
  return numOpt(v) ?? fallback
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}

/** meta 原文折结构态 (缺键折默认值, 与服务端 metaOf 同口径; 前端只吃已归一形状也稳)。
 *  段 B 三键要折: dictType/maxFiles/children (2026-11-11 走查暴露——漏折致发起侧 dictPick
 *  绑定类型落空, 下拉恒「暂无可选项」; 库与服务端下发均完好) */
function toCtrlMeta(key: string, r: Record<string, unknown>): ApprovalCtrlMeta {
  return {
    name: text(r.name) || ctrlInstanceName(key),
    required: r.required === true,
    hint: text(r.hint),
    content: text(r.content),
    dictType: r.dictType === undefined ? undefined : text(r.dictType),
    maxFiles: typeof r.maxFiles === 'number' ? r.maxFiles : undefined,
    children: Array.isArray(r.children)
      ? (listOf<Record<string, unknown>>(r.children) ?? []).map((c) => ({
          t: text(c.t),
          name: text(c.name),
          required: c.required === true,
          dictType: c.dictType === undefined ? undefined : text(c.dictType),
          maxFiles: typeof c.maxFiles === 'number' ? c.maxFiles : undefined,
        }))
      : undefined,
  }
}

function toCustomTypeRow(r: Record<string, unknown>): ApprovalCustomTypeRow {
  const controls = (listOf<unknown>(r.controls) ?? [CUSTOM_CONTROL_AMOUNT]).map((v) => text(v))
  const metaRaw = r.meta && typeof r.meta === 'object' && !Array.isArray(r.meta)
    ? r.meta as Record<string, unknown> : {}
  // 全键折叠 (刀2 起服务端 meta = 通用控件设置 ∪ 组件字段设置; 发起侧仍按 controls 取键)
  const meta: Record<string, ApprovalCtrlMeta> = {}
  for (const key of Object.keys(metaRaw)) {
    const m = metaRaw[key]
    meta[key] = m && typeof m === 'object' && !Array.isArray(m)
      ? toCtrlMeta(key, m as Record<string, unknown>)
      : { name: ctrlInstanceName(key), required: false, hint: '', content: '' }
  }
  return {
    id: text(r.id),
    formType: intOr(r.formType, 0),
    name: text(r.name),
    remark: text(r.remark),
    enabled: r.enabled !== false,
    controls,
    meta,
    component: r.component == null ? null : text(r.component),
    preset: r.preset === true,
    sort: numOpt(r.sort),
    controlsFirst: r.controlsFirst === true,
    // 发起清单判据只认服务端下发的显式 true (V269 单源; 缺字段 = 不可发起, 不猜)
    launchable: r.launchable === true,
    // 退役只认显式 true (V279; 缺字段 = 未退役 —— 存量行/旧接口回显不误藏)
    retired: r.retired === true,
    endRequired: r.endRequired === true,
    fields: listOf<Record<string, unknown>>(r.fields)?.map((f) => ({
      key: text(f.key),
      name: text(f.name),
      renameable: f.renameable === true,
      requiredLocked: f.requiredLocked === true,
      input: f.input !== false,
    })),
  }
}

const customTypesSeq = reqSeq()
let pendingCreations: Set<string> | undefined

/** 自定义类型全集 (登录即可读; 失败清缓存 = 发起下拉无行, 不挡审批主流程。
 *  双缓存灌装: APPROVAL_TEMPLATES 收全量行 (含 19 预设, 设计器列表与发起清单单源);
 *  APPROVAL_CUSTOM_TYPES 收 2000+ 段全部行 —— 含「域预设」(如 V247 报销 2100, preset=TRUE):
 *  表单仍是自定义控件形态, 发起/设计器都按类型键读这里的 controls/meta, 不收就到不了画面。 */
export async function loadCustomTypes(): Promise<void> {
  const seq = customTypesSeq.next()
  const created = new Set<string>()
  pendingCreations = created
  try {
    const shell = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] }>>(
      '/approval/customtype'), '读取自定义审批类型')
    if (!customTypesSeq.isLatest(seq)) return
    const rows = (shell.rows ?? []).map(toCustomTypeRow)
    Object.keys(APPROVAL_CUSTOM_TYPES).filter((key) => !created.has(key)).forEach((key) => delete APPROVAL_CUSTOM_TYPES[key])
    Object.keys(APPROVAL_TEMPLATES).filter((key) => !created.has(key)).forEach((key) => delete APPROVAL_TEMPLATES[key])
    for (const row of rows) {
      const key = String(row.formType)
      if (created.has(key)) continue
      APPROVAL_TEMPLATES[key] = row
      if (row.formType >= CUSTOM_TYPE_BASE) {
        APPROVAL_CUSTOM_TYPES[key] = row
      }
    }
  } catch {
    if (!customTypesSeq.isLatest(seq) || created.size > 0) return
    Object.keys(APPROVAL_CUSTOM_TYPES).forEach((k) => delete APPROVAL_CUSTOM_TYPES[k])
    Object.keys(APPROVAL_TEMPLATES).forEach((k) => delete APPROVAL_TEMPLATES[k])
  } finally {
    if (pendingCreations === created) pendingCreations = undefined
  }
}

// ──── 选项投影 (单源 = 服务端行; 流程列表与发起下拉同吃本段, 名称/启停/止日全由库驱动) ────

/** 模板行全量序 (sort 升 NULL 尾随, 尾段 formType 升序; 服务端读序同口径) */
export function templatesOrdered(): ApprovalCustomTypeRow[] {
  return Object.values(APPROVAL_TEMPLATES)
    .sort((a, b) => (a.sort ?? Number.MAX_SAFE_INTEGER) - (b.sort ?? Number.MAX_SAFE_INTEGER)
      || a.formType - b.formType)
}

/** 流程设计清单 (V279 退役只藏可见清单; 历史名/提交口照旧走 templatesOrdered/typeNameOf 全量缓存) */
export function designableTemplates(): ApprovalCustomTypeRow[] {
  return templatesOrdered().filter((t) => !t.retired)
}

/** 发起清单 (只认 launchable 行, 同全量序) */
export function launchableTemplates(): ApprovalCustomTypeRow[] {
  return templatesOrdered().filter((t) => t.launchable)
}

/** 类型名 (吃缓存全量行 —— 停发/隐藏/停用行照常回显, 历史单类型列不空白; 缺行空串) */
export function typeNameOf(formType: number): string {
  return APPROVAL_TEMPLATES[String(formType)]?.name ?? ''
}

/** 结束日期必填 (服务端 endRequired 单源; 缺行 = false) */
export function endRequiredOf(formType: number | null | undefined): boolean {
  return formType === null || formType === undefined
    ? false
    : APPROVAL_TEMPLATES[String(formType)]?.endRequired === true
}

/** 新建/改名共用的入参闸 */
function customTypeNameOf(name: string): string {
  if (!name.trim()) throw new Error('类型名称为必填')
  return name.trim()
}

/** 新建/改名共用的表单与绑定入参 (component 三态: undefined = 绑定不动 / '' = 解绑 /
 *  组件键 = 绑定; controls 缺省 = 表单不动, meta 随 controls) */
export interface ApprovalCustomTypeFormInput {
  controls?: string[]
  meta?: Record<string, ApprovalCtrlMeta>
  component?: string
  /** 控件区在业务字段组之前 (三态: undefined = 不动/false = 字段组在上/true = 控件区在上) */
  controlsFirst?: boolean
}

/** 新建流程模板 (formType 服务端 2000 起发号, 返回新行灌双缓存; form 缺省 = 金额控件 + 纯自定义) */
export async function createCustomType(
  name: string,
  remark: string,
  form?: ApprovalCustomTypeFormInput,
): Promise<ApprovalCustomTypeRow> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '新建自定义审批')
  const view = unwrap(await post<Envelope<Record<string, unknown>>>('/approval/customtype/save',
    {
      name: customTypeNameOf(name),
      remark: remark.trim() || undefined,
      component: form?.component,
      controls: form?.controls ?? undefined,
      meta: form?.controls ? (form.meta ?? undefined) : undefined,
      controlsFirst: form?.controlsFirst,
    }), '新建自定义审批')
  const row = toCustomTypeRow(view)
  pendingCreations?.add(String(row.formType)) // 进行中的全量读取可能未包含新模板
  APPROVAL_CUSTOM_TYPES[String(row.formType)] = row
  APPROVAL_TEMPLATES[String(row.formType)] = row
  return row
}

/** 改名/备注/表单/组件绑定 (id 定位; 成功回显行灌双缓存) */
export async function renameCustomType(
  id: string,
  name: string,
  remark: string,
  form?: ApprovalCustomTypeFormInput,
): Promise<void> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '保存自定义审批')
  const view = unwrap(await post<Envelope<Record<string, unknown>>>('/approval/customtype/save',
    {
      id,
      name: customTypeNameOf(name),
      remark: remark.trim() || undefined,
      component: form?.component,
      controls: form?.controls ?? undefined,
      meta: form?.controls ? (form.meta ?? undefined) : undefined,
      controlsFirst: form?.controlsFirst,
    }), '保存自定义审批')
  const row = toCustomTypeRow(view)
  APPROVAL_CUSTOM_TYPES[String(row.formType)] = row
  APPROVAL_TEMPLATES[String(row.formType)] = row
}

/** 启用/停用 (停用 = 不可再发起, 存量单与流程定义不受影响) */
export async function toggleCustomType(id: string, enabled: boolean): Promise<void> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '变更自定义审批状态')
  const view = unwrap(await post<Envelope<Record<string, unknown>>>('/approval/customtype/toggle',
    { id, enabled }), '变更自定义审批状态')
  const row = toCustomTypeRow(view)
  APPROVAL_CUSTOM_TYPES[String(row.formType)] = row
  APPROVAL_TEMPLATES[String(row.formType)] = row
}

/** 删除 (该型已有审批单时后端拒删原句上屏; 成功清类型与流程定义缓存) */
export async function deleteCustomType(id: string): Promise<void> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '删除自定义审批')
  const view = unwrap(await post<Envelope<Record<string, unknown>>>('/approval/customtype/delete', { id }), '删除自定义审批')
  const formType = intOr(view.formType, 0)
  delete APPROVAL_CUSTOM_TYPES[String(formType)]
  delete APPROVAL_TEMPLATES[String(formType)]
  delete APPROVAL_FLOW_DEFS[String(formType)]
}

/**
 * 模板列表重排 (刀3): 全量新序 {formType, sort: 1..n} 一次性落库 (后端同事务), 成功
 * 后重拉双缓存 (D4① 写函数自闭环 —— 排序值吃读端点回显, 不在前端拼回灌)。
 */
export async function sortCustomTypes(items: { formType: number; sort: number }[]): Promise<void> {
  assertApiOn(APPROVAL_API_ON, '审批中心', '调整模板排序')
  await unwrap(await post<Envelope<null>>('/approval/customtype/sort', { items }), '调整模板排序')
  await loadCustomTypes()
}
