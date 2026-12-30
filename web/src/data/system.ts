// 系统配置域数据层 + 双轨接线 — 字典 18 行目录 (code/中文名/顺序) 仍住 src/data/system.seed.ts,
// 其余原站 2026-09-21 抓包演示行已于 2026-10-21 全部清出到 web/tests/fixtures/system-demo.seed.ts：
// 渠道/标签值/流程定义/流转记录/在途待办/打款公司/消息模板 出厂恒空，
// 生产页面只显后台接口换水回来的行 (docs/dom/system.md + docs/api-samples/system-bootstrap.json 是历史依据)
// M1 页面归并: /system 页退役并入 /sysadmin (页签组件 SysDictTab/SysChannelTab/SysMsgTplTab; 「数据管理」演示页签
// 2026-11-07 假入口清账下线, 备份清单/清空名单常量随删),
// 本文件仍是 /api/system 域 (后端零改动) 的数据层单源, 跨模块消费方 (projects/coacct/customers/messages 等) 不变;
// 「权限规则/自定义工作流/字段管理」三个注水页签的死代码 (权限矩阵/自定义字段) 已随页签退役删除 (kasim 2026-10-16 拍板)
// 18 字典=bootstrap tables.DICT 的数组键(UI 顺序; 「付款主体」不入列表=DICT_ELSEWHERE, F116); 渠道=tables.channels; 标签=tagVals; 流转记录=docs/dom/system-flow-records.json (考古依据, 不再是数据源)
// 接线契约见 docs/api-contracts/system.md §3 (C7 退役后缺省实 API; 'mock' 显式全 mock)
import { reactive } from 'vue'
import { get as apiGet, post as apiPost } from '@/api/http'
import { tagItems, type TagVal } from '@/biz/tags'
import { logHydrate, unwrap, unwrapVoid, type Envelope } from '@/data/helpers'
import { reqSeq } from '@/utils/reqSeq'
import { SYSTEM_API_ON } from './systemShared'
import { applyDemandDefaultHandler } from './systemDemand'

export { DEMAND_DEFAULT_HANDLER, saveDemandDefaultHandler } from './systemDemand'
import {
  DICT_CODE_EXHAUSTED, DICT_CODE_RE, DICT_ELSEWHERE, DICT_TYPE_RE,
  dictAppend, hasStagePlus, isCodeBound, isKeyedDict, nextFreeDictCode, payerNext, settleParamsNext,
  STAGE_PLUS_MSG,
} from '@/biz/dict'
import { DICT_ROWS_SEED, SYS_FLOWS_SEED } from './system.seed'

export interface DictRow {
  name: string
  code: string
  /** 枚举值名称 (单据里存的就是它, 跨模块按 string[] 消费) */
  values: string[]
  /** 普通字典=标识 (与 values 下标对齐; 历史项可空, 一经保存不可改); 只改叫法型(payWay)=代码认的编码, 只读。
   *  API 轨随 bootstrap DICT 单元格 v 回灌 (CT1 起后端 sys_dict_data.dict_code 承载), 保存后本地合并;
   *  keyed 行此列是两位码保留轨 (dict_value, W1 起抽屉不编辑) */
  keys?: string[]
  /** keyed 行主键 (keyed 先行刀 W1): 与 values 下标对齐, 业务引用锚点 (定案: 引用走 sys_dict_data.id)。
   *  hydrate 吃 DICT 单元格 id / 保存吃 dictSave 响应 rows.id; mock 轨 9001 段稳定假 id */
  ids?: string[]
  /** keyed 行英文标识 (=dict_code, 回灌 DICT 单元格 c / 保存响应 rows.code): 抽屉 keyed 轨的编辑列;
   *  mock 轨无此列时抽屉回落 keys (种子 keys 即英文标识) */
  idents?: string[]
}

// reactive 包一层 (CT4): 换水/就地新增都是原地 mutate (overwrite splice), 消费方 computed 自然重算
// —— customers.ts/projects.ts 同款惯例; 字典管理页 rows = [...DICT_ROWS] 浅拷行引用, 兼容
export const DICT_ROWS: DictRow[] = reactive(DICT_ROWS_SEED)

/** 字典行现读 (CT4 就地新增/选项源): mock 轨 = 种子行, API 轨 = bootstrap 回灌覆写后的同一行 (原地 mutate 不换引用) */
export function findDictRow(code: string): DictRow | undefined {
  return DICT_ROWS.find((d) => d.code === code)
}

/**
 * 公司主体值域 (bootstrap `DICT.payer` → 真轨 GET /DICT 的 payer 键)。
 * 刻意<b>不进</b> DICT_ROWS —— F116 裁决「付款主体不入字典列表」钉的是同一 code 的打款公司语义
 * (DICT_ELSEWHERE.payer), 字典管理页不加行; 这里的 payer 是 /coacct 新增账户抽屉「公司主体」下拉
 * 的值域 (L07 接线时补的读源 —— 此前 dictVals('payer') 恒空, 下拉选不了东西)。
 */
export const PAYER_VALUES = reactive<string[]>([])

export interface SysChannel {
  name: string
  type: string // Webhook | SMTP | 企微应用 | 内置
  note: string
  enabled: boolean
}

/** 通知渠道 (GET /channels 换水; 出厂恒空 —— 原站内置的 4 行演示渠道已清出) */
export const SYS_CHANNELS: SysChannel[] = []

export const CHANNEL_TYPES = ['Webhook', 'SMTP', '企微应用', '内置']

/** 标签页数据: 分类 → 标签值 (tagCat 字典给分类、tagVals 给值; 每值 = 标识符 v + 名称 t)。
 *  分类壳留着 (项目弹窗在模块初始化就捕获了它的 values 引用)，值一律 GET /DICT 的 tagVals 键灌入 */
export const SYS_TAG_GROUPS: { name: string; values: TagVal[] }[] = [
  { name: "项目标签", values: [] },
]

interface FlowNode {
  n: string // 节点名
  role: string // 审批角色
  act: string // 动作
}

export interface FlowDef {
  name: string
  nodes: FlowNode[]
}

export const SYS_FLOWS: FlowDef[] = SYS_FLOWS_SEED

export interface FlowLog {
  doc: string
  node: string
  act: string
  by: string
  at: string
  note: string
}

/** 固定流程的流转留痕 —— 出厂恒空：101 条原站抓包记录已于 2026-10-21 清出到
 *  web/tests/fixtures/system-demo.seed.ts。这些流程没有留痕读端点 (真引擎留痕走 /api/flow/records)，
 *  留着就是生产「流转记录」页整屏假单据。 */
export const FLOW_LOGS: Record<string, FlowLog[]> = {}

export interface PayCompany {
  short: string
  full: string
  addr: string
  tel: string
}

/** 打款公司 (真轨 GET /DICT 的 payerInfo 键) —— 出厂恒空：三家公司全称/地址/电话原写死在 src，
 *  后台早有这本账，前端不必自带一份 (地址电话是真实甲方信息，更不该进打包出来的前端 JS 文件) */
/** 打款公司 (真轨 GET /DICT 的 payerInfo 键) —— 出厂恒空：三家公司全称/地址/电话原写死在 src，
 *  后台早有这本账，前端不必自带一份 (地址电话是真实甲方信息，更不该进打包出来的前端 JS 文件)。
 *  reactive: 换水后结算域消费方 (申请下拉/月报筛选/单据甲方) 跟着重算 (2026-12-17 打款公司指向字典刀) */
export const PAY_COMPANIES: PayCompany[] = reactive([])

/** 打款公司新增/编辑入参 (简称=标识符，编辑态锁定不可改) */
interface PayCompanyInput {
  short: string
  full: string
  addr: string
  tel: string
}

/** 新增打款公司 (L04②): 校验走 biz payerNext 单源 (F118 · SRC dict.js 同文, 简称/全称必填 + 简称查重);
 *  API 轨落 /system/payerSave (一行 = payer 字典一行, 简称=dict_label、其余三列 ext_json), 成功后用回读整表覆写本域数组 */
export async function createPayCompany(input: PayCompanyInput): Promise<PayCompany> {
  const next = payerNext(PAY_COMPANIES, { ...input, was: '' })
  if (typeof next === 'string') throw new Error(next)
  const row = next[next.length - 1] as PayCompany
  if (!SYSTEM_API_ON) {
    PAY_COMPANIES.push(row)
    return row
  }
  const env = await apiPost<Envelope<PayerDto[]>>('/system/payerSave',
    { was: '', shortName: row.short, full: row.full, addr: row.addr, tel: row.tel })
  applyPayerInfo(unwrap(env, '保存打款公司'))
  return PAY_COMPANIES.find((c) => c.short === row.short) ?? row
}

/** 编辑打款公司: 简称是标识符不可改（视图层 disabled，was=short 走同源校验），仅覆写全称/地址/电话 */
export async function updatePayCompany(short: string, input: Omit<PayCompanyInput, 'short'>): Promise<PayCompany> {
  const raw = PAY_COMPANIES.find((c) => c.short === short)
  if (!raw) throw new Error(`打款公司「${short}」不存在`)
  const next = payerNext(PAY_COMPANIES, { ...input, short, was: short })
  if (typeof next === 'string') throw new Error(next)
  const row = next.find((p) => p.short === short) ?? raw
  if (!SYSTEM_API_ON) {
    raw.full = row.full
    raw.addr = row.addr
    raw.tel = row.tel
    return raw
  }
  const env = await apiPost<Envelope<PayerDto[]>>('/system/payerSave',
    { was: short, shortName: short, full: row.full, addr: row.addr, tel: row.tel })
  applyPayerInfo(unwrap(env, '保存打款公司'))
  return PAY_COMPANIES.find((c) => c.short === short) ?? raw
}

/** 付款时机参数: 阈值下线后仅剩「期望完成日」可配，其余三行为派生展示。
 *  API 轨由 bootstrap tables.config 的 settle.expected_day 回灌 (见 applyPayTiming) */
export const PAY_TIMING = { expectedDay: 15 }

/** 打卡需拍照开关 (2026-11-25 拍照配置化刀): 关 = 范围内打卡免拍, 外勤必拍不受影响。
 *  API 轨由 /config 的 checkin.photo_required 回灌 (见 applyCheckinPhoto); 缺键回落 true */
export const CHECKIN_PHOTO = { required: true }

/** 打卡需活体开关 (2026-11-26 活体配置化刀): 关 = 跳过活体段; 活体仍依赖人脸通道。
 *  API 轨由 /config 的 checkin.liveness_required 回灌 (见 applyCheckinLiveness); 缺键回落 true */
export const CHECKIN_LIVENESS = { required: true }

export type CheckinLocationProvider = 'amap' | 'system'

/** 打卡定位方式 (2026-12-24 定位方式切换刀): amap = 高德定位 (GCJ02), system = 手机系统定位 (WGS84)。
 *  API 轨由 /config 的 checkin.location_provider 回灌 (见 applyCheckinLocationProvider); 缺键/脏值回落 amap */
export const CHECKIN_LOCATION_PROVIDER: { provider: CheckinLocationProvider } = { provider: 'amap' }

/** 可疑打卡通知接收人 (2026-12-07 可疑卡通知刀): sys_user id 字符串数组, 空 = 未配置,
 *  发送时服务端回落人事 hr 角色启用账号。API 轨由 /config 的 checkin.suspicious_notify_users
 *  回灌 (见 applyCheckinSuspiciousNotify); 缺键/脏值回落空表 */
export const CHECKIN_SUSPICIOUS_NOTIFY = { userIds: [] as string[] }

/** 补卡时限与当月限制 (2026-12-15 补卡时限刀): 全局默认值, 考勤组级「可补最近几天」优先。
 *  API 轨由 /config 的 attendance.patch_card_days / attendance.patch_card_current_month_only
 *  回灌 (见 applyPatchCardDays/applyPatchCardCurrentMonth); 缺键/脏值保守回落 7/true */
export const PATCH_CARD_LIMIT = { days: 7, currentMonthOnly: true }

/**
 * 结算催促口径 (SRC biz/settle.js settleParams(dict) 同式)。
 * 原站这个参数住在字典 `settleParams` 里，本仓的同一份事实源是「付款时机」卡维护的 PAY_TIMING
 * (SRC 那边也只有 dueDay 一个参数) —— 写入唯一入口是下面带校验的 savePayTiming，这里不再二次兜底。
 */
export function settleParams(): { dueDay: number } {
  return { dueDay: PAY_TIMING.expectedDay }
}

/** 维护付款时机参数 (L04③): 校验走 biz settleParamsNext 单源 (F118 · SRC dict.js 同文, 1~31 的整数);
 *  API 轨落 sys_config 键 settle.expected_day, 服务端二次校验后回写生效值 */
export async function savePayTiming(day: number): Promise<void> {
  const next = settleParamsNext(day)
  if (typeof next === 'string') throw new Error(next)
  if (!SYSTEM_API_ON) {
    PAY_TIMING.expectedDay = next.dueDay
    return
  }
  const env = await apiPost<Envelope<number>>('/system/payTimingSave', { day: next.dueDay })
  PAY_TIMING.expectedDay = unwrap(env, '保存付款时机')
}

// ============================================================================
// 消息模板 (F46 · diff-R09 §一.4)
// 12 个自动触发类型 = 前端写死定义 (逐字照抄原站 bundle index-CVpsFUqz.js; 结算催促 2026-11-07 退役, 正文单源归后端 settle_urge);
// 覆盖文案与变更留痕原站存在 DICT.msgTpl / DICT.msgTplLogs，本域无写端点 → S 线，纯 mock 单源 (与 PAY_TIMING 同构)
// ============================================================================

//   读: 本模块作用域自挂四键各 GET /api/<键> (B9a 端点轨)，把 DICT / channels **原地** 回灌到上面的数组
//       —— 读路径仍是同步的 (不换数组引用: projects.ts 与两个项目弹窗在模块初始化时就捕获了引用)
//   写: 下面 saveDictValues / saveTagVals / createPayCompany / updatePayCompany / savePayTiming
//       / toggleChannel / createChannel 七个函数 await 端点，
//       成功后用返回行回灌，失败抛错由组件落进既有行内 err 文案 (本仓无 toast 基建，不新建共享件)
// 开关关闭 ('mock' 轨或清单外域) 时三个函数只改内存数组，一个请求都不发 —— mock 轨不能退化。


// envelope 形状与判码收 @/data/helpers 单源 (OPT-19); 「每域自己判 code」的调用形状不变

/** bootstrap 字典单元格: 普通枚举是字符串，带内部码的是 {t 显示名, v 内部码};
 *  keyed 行 (S1) 另带 id=行主键(JSON 串) / c=英文标识 */
type DictCell = string | { t?: string, v?: string, id?: string, c?: string }
interface DictRowDto {
  code: string
  name: string
  values: unknown
  /** dictSave 回行 (S2): [{id,label,value,code}] 覆写后全行回读, 前端合并要真行 id */
  rows?: unknown
}
interface ChannelDto {
  name: string
  type: string
  note: string
  enabled: boolean
}
interface PayerDto {
  short?: string
  full?: string
  addr?: string
  tel?: string
}

/** 新增渠道入参 (与后端 /api/system/channelCreate 同形) */
interface ChannelInput {
  name: string
  type: string
  note: string
  enabled: boolean
}

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}

function cellText(cell: DictCell): string {
  return typeof cell === 'string' ? cell : text(cell.t ?? cell.v)
}

function asList<T>(v: unknown): T[] {
  return Array.isArray(v) ? v as T[] : []
}

function asRecord(v: unknown): Record<string, unknown> {
  return v && typeof v === 'object' && !Array.isArray(v) ? v as Record<string, unknown> : {}
}

/** 原地覆写数组内容——不换引用，让跨模块捕获的数组引用 (projects.ts PROJ_DATA_TYPES) 也跟着变 */
function overwrite<T>(target: T[], next: T[]): void {
  target.splice(0, target.length, ...next)
}

/** DICT 编码键 → DICT_ROWS.values (只覆盖后端给了键的行; 18 行顺序与中文名留在前端常量, 见契约 §5-②)。
 *  keys 统一随单元格 v 提取 (CT1): 只改叫法型(payWay) v=代码认的编码, 普通字典 v=英文标识 (sys_dict_data.dict_code),
 *  历史无标识行 v=null → 空串 (抽屉可补填); keyed 行另吃 id→ids / c→idents (W1 hydrate 回灌, 缺失容错落空串;
 *  plain 行不接这两键 = 零变化) */
function applyDict(dict: Record<string, unknown>): void {
  for (const row of DICT_ROWS) {
    const cells = dict[row.code]
    if (cells === undefined) continue
    const list = asList<DictCell>(cells)
    overwrite(row.values, list.map(cellText))
    row.keys = list.map((c) => (typeof c === 'object' ? text(c.v) : ''))
    if (isKeyedDict(row.code)) {
      row.ids = list.map((c) => (typeof c === 'object' ? text(c.id) : ''))
      row.idents = list.map((c) => (typeof c === 'object' ? text(c.c) : ''))
    }
  }
}

/** DICT.tagVals → SYS_TAG_GROUPS: 同名分类复用原对象 (弹窗捕获的是它的 values 引用);
 *  后端只下发名称 (tagItems 落空标识, 不造序号占位), 历史带 {v,t} 的形状同样兼容 */
function applyTagVals(tagVals: Record<string, unknown>): void {
  const kept: string[] = []
  for (const [name, raw] of Object.entries(tagVals)) {
    const values = tagItems(raw)
    if (values.length === 0) continue
    kept.push(name)
    const group = SYS_TAG_GROUPS.find((g) => g.name === name)
    if (group) overwrite(group.values, values)
    else SYS_TAG_GROUPS.push({ name, values })
  }
  // 后端零标签时不清现有分组 (读失败/尚未配标签都可能, 清掉会把本会话已建的组抹没)
  if (kept.length === 0) return
  for (let i = SYS_TAG_GROUPS.length - 1; i >= 0; i -= 1) {
    const group = SYS_TAG_GROUPS[i]
    if (group && !kept.includes(group.name)) SYS_TAG_GROUPS.splice(i, 1)
  }
}

/** DICT.payerInfo → PAY_COMPANIES */
function applyPayerInfo(raw: unknown): void {
  const rows = asList<PayerDto>(raw).map((c) => ({
    short: text(c.short),
    full: text(c.full),
    addr: text(c.addr),
    tel: text(c.tel),
  }))
  if (rows.length === 0) return
  overwrite(PAY_COMPANIES, rows)
}

/** channels → SYS_CHANNELS (同名行复用对象，:key="name" 与页面 ref 都指向它) */
function upsertChannel(row: ChannelDto): SysChannel {
  const data: SysChannel = {
    name: text(row.name),
    type: text(row.type),
    note: text(row.note),
    enabled: row.enabled === true,
  }
  const raw = SYS_CHANNELS.find((c) => c.name === data.name)
  if (raw) return Object.assign(raw, data)
  SYS_CHANNELS.push(data)
  return data
}

function applyChannels(raw: unknown): void {
  const rows = asList<ChannelDto>(raw)
  if (rows.length === 0) return
  overwrite(SYS_CHANNELS, rows.map(upsertChannel))
}

/** dictSave 返回的单行 → DICT_ROWS (name 取后端 dict_name, 前端常量只作后端缺键时的兜底 ——
 *  类型改名后页面要跟着变, 不能再钉常量)。
 *  rows 回行合并 (W1): keyed 行吃 id→ids / code→idents (覆写=旧行删新行插, 行 id 全换, 回读即真相);
 *  行数与 values 对不齐时不接 (防平行数组错位); plain 行不接这两键 = 零变化 */
function applyDictRow(dto: DictRowDto): DictRow {
  const values = asList<unknown>(dto.values).map(text)
  const name = text(dto.name)
  const raw = DICT_ROWS.find((d) => d.code === dto.code)
  if (!raw) return { code: text(dto.code), name, values }
  overwrite(raw.values, values)
  if (name) raw.name = name
  const rows = asList<{ id?: unknown; code?: unknown }>(dto.rows)
  if (isKeyedDict(text(dto.code)) && rows.length === values.length) {
    raw.ids = rows.map((r) => text(r.id))
    raw.idents = rows.map((r) => text(r.code))
  }
  return raw
}

/** sys_config 读键 → PAY_TIMING (L04③): 解析不出 1~31 就保留常量，缺键的 dev 库不把看板打回 15 */
function applyPayTiming(raw: unknown): void {
  const n = Number(String(raw ?? '').trim())
  if (Number.isInteger(n) && n >= 1 && n <= 31) PAY_TIMING.expectedDay = n
}

/** sys_config 读键 → CHECKIN_PHOTO: 仅显式 'false' 才关, 缺键/脏值保守回落 true */
function applyCheckinPhoto(raw: unknown): void {
  CHECKIN_PHOTO.required = String(raw ?? '').trim() !== 'false'
}

/** sys_config 读键 → CHECKIN_LIVENESS: 仅显式 'false' 才关, 缺键/脏值保守回落 true */
function applyCheckinLiveness(raw: unknown): void {
  CHECKIN_LIVENESS.required = String(raw ?? '').trim() !== 'false'
}

/** sys_config 读键 → CHECKIN_LOCATION_PROVIDER: 仅显式 'system' 才切手机定位, 缺键/脏值回落 amap */
function applyCheckinLocationProvider(raw: unknown): void {
  CHECKIN_LOCATION_PROVIDER.provider = String(raw ?? '').trim() === 'system' ? 'system' : 'amap'
}

/** sys_config 读键 → CHECKIN_SUSPICIOUS_NOTIFY: JSON 字符串数组; 缺键/脏值保守回落空表 (= hr 角色回落) */
function applyCheckinSuspiciousNotify(raw: unknown): void {
  let parsed: unknown
  try {
    parsed = JSON.parse(String(raw ?? '[]'))
  } catch {
    parsed = null
  }
  const list: unknown[] = Array.isArray(parsed) ? parsed : []
  CHECKIN_SUSPICIOUS_NOTIFY.userIds = list.filter((x): x is string => typeof x === 'string')
}

/** sys_config 读键 → PATCH_CARD_LIMIT.days: 仅收 ≥0 整数, 缺键/脏值保守回落 7 (与服务端同口径;
 *  空串须显式排除 —— Number('')=0 会把缺键误折成「仅当天」) */
function applyPatchCardDays(raw: unknown): void {
  const s = String(raw ?? '').trim()
  const n = Number(s)
  PATCH_CARD_LIMIT.days = s !== '' && Number.isInteger(n) && n >= 0 ? n : 7
}

/** sys_config 读键 → PATCH_CARD_LIMIT.currentMonthOnly: 仅显式 'false' 才关, 缺键/脏值保守回落 true */
function applyPatchCardCurrentMonth(raw: unknown): void {
  PATCH_CARD_LIMIT.currentMonthOnly = String(raw ?? '').trim() !== 'false'
}

/** 打卡参数 (拍照/活体开关 + 定位方式 + 可疑卡通知接收人 + 补卡时限/当月限制) 聚焦换水: 读 /config 六键回灌
 *  (考勤「打卡方式」签消费, 免全量 system 换水); 缺键保守回落 true/amap/空表/7。
 *  写仍走 saveCheckinPhoto/saveCheckinLiveness/saveCheckinLocationProvider/saveCheckinSuspiciousNotify/savePatchCardDays/savePatchCardCurrentMonth。 */
const checkinParamsSeq = reqSeq()

export async function loadCheckinParams(): Promise<void> {
  if (!SYSTEM_API_ON) return
  const my = checkinParamsSeq.next()
  const shell = unwrap(await apiGet<Envelope<{ rows?: Record<string, unknown> | null }>>('/config'), '读取系统参数')
  if (shell.rows && checkinParamsSeq.isLatest(my)) {
    applyCheckinPhoto(shell.rows['checkin.photo_required'])
    applyCheckinLiveness(shell.rows['checkin.liveness_required'])
    applyCheckinLocationProvider(shell.rows['checkin.location_provider'])
    applyCheckinSuspiciousNotify(shell.rows['checkin.suspicious_notify_users'])
    applyPatchCardDays(shell.rows['attendance.patch_card_days'])
    applyPatchCardCurrentMonth(shell.rows['attendance.patch_card_current_month_only'])
  }
}

/** 维护打卡需拍照开关 (2026-11-25): 落 sys_config checkin.photo_required, 免重启;
 *  App 经 /checkin/self 的 photoRequired 感知; 服务端布尔二次校验 */
export async function saveCheckinPhoto(required: boolean): Promise<void> {
  if (!SYSTEM_API_ON) {
    CHECKIN_PHOTO.required = required
    return
  }
  const env = await apiPost<Envelope<boolean>>('/system/checkinPhotoSave', { required })
  // 布尔端点 data=false 是合法成功值, 不能走 unwrap 的真值判空 (2026-11-26 关开关误报失败根因)
  unwrapVoid(env, '保存打卡需拍照开关')
  CHECKIN_PHOTO.required = env.data ?? required
}

/** 维护打卡需活体开关 (2026-11-26): 落 sys_config checkin.liveness_required, 免重启;
 *  关 = 跳过活体段 (活体仍依赖人脸通道); 服务端布尔二次校验 */
export async function saveCheckinLiveness(required: boolean): Promise<void> {
  if (!SYSTEM_API_ON) {
    CHECKIN_LIVENESS.required = required
    return
  }
  const env = await apiPost<Envelope<boolean>>('/system/checkinLivenessSave', { required })
  unwrapVoid(env, '保存打卡需活体开关')
  CHECKIN_LIVENESS.required = env.data ?? required
}

/** 维护打卡定位方式 (2026-12-24): 落 sys_config checkin.location_provider, 免重启;
 *  App 经 /checkin/self 的 locationProvider 感知; 服务端二次校验 amap/system */
export async function saveCheckinLocationProvider(provider: CheckinLocationProvider): Promise<void> {
  if (!SYSTEM_API_ON) {
    CHECKIN_LOCATION_PROVIDER.provider = provider
    return
  }
  const env = await apiPost<Envelope<string>>('/system/checkinLocationProviderSave', { provider })
  const saved = unwrap(env, '保存打卡定位方式')
  CHECKIN_LOCATION_PROVIDER.provider = saved === 'system' ? 'system' : 'amap'
}

/** 维护可疑打卡通知接收人 (2026-12-07 可疑卡通知刀): 落 sys_config checkin.suspicious_notify_users,
 *  免重启; 空表 = 清空 (发送时回落人事 hr 角色); 服务端二次校验 ≤20 且逐个启用内部账号 */
export async function saveCheckinSuspiciousNotify(userIds: string[]): Promise<void> {
  if (!SYSTEM_API_ON) {
    CHECKIN_SUSPICIOUS_NOTIFY.userIds = [...userIds]
    return
  }
  const env = await apiPost<Envelope<string[]>>('/system/checkinSuspiciousNotifySave', { userIds })
  unwrapVoid(env, '保存可疑打卡通知接收人')
  CHECKIN_SUSPICIOUS_NOTIFY.userIds = env.data ?? [...userIds]
}

/** 维护补卡时限天数 (2026-12-15 补卡时限刀): 落 sys_config attendance.patch_card_days, 免重启;
 *  全局默认, 考勤组级「可补最近几天」优先; 服务端二次校验 ≥0 整数 (0 = 仅当天) */
export async function savePatchCardDays(days: number): Promise<void> {
  if (!SYSTEM_API_ON) {
    PATCH_CARD_LIMIT.days = days
    return
  }
  const env = await apiPost<Envelope<number>>('/system/patchCardDaysSave', { days })
  unwrapVoid(env, '保存补卡时限天数')
  PATCH_CARD_LIMIT.days = env.data ?? days
}

/** 维护补卡仅限当月开关 (2026-12-15 补卡时限刀): 落 sys_config attendance.patch_card_current_month_only,
 *  免重启; 开 = 不能补上个月的卡 (APR-1151); 服务端布尔二次校验 */
export async function savePatchCardCurrentMonth(required: boolean): Promise<void> {
  if (!SYSTEM_API_ON) {
    PATCH_CARD_LIMIT.currentMonthOnly = required
    return
  }
  const env = await apiPost<Envelope<boolean>>('/system/patchCardCurrentMonthSave', { required })
  // 布尔端点 data=false 是合法成功值, 走 unwrapVoid 不走真值判空 (照 saveCheckinPhoto 教训)
  unwrapVoid(env, '保存补卡仅限当月开关')
  PATCH_CARD_LIMIT.currentMonthOnly = env.data ?? required
}

async function hydrateFromApi(): Promise<void> {
  // B9a 纯端点换水 (system 是 32 键最后一块): 四键各走 GET 端点, bootstrap 聚合轨退役
  // (helpers 三函数留 B9b 删); rows=null 保持现值; 任一端点失败即抛 → 单飞槽清空可重试,
  // 与聚合轨同一失败语义。DICT/config rows 是映射对象 (复合键非行集), 其余两键是行数组。
  // 先补行后灌值 (2026-11-11 审批 dictPick 走查暴露): applyDict 遍历全行灌 values,
  // 自定义类型 (如 invType) 的行要 applyDictTypes 先补进 DICT_ROWS 才接得到键
  const typesShell = unwrap(await apiGet<Envelope<{ rows?: unknown }>>('/dictTypes'), '读取字典类型')
  if (typesShell.rows) applyDictTypes(typesShell.rows)
  const dictShell = unwrap(await apiGet<Envelope<{ rows?: Record<string, unknown> | null }>>('/DICT'), '读取字典')
  if (dictShell.rows) {
    applyDict(dictShell.rows)
    overwrite(PAYER_VALUES, asList<string>(dictShell.rows['payer'] ?? []))
    applyTagVals(asRecord(dictShell.rows['tagVals']))
    applyPayerInfo(dictShell.rows['payerInfo'])
  }
  const channelShell = unwrap(await apiGet<Envelope<{ rows?: unknown }>>('/channels'), '读取渠道')
  if (channelShell.rows) applyChannels(channelShell.rows)
  const configShell = unwrap(await apiGet<Envelope<{ rows?: Record<string, unknown> | null }>>('/config'), '读取系统参数')
  if (configShell.rows) {
    applyPayTiming(configShell.rows['settle.expected_day'])
    applyCheckinPhoto(configShell.rows['checkin.photo_required'])
    applyCheckinLiveness(configShell.rows['checkin.liveness_required'])
    applyCheckinLocationProvider(configShell.rows['checkin.location_provider'])
    applyDemandDefaultHandler(configShell.rows['demand.default_handler_id'])
  }
}

let prefetch: Promise<void> | null = null

/**
 * system 域预取 (单飞): 并发调用共用同一请求；失败清槽，下一处调用可重试。
 * 返回 rejected promise 让调用方 (系统配置页 onMounted) 能把错误落成行内文案；
 * 内部另挂一个 catch 兜住「模块自挂」那一路，避免 unhandled rejection。
 */
export function syncSystemFromApi(): Promise<void> {
  if (!SYSTEM_API_ON) return Promise.resolve()
  const p = prefetch ?? (prefetch = hydrateFromApi())
  p.catch((err: unknown) => {
    prefetch = null
    logHydrate('system', err)
  })
  return p
}

// 模块作用域自挂第一枪: main.ts / router 属禁改清单，而本域数组被 4 个模块跨域同步消费，
// 只能在这里预取；页面另有 onMounted await 同一 Promise 以重建表格状态。
if (SYSTEM_API_ON) void syncSystemFromApi()

/** mock 轨 keyed 行 id 发号器 (W1): 真轨行 id 由后端 identity 出, mock 种子手写 9001 段, 保存新增行接着发号 */
let mockDictIdSeq = 9010
const nextMockDictId = (): string => String(++mockDictIdSeq)

/** 维护字典枚举值: 抽屉保存 = 全量覆写、无留痕、无二次确认 (与原站一致)
 *  keys 与 values 下标对齐 (标识, CT1): mock 轨本地落库; API 轨作 codes 上送 (后端 sys_dict_data.dict_code),
 *  成功后本地合并 keys + rows 回行合并 ids/idents (keyed, W1)。
 *  ids 与 values 下标对齐 (keyed S2b 行级 diff 行账, 新增行 '' 占位): API 轨 keyed 随 body 上送,
 *  后端按行对账 (命中 UPDATE 保 id / 无 id INSERT / 缺行 DELETE); mock 轨同语义本地落账 */
export async function saveDictValues(code: string, values: string[], keys?: string[], ids?: string[]): Promise<DictRow> {
  const cleaned = values.map((v) => v.trim())
  if (cleaned.some((v) => v === '')) throw new Error('名称不能为空')
  if (code === 'acceptStage' && cleaned.some(hasStagePlus)) throw new Error(STAGE_PLUS_MSG)
  const cleanedKeys = keys?.map((k) => k.trim())
  if (cleanedKeys?.some((k) => k !== '' && !/^[A-Za-z0-9_-]+$/.test(k))) {
    throw new Error('标识只能用英文字母、数字、- 和 _')
  }
  if (!SYSTEM_API_ON) {
    const raw = DICT_ROWS.find((d) => d.code === code)
    if (raw) {
      const keyed = isKeyedDict(code) ? raw.ids : undefined
      const prevValues = keyed ? [...raw.values] : []
      overwrite(raw.values, cleaned)
      if (cleanedKeys) raw.keys = [...cleanedKeys]
      if (keyed) {
        // S2b 行级 diff: 送入非空 id 直保 (改名不换 id), '' 新行走发号器; 未送 ids 退同位同名复配 (旧调用方)
        raw.ids = cleaned.map((label, i) =>
          ids?.[i] || (prevValues[i] === label && keyed[i] ? keyed[i] : nextMockDictId()))
        if (cleanedKeys) raw.idents = [...cleanedKeys]
      }
    }
    return raw ?? { code, name: code, values: cleaned, keys: cleanedKeys }
  }
  const body: { code: string; values: string[]; codes?: string[]; ids?: string[] } = { code, values: cleaned }
  if (cleanedKeys) body.codes = cleanedKeys
  if (isKeyedDict(code)) body.ids = ids ?? [] // 空数组 = 后端退覆写兼容窗口
  const env = await apiPost<Envelope<DictRowDto>>('/system/dictSave', body)
  const row = applyDictRow(unwrap(env, '保存字典'))
  if (cleanedKeys) row.keys = [...cleanedKeys]
  return row
}

/** tag_ 前缀字典码 → 标签分类名 (照后端 V5 种子): 前端标签行账不在 DICT_ROWS (mock 种子无 tag_ 直键,
 *  标签数据住 rows['tagVals'] 聚合键, 键=分类名), 快捷追加的查重/取号/回显都锚 SYS_TAG_GROUPS 同名组;
 *  预留无值的 tag_customer 不入册 (入册也无组可锚, 未知码照旧走「字典类型不存在」) */
const TAG_CODE_CATS: Record<string, string> = { tag_project: '项目标签' }

/** 快捷入口追加一条 (CT5 二期 T2, 后端 POST /system/dictAppend 同名语义): plain 尾插 (标识留空自动取
 *  两位号, 取号/校验单源在 biz dictAppend); keyed (assetOrg/assetCat) INSERT-only —— 存量行 id 一个不动,
 *  新行走 9010 段发号器 (mock) / 后端 identity (真轨); coded 只改叫法型 / ELSEWHERE 特殊轨拒 (文案照
 *  后端 SYS-0058)。tag_ 前缀 (tag_project) 三期翻案 F117 同落 plain 覆写轨, 行账锚标签分类组。
 *  API 轨响应回行合并 (applyDictRow, 不整体重拉), 失败 throw (data 层零 toast, 红线 A9)。
 *  返回追加后的整行 (视图 emit added 带最终标识用) */
export async function appendDictValue(code: string, label: string, ident?: string): Promise<DictRow> {
  const n = label.trim()
  const id = (ident ?? '').trim()
  if (!n) throw new Error('名称不能为空')
  if (code === 'acceptStage' && hasStagePlus(n)) throw new Error(STAGE_PLUS_MSG)
  if (isCodeBound(code) || Object.hasOwn(DICT_ELSEWHERE, code))
    throw new Error('该字典不支持快捷新增条目')
  if (id && !DICT_CODE_RE.test(id))
    throw new Error(`标识「${id}」不合规 —— 只能用英文字母、数字、- 和 _,最长 32 位`)
  const keyed = isKeyedDict(code)
  if (keyed && !id) throw new Error('标识必填 —— 资产编号要用')
  // tag_ 前缀 (tag_project) 三期翻案 F117: 同落 plain 覆写轨 (标签行 id 无引用锚点), 标识可选;
  // mock 轨原地 push 组 (照 saveTagVals 保引用, projTagNames 现读即见); API 轨不本地推 —— 组内回显
  // 由挂点 @added 预播 (响应 applyDictRow 对 tag_ 码无行可并, 无碍), 标识留空照 plain 发送前取号
  const tagCat = TAG_CODE_CATS[code]
  if (tagCat) {
    const tagGroup = SYS_TAG_GROUPS.find((g) => g.name === tagCat)
    if (!tagGroup) throw new Error('字典类型不存在')
    if (tagGroup.values.some((x) => x.t === n)) throw new Error(`名称「${n}」已经存在`)
    const names = tagGroup.values.map((x) => x.t)
    const vs = tagGroup.values.map((x) => x.v)
    let finalId = id
    if (!finalId) {
      const auto = nextFreeDictCode(vs)
      if (!auto) throw new Error(DICT_CODE_EXHAUSTED)
      finalId = auto
    }
    if (!SYSTEM_API_ON) tagGroup.values.push({ v: finalId, t: n })
    else {
      // 服务端拒绝必须翻成 Error 抛出 (2026-11-10 字典刀顺手修: 原先 apiPost 不 unwrap,
      // 业务拒 [如 SYS-0056] 也走成功路径弹「已添加」, 行还没进组)
      const env = await apiPost<Envelope<DictRowDto>>('/system/dictAppend', { code, label: n, ident: finalId })
      unwrap(env, '新增字典条目')
    }
    return { code, name: tagCat, values: [...names, n], keys: [...vs, finalId] }
  }
  const row = findDictRow(code)
  if (!row) throw new Error('字典类型不存在')
  if (row.values.includes(n)) throw new Error(`名称「${n}」已经存在`)
  if (!SYSTEM_API_ON) {
    if (keyed) {
      // 全量带存量行 id 走 saveDictValues 的 S2b diff 语义: 命中 id 直保, 新行 '' 交发号器 = INSERT-only
      const keys = row.keys ?? row.values.map(() => '')
      await saveDictValues(code, [...row.values, n], [...keys, id], [...(row.ids ?? []), ''])
    } else {
      // id 留空 = biz dictAppend 单源内自动取号 (T2)
      const next = dictAppend(row.values, row.keys, n, id)
      if (typeof next === 'string') throw new Error(next)
      await saveDictValues(code, next.values, next.keys)
    }
    return findDictRow(code) ?? row
  }
  // plain 留空在发送前取号 (请求体要带 ident; 逻辑同源 nextFreeDictCode, 撞库由后端 SYS-0056 兜)
  let finalId = id
  if (!finalId && !keyed) {
    const auto = nextFreeDictCode(row.keys)
    if (!auto) throw new Error(DICT_CODE_EXHAUSTED)
    finalId = auto
  }
  const prevKeys = row.keys ?? row.values.map(() => '')
  const env = await apiPost<Envelope<DictRowDto>>('/system/dictAppend', { code, label: n, ident: finalId || undefined })
  const out = applyDictRow(unwrap(env, '新增字典条目'))
  if (!keyed) out.keys = [...prevKeys, finalId] // plain 响应不回 keys, 本地按发送值补齐 (saveDictValues 同款)
  return out
}

/** 新建字典类型 (CT1②): 名称+编码, 编码字母开头 (存量 payWay/customer_industry 同式)。
 *  mock 轨本地 push DICT_ROWS; API 轨 /system/dictTypeSave (挂现成 dict 写点), 成功后本地补行 */
export async function saveDictType(name: string, code: string): Promise<DictRow> {
  const n = name.trim()
  const c = code.trim()
  if (!n) throw new Error('字典名称不能为空')
  if (!DICT_TYPE_RE.test(c)) throw new Error('字典编码只能用英文字母、数字和 _,且字母开头,最长 32 位')
  if (DICT_ROWS.some((d) => d.code === c)) throw new Error('字典编码已存在')
  if (!SYSTEM_API_ON) {
    const row: DictRow = { name: n, code: c, values: [] }
    DICT_ROWS.push(row)
    return row
  }
  const env = await apiPost<Envelope<DictRowDto>>('/system/dictTypeSave', { dictName: n, dictType: c })
  const dto = unwrap(env, '新建字典类型')
  const row: DictRow = { code: text(dto.code), name: text(dto.name), values: [] }
  if (!DICT_ROWS.some((d) => d.code === row.code)) DICT_ROWS.push(row)
  return row
}

/** 字典类型改名 (2026-11-12): 只改显示名, 编码冻结 (字典项/审批控件/业务单据全引编码)。
 *  mock 轨原地改 DICT_ROWS 行名; API 轨 /system/dictTypeRename, 成功后本地回灌 */
export async function renameDictType(code: string, name: string): Promise<DictRow> {
  const c = code.trim()
  const n = name.trim()
  const row = DICT_ROWS.find((d) => d.code === c)
  if (!row) throw new Error('字典类型不存在')
  if (!n) throw new Error('字典名称不能为空')
  if (n === row.name) return row
  if (SYSTEM_API_ON) {
    const env = await apiPost<Envelope<DictRowDto>>('/system/dictTypeRename', { dictType: c, dictName: n })
    unwrap(env, '字典类型改名')
  }
  row.name = n
  return row
}

/** bootstrap dictTypes 键 → DICT_ROWS (CT1): 补缺行 + 已存在行以后端 dict_name 为准 (字典类型改名后
 *  页面要跟着变; 前端 seed 的 18 本中文名只作后端缺键时的兜底) */
function applyDictTypes(raw: unknown): void {
  for (const t of asList<{ code?: unknown, name?: unknown }>(raw)) {
    const code = text(t.code)
    if (!code) continue
    const name = text(t.name)
    const row = DICT_ROWS.find((d) => d.code === code)
    if (row) {
      if (name) row.name = name
      continue
    }
    DICT_ROWS.push({ code, name: name || code, values: [] })
  }
}

/** 标签维护保存 (F117, L04①): 分类 → 新标签值全量覆写、无留痕、无二次确认 (与原站一致)。
 *  API 轨走 /system/tagSave (名称落 dict_label、标识符落 dict_value, 刷新后标识符不再退回序号占位);
 *  mock 轨原地覆写 SYS_TAG_GROUPS 同名组的 values (保 ProjNewModal/ProjEditDrawer 捕获的引用)。
 *  改名同步到项目与供应商是本地档案的事, 两轨都在调用方 (SysTagDrawer) 做完再收这里。 */
export async function saveTagVals(cat: string, next: TagVal[]): Promise<void> {
  const values = next.map((x) => ({ ...x }))
  if (!SYSTEM_API_ON) {
    const group = SYS_TAG_GROUPS.find((g) => g.name === cat)
    if (group) overwrite(group.values, values)
    else SYS_TAG_GROUPS.push({ name: cat, values })
    return
  }
  const env = await apiPost<Envelope<{ cat: string, values: unknown }>>('/system/tagSave',
    { cat, values: values.map((x) => ({ v: x.v, t: x.t })) })
  const dto = unwrap(env, '保存标签')
  const saved = tagItems(dto.values)
  const group = SYS_TAG_GROUPS.find((g) => g.name === cat)
  if (group) overwrite(group.values, saved)
  else SYS_TAG_GROUPS.push({ name: text(dto.cat) || cat, values: saved })
}

/** 站内消息按名称拦 (F118 · SRC System.vue:212 同文): 它是通知留痕的唯一凭据, 视图行内回显与数据层防御共用这句 */
export const INLAND_MSG_LOCK = '站内消息不可停用 —— 它是通知留痕的唯一凭据'

/** 渠道启停 (站内消息按名称拦 (SRC 同判据: 认名不认 type), 后端仍会二次拦) */
export async function toggleChannel(name: string): Promise<SysChannel> {
  if (name === '站内消息') throw new Error(INLAND_MSG_LOCK)
  if (!SYSTEM_API_ON) {
    const raw = SYS_CHANNELS.find((c) => c.name === name)
    if (!raw) throw new Error(`渠道「${name}」不存在`)
    raw.enabled = !raw.enabled
    return raw
  }
  const env = await apiPost<Envelope<ChannelDto>>('/system/channelToggle', { name })
  return upsertChannel(unwrap(env, '切换渠道'))
}

/** 新增渠道: 名称必填 + 查重 (F118 · 文案照 SRC System.vue:202-203; mock 轨本地查，API 轨由后端 SYS-0032 兜) */
export async function createChannel(input: ChannelInput): Promise<SysChannel> {
  const name = input.name.trim()
  if (!name) throw new Error('渠道名称必填')
  const row: ChannelDto = { name, type: input.type, note: input.note.trim(), enabled: input.enabled }
  if (!SYSTEM_API_ON) {
    if (SYS_CHANNELS.some((c) => c.name === name)) throw new Error('渠道名称已存在')
    return upsertChannel(row)
  }
  const env = await apiPost<Envelope<ChannelDto>>('/system/channelCreate', row)
  return upsertChannel(unwrap(env, '新增渠道'))
}

// ============================================================================
// 消息模板 API 轨 (2026-10-20): 模板落 sys_msg_template, 路由落 sys_msg_route;
// 变量契约由后端 NotifyCatalog 登记, 这里只做「后端行 → 页面行」的形状映射与 mock 兜底。
// 变量名统一英文 (applyCode 等), 标签/示例值由后端下发 —— 前端不再维护第二套中文变量表。
// ============================================================================

/** 单个变量的界面契约 (来自后端 /msg/templates; mock 轨按变量名兜底) */

// ──── 子模块转发 (刀D3 拆分: 同域子模块转发是常驻域入口形态, arch-guard EXEMPT 已带理由登记;
//      与生成链 facade 清欠对象〔跨域借道〕不同类, 转手导出专刀不在其射程) ────

export { SYSTEM_API_ON } from './systemShared'
export {
  MSG_TPLS, MSG_TPL_OVERRIDES, MSG_TPL_LOGS, msgTplOf, tplSample, renderTpl,
  saveMsgTpl, resetMsgTpl, mockMsgTplRows, fetchMsgTplRows, saveMsgTplRow, restoreMsgTplRow,
} from './systemMsgTpl'
export type { MsgTplDef, MsgTplView, MsgTplLog, MsgTplVarContract, MsgTplApiLog, MsgTplRow } from './systemMsgTpl'

