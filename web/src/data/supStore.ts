// 供应商域·台账与双轨接线 (刀D2 自 data/suppliers.ts 拆出, 纯搬移零行为变化)
// 覆盖: SUPPLIERS 台账 (12 档快照种子, splice 原地覆写不换引用) + 域开关 + 运行时行判别 + 回读归一 +
//   行重注 + 写端点统一走法 (apiRow) + 读端点换水 boot。
// 后端双轨接线 (D-sup) —— 契约 docs/api-contracts/suppliers.md §2/§3
// 三条硬约束: ① 读路径零 await (视图仍直接遍历 SUPPLIERS); ② 开关关闭时行为与纯 mock 完全一致
// (写函数本地 mutate + 校验/留痕文案从 suppliers/index.vue 与 supplier/index.vue 原样搬迁, 逐字保留);
// ③ 零共享文件: 预取在模块 import 时自发, 不改 main.ts / 路由守卫 / vite.config / portal
// 拆分缘由: 字段词表/校验族与写动作都消费台账与接线件, 住 hub 即子模块回指环。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { makeBoot, seedRows, unwrap, unwrapRow, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import seedJson from './suppliers.seed.json'
import type {
  ChangeReq, Supplier, SupplierAccount, SupplierAgreement, SupplierContact, SupplierExp, SupplierFile, SupplierLog,
} from './suppliers'

// reactive 包一层: 换水/写后回灌都是原地 mutate, 视图的 computed 自然重算 (projects.ts 同款)
export const SUPPLIERS = reactive<Supplier[]>(seedRows('sup', seedJson as Supplier[]).map((s) => ({
  ...s,
  agreements: s.agreementNo || s.agreementSignedOn ? [{
    id: s.id,
    agreementNo: s.agreementNo,
    signedOn: s.agreementSignedOn,
    def: !!s.agreementNo && !!s.agreementSignedOn,
    remark: '',
  }] : [],
})))
/** 后端字段 ACL 下发的 suppliers 隐藏列 (如门户会话的 capital/lastRevenue/revShare);
 *  编辑抽屉据此隐格、校验跳过、saveBody 缺省不上送，避免把隐藏字段当作 0/空串误覆盖原值。 */
export const SUPPLIER_HIDDEN_FIELDS = reactive<string[]>([])

export function isSupplierFieldHidden(k: string): boolean {
  return SUPPLIER_HIDDEN_FIELDS.includes(k)
}

// ════════════════════════════════════════════════════════════════════════════
// 后端双轨接线 (D-sup) —— 契约 docs/api-contracts/suppliers.md §2/§3
// ════════════════════════════════════════════════════════════════════════════

/** 域开关: 统一走 domainOn (缺省实 API / 'mock' 全 mock / 清单只开清单内域) */
export const SUP_API_ON = domainOn('sup')

export const MSG_NOT_FOUND = '供应商不存在或已删除'

/** 行定位 (写动作共用): 查无此档即折「供应商不存在或已删除」人话抛出 */
export function requireRow(id: string): Supplier {
  const raw = SUPPLIERS.find((s) => s.id === id)
  if (!raw) throw new Error(MSG_NOT_FOUND)
  return raw
}

/** 运行时行判别 (OPT-18, 质量对比 §2.3「盲 cast 后端 JSON」): 关键字段 shape 断言 —— id/name 必须是非空字符串;
 *  其余标量错位概率低不在读侧逐一断言, 数组键由 normalizeRow 统一兜 []。判别失败 = 该行拒收, 走降级而非盲 cast。 */
export function isValidSupplierRow(x: unknown): x is Supplier {
  if (typeof x !== 'object' || x === null) return false
  const r = x as Record<string, unknown>
  return typeof r.id === 'string' && r.id !== '' && typeof r.name === 'string' && r.name !== ''
}

/** 后端回读行 = 前端 Supplier 聚合形状 (契约 §1); 数组键非数组(字段错位/缺省)一律兜 [],
 *  不让脏类型流进视图 —— `??` 只兜 null/undefined 挡不住 string 化的错位。 */
function normalizeRow(raw: Supplier): Supplier {
  const arr = <T>(v: unknown): T[] => (Array.isArray(v) ? v : [])
  return {
    ...raw,
    agreementSignedOn: (raw.agreementSignedOn as string | undefined) ?? '',
    tags: arr<string>(raw.tags),
    contacts: arr<SupplierContact>(raw.contacts),
    agreements: arr<SupplierAgreement>(raw.agreements),
    accounts: arr<SupplierAccount>(raw.accounts),
    bases: arr<SupplierFile>(raw.bases),
    licenseFiles: arr<SupplierFile>(raw.licenseFiles),
    legalIdFrontFiles: arr<SupplierFile>(raw.legalIdFrontFiles),
    legalIdBackFiles: arr<SupplierFile>(raw.legalIdBackFiles),
    creditFiles: arr<SupplierFile>(raw.creditFiles),
    taxFiles: arr<SupplierFile>(raw.taxFiles),
    otherFiles: arr<SupplierFile>(raw.otherFiles),
    legacyFiles: arr<SupplierFile>(raw.legacyFiles),
    exp: arr<SupplierExp>(raw.exp),
    changeReqs: arr<ChangeReq>(raw.changeReqs),
    logs: arr<SupplierLog>(raw.logs),
    deletePending: Boolean(raw.deletePending),
  }
}

/** 写成功/换水后原地重注: 命中 id 顶层 splice 换行 (视图 computed 自然重算), 未命中追加 */
export function applyRow(row: Supplier): Supplier {
  const i = SUPPLIERS.findIndex((s) => s.id === row.id)
  if (i >= 0) SUPPLIERS.splice(i, 1, row)
  else SUPPLIERS.push(row)
  return row
}

/** 写端点回读单行: 判码走 helpers.unwrapRow (红线 E11, 业务失败折 Error 由视图落行内错误条),
 *  再过 isValidSupplierRow 才重注 —— 写端点回读与 bootstrap 同一条运行时边界。 */
function supplierRowOf(env: Envelope<Supplier>, action: string): Supplier {
  const row = unwrapRow(env, action, MSG_NOT_FOUND)
  if (!isValidSupplierRow(row)) throw new Error(`${action}返回的行缺少关键字段, 已拒绝落表`)
  return normalizeRow(row)
}

/** 写端点统一走法: await post → 成功用响应 data 行重注 SUPPLIERS 并返回 */
export async function apiRow(action: string, path: string, body: Record<string, unknown>): Promise<Supplier> {
  const env = await post<Envelope<Supplier>>(path, body)
  return applyRow(supplierRowOf(env, action))
}

// —— 读端点预取 (B8b): 幂等 + promise 去重, 失败留 mock 数组可重试 (契约 §3-1, projects.ts 同款) ——
// 行按 unknown 收, 形状由运行时判别说了算 —— 类型断言不作为边界 (OPT-18)

/**
 * 触发一次换水 (已开启域开关才有意义)。
 * 模块 import 时自动跑一次; 视图 onMounted 再兜一次 —— 首屏未登录导致的失败在这里重试。
 */
export const { boot: ensureSuppliersBoot, reset: resetSuppliersBoot } = makeBoot(SUP_API_ON, async () => {
  // B8b 纯端点换水: GET /api/suppliers 行包 (rows=null 保持现值 = 整键不发, [] 合法真空态),
  // bootstrap 轨退役 (聚合侧留至 B9 删), 供应商域退出 bootstrap 读取
  const shell = unwrap(
    await get<Envelope<{ rows?: unknown[] | null; hiddenColumns?: Record<string, string[]> | null }>>('/suppliers'),
    '读取供应商档案',
  )
  const hidden = Array.isArray(shell.hiddenColumns?.suppliers) ? shell.hiddenColumns.suppliers : []
  SUPPLIER_HIDDEN_FIELDS.splice(0, SUPPLIER_HIDDEN_FIELDS.length, ...hidden)
  const rows = shell.rows
  if (rows === undefined || rows === null) return
  if (!Array.isArray(rows)) throw new Error('suppliers 读端点行包不是数组')
  const valid = rows.filter(isValidSupplierRow)
  // 后端给了行但没有一行通过判别 = 形状契约破裂, 折错而不是换水成空列表 (真轨下=空态+警示条);
  // 后端明确给空数组是合法真空态, 照常清空
  if (!valid.length && rows.length > 0) throw new Error(`suppliers 读端点 ${rows.length} 行全部缺少关键字段`)
  if (valid.length < rows.length) console.warn(`[suppliers] 读端点 ${rows.length - valid.length} 行关键字段缺失已丢弃`)
  SUPPLIERS.splice(0, SUPPLIERS.length, ...valid.map((r) => normalizeRow(r)))
}, 'suppliers')

/** 露面真重拉 (进页即拉治理刀 2026-11-11, K1 同 refreshSettles): 作废 boot 备忘再换水, 失败静默走 BOOT_ERRORS */
export async function refreshSuppliers(): Promise<void> {
  resetSuppliersBoot()
  await ensureSuppliersBoot()
}

void ensureSuppliersBoot()
