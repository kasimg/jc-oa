// 审批域·业务组件与通用控件词表 (刀D1 自 approval.ts 拆出, 纯搬移零行为变化)
// 覆盖: 业务组件词表 (控件化刀2 设计器, 照后端 ApprovalComponentEnum 19 组件镜像) +
//   通用控件词表 (V172 池 + 刀3 扩六件 + 绑定三件, 照后端 CUSTOM_CONTROL_POOL 九件) +
//   控件实例 id 派生 (类型/默认名/渲染形态/长度上限, 多实例刀: id = <type> 或 <type>#<n>) +
//   ext 控件快照解析 + 发起侧控件载荷拼装
//   (刀3 单源, 必填/长度/数字/日期前置闸与后端 APR-1099 同口径)。
// 本模块是词表叶 (零 data 层依赖); 自定义类型域住 approvalCustom, 流程树住 approvalFlowShape。

/** 组件分类 (照后端 Group; 模板列表分组与控件库业务页签共用) */
export const APPROVAL_COMPONENT_GROUPS: readonly { key: string; label: string }[] = [
  { key: 'PERSONNEL', label: '人事' },
  { key: 'ATTENDANCE', label: '假勤' },
  { key: 'ASSET', label: '资产' },
  { key: 'PAYROLL', label: '薪酬' },
]

/** 组件条目 (键/码/名/组; 模板行 fields 仍由服务端注入单源, 发起页只读展示吃 APPROVAL_COMPONENT_FIELDS 镜像) */
export interface ApprovalComponentOption {
  key: string
  code: number
  name: string
  group: string
  /** 发起入口不在审批中心的组件提示 (薪酬三型入口在薪酬模块) */
  entryNote?: string
}

export const APPROVAL_COMPONENTS: readonly ApprovalComponentOption[] = [
  { key: 'hire', code: 1, name: '录用', group: 'PERSONNEL' },
  { key: 'regular', code: 2, name: '转正申请', group: 'PERSONNEL' },
  { key: 'resign', code: 3, name: '离职申请', group: 'PERSONNEL' },
  { key: 'transfer', code: 4, name: '调岗', group: 'PERSONNEL' },
  { key: 'leave', code: 9, name: '请假', group: 'ATTENDANCE' },
  { key: 'outing', code: 10, name: '外出', group: 'ATTENDANCE' },
  { key: 'trip', code: 11, name: '出差', group: 'ATTENDANCE' },
  { key: 'overtime', code: 12, name: '加班', group: 'ATTENDANCE' },
  { key: 'patchCard', code: 13, name: '打卡补卡', group: 'ATTENDANCE' },
  { key: 'shiftSwap', code: 30, name: '调班', group: 'ATTENDANCE' },
  { key: 'cancelLeave', code: 32, name: '销假', group: 'ATTENDANCE' },
  { key: 'assetIssue', code: 40, name: '物品领用', group: 'ASSET' },
  { key: 'assetLoan', code: 41, name: '资产租借', group: 'ASSET' },
  { key: 'assetReturn', code: 42, name: '资产归还', group: 'ASSET' },
  { key: 'assetRepair', code: 43, name: '物品维修', group: 'ASSET' },
  { key: 'assetScrap', code: 44, name: '资产报废', group: 'ASSET' },
  { key: 'payrollEnroll', code: 100, name: '入职定薪', group: 'PAYROLL', entryNote: '发起入口在薪酬模块' },
  { key: 'payrollAdjust', code: 101, name: '薪资调整', group: 'PAYROLL', entryNote: '发起入口在薪酬模块' },
  { key: 'payrollPay', code: 103, name: '薪资发放', group: 'PAYROLL', entryNote: '发起入口在薪酬模块' },
]

/** 组件键 → 词表条目 (越界 null) */
export function componentOfKey(key: string | null | undefined): ApprovalComponentOption | null {
  if (!key) return null
  return APPROVAL_COMPONENTS.find((c) => c.key === key) ?? null
}

/** 表单通用控件名 (V172 池仅金额, 刀3 扩六件; 控件化刀1 扩绑定三件) */
export const CUSTOM_CONTROL_AMOUNT = 'amount'
export const CUSTOM_CONTROL_TEXT = 'text'
export const CUSTOM_CONTROL_TEXTAREA = 'textarea'
export const CUSTOM_CONTROL_NUMBER = 'number'
export const CUSTOM_CONTROL_DATE = 'date'
export const CUSTOM_CONTROL_NOTE = 'note'
/** 绑定三控件 (L1 选项源绑定: 成员→账号表 / 部门→组织架构树 / 假期类型→假种表) */
export const CUSTOM_CONTROL_MEMBER = 'member'
export const CUSTOM_CONTROL_DEPT = 'dept'
export const CUSTOM_CONTROL_LEAVE_TYPE = 'leaveType'
/** 段 B 新五件 (字典单选/附件/明细容器/项目/公司账户; 后端 ApprovalCtrlConstants 镜像) */
export const CUSTOM_CONTROL_DICT_PICK = 'dictPick'
export const CUSTOM_CONTROL_ATTACH = 'attach'
export const CUSTOM_CONTROL_LINES = 'lines'
export const CUSTOM_CONTROL_PROJECT = 'project'
export const CUSTOM_CONTROL_CO_ACCOUNT = 'coAccount'
/** 基地业务组件 (单选下拉, 候选 = 基地档案; 值 = JSON {id,name} 文本快照, 同 project) */
export const CUSTOM_CONTROL_BASE = 'base'
/** 资产选择子件 (刀5 领用明细行: 只进 lines 子件白名单, 不进顶层控件池 —— 台账候选
 *  值 = assetCode 一物一码; 后端 ApprovalCtrlConstants.LINES_CHILD_ASSET 同值镜像) */
export const CUSTOM_CONTROL_ASSET = 'asset'

/** 明细子控件条目 (镜像后端 ApprovalCtrlProps.Child; t = 实例 id: 首例裸键 / 续例 <type>#<n>,
 *  同型可重复五件, amount/number/asset 单例裸键由保存口闸保证) */
export interface ApprovalCtrlChild {
  t: string
  name: string
  required: boolean
  dictType?: string
  maxFiles?: number
}

/** 控件设置 (刀3; 与后端 ApprovalCtrlProps 同形; 缺省键折默认值在服务端归一)。
 *  段 B 扩: dictPick 绑定字典类型 / attach 数量上限 / lines 子控件配置 */
export interface ApprovalCtrlMeta {
  name: string
  required: boolean
  hint: string
  content: string
  dictType?: string
  maxFiles?: number
  children?: ApprovalCtrlChild[]
}

/** 组件字段能力条目 (镜像后端 ComponentFieldView: 白名单内可改名 / 锁死必填 / 折算展示) */
export interface ApprovalComponentField {
  key: string
  name: string
  renameable: boolean
  requiredLocked: boolean
  input: boolean
}

/**
 * 内置组件字段能力镜像 (服务端 ApprovalComponentEnum 单源; 只收录发起页自绘只读项的组件)。
 * 模板行 fields 仍是服务端下发权威 —— 本表补前端只读展示口与镜像钉测; 改表须同步服务端枚举。
 * patchCard: 卡类型/班段 input=false (按补卡时刻与当日班次自动带出, 名称/必填锁死语义照旧)。
 * outing/trip: 开始/结束时间 (日期+时刻一组) + 外出时长 input=false (服务端算分钟落 ext.durationMinutes)。
 * overtime: 开始/结束时间 (日期+时刻一组) + 加班时长 input=false (同日起止, 服务端算分钟)。
 */
export const APPROVAL_COMPONENT_FIELDS: Readonly<Record<string, readonly ApprovalComponentField[]>> = {
  patchCard: [
    { key: 'workDate', name: '补卡日期', renameable: false, requiredLocked: true, input: true },
    { key: 'punchType', name: '卡类型', renameable: false, requiredLocked: true, input: false },
    { key: 'punchedAt', name: '补卡时刻', renameable: false, requiredLocked: true, input: true },
    { key: 'stageNo', name: '班段', renameable: false, requiredLocked: false, input: false },
  ],
  shiftSwap: [
    { key: 'workDate', name: '调班日期', renameable: false, requiredLocked: true, input: true },
    { key: 'targetShiftId', name: '目标班次', renameable: false, requiredLocked: true, input: true },
  ],
  outing: [
    { key: 'startDate', name: '开始时间', renameable: false, requiredLocked: true, input: true },
    { key: 'endDate', name: '结束时间', renameable: false, requiredLocked: true, input: true },
    { key: 'duration', name: '外出时长', renameable: false, requiredLocked: false, input: false },
  ],
  trip: [
    { key: 'startDate', name: '开始时间', renameable: false, requiredLocked: true, input: true },
    { key: 'endDate', name: '结束时间', renameable: false, requiredLocked: true, input: true },
    { key: 'duration', name: '外出时长', renameable: false, requiredLocked: false, input: false },
  ],
  overtime: [
    { key: 'startDate', name: '开始时间', renameable: false, requiredLocked: true, input: true },
    { key: 'endDate', name: '结束时间', renameable: false, requiredLocked: true, input: true },
    { key: 'duration', name: '加班时长', renameable: false, requiredLocked: false, input: false },
  ],
}

/** 控件池词表 (照后端 CUSTOM_CONTROL_POOL 十五件; type = 发起渲染形态, note 只配 content
 *  不发起渲染, attach 值走整单附件区不发起渲染, lines 是容器控件; biz = 业务组件页签归属) */
export const APPROVAL_CTRL_POOL: readonly {
  key: string
  type: 'amount' | 'text' | 'textarea' | 'number' | 'date' | 'note' | 'member' | 'dept'
    | 'leaveType' | 'dictPick' | 'attach' | 'lines' | 'project' | 'coAccount' | 'base'
  defaultName: string
  biz?: boolean
}[] = [
  { key: CUSTOM_CONTROL_AMOUNT, type: 'amount', defaultName: '金额' },
  { key: CUSTOM_CONTROL_TEXT, type: 'text', defaultName: '单行输入' },
  { key: CUSTOM_CONTROL_TEXTAREA, type: 'textarea', defaultName: '多行输入' },
  { key: CUSTOM_CONTROL_NUMBER, type: 'number', defaultName: '数字' },
  { key: CUSTOM_CONTROL_DATE, type: 'date', defaultName: '日期' },
  { key: CUSTOM_CONTROL_NOTE, type: 'note', defaultName: '说明文字' },
  { key: CUSTOM_CONTROL_MEMBER, type: 'member', defaultName: '成员' },
  { key: CUSTOM_CONTROL_DEPT, type: 'dept', defaultName: '部门' },
  { key: CUSTOM_CONTROL_LEAVE_TYPE, type: 'leaveType', defaultName: '假期类型' },
  { key: CUSTOM_CONTROL_DICT_PICK, type: 'dictPick', defaultName: '字典单选' },
  { key: CUSTOM_CONTROL_ATTACH, type: 'attach', defaultName: '附件' },
  { key: CUSTOM_CONTROL_LINES, type: 'lines', defaultName: '明细' },
  { key: CUSTOM_CONTROL_PROJECT, type: 'project', defaultName: '项目', biz: true },
  { key: CUSTOM_CONTROL_CO_ACCOUNT, type: 'coAccount', defaultName: '公司账户', biz: true },
  { key: CUSTOM_CONTROL_BASE, type: 'base', defaultName: '基地', biz: true },
]

/** 明细子控件白名单八件 (镜像后端 LINES_CHILD_POOL; 刀5 领用明细行接资产选择) */
export const LINES_CHILD_POOL: readonly string[] = [
  CUSTOM_CONTROL_TEXT, CUSTOM_CONTROL_TEXTAREA, CUSTOM_CONTROL_NUMBER,
  CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_DATE, CUSTOM_CONTROL_DICT_PICK,
  CUSTOM_CONTROL_ATTACH, CUSTOM_CONTROL_ASSET,
]

/** 子控件默认名 (asset 不进顶层控件池, ctrlDefaultName 查不到 —— 子件名单源此表) */
export const LINES_CHILD_NAMES: Readonly<Record<string, string>> = {
  [CUSTOM_CONTROL_ASSET]: '资产',
}

/** 明细单例子控件三件 (金额合计 / 领用数量闸 / 资产回写只认裸键, 各一列) */
export const SINGLE_LINES_CHILD: readonly string[] = [
  CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_NUMBER, CUSTOM_CONTROL_ASSET,
]

/** 明细可重复子控件五件 (明细 = 壳子, 同型可多列: t = text / text#2 …) = 白名单减单例三件 */
export const REPEATABLE_LINES_CHILD: readonly string[] =
  LINES_CHILD_POOL.filter((t) => !SINGLE_LINES_CHILD.includes(t))

/** 报销内置型码位 (V247 起 preset=TRUE 的域预设行; 与后端 ApprovalCtrlConstants.PRESET_REIM_FORM_TYPE
 *  同值) */
export const REIM_FORM_TYPE = 2100

/** 报销明细内置五列 (V252 固化形状; 镜像后端 ApprovalCtrlConstants.PRESET_REIM_LINES):
 *  设计器对 preset 报销行不渲染列配置面板, 明细块整删后再加回按本表复原 ("加回 = 固定结构")。
 *  改形状 = 同时改后端常量与 V252 迁移。 */
export const REIM_LINES_CHILDREN: readonly ApprovalCtrlChild[] = [
  { t: CUSTOM_CONTROL_DICT_PICK, name: '费用类型', required: true, dictType: 'expense_type' },
  { t: CUSTOM_CONTROL_DATE, name: '发生时间', required: true },
  { t: CUSTOM_CONTROL_AMOUNT, name: '费用金额', required: true },
  { t: CUSTOM_CONTROL_TEXTAREA, name: '费用说明', required: false },
  { t: CUSTOM_CONTROL_ATTACH, name: '', required: true },
]

/** 实例 id → 类型键 (# 前段; 首例裸键与存量键一致。多实例刀, 镜像后端 typeOf) */
export function ctrlTypeId(id: string): string {
  const i = id.indexOf('#')
  return i < 0 ? id : id.slice(0, i)
}

/** 实例 id 序号 (裸键 = 1; 非规范整数折 0 防御, 形状闸在服务端保存口) */
function ctrlInstanceSeq(id: string): number {
  const i = id.indexOf('#')
  if (i < 0) return 1
  const suffix = id.slice(i + 1)
  const n = Number(suffix)
  return Number.isInteger(n) && String(n) === suffix ? n : 0
}

/** 控件键 → 默认名 (池外折子件名表再折原键; 镜像后端 ApprovalCustomTypeMapping.defaultName) */
export function ctrlDefaultName(key: string): string {
  return APPROVAL_CTRL_POOL.find((c) => c.key === key)?.defaultName
    ?? LINES_CHILD_NAMES[key] ?? key
}

/** 实例 id → 默认名 (序号 ≥2 尾号区分同型多实例; 镜像后端 defaultName 归一) */
export function ctrlInstanceName(id: string): string {
  const seq = ctrlInstanceSeq(id)
  const base = ctrlDefaultName(ctrlTypeId(id))
  return seq > 1 ? base + seq : base
}

/** 类型 → 同型可否多实例 (amount 走金额列 / leaveType 条件维按键取值 / attach/lines/project/
 *  coAccount/base 各自全局唯一位; dictPick 放开多栏 —— 每栏各绑字典类型, 实例键区分) */
export function ctrlRepeatable(type: string): boolean {
  return type !== CUSTOM_CONTROL_AMOUNT && type !== CUSTOM_CONTROL_LEAVE_TYPE
    && type !== CUSTOM_CONTROL_ATTACH && type !== CUSTOM_CONTROL_LINES
    && type !== CUSTOM_CONTROL_PROJECT && type !== CUSTOM_CONTROL_CO_ACCOUNT
    && type !== CUSTOM_CONTROL_BASE
}

/** 实例 id 分配内核 (顶层控件与明细子控件共用): 首例裸键, 续例取最小未用 <type>#<n>;
 *  不可重复型已有即 null = 不可再加。shortcut: 序号不设前端上限, 超 99 由服务端保存闸拒带人话。 */
function nextInstanceIdOf(ids: readonly string[], type: string, repeatable: boolean): string | null {
  if (!ids.includes(type)) return type
  if (!repeatable) return null
  let n = 2
  while (ids.includes(`${type}#${n}`)) n++
  return `${type}#${n}`
}

/**
 * 往清单再加一个该类型控件时的实例 id (设计器画布消费): 首例 = 裸键 (与存量一致),
 * 续例 = <type>#<n> 取最小未用序号; 单例型已有即 null = 不可再加。
 */
export function nextCtrlInstanceId(controls: string[], type: string): string | null {
  return nextInstanceIdOf(controls, type, ctrlRepeatable(type))
}

/** 往明细再加一个该类型子控件时的实例 id (同型可重复型走 #<n>, 单例三件已有即 null) */
export function nextChildInstanceId(children: ApprovalCtrlChild[], type: string): string | null {
  return nextInstanceIdOf(children.map((c) => c.t), type, REPEATABLE_LINES_CHILD.includes(type))
}

/** 明细子控件加钮候选 (设计器右侧面板消费): 可重复型恒出 (同型可多列), 单例型已加即不出;
 *  返回类型键 + 默认名, 实例 id 由 nextChildInstanceId 在点选时分配。 */
export function linesChildCandidates(
  children: ApprovalCtrlChild[],
): { v: string, t: string }[] {
  const used = new Set(children.map((c) => ctrlTypeId(c.t)))
  return LINES_CHILD_POOL
    .filter((t) => REPEATABLE_LINES_CHILD.includes(t) || !used.has(t))
    .map((t) => ({ v: t, t: ctrlDefaultName(t) }))
}

/** 实例 id → 渲染形态 (按 # 前段类型查池; 池外折 text; 老快照防御) */
export function ctrlTypeOf(key: string): string {
  return APPROVAL_CTRL_POOL.find((c) => c.key === ctrlTypeId(key))?.type ?? 'text'
}

/** 值控件填写长度上限 (按 # 前段类型判; 镜像后端 CTRL_*_MAX; maxlength 与提交闸同源) */
export function ctrlValueMax(key: string): number {
  const t = ctrlTypeId(key)
  if (t === CUSTOM_CONTROL_TEXTAREA) return 2000
  if (t === CUSTOM_CONTROL_NUMBER) return 20
  if (t === CUSTOM_CONTROL_PROJECT || t === CUSTOM_CONTROL_CO_ACCOUNT
    || t === CUSTOM_CONTROL_BASE) return 300
  return 200
}

/**
 * 通用控件快照行 (form.ext.ctrls[]; k 控件实例 id / n 控件名 / t 类型键 / v 值;
 * n/t 服务端权威 —— 改控件名不影响已交单显示; 存量单 k==t==裸键)。
 */
export interface ApprovalCtrlSnapshot {
  k: string
  n: string
  t: string
  v: string
}

/** form.ext → 控件快照行 (非对象/形状不识别/杂形状折空; 详情与重提预填共用) */
export function parseCtrlSnapshot(ext: string): ApprovalCtrlSnapshot[] {
  if (!ext) return []
  let raw: unknown
  try {
    raw = JSON.parse(ext)
  } catch {
    return []
  }
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return []
  const ctrls = (raw as Record<string, unknown>).ctrls
  if (!Array.isArray(ctrls)) return []
  return ctrls
    .filter((it): it is Record<string, unknown> => !!it && typeof it === 'object' && !Array.isArray(it))
    .map((it) => ({
      k: typeof it.k === 'string' ? it.k : '',
      n: typeof it.n === 'string' ? it.n : '',
      t: typeof it.t === 'string' ? it.t : '',
      v: typeof it.v === 'string' ? it.v : '',
    }))
    .filter((row) => row.k && row.v)
}

/**
 * 明细快照行 (form.ext.lines[].rows[]; 行对象子键 = 子控件实例 id, 行内附件 = attach 类
 * 子键数组自持)。脏 JSON / 杂形状折 null (求值/回显不炸链)。
 */
export type LinesRow = Record<string, unknown>

/** rows JSON 串 → 行数组 (lines 发起值单源是 ctrlValues 里的 JSON 串; 脏值折 null) */
export function parseLinesRows(json: string | undefined): LinesRow[] | null {
  if (!json) return null
  try {
    const raw: unknown = JSON.parse(json)
    if (!Array.isArray(raw)) return null
    return raw.filter((r): r is LinesRow => !!r && typeof r === 'object' && !Array.isArray(r))
  } catch {
    return null
  }
}

/** 行数组金额列合计 (遍历行内 amount 类型格求和; 无金额列/空/坏值 = '') */
export function linesAmountOf(json: string | undefined): string {
  const rows = parseLinesRows(json)
  if (!rows) return ''
  let total = 0
  for (const row of rows) {
    const keys = Object.keys(row).filter((k) => ctrlTypeId(k) === CUSTOM_CONTROL_AMOUNT)
    if (!keys.length) return ''
    for (const key of keys) {
      const v = row[key]
      const n = typeof v === 'string' ? Number(v.trim()) : NaN
      if (!Number.isFinite(n)) return ''
      total += n
    }
  }
  return String(total)
}

/** 明细控件值 (rows JSON 串) 金额合计 — ctrlValues 消费别名 (语义名给 ApplyModal onCtrlChange) */
export const ctrlLinesSum = linesAmountOf

/** form.ext → 明细快照 (实例 id → rows JSON 串; 重提预填回灌 ctrlValues 用) */
export function parseLinesSnapshot(ext: string | undefined): Record<string, string> {
  if (!ext) return {}
  let raw: unknown
  try {
    raw = JSON.parse(ext)
  } catch {
    return {}
  }
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return {}
  const lines = (raw as Record<string, unknown>).lines
  if (!Array.isArray(lines)) return {}
  const out: Record<string, string> = {}
  for (const item of lines) {
    if (item && typeof item === 'object' && !Array.isArray(item)
      && typeof (item as Record<string, unknown>).k === 'string'
      && Array.isArray((item as Record<string, unknown>).rows)) {
      out[(item as Record<string, unknown>).k as string] = JSON.stringify((item as Record<string, unknown>).rows)
    }
  }
  return out
}

/** 明细详情回显块 (吃快照 n/cols 服务端权威列头, 不依赖当前模板; 脏形状折空不出块) */
export interface LinesBlock {
  k: string
  n: string
  cols: { t: string; n: string }[]
  rows: LinesRow[]
}

/** form.ext → 明细回显块数组 (详情抽屉按行出表) */
export function parseLinesBlocks(ext: string | undefined): LinesBlock[] {
  if (!ext) return []
  let raw: unknown
  try {
    raw = JSON.parse(ext)
  } catch {
    return []
  }
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return []
  const lines = (raw as Record<string, unknown>).lines
  if (!Array.isArray(lines)) return []
  const out: LinesBlock[] = []
  for (const item of lines) {
    if (!item || typeof item !== 'object' || Array.isArray(item)) continue
    const o = item as Record<string, unknown>
    if (typeof o.k !== 'string' || !Array.isArray(o.rows) || !Array.isArray(o.cols)) continue
    const cols = o.cols
      .filter((c): c is Record<string, unknown> => !!c && typeof c === 'object')
      .map((c) => ({ t: String(c.t ?? ''), n: String(c.n ?? '') }))
      .filter((c) => c.t)
    out.push({
      k: o.k,
      n: typeof o.n === 'string' ? o.n : o.k,
      cols,
      rows: o.rows.filter((r): r is LinesRow => !!r && typeof r === 'object' && !Array.isArray(r)),
    })
  }
  return out
}

/**
 * form.ext → 全部明细行的行内附件汇总 (报销抽屉发票双读, 杂项修复刀):
 * 遍历 parseLinesBlocks 各块各行, 拍平每个 attach 类型子键 (可重复附件列各收各的)的
 * {name,path} 条目 (判据同 ApprovalDetailDrawer.rowAttaches: 'name' in a && 'path' in a);
 * 脏形状跳过不炸。
 */
export function lineAttachFiles(ext: string | undefined): { name: string, path: string }[] {
  const files: { name: string, path: string }[] = []
  for (const block of parseLinesBlocks(ext)) {
    for (const row of block.rows) {
      for (const key of Object.keys(row)) {
        if (ctrlTypeId(key) !== CUSTOM_CONTROL_ATTACH) continue
        const v = row[key]
        if (!Array.isArray(v)) continue
        for (const a of v) {
          if (!a || typeof a !== 'object' || !('name' in a) || !('path' in a)) continue
          const o = a as Record<string, unknown>
          if (typeof o.path === 'string' && o.path) files.push({ name: String(o.name ?? ''), path: o.path })
        }
      }
    }
  }
  return files
}

/** 业务实体控件值拼装 (project/coAccount/base: 值 = JSON {id,name} 文本快照, 服务端权威重写名) */
export function entityValueJson(id: string, name: string): string {
  return JSON.stringify({ id, name })
}

/** 业务实体控件值解析 (发起回显取 id / 详情回显取 name; 脏值折 null) */
export function parseEntityValue(v: string | undefined): { id: string; name: string } | null {
  if (!v || !v.trim().startsWith('{')) return null
  try {
    const raw: unknown = JSON.parse(v)
    if (!raw || typeof raw !== 'object') return null
    const o = raw as Record<string, unknown>
    return typeof o.id === 'string' && typeof o.name === 'string'
      ? { id: o.id, name: o.name } : null
  } catch {
    return null
  }
}

/**
 * 发起侧通用控件载荷拼装 (刀3 单源; 发起弹窗与重提预填共用): 按启用清单顺序收值控件
 * (note 为说明文字不收值 / attach 值走整单附件区, 均按 # 前段类型判; v5 金额控件也进本清单,
 * 值仍走单据顶层 amount 列不进 ctrls, 必填缺填在此拒),
 * 必填/长度/数字/日期 前置闸与后端 APR-1099 同口径; lines 键的值 (ctrlValues 里 rows
 * JSON 串) 拆出 ext.lines 顶层键 (行内必填前置闸, 金额合计展示在行编辑器); 产出
 * {"ctrls":[...], "lines":[...]} 原文 (全空 = 空串 = 请求不带 ext)。
 */
export function buildCustomCtrlsPayload(
  controls: string[],
  meta: Record<string, ApprovalCtrlMeta>,
  values: Record<string, string>,
): string {
  const ctrls: { k: string; v: string }[] = []
  const lines: { k: string; rows: LinesRow[] }[] = []
  for (const key of controls) {
    const type = ctrlTypeId(key)
    if (type === CUSTOM_CONTROL_NOTE || type === CUSTOM_CONTROL_ATTACH) continue
    const name = meta[key]?.name || ctrlInstanceName(key)
    // v5 金额控件并入控件区: 必填缺填与其余控件同句拒; 值永不写 ctrls (落单据顶层 amount 列)
    if (type === CUSTOM_CONTROL_AMOUNT) {
      if (!(values[key] ?? '').trim() && meta[key]?.required) throw new Error(`请填写「${name}」`)
      continue
    }
    if (type === CUSTOM_CONTROL_LINES) {
      const rows = collectLinesRows(name, meta[key]?.children ?? [], values[key])
      if (rows.length) lines.push({ k: key, rows })
      continue
    }
    const v = (values[key] ?? '').trim()
    if (!v) {
      if (meta[key]?.required) throw new Error(`请填写「${name}」`)
      continue
    }
    const max = ctrlValueMax(key)
    if (v.length > max) throw new Error(`「${name}」过长（至多 ${max} 字）`)
    if (type === CUSTOM_CONTROL_NUMBER && !Number.isFinite(Number(v))) {
      throw new Error(`「${name}」须填写数字`)
    }
    if (type === CUSTOM_CONTROL_DATE && !/^\d{4}-\d{2}-\d{2}$/.test(v)) {
      throw new Error(`「${name}」须为合法日期（yyyy-MM-dd）`)
    }
    ctrls.push({ k: key, v })
  }
  if (!ctrls.length && !lines.length) return ''
  const payload: Record<string, unknown> = {}
  if (ctrls.length) payload.ctrls = ctrls
  if (lines.length) payload.lines = lines
  return JSON.stringify(payload)
}

/** 明细行收集: 至少一行 + 行内必填前置闸 (与后端 TEXT_LINES_* 同口径); 只带已填格。
 *  格键 = 子控件实例 id (text / text#2 各一列), 类型分派按 ctrlTypeId。 */
function collectLinesRows(name: string, children: ApprovalCtrlChild[],
  raw: string | undefined): LinesRow[] {
  const rows = parseLinesRows(raw) ?? []
  if (!rows.length) throw new Error(`「${name}」须至少填写一行明细`)
  const out: LinesRow[] = []
  for (let i = 0; i < rows.length; i++) {
    const clean: LinesRow = {}
    for (const child of children) {
      const cell = rows[i]?.[child.t]
      const text = typeof cell === 'string' ? cell.trim() : ''
      const label = child.name || ctrlDefaultName(ctrlTypeId(child.t))
      /* attach 格值是文件数组无文本可修剪, 必填判据 = 数组至少一项 (其余含 dictPick 走空串判) */
      const isAttach = ctrlTypeId(child.t) === CUSTOM_CONTROL_ATTACH
      const filled = isAttach ? Array.isArray(cell) && cell.length > 0 : !!text
      if (!filled) {
        if (child.required) throw new Error(`「${name}」第 ${i + 1} 行的「${label}」未填写`)
        if (!isAttach) continue
      }
      clean[child.t] = cell
    }
    if (Object.keys(clean).length) out.push(clean)
  }
  return out
}
