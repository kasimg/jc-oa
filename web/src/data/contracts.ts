// 客户合同数据层 + 双轨读写 — 阶段 A′ 实装 (2026-09-22), E3 补写端点接线 (2026-09-23)
// 读形状照抄后端 contracts 行 (契约 docs/api-contracts/customer.md §2 序列化: amount/taxRate
// 字符串去尾零、terms/files/projectIds JSONB 原样、customer=客户 id 字符串); 真实档 HT-2026-001 照原站快照,
// 其余为 [演示] 补种挂本仓客户/项目档案。写动作转 POST /api/contracts/save (契约 §5-B, 新增/编辑合一、
// 整单覆盖), 成功后用返回行原地回灌 —— mock 轨实现保留, VITE_API_DOMAINS=mock 时显式降轨跑回归。
// 状态不由手填: 草稿(未签)/生效中/已到期/已终止 全部由日期现算 —— 原站副标题原话「状态由日期算, 不给手改」。
// OPT-09: 派生规则 (状态/合计/对不上/要盯的/比例↔金额) 全部搬到 @/biz/contracts 纯函数层, 本文件只留形状、
// 状态数组与读写; 视图按需各自 import 两层。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { seedRows, makeBoot, unwrap, unwrapRow, type Envelope } from '@/data/helpers'
import { CUSTOMERS, CUSTOMERS_API_ON } from '@/data/customers'
import { nowStr } from '@/utils/format'
import { CONTRACTS_SEED } from './contracts.seed'

export interface ContractTerm {
  /** 条款稳定键 (SRC ContractForm 保存时生成 'T'+序号) —— AR 按 contractId+termKey 挂到条款的锚点 */
  k?: string
  node: string // 节点名(预付款/进度款/尾款…)
  due: string // 应收日 YYYY-MM-DD
  plan: string // 计划金额, 字符串去尾零
  got: string // 合同侧登记已收(默认 "0"; 收没收到以应收为准, 两处并存有意分叉)
  /** 触发条件(如「验收通过后 30 天」) —— F129 起弹窗可填; 后端 terms JSONB 原文直透, 零 schema 改动 */
  cond?: string
  /** 比例% —— 弹窗里的工作值, 由 plan/合同额 现算回显, **不落库**(normalize 只取落库五键):
   *  派生值存一份就是第二处真相, 迟早和 plan 对不上 */
  pct?: string
}

interface ContractFile {
  name: string
  size: number // 字节 (SRC AttachBox fmtSize 口径: <1KB 显 B, <1MB 显 KB, 否则 MB)
  url: string // 附件地址(/api/file/...); mock 轨为空串则不渲染下载
}

export interface Contract {
  id: string
  no: string // 合同编号, 全局唯一
  name: string
  kind: '框架协议' | '单项合同' | '补充协议'
  amount: string // 合同额(元), 字符串去尾零; 两轨都要求 > 0 (V21 ck_cus_contract_amount), 框架协议填预估额
  taxRate: string // 税率 %
  from: string // 履约起
  to: string // 履约止
  signedOn: string // 签约日; 空 = 未签 → 草稿
  owner: string // 商务负责人
  customer: string // 客户 id
  note: string
  terms: ContractTerm[]
  files: ContractFile[]
  projectIds: string[] // 挂的项目(一个项目只能挂一份合同)
  endedOn: string // 终止日; 非空 → 已终止
  endedWhy: string
  at: string // 创建时间
  by: string // 创建人
}

export const CONTRACT_KINDS = ['框架协议', '单项合同', '补充协议'] as const

/** reactive 包一层: 换水/回灌都是原地 mutate, 视图的 computed 自然重算 (customers.ts 同款) */
export const CONTRACTS = reactive<Contract[]>(seedRows('customers', CONTRACTS_SEED))

// ============================== 展示兜底 ==============================

/** 客户显示名: 「声谷传媒（KF-001）」; 客户已删时回退 id */
export function contractCustomerLabel(c: Contract): string {
  const cust = CUSTOMERS.find((x) => x.id === c.customer)
  return cust ? `${cust.short}（${cust.code}）` : c.customer || '—'
}

// ============================== 写动作 (双轨: 实 API / 显式 mock) ==============================

/** mock 轨文案与后端错误码同源 (CUS-0006/0002/0004/0005), 开关一开一关提示语不变。
 *  编号查重两轨同文案 (F164 起): 照 SRC ContractForm 逐字带编号「合同编号 {no} 已经存在」
 *  (SRC 就是前端自查重)。 */
const MSG_AMOUNT = '合同金额须是大于 0 的数字 —— 框架协议也要填预估合同额'
const MSG_NOT_FOUND = '合同不存在或已删除'
/** mock 轨建行的操作人 (API 轨由后端从会话取, 请求体不接受 by) */
const MOCK_OPERATOR = '管理员'

/** 写动作入参: id 空串/缺省 = 新增 (customers.ts CustomerDraft 同款约定) */
export type ContractDraft = Omit<Contract, 'id' | 'at' | 'by'> & { id?: string }

/** 落库口径的 16 个业务列 (at/by 由后端维护, 永不出前端手) */
type ContractFields = Omit<Contract, 'id' | 'at' | 'by'>

/** POST /api/contracts/save 请求体 = id + 16 列全量 (整单覆盖: 少传一列等于清掉一列) */
type ContractSaveBody = { id: string } & ContractFields

/**
 * 表单 → 落库口径: 文本 trim、数组各元素浅拷贝 (两轨共用)。
 * amount 已由视图 toAmt 归一成数字串 (留空折 "0", 由 validate 挡回); kind 空则取表单缺省单项合同。
 * terms 显式取落库五键 (F129 起 +cond) —— 弹窗工作值 pct 不落库, 空白计划折成 "0" 保持落库形状是数字串;
 * 全空行 (没名称也没金额) 直接丢 (SRC ContractForm 同口径), 报错按原始行位由 validate 负责。
 */
function normalize(d: ContractDraft): ContractFields {
  return {
    no: d.no.trim(),
    name: d.name.trim(),
    kind: d.kind,
    amount: d.amount,
    taxRate: d.taxRate,
    from: d.from,
    to: d.to,
    signedOn: d.signedOn,
    endedOn: d.endedOn,
    owner: d.owner.trim(),
    customer: d.customer,
    note: d.note.trim(),
    endedWhy: d.endedWhy.trim(),
    terms: d.terms
      .filter((t) => String(t.node).trim() !== '' || (Number(t.plan) || 0) !== 0)
      .map((t) => ({
        node: String(t.node).trim(), due: t.due, plan: t.plan === '' ? '0' : t.plan, got: t.got,
        cond: t.cond ?? '',
      })),
    files: d.files.map((f) => ({ ...f })),
    projectIds: [...d.projectIds],
  }
}

/**
 * 两轨共用的前置校验: 必填三件 + 金额 > 0 + 履约止不早于履约起 + 节点名称按位
 * (后三条 F129 照 SRC ContractForm save() 逐字); 编号查重留在各轨 (API 轨由服务端权威判定)。
 * 节点报错吃 normalize 前的原始行序 —— 空行已丢的序列再数位数就对不上用户看到的第几行。
 */
function validate(f: ContractFields, rawTerms: ContractTerm[]): string | null {
  if (!f.no || !f.name || !f.customer) return '合同编号 / 名称 / 客户 为必填'
  if (!(Number(f.amount) > 0)) return MSG_AMOUNT
  if (f.from && f.to && f.to < f.from) return '履约止不能早于履约起'
  for (const [i, t] of rawTerms.entries()) {
    if (String(t.node).trim() === '' && (Number(t.plan) || 0) === 0) continue // 全空行: 丢弃, 不报错
    if (String(t.node).trim() === '') return `第 ${i + 1} 个节点没写名称`
  }
  return null
}

/** mock 轨落库: 本地查重 + 数组 mutate, 全部留在数据层 (弹窗只管表单) */
function mockSave(id: string, f: ContractFields): void {
  if (CONTRACTS.some((c) => c.no === f.no && c.id !== id)) {
    throw new Error(`合同编号 ${f.no} 已经存在`)
  }
  if (id) {
    const row = CONTRACTS.find((c) => c.id === id)
    if (!row) throw new Error(MSG_NOT_FOUND)
    Object.assign(row, f)
    return
  }
  CONTRACTS.unshift({ ...f, id: `CT${Date.now().toString(36)}`, at: nowStr(), by: MOCK_OPERATOR })
  return
}

/**
 * 新增(id 空串)/编辑保存 —— 状态不由提交方给: 只存 endedOn/signedOn/起止日, 状态各轨按日期重算。
 * API 轨成功后用后端返回行原地回灌 (数组只有一份真相), 业务失败折 env.message 上抛。
 */
export async function saveContract(d: ContractDraft): Promise<void> {
  const f = normalize(d)
  const bad = validate(f, d.terms)
  if (bad) throw new Error(bad)
  const id = (d.id ?? '').trim()
  if (!CUSTOMERS_API_ON) return mockSave(id, f)
  const body: ContractSaveBody = { id, ...f }
  const env = await post<Envelope<RawContract>>('/contracts/save', body)
  applyContractRow(rowToContract(unwrapRow(env, '保存合同', MSG_NOT_FOUND)))
  return
}

// ============================== 双轨读 (customers 域开关) ==============================
// 读换水走 GET /api/contracts 独立端点 (B2 样板批, bootstrap 退役); 写端点也挂同一个开关:
// 读已按它换水, 写若另开一档就会「读真库、写内存」—— 刷新即丢，故刻意不拆。

/** /api/contracts 行 = 后端 ContractRow (文本/数值/日期一律 string, 三列 JSONB 原样) */
interface RawContract extends Omit<Contract, 'terms' | 'files' | 'projectIds'> {
  terms?: unknown
  files?: unknown
  projectIds?: unknown
}

/**
 * 后端行 → 前端 Contract: 逐字段映射不整行 assign。
 * 金额/税率虽契约定为 string, 仍过一道 String() 防 BigDecimal 序列化宽度漂移;
 * JSONB 三列后端已把 'null' 退化 []，这里再兜一次非数组 (v-for 不吃非数组)。
 */
export function rowToContract(raw: RawContract): Contract {
  const str = (v: string | number | null | undefined): string => (v === undefined || v === null ? '' : String(v))
  const arr = <T>(v: unknown): T[] => (Array.isArray(v) ? v as T[] : [])
  return {
    id: str(raw.id),
    no: str(raw.no),
    name: str(raw.name),
    kind: raw.kind === '框架协议' || raw.kind === '补充协议' ? raw.kind : '单项合同',
    amount: str(raw.amount),
    taxRate: str(raw.taxRate),
    from: str(raw.from),
    to: str(raw.to),
    signedOn: str(raw.signedOn),
    owner: str(raw.owner),
    customer: str(raw.customer),
    note: str(raw.note),
    terms: arr<ContractTerm>(raw.terms),
    files: arr<ContractFile>(raw.files),
    projectIds: arr<string>(raw.projectIds),
    endedOn: str(raw.endedOn),
    endedWhy: str(raw.endedWhy),
    at: str(raw.at),
    by: str(raw.by),
  }
}

/** 保存/回灌: 命中 id 原地覆盖, 未命中追加到头部 (与 mock 轨新增位置一致) */
function applyContractRow(row: Contract): void {
  const found = CONTRACTS.find((c) => c.id === row.id)
  if (found) Object.assign(found, row)
  else CONTRACTS.unshift(row)
}

// envelope 形状收 @/data/helpers 单源 (OPT-19); 「每域自己判 code」的调用形状不变

/**
 * 触发一次换水 (模块 import 自动一次; 视图 onMounted 兜一次重试首屏失败)。
 * 注意: 本域空行集也保持现值 (contracts 是 customers 域的附属键, 以「有无行」论成败), 与其他域不同;
 * rows=null (denyBases/scope 整键不发) 同样保持现值不清空。
 */
export const { boot: ensureContractsBoot, reset: resetContractsBoot } = makeBoot(CUSTOMERS_API_ON, async () => {
  const d = unwrap(await get<Envelope<{ rows?: RawContract[] | null }>>('/contracts'), '读取合同')
  if (!d.rows || d.rows.length === 0) return
  CONTRACTS.splice(0, CONTRACTS.length, ...d.rows.map(rowToContract))
}, 'contracts')

/** 露面真重拉 (进页即拉治理刀 2026-11-11, K1 同 refreshSettles): 作废 boot 备忘再换水, 失败静默走 BOOT_ERRORS */
export async function refreshContracts(): Promise<void> {
  resetContractsBoot()
  await ensureContractsBoot()
}

void ensureContractsBoot()
