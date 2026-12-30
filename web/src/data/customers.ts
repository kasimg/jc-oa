// 客户 mock 数据 + 后端双轨接线 — 原站 2026-09-21 快照 3 条真实档 (docs/api-samples/customers-bootstrap.json, 脏数据照抄) + [演示] 补种
// 形状对齐原站 /api/bootstrap tables.customers 行结构; id 统一字符串(原站数字/字符串混杂有精度坑, 供应商模块已踩)
// 原站行内 ar/projects 汇总字段实测恒为 0(应由前端聚合), 本仓不落库, 列表/详情从 PROJECTS + RECEIVABLES 现算
//
// 双轨 (契约 docs/api-contracts/customer.md §3): C7 退役后缺省(未设置 VITE_API_DOMAINS)实 API;
// VITE_API_DOMAINS='mock' 显式全 mock (回归用), 逗号清单只开清单内域 (并行期语义, 见 src/utils/apiDomains.ts)
// 启动即预取 GET /api/customers 原地换水 (B2 起, bootstrap 退役), 写动作转 /api/customer/* —— 读路径对视图始终是同步数组。

import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { seedRows, makeBoot, unwrap, unwrapRow, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { custShortText, nameList } from '@/utils/format'
import { CUSTOMERS_SEED } from './customers.seed'

/** 客户档案状态 (启用/停用 开关) —— 词面收编 C2 生成链 (state-texts.gen.ts), re-export 保原名, 比较一律引键 (Q25 二期) */
import { CUSTOMER_STATES } from '@/biz/state-texts.gen'

export interface CustInvoice {
  title: string // 发票抬头(与营业执照一致)
  taxNo: string // 纳税人识别号(18 位统一社会信用代码)
  tel: string // 开票电话
  bank: string // 开户行
  acct: string // 银行账号
  addr: string // 开票地址
  mail: string // 邮寄地址(纸质发票寄送)
}

interface CustLog {
  at: string
  who: string
  field: string
  from: string
  to: string
}

/** 客户对接人 (2026-12-07): 只记姓名, 0..N; id 由后端发 (空串 = 新增), 项目侧按 id 引用 */
export interface CustContact {
  id: string
  name: string
}

export interface Customer {
  id: string
  code: string // 客户代号, 全局唯一(如 K1、星辰)
  name: string // 工商全称, 全局唯一
  short: string // 客户简称, 用于开票汇总匹配 (0924-01: 不填默认为客户名称)
  industry: string[] // 行业多选 chips (R01 同步: 原站单选改多选; API 轨 wire 上是数组, 库内逗号串)
  /** 商务负责人显示名清单 (0924-01 新增, 可多位); 空 = 列表/详情显「未指定」。
   *  项目的商务负责人只能从这里挑, 所以客户这边是源头。 */
  bizOwners?: string[]
  contact: string // 对接人 —— 0924-01 起原站表单删栏, 存量值留在行上不再维护(本仓同样只读不写)
  phone: string // 联系电话 —— 同上
  /** 对接人名单 (2026-12-07): 只记姓名, 0..N; 项目侧按 id 引用, 显示名读侧解析 */
  contacts: CustContact[]
  status: '启用' | '停用'
  note: string
  createdAt: string // 创建时间, 喂看板「新增客户量·按客户创建时间」
  invoices: CustInvoice[]
  /** 删除审批在途 (V327 主数据删除; 后端派生, 前端锁按钮/显「删除审核中」) */
  deletePending?: boolean
  logs?: CustLog[] // 保存时字段级留痕(原站文案承诺, 详情页不展示)
}

// reactive 包一层: 换水/回灌都是原地 mutate, 视图的 computed 自然重算
// (评审 L88 债 —— 详情页原来靠 tick 手动踢重算, 现在不需要了)
export const CUSTOMERS = reactive<Customer[]>(seedRows('customers', CUSTOMERS_SEED))

// ════════════════════════════════════════════════════════════════════════════
// 后端双轨接线 (D-cust) —— 契约 docs/api-contracts/customer.md §2/§3
// 三条硬约束: ① 读路径零 await(视图仍直接遍历 CUSTOMERS); ② 开关关闭时行为与纯 mock 完全一致;
// ③ 零共享文件: 预取在模块 import 时自发, 不改 main.ts / 路由守卫 / vite.config
// ════════════════════════════════════════════════════════════════════════════

/** 域开关: 统一走 domainOn (缺省实 API / 'mock' 全 mock / 清单只开清单内域) */
export const CUSTOMERS_API_ON = domainOn('customers')

// envelope 形状收 @/data/helpers 单源 (OPT-19); 「每域自己判 code」的调用形状不变,
// message 收窄为可省 (后端 R 信封业务失败必带 message, `?? ''` 仅类型层面兜底)

/** /api/customers 行 (后端原始形状; 列表行包无 ar/projects/contact/phone, 见契约 §1 B2 段)
 *  bizOwners 两形态并存: F67 未落地时后端不发这个键, 落地后是逗号串 (industry 同型), 单测里也直接喂数组 */
interface RawCustomer {
  id: string
  code: string
  name: string
  short: string
  industry: string // 后端逗号串 (多选 chips 落库形状)
  bizOwners?: string | string[]
  bizOwner?: string // 首位单值, 老读者兼容
  contact: string
  phone: string
  /** 对接人名单 (2026-12-07); 缺键按空名单 */
  contacts?: CustContact[]
  status: string
  note: string
  createdAt: string
  invoices?: CustInvoice[]
  deletePending?: boolean
  projects?: number
  ar?: string
}

/** 主档可编辑字段(留痕字段集 = 后端 cus_customer_log.field_key 的键, 顺序一致)。
 *  0924-01: 对接人/联系电话 离开表单 → 一并退出可写集与留痕集, 存量值留在行上不动。 */
type SimpleKey = 'name' | 'code' | 'short' | 'industry' | 'bizOwners' | 'status' | 'note'
type CustomerFields =
  Omit<Pick<Customer, SimpleKey>, 'bizOwners'>
  & { bizOwners: string[], invoices: CustInvoice[], contacts: CustContact[] }

/** 写动作入参: id 空串 = 新增 (后端 CustomerSaveRequest 同键, 契约 §2)。
 *  bizOwners / contacts 是**整单名单**语义: 可省 = 一位都没选, 不是「这次不改」——
 *  保存按空清单落, 调用方须把当前名单带上来 */
export type CustomerDraft = { id: string, bizOwners?: string[] } & Omit<CustomerFields, 'bizOwners'>

const FIELD_LABELS: [SimpleKey, string][] = [
  ['name', '客户名称'], ['code', '客户代号'], ['short', '客户简称'], ['industry', '行业'],
  ['bizOwners', '商务负责人'], ['status', '状态'], ['note', '备注'],
]

// mock 轨的失败文案与后端错误码文案同源 (CUS-0001 / CUS-0002), 开关一开一关提示语不变
const MSG_DUPLICATE = '客户名称或代号已存在 —— 两者全局唯一'
const MSG_NOT_FOUND = '客户不存在或已删除'
/** mock 轨留痕的操作人 (API 轨由后端从会话取, 请求体不再接受 who) */
const MOCK_OPERATOR = '管理员'

/** 空开票行模板 —— 抽屉与本文件共用, 避免两处字段漂移 */
export function emptyCustomerInvoice(): CustInvoice {
  return { title: '', taxNo: '', tel: '', bank: '', acct: '', addr: '', mail: '' }
}

/**
 * 「数组优先, 空则回落单值」的名单读取见 @/utils/format 的 nameList (2026-10 上提 utils)。
 */

/** 整条空着的开票信息: 表单默认摆一条空的并放它过校验, 但留着落库详情页会渲染出一张「填了一半」的卡片 */
export const invoiceBlank = (i?: Partial<CustInvoice> | null): boolean =>
  !i || ['title', 'taxNo', 'tel', 'bank', 'acct', 'addr', 'mail'].every((k) => !String((i as Record<string, string>)[k] ?? '').trim())

/** 去掉整条空白的开票信息 —— 计数与落库同一口径, 否则列表写 1 条、点进去说还没有开票信息 */
export function compactInvoices(list?: CustInvoice[] | null): CustInvoice[] {
  return (list ?? []).filter((i) => !invoiceBlank(i))
}

/** 客户简称: 不填就用客户名称 (0924-01)。只在保存时补 —— 显示处回落走 utils/format custShortText */
export const custShortDefault = (short: string, name: string): string => custShortText(short, name)

function filledInvoice(i: CustInvoice): boolean {
  return !invoiceBlank(i)
}

function nowText(): string {
  const d = new Date()
  const p = (n: number): string => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

/**
 * 后端行 → 前端 Customer: 逐字段映射, 不整行 Object.assign。
 * 后端多发的派生键(ar/projects)不会污染前端类型, 缺键也能在这里显式兜底 (契约 §3-3)。
 * 行内空值一律 ?? ""(后端已把 null 归一为空串, 但类型上仍要防缺键): includes/trim 不吃 undefined。
 * logs 不下发(契约 §5-C6): 留痕只在后端 cus_customer_log 里存着, 本仓详情页无留痕区 → API 轨无 UI 缺口。
 */
export function rowToCustomer(raw: RawCustomer): Customer {
  const blank = (v: string | undefined): string => v ?? ''
  return {
    id: raw.id,
    code: blank(raw.code),
    name: blank(raw.name),
    short: blank(raw.short),
    industry: blank(raw.industry) ? blank(raw.industry).split(',').filter(Boolean) : [],
    // 逗号串/数组/缺键三种 wire 形态都收, 并兜存量单值 bizOwner (nameList 语义)
    bizOwners: nameList(raw.bizOwners, raw.bizOwner),
    contact: blank(raw.contact),
    phone: blank(raw.phone),
    contacts: (raw.contacts ?? []).map((c) => ({ id: c.id, name: c.name })),
    status: raw.status === CUSTOMER_STATES.disabled ? '停用' : '启用',
    note: blank(raw.note),
    createdAt: blank(raw.createdAt),
    invoices: (raw.invoices ?? []).map((i) => ({ ...emptyCustomerInvoice(), ...i })),
    deletePending: Boolean(raw.deletePending),
  }
}

/** 保存/换水后原地回灌: 命中 id 覆盖, 未命中追加 (两轨共用, 保证数组形状一致) */
function applyCustomerRow(row: Customer): void {
  const found = CUSTOMERS.find((c) => c.id === row.id)
  if (found) Object.assign(found, row)
  else CUSTOMERS.push(row)
}

function pushLog(c: Customer, label: string, from: string, to: string): void {
  c.logs ??= []
  c.logs.push({ at: nowText(), who: MOCK_OPERATOR, field: label, from: from || '—', to: to || '—' })
}

/** 留痕统一转文本: 数组值按各自的分隔符拼 —— 行业用逗号(与库内/后端留痕形状一致),
 *  商务负责人用顿号(与列表、详情的显示口径一致); 两种口径别混。 */
const logText = (k: SimpleKey, v: string | string[] | undefined): string =>
  Array.isArray(v) ? v.join(k === 'bizOwners' ? '、' : ',') : (v ?? '')

/** 字段级留痕: 只在值真变了时记一条 (与后端 logDiff 同语义) */
function diffLogs(c: Customer, next: CustomerFields): void {
  for (const [k, label] of FIELD_LABELS) {
    if (logText(k, c[k]) !== logText(k, next[k])) pushLog(c, label, logText(k, c[k]), logText(k, next[k]))
  }
}

function normalize(draft: CustomerDraft): CustomerFields {
  const name = draft.name.trim()
  return {
    name,
    code: draft.code.trim(),
    // 简称不填就用名称: 列表、项目、合同处处按简称显示, 空着就是一片「—」
    short: custShortDefault(draft.short, name),
    industry: [...draft.industry],
    bizOwners: [...new Set((draft.bizOwners ?? []).map((n) => n.trim()).filter(Boolean))],
    contacts: normalizeContacts(draft.contacts),
    status: draft.status,
    note: draft.note.trim(),
    invoices: draft.invoices.filter(filledInvoice).map((i) => ({ ...i })),
  }
}

/** 对接人归一: 姓名 trim、丢空名、同名去重保留第一条 (first-wins); id 原样保留, 空串 = 新增 */
function normalizeContacts(list: CustContact[]): CustContact[] {
  const out: CustContact[] = []
  for (const c of list) {
    const name = c.name.trim()
    if (!name || out.some((x) => x.name === name)) continue
    out.push({ id: c.id, name })
  }
  return out
}

function findCustomer(id: string): Customer | undefined {
  return id ? CUSTOMERS.find((c) => c.id === id) : undefined
}

/** mock 轨落库: 唯一性自检 + 留痕 + 数组 mutate, 全部留在数据层 (抽屉只管表单) */
function mockSave(draft: CustomerDraft, next: CustomerFields): void {
  if (CUSTOMERS.some((c) => c.id !== draft.id && (c.name === next.name || c.code === next.code))) {
    throw new Error(MSG_DUPLICATE)
  }
  const found = findCustomer(draft.id)
  if (found) {
    diffLogs(found, next)
    // 对接人按整单名单落: 存量 id 保留 (改名不换号), 新行生成稳定 id, 没提交的旧行自然移除
    Object.assign(found, next, {
      contacts: next.contacts.map((c, n) => ({ id: c.id || `CC-${CUSTOMERS.length}-${n}`, name: c.name })),
    })
    return
  }
  const created: Customer = {
    id: `C${200 + CUSTOMERS.length}`, contact: '', phone: '', ...next, createdAt: nowText(),
    logs: [{ at: nowText(), who: MOCK_OPERATOR, field: '创建', from: '—', to: next.name }],
  }
  CUSTOMERS.push(created)
  return
}

/** 新增 / 编辑客户 (API 轨成功后用返回行回灌, 数组只有一份真相) */
export async function saveCustomer(draft: CustomerDraft): Promise<void> {
  const next = normalize(draft)
  if (!CUSTOMERS_API_ON) return mockSave(draft, next)
  // bizOwner = 名单首位, 单独回写一份给老读者(结算发起人、看板按负责人分组)认的那一格;
  // 对接人空 id 视为新增 (后端 Contact(id,name), 新行由服务端发号)
  const env = await post<Envelope<RawCustomer>>('/customer/save', {
    id: draft.id, ...next, bizOwner: next.bizOwners[0] ?? '',
    contacts: next.contacts.map((c) => ({ id: c.id || undefined, name: c.name })),
  })
  applyCustomerRow(rowToCustomer(unwrapRow(env, '保存客户', MSG_NOT_FOUND)))
  return
}

/** 停用 / 启用 (BR-CUS-4: 只有停启用, 没有删除) */
export async function setCustomerStatus(id: string, status: Customer['status']): Promise<void> {
  if (!CUSTOMERS_API_ON) {
    const found = CUSTOMERS.find((c) => c.id === id)
    if (!found) throw new Error(MSG_NOT_FOUND)
    if (found.status !== status) {
      pushLog(found, '状态', found.status, status)
      found.status = status
    }
    return
  }
  const env = await post<Envelope<RawCustomer>>('/customer/status', { id, status })
  applyCustomerRow(rowToCustomer(unwrapRow(env, '修改客户状态', MSG_NOT_FOUND)))
  return
}

// —— GET /api/customers 读端点换水 (B2 样板批, bootstrap 退役): 列表行包 ——
/**
 * 触发一次换水 (已开启域开关才有意义)。
 * 模块 import 时自动跑一次; 视图 onMounted 再兜一次 —— 首屏未登录导致的失败在这里重试。
 * rows=null (denyBases 整键不发): 保持现值不清空; [] 合法真空态照常清空 (OPT-18)。
 */
export const { boot: ensureCustomersBoot, reset: resetCustomersBoot } = makeBoot(CUSTOMERS_API_ON, async () => {
  const d = unwrap(await get<Envelope<{ rows?: RawCustomer[] | null }>>('/customers'), '读取客户')
  if (!d.rows) return
  CUSTOMERS.splice(0, CUSTOMERS.length, ...d.rows.map(rowToCustomer))
}, 'customers')

/** 露面真重拉 (进页即拉治理刀 2026-11-11, K1 同 refreshSettles): 作废 boot 备忘再换水, 失败静默走 BOOT_ERRORS */
export async function refreshCustomers(): Promise<void> {
  resetCustomersBoot()
  await ensureCustomersBoot()
}

void ensureCustomersBoot()
