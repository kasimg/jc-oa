// 公司账户 —— /coacct 页唯一事实源 (原站同步 F97, 侦察见 docs/sync/diff-R15-finance-menus.md §5)
// 数据形状与种子逐字照 SRC java-app/src/main/resources/seed-demo.json 的 coAccounts (CA1–CA9),
// 纯函数照 SRC web/src/biz/coAccounts.js。
// 双轨 (上线线 L07, 契约 docs/api-contracts/fin.md §2): 读侧 CO_ACCOUNTS 由 costledger.ts 的
// ensureFinBoot 用 GET /api/coAccounts 读端点一次换水 (V18 co_account 表 + co_account_log 留痕,
// 本行起才有 Java 消费方); 写侧两枚动作 (save 新增/编辑合一 + remove) 按 CO_ACCT_API_ON 转
// /api/coacct/*, 关闭时逐字走原 mock mutate 作显式回归轨, 失败文案与后端 CoAcctErrorCode 同源。
//
// 为什么与 banks.ts 的 BANK_ACCOUNTS 是两张表: 那张是「我方账户余额」(FinBoard 现金信息消费的
// id/name/entity/bank/rule/monthIn/monthOut/balance), 本张是「对方账号」口径 (payer/bank/acctNo/kind/logs),
// 它回答的是「这笔流水的对方账号是不是自己人 / 是不是某银行的贷款还款户」。两表同键只有 bank, 不可合并。
import { seedRows, unwrap, type Envelope } from '@/data/helpers'
import { reactive } from 'vue'
import { ApiError, post } from '@/api/http'
import { domainOn } from '@/utils/apiDomains'
import { nowStr } from '@/utils/format'
import { CO_ACCOUNTS_SEED } from './coaccts.seed'

/** 变更留痕行: 字段 / 原值 → 新值 + 操作人 + 时间 (SRC diffLogs 形状) */
interface CoAcctLog {
  at: string
  who: string
  field: string
  from: string
  to: string
}

export interface CoAcct {
  id: string
  payer: string // 公司主体 (DICT payer)
  bank: string // 开户银行 (DICT bankList)
  acctNo: string // 银行账号 —— 原样存 (带空格), 比对时才归一化
  kind: string // 账户类型 (DICT acctKind): 普通账户 | 还款账户
  logs: CoAcctLog[]
}

/** 新增/编辑表单形状 */
export type CoAcctDraft = Pick<CoAcct, 'payer' | 'bank' | 'acctNo' | 'kind'>

/** 域开关: 与 banks.ts 同一 domainOn('fin'), 读写同档不拆 (读已换真库、写另开一档刷新即丢) */
const CO_ACCT_API_ON = domainOn('fin')

/** 种子 9 户: 三个主体 + 两枚还款账户, 账号带空格照抄 (归一化正是这一页要防的事);
 *  API 轨由后端 GET /api/coAccounts 读端点整组换水 (L07 契约 §1) */
export const CO_ACCOUNTS = reactive<CoAcct[]>(seedRows('fin', CO_ACCOUNTS_SEED))

// ============================== 后端读键换水 (L07 契约 §1) ==============================

/** /api/coacct/* 写端点同形信封 (写后整键 = 整组账户行; 判码走 helpers.unwrap, 红线 E11) */
type CoAcctEnvelope = Envelope<Partial<CoAcct>[]>

/**
 * 后端业务失败与网络异常折成错误文案, 交给视图行内错误条 (banks.ts 同款折法)。
 * 401/403 不在此折 (总板 274, D2 遗留收口): 401 由 api/http.ts 单点出口给出「登录已过期」并
 * 全局回登录页; 403 = 越权不是会话失效, 照 pricingWriteError 先例给人话 —— 说清缺哪项权限、
 * 本次没有落库、该找谁开通 (本页两枚写端点都挂 coacct.edit)。
 */
function apiFail(e: unknown): string {
  if (e instanceof ApiError) {
    if (e.status === 403) return '没有维护对公账户的权限，本次没有保存，请找管理员开通'
    return `${e.status} ${e.message}`
  }
  return e instanceof Error ? e.message : String(e)
}

/** API 轨整组换水: 后端读端点与写返回体同一形状 (id=CA1 / kind 中文 / logs 留痕组) */
export function applyCoAcctRows(rows: Partial<CoAcct>[]): void {
  CO_ACCOUNTS.splice(
    0,
    CO_ACCOUNTS.length,
    ...rows.map((r) => ({
      id: String(r.id ?? ''),
      payer: r.payer ?? '',
      bank: r.bank ?? '',
      acctNo: r.acctNo ?? '',
      kind: r.kind ?? '普通账户',
      logs: r.logs ?? [],
    })),
  )
}

/** 3 KPI: 账户总数 / 普通账户 / 还款账户 (SRC CoAccounts.vue kpis) */
export function coAcctStats(accounts: CoAcct[] = CO_ACCOUNTS): { total: number, normal: number, repay: number } {
  return {
    total: accounts.length,
    normal: accounts.filter((a) => a.kind === '普通账户').length,
    repay: accounts.filter((a) => a.kind === '还款账户').length,
  }
}

/**
 * 账号归一化: 银行导出的流水里同一个账号时而带空格、时而带横线, 不归一化就会把自己的账户
 * 当成外部对方账户 —— 互转剔除失效, 公司内部调头寸会被算成一笔真实支出。(SRC coAcctNorm)
 */
export const coAcctNorm = (s: string): string => String(s || '').replace(/[\s-]/g, '')

/** 账号是否已被占用 (编辑时排除自身) —— 归一化之后再比 (SRC acctNoTaken) */
export const acctNoTaken = (accounts: CoAcct[], no: string, selfId = ''): boolean =>
  accounts.some((a) => coAcctNorm(a.acctNo) === coAcctNorm(no) && a.id !== selfId)

/**
 * 引用面: 哪些「主体 · 银行」已经被银行流水用着。
 * 口径适配 (diff-R15 §5): SRC 比的是流水 `oppAcct`(对方账号) 与本表 `acctNo` 的归一化值,
 * 本仓 BANK_FLOWS 没有对方账号列 (只有对方户名 payer 与我方账户简称 account),
 * 故由调用方把流水折成「主体 + 开户银行」传进来 —— 引用判定仍是真数据现算, 只是键降级。
 */
export interface CoAcctRef {
  payer: string
  bank: string
}

/** 能不能删: 被流水引用过的账户只能留着 —— 删了之后那些流水不再命中任何公司账户, 历史判定会翻 (SRC coAcctDeleteBlock) */
export function coAcctDeleteBlock(accounts: CoAcct[], id: string, refs: CoAcctRef[] = []): string {
  const a = accounts.find((x) => x.id === id)
  if (!a) return '账户不存在'
  if (refs.some((r) => r.payer === a.payer && r.bank === a.bank))
    return `已有流水挂在这个 主体 · 银行 上（引用按 ${a.payer} · ${a.bank} 判），不能删除`
  return ''
}

/** 变更留痕: 只记真正变了的字段, 原值 → 新值 (SRC diffLogs) */
export function diffLogs(
  before: CoAcct, after: CoAcctDraft, fields: [string, keyof CoAcctDraft][], at: string, who: string,
): CoAcctLog[] {
  const out: CoAcctLog[] = []
  for (const [label, key] of fields) {
    if (String(before[key]) === String(after[key])) continue
    out.push({ at, who, field: label, from: String(before[key]), to: String(after[key]) })
  }
  return out
}

/** 表单字段 → 留痕标签 (SRC CoAccounts.vue save 的四元组) */
const CO_ACCT_FIELDS: [string, keyof CoAcctDraft][] = [
  ['公司主体', 'payer'], ['开户银行', 'bank'], ['银行账号', 'acctNo'], ['账户类型', 'kind'],
]

/** 新建/编辑的留痕时间: 'YYYY-MM-DD HH:mm:ss' (SRC 用 ISO 切片; 本地时区走 nowStr 单源 —— toISOString 是 UTC, 跨零点日期回退) */
function stamp(): string {
  return nowStr()
}

// ============================== 写动作双轨 (L07 契约 §2) ==============================

/**
 * 保存一张公司账户 (新增 exist=null / 编辑传行): 必填三条 + 账号唯一 (归一化后比) 卡在业务层,
 * 页面只转述原因。返回 '' = 成功, 否则为错误文案 (与 SRC 逐字同, API 轨即后端 CoAcctErrorCode 原句)。
 * API 轨 POST /api/coacct/save, 成功用「写后整键」coAccounts 原地覆写整个数组。
 */
export async function coAcctSave(draft: CoAcctDraft, exist: CoAcct | null, who: string): Promise<string> {
  const f: CoAcctDraft = { ...draft, acctNo: (draft.acctNo || '').trim() }
  for (const [key, label] of [['payer', '公司主体'], ['bank', '开户银行'], ['acctNo', '银行账号']] as const) {
    if (!f[key]) return `${label}不能为空`
  }
  if (!CO_ACCT_API_ON) {
    if (acctNoTaken(CO_ACCOUNTS, f.acctNo, exist?.id ?? '')) return '该银行账号已存在'
    const at = stamp()
    if (exist) {
      const logs = diffLogs(exist, f, CO_ACCT_FIELDS, at, who)
      Object.assign(exist, f, { logs: [...logs, ...exist.logs] })
      return ''
    }
    CO_ACCOUNTS.push({
      id: `CA${Date.now().toString(36)}`,
      ...f,
      logs: [{ at, who, field: '新建', from: '', to: `${f.payer} · ${f.bank} · ${f.acctNo}` }],
    })
    return ''
  }
  try {
    applyCoAcctRows(unwrap(await post<CoAcctEnvelope>('/coacct/save', { id: exist?.id ?? '', ...f }), '保存公司账户'))
    return ''
  } catch (e) {
    return apiFail(e)
  }
}

/** 物理删除语义 (能否删由 coAcctDeleteBlock 先判, 服务端同判据兜底软删): 返回 '' = 成功 */
export async function coAcctRemove(id: string): Promise<string> {
  if (!CO_ACCT_API_ON) {
    const i = CO_ACCOUNTS.findIndex((a) => a.id === id)
    if (i >= 0) CO_ACCOUNTS.splice(i, 1)
    return ''
  }
  try {
    applyCoAcctRows(unwrap(await post<CoAcctEnvelope>('/coacct/remove', { id }), '删除公司账户'))
    return ''
  } catch (e) {
    return apiFail(e)
  }
}
