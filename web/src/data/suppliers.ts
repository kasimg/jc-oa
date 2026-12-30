// 供应商 mock 数据 + 后端双轨接线 — 原站 2026-09-21 快照全量 12 家 (来源 docs/api-samples/suppliers-rows.json)
// 形状对齐原站 /api/bootstrap tables.suppliers 行结构(去掉 payload/附件 id 等运行时字段)
//
// 双轨 (契约 docs/api-contracts/suppliers.md §2/§3): C7 退役后缺省(未设置 VITE_API_DOMAINS)实 API;
// 'mock' 显式全 mock (回归用), 逗号清单只开清单内域。开关开时
// 启动即预取 GET /api/suppliers (B9b 端点轨) 行数组整体 splice 换水, 写动作转 /api/supplier/<action> ——
// 读路径对视图始终是同步数组; 写端点成功回 data=重读后的该行聚合(splice 重注本数组),
// 仅 /invite 与 /resend-invite 回邀约结果对象 {id,url,token,expiresAt,account} (契约 §2)。
// 刀D2 拆分 (2026-11-09): 台账与接线件 (supStore) 字段词表 (supFields) 附件分区 (supFiles)
//   抽屉校验单源 (supChecks) 各住子模块 —— 本文件保留行形状 + 邀约/写动作 + 口径抄写草稿 + 变更审核
//   + 文尾汇总转发 (引用方 import 不变)。
import { post } from '@/api/http'
import { unwrap, type Envelope } from '@/data/helpers'
import { nowStr } from '@/utils/format'
import {
  matLevel,
  materialRows,
} from '@/biz/supplier';
import { CHANGE_STATES } from '@/biz/state-texts.gen';
import { SUPPLIER_STATES } from '@/biz/state-texts.gen';
import { SUPPLIERS, SUP_API_ON, MSG_NOT_FOUND, requireRow, apiRow, isSupplierFieldHidden } from './supStore'
import { BOOL_KEYS, NUM_KEYS, FIELD_LABELS, fieldLabel, dispVal, FORM_ROWS, fieldShown, formRowsOf } from './supFields'
import { SUP_FILE_GROUPS, fileNamesOf, isSupFileKey } from './supFiles'
import { INVITE_NAME_MSG, draftErrs } from './supChecks'
import { findDictRow } from './system'
import type { SupFileKey } from './supFiles'

export interface SupplierFile {
  name: string
  size?: number
  /** 落盘相对路径 (L11, sup_file.path / V34 批2·1); 空或缺 = 历史行只有元数据、盘上无实体件 */
  path?: string
}
export interface SupplierContact {
  name: string
  title: string
  phone: string
  email: string
  wechat: string
  role: string
  main: boolean
}
export interface SupplierAgreement {
  id?: string
  agreementNo: string
  signedOn: string
  remark: string
  def: boolean
  boundBills?: string[]
}

export interface SupplierAccount {
  id?: string
  bank: string
  bankNo: string
  acct: string
  holder: string
  def?: boolean
  remark?: string
  boundBills?: string[]
}
export interface SupplierExp {
  name: string
  intro: string
  party: string
  scale: string
  /** 原始登记值 (万元, 见 unit) */
  amount: number
  /** 资料单位标注 (万元) */
  unit?: string
}
export interface ChangeField {
  k: string
  label: string
  from: string
  to: string
}
export interface ChangeReq {
  id: string
  at: string
  by: string
  state: string
  fields: ChangeField[]
  /** 审批人显示名 (confirm/reject 回填, 详情时间线用; API 轨由后端 reviewed_by 直出) */
  reviewedBy?: string
  /** 审批人登录账号 (V61, reviewer_id 反查; 流程流转「姓名（账号）」防重名用。API 轨由后端 reviewer_id
   *  反查 username 直出; mock 轨不产 —— 旧单/两轨历史=空, 流程流转显示纯姓名) */
  reviewedByAcct?: string
  /** 审批时间 */
  reviewedAt?: string
  /**
   * 商务驳回时写的原因 (F106): 供应商在「信息变更」页签就是看这一格知道该改什么。
   * API 轨由后端 `sup_change_req.note` 直出 (那列自 V31 就在、七年来零写者零读者)。
   */
  rejectNote?: string
  /** 商务审核可见的收款账户警示 (异名/跨供应商同卡); 供应商会话恒空表 */
  accountWarnings?: string[]
  /**
   * 待确认的附件快照 (F104, **只属 mock 轨**): 真后端的整份 payload 存在 sup_change_req 里、
   * 确认时由后端自己落六组表, 读侧只下发 fields (不含 payload) —— mock 要同一份「主档不动、
   * 确认才落」语义就得把这批文件行挂在申请单上, 否则商务点完确认, 变更单写着「无 → 刘1.jpg」
   * 而资质附件页签还是空的。API 轨永远 undefined。
   */
  files?: Partial<Record<SupFileKey, SupplierFile[]>>
}
export interface SupplierLog {
  at: string
  who: string
  field: string
  from: string
  to: string
}
export interface Supplier {
  id: string
  name: string
  status: string
  type: string
  cat: string
  overseas: boolean
  legal: string
  regAddr: string
  addrDetail: string
  capital: number
  foundedAt: string
  firstCoop: string
  lastRevenue: number
  revShare: string
  people: number
  usci: string
  licenseExp: string
  special: boolean
  taxRate: string
  agreement: boolean
  credit: string
  agreementNo: string
  /** 框架协议签署日期 (YYYY-MM-DD, 空 = 未签; 结算单下载件落款读档案当前值) */
  agreementSignedOn: string
  legalIdNo: string
  /** 法人证件有效期 (V183, 可空; OCR 国徽面识别回填目标; V185 起企业档材料过期闸取本列) */
  legalIdExp: string
  idType: string
  /** 法人证件号码 (落 person_id_no)：个人类型的唯一去重键；企业档该列只是法人证件号的镜像 */
  idNo: string
  idExp: string
  creditExp: string
  tags: string[]
  contacts: SupplierContact[]
  agreements?: SupplierAgreement[]
  accounts: SupplierAccount[]
  bases: SupplierFile[]
  licenseFiles: SupplierFile[]
  legalIdFrontFiles: SupplierFile[]
  legalIdBackFiles: SupplierFile[]
  creditFiles: SupplierFile[]
  taxFiles: SupplierFile[]
  otherFiles: SupplierFile[]
  // 历史登记附件（仅文件名，无大小/下载）：原站导入遗留档，无 DB 列、bootstrap 种子补（S 线），API 轨缺省为空
  legacyFiles?: SupplierFile[]
  exp: SupplierExp[]
  changeReqs: ChangeReq[]
  logs: SupplierLog[]
  createdAt: string
  /** 删除审批在途 (V327 主数据删除; 后端派生, 前端锁按钮/显「删除审核中」) */
  deletePending?: boolean
}

// 种子外置 (OPT-18, 质量对比 §2.3): 12 档快照搬进 suppliers.seed.json, 本文件只留类型与逻辑。
// JSON 模块推断是逐档精确形状的联合且 12 档必需键齐全, 编译期单层断言即对齐 Supplier, 运行时不再二次校验。

// —— 邀约建号 (docs/dom/suppliers.md「供应商邀约流」; 状态「待供应商完善」, 不进候选/不可入项目/不参与结算) ——

/** 空档构造 (邀约建号行; API 轨 /invite 无行回读, 也用它合成列表占位, 下次 bootstrap 换水以后端为准) */
function emptySupplierRow(id: string, name: string, at: string, logTo: string): Supplier {
  return {
    id, name, status: '待供应商完善', type: '', cat: '', overseas: false, legal: '', regAddr: '',
    addrDetail: '', capital: 0, foundedAt: '', firstCoop: '', lastRevenue: 0, revShare: '', people: 0,
    usci: '', licenseExp: '', special: false, taxRate: '', agreement: false, credit: '', agreementNo: '', agreementSignedOn: '',
    legalIdNo: '', legalIdExp: '', idType: '', idNo: '', idExp: '', creditExp: '', tags: [], contacts: [], accounts: [], bases: [],
    licenseFiles: [], legalIdFrontFiles: [], legalIdBackFiles: [], creditFiles: [], taxFiles: [], otherFiles: [], exp: [],
    changeReqs: [], logs: [{ at, who: '管理员', field: '创建', from: '—', to: logTo }],
    createdAt: at,
  }
}

/** 邀约建号: push 进 SUPPLIERS 单源, 返回新档与生成的登录账号编号 (既有调用点保持兼容导出) */
export function createInvitedSupplier(name: string): { supplier: Supplier; user: string } {
  // 发号避让 (质量对比 §2.3「邀约 seq 正则重发撞号」条): 种子混存 S-00xx 与 S001 两种历史 id 格式,
  // 旧正则 /^S-00(\d+)$/ 只扫带横线档, 无横线档的编号不进认知, 靠硬编码起步 30 兜底;
  // 且登录账号经 accountOf 派生是共享空间, 重发回填读的是同一派生 —— 编号撞上即账号撞上。
  // 现按 accountOf 同一正则全量认知 + 「id 与派生账号双避让」起号, 与重发口径双向一致。
  const ids = new Set(SUPPLIERS.map((s) => s.id))
  const accts = new Set(SUPPLIERS.map((s) => accountOf(s.id)).filter(Boolean))
  let seq = SUPPLIERS.reduce((m, s) => Math.max(m, Number(/^S-?(\d+)$/.exec(s.id)?.[1] ?? 0)), 30) + 1
  while (ids.has(`S-00${seq}`) || accts.has(`s00${seq}`)) seq += 1
  const id = `S-00${seq}`
  const user = `s00${seq}`
  const at = nowStr()
  const supplier = emptySupplierRow(id, name, at, `邀约建号(${user})`)
  SUPPLIERS.push(supplier)
  return { supplier, user }
}

// ════════════════════════════════════════════════════════════════════════════
// 后端双轨接线 (D-sup) —— 契约 docs/api-contracts/suppliers.md §2/§3
// 三条硬约束: ① 读路径零 await (视图仍直接遍历 SUPPLIERS); ② 开关关闭时行为与纯 mock 完全一致
// (写函数本地 mutate + 校验/留痕文案从 suppliers/index.vue 与 supplier/index.vue 原样搬迁, 逐字保留);
// ③ 零共享文件: 预取在模块 import 时自发, 不改 main.ts / 路由守卫 / vite.config / portal
// ════════════════════════════════════════════════════════════════════════════


/** 供应商编号 → 登录账号 (原 supplier/index.vue accountUser 规则; mock 重发回填 account 用; F16 重发弹窗同源) */
export function accountOf(id: string): string {
  const m = /^S-?(\d+)$/.exec(id)
  return m?.[1] ? `s${m[1].padStart(4, '0')}` : ''
}

/** 'YYYY-MM-DD HH:mm' 留痕时间戳 (原视图 nowText 精度, 逐字保留) */
function nowText(): string {
  const d = new Date()
  const p = (n: number): string => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}

/** 'YYYY-MM-DD HH:mm:ss' (原视图 nowFull) */
function nowFull(): string {
  const d = new Date()
  const p = (n: number): string => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

/** 表单字符串落值: 布尔/数字按类型转换, 对象/数组字段跳过 (原视图 writeField 原样搬迁) */
function writeField(s: Supplier, k: string, raw: string): void {
  if (!(k in s)) return
  // 联系人/账户/附件等数组字段只进 diff 展示与日志, 落库随后端批次实现
  if (typeof (s as unknown as Record<string, unknown>)[k] === 'object') return
  const v = raw === '—' ? '' : raw
  const t = s as unknown as Record<string, string | number | boolean>
  if (BOOL_KEYS.has(k)) t[k] = v === 'true' || v === '是'
  else if (NUM_KEYS.has(k)) t[k] = Number(v) || 0
  else t[k] = v
}

/** 标量字段 diff (原视图 scalarDiffs 搬迁; from/to 空值显示 —)。
 *  只比「这一档当前团队类型下露出来的行」—— 隐藏的格子不参与 diff，与 saveBody 不上送它同一口径。 */
function scalarDiffs(s: Supplier, draft: Record<string, string>): ChangeField[] {
  const fields: ChangeField[] = []
  for (const row of formRowsOf(draft.type ?? String(s.type))) {
    const k = row.k as string
    const cur = typeof s[row.k] === 'boolean' ? String(s[row.k]) : String(s[row.k])
    // 同 saveBody：数字框 (type=number) 的 v-model 值是 JS number，先转串再 trim
    const next = String(draft[k] ?? '').trim()
    if (next === cur) continue
    fields.push({ k, label: row.label, from: cur || '—', to: dispVal(k, next) || '—' })
  }
  return fields
}

/**
 * person_id_no 对 企业档没有独立含义 (那一列只是法人证件号的镜像) —— 后端 rewriteMain 在 payload
 * 没带 idNo 时按 legalIdNo 落这列 (SupplierMapping.personIdNo)。mock 同一份口径，否则两轨的
 * 「负责人证件号码」在改完法人身份证号之后会显示成两个数。
 */
function mirrorPersonIdNo(s: Supplier): void {
  const row = FORM_ROWS.find((r) => r.k === 'idNo')
  if (row && !fieldShown(row, s.type)) s.idNo = s.legalIdNo
}

/** 团队分类值域: 字典 teamCat 现读 (字典页加项即生效) */
export function supCatValues(): string[] {
  return findDictRow('teamCat')?.values ?? []
}

/** 团队分类下拉选项: 字典值 + 现档值兜底 —— 字典删项/改名后老档案的分类仍显示可选 */
export function supCatOptions(current = ''): { v: string; t: string }[] {
  const values = supCatValues()
  const all = current && !values.includes(current) ? [...values, current] : values
  return [{ v: '', t: '（未填）' }, ...all.map((t) => ({ v: t, t }))]
}

/** 编辑入参 (视图 draft/draftContacts/draftAccount 收拢): contacts/accounts 由视图按形态传现档原值或编辑值 */
export interface SupEditDraft {
  scalars: Record<string, string> // BASE+QUAL 23 个标量键的表单字符串值(布尔 'true'/'false', 数字十进制串)
  contacts: SupplierContact[] // admin 形态=现档原值(不改动); supplier 形态=编辑后全量
  agreements?: SupplierAgreement[]
  accounts: SupplierAccount[] // admin 形态=现档原值; supplier 形态=唯一账户收成数组(未填=[])
  /**
   * 六组附件 (F104): 只由门户形态 (change-submit) 带, 且**六组全带** —— 后端 rewriteFiles 是
   * 「整组删了重写」, 缺键 = 抹掉那一组, 不是「不改动」。admin 商务直改不带 (后端 /save 快照不列附件)。
   */
  files?: Partial<Record<SupFileKey, SupplierFile[]>>
}

/** 邀约结果对象 (契约 §2: /invite 与 /resend-invite 的 data, 不是行聚合) */
interface InviteResult {
  id: string // 供应商编号 S-00xx
  url: string // 一次性邀请链接(不含口令)
  token: string
  expiresAt?: string // mock 轨不生成时间点, 仅 API 轨带回
  account: string // 登录账号 s00xx
}

/** /save 与 /change-submit 共用请求体: 标量按类型转换 + contacts/accounts 全量覆盖 (契约 §2)。
 *  只上送**当前团队类型下露出来的**那些标量键 —— 后端把显式空串读成「清空」(见契约 §2 键缺省语义)，
 *  企业档抽屉里根本不渲染「负责人证件号码」，把它带成 '' 就是抹掉 person_id_no。 */
function saveBody(id: string, d: SupEditDraft, includeAgreements = false): Record<string, unknown> {
  const body: Record<string, unknown> = { id }
  for (const row of formRowsOf(d.scalars.type ?? '')) {
    const k = row.k as string
    // 后端字段 ACL 隐藏的键整键省略 (null = 未提供 = 跳过不改动)，禁把隐藏空框强转成 0/空串覆盖原值
    if (isSupplierFieldHidden(k)) continue
    // 前端校验取 trim 后的值，上送取同一份值；数字框 (type=number) 的 v-model 值是 JS number，先转串再 trim
    const text = String(d.scalars[k] ?? '').trim()
    if (BOOL_KEYS.has(k)) body[k] = text === 'true' || text === '是'
    else if (NUM_KEYS.has(k)) body[k] = Number(text) || 0
    // 乙2: revShare 非必填，空 → 提交 0 (后端 parsePct 兼容裸整数; money 闸决定是否落库)
    else if (k === 'revShare') body[k] = text === '' ? '0' : text
    else body[k] = text
  }
  body.contacts = d.contacts
  body.accounts = d.accounts
  if (includeAgreements && d.agreements) body.agreements = d.agreements
  // 六附件组: 视图没给就不带键 (admin /save 的快照本就不列附件, 后端忽略); 给了则六组全给 (见 SupEditDraft.files)
  for (const g of SUP_FILE_GROUPS) {
    const v = d.files?.[g.k]
    if (v) body[g.k] = v
  }
  return body
}

/** 邀约链接落地仅 mock 轨自拼 (dev 带 :5175, 域名 443 无端口天然不带);
 *  真轨单源 = 后端 portalOrigin 下发 res.url, 前端不再覆盖自拼 (B0-① 收口双源漂移) */
const inviteUrlFor = (token: string): string => {
  if (typeof window === 'undefined') return `http://localhost:5175/invite/${token}`
  const { protocol, hostname, port } = window.location
  return `${protocol}//${hostname}${port ? ':5175' : ''}/invite/${token}`
}

/**
 * 邀约建号 (原列表页 genInvite 的 mutate 段搬迁; 名称查重与空名校验两轨都在, API 轨重复名由后端 SUP-0001 兜底)。
 * API 轨 data 是邀约结果对象不是行 —— 本地合成一条待完善空档占位, 下次整体换水以后端为准。
 */
export async function inviteSupplier(name: string): Promise<InviteResult> {
  const n = name.trim()
  if (!n) throw new Error(INVITE_NAME_MSG)
  if (SUPPLIERS.some((s) => s.name === n)) throw new Error('这家供应商已经在系统里了')
  if (!SUP_API_ON) {
    const { supplier, user } = createInvitedSupplier(n)
    const token = Math.random().toString(36).slice(2, 10) + Math.random().toString(36).slice(2, 10)
    return { id: supplier.id, url: inviteUrlFor(token), token, account: user }
  }
  const res = unwrap(await post<Envelope<InviteResult>>('/supplier/invite', { name: n }), '邀约')
  if (!res.id || !res.url) throw new Error('邀约失败')
  SUPPLIERS.push(emptySupplierRow(res.id, n, nowStr(), `邀约建号(${res.account})`))
  return res
}

/** 重发邀请 (原详情页 openResend/confirmResend 搬迁; 作废旧链接 + 生成新链接一次完成, 留痕随调用落) */
export async function resendInvite(id: string): Promise<InviteResult> {
  if (!SUP_API_ON) {
    const s = requireRow(id)
    const token = Math.random().toString(36).slice(2, 10) + Math.random().toString(36).slice(2, 10)
    s.logs.push({ at: nowText(), who: '管理员', field: '重发邀请', from: '—', to: '作废旧链接，生成一次性 token 新链接' })
    return { id, url: inviteUrlFor(token), token, account: accountOf(id) }
  }
  const res = unwrap(await post<Envelope<InviteResult>>('/supplier/resend-invite', { id }), '重发邀请')
  if (!res.url) throw new Error('重发邀请失败')
  // 契约 §2 未明示 resend 的 data 形状: 按 /invite 同款邀约结果对象处理; 本地同步补留痕, 整体换水以后端为准
  requireRow(id).logs.push({ at: nowText(), who: '管理员', field: '重发邀请', from: '—', to: '作废旧链接，生成一次性 token 新链接' })
  return res
}

/** 商务直改主档 (原详情页 saveEdit admin 分支搬迁; mock 轨只落标量字段并逐字段留痕) */
export async function saveSupplier(id: string, d: SupEditDraft): Promise<Supplier> {
  const err = draftErrs(id, d, false)[0]
  if (err) throw new Error(err.msg)
  if (!SUP_API_ON) {
    const s = requireRow(id)
    const at = nowText()
    for (const f of scalarDiffs(s, d.scalars)) {
      s.logs.push({ at, who: '管理员', field: f.label, from: f.from, to: f.to })
      writeField(s, f.k, f.to)
    }
    mirrorPersonIdNo(s)
    return s
  }
  return apiRow('保存主档', '/supplier/save', saveBody(id, d))
}

/** 由现档构造商务编辑草稿 (全字段回填): 供跨域回写单字段时复用 saveSupplier 通道 */
export function draftFromSupplier(s: Supplier): SupEditDraft {
  const scalars: Record<string, string> = {}
  for (const row of FORM_ROWS) {
    const v = s[row.k]
    scalars[row.k as string] = typeof v === 'object' ? '' : String(v ?? '')
  }
  return { scalars, contacts: s.contacts, accounts: s.accounts }
}

/**
 * 抽屉草稿 (丙4): 前端 localStorage 单源 + API 轨服务端副本。
 * 回填只吃 localStorage (读端点不下发草稿列 —— SupplierRowView 脱敏 golden 钉形状, 不加键);
 * /supplier/draft-save 只写后端 draft_payload (跳过全部校验、不碰主档), 提交成功由后端清列。
 * mock 轨不发请求 (与 uploadFile 同款), 纯本地留草稿。
 */
const draftStorageKey = (id: string): string => `oa-copy.sup-draft.${id}`

/** 形状判别 (isValidSupplierRow 同一条边界纪律): scalars 缺失或非对象 = 不是本仓草稿, 拒收 */
function isValidDraftShape(x: unknown): x is SupEditDraft {
  if (typeof x !== 'object' || x === null) return false
  const r = x as Record<string, unknown>
  return typeof r.scalars === 'object' && r.scalars !== null
    && Array.isArray(r.contacts) && Array.isArray(r.accounts)
}

/** 存草稿 (不校验, 坏手机号也存得住); API 轨同发服务端副本, 失败不挡本地 (草稿先落住要紧) */
export async function saveSupplierDraft(id: string, d: SupEditDraft): Promise<void> {
  localStorage.setItem(draftStorageKey(id), JSON.stringify(d))
  if (!SUP_API_ON) return
  try {
    await post<Envelope<Supplier>>('/supplier/draft-save', saveBody(id, d, true))
  } catch { /* 服务端副本失败不打断草稿保存 */ }
}

/** 读草稿: 无 / 形状不对 / JSON 坏 → null (脏数据当没有, 不让恢复流炸抽屉) */
export function loadSupplierDraft(id: string): SupEditDraft | null {
  const raw = localStorage.getItem(draftStorageKey(id))
  if (!raw) return null
  try {
    const parsed: unknown = JSON.parse(raw)
    return isValidDraftShape(parsed) ? parsed : null
  } catch {
    return null
  }
}

/** 清草稿 (提交成功回调用; mock 轨后端列本就没有, localStorage 删完即净) */
export function clearSupplierDraft(id: string): void {
  localStorage.removeItem(draftStorageKey(id))
}

/** 供应商发起变更申请 (原详情页 submitChangeReq 搬迁; 不改主档, fields diff 进 sup_change_req) */
export async function submitChangeReq(id: string, d: SupEditDraft): Promise<Supplier> {
  const err = draftErrs(id, d, true)[0]
  if (err) throw new Error(err.msg)
  if (!SUP_API_ON) {
    const s = requireRow(id)
    const fields = scalarDiffs(s, d.scalars)
    // 2026-10-16 BP2 B 案: 激活不建单, 开闸行(待供应商完善→启用)并入首填单 —— 壳档恒补状态行,
    // 位置照后端 diff = 标量之后; 商务确认首填单时 writeField 把 status 翻到启用 (对齐后端 applyPayload)
    if (s.status === SUPPLIER_STATES.pending) {
      fields.push({ k: 'status', label: FIELD_LABELS.status ?? '状态', from: SUPPLIER_STATES.pending, to: SUPPLIER_STATES.active })
    }
    // 六附件组 diff (F104): 位置与后端一致 —— 标量之后、联系人之前; 值印文件名而不是 JSON (商务要看多了哪份)
    let filesSnap: Partial<Record<SupFileKey, SupplierFile[]>> | undefined
    for (const g of SUP_FILE_GROUPS) {
      const next = d.files?.[g.k]
      if (!next) continue
      const to = fileNamesOf(next)
      const from = fileNamesOf(s[g.k])
      if (from === to) continue
      const label = FIELD_LABELS[g.k]
      if (!label) continue
      fields.push({ k: g.k, label, from, to })
      filesSnap = { ...(filesSnap ?? {}), [g.k]: next.map((f) => ({ ...f })) }
    }
    // 联系人逐字段 diff (EP1 2026-10-16, 与后端 SupplierContactDiffSupport 同口径): 身份键 = phone
    // (快照无 id, 库 id 确认时删了重插) —— 增/删 = 每人一行汇总, 改 = 每字段一行
    // (姓名/职务/邮箱/微信/角色; phone 是身份键不比内容, 换号 = 删+增两行; main 不参与, 后端以 role 归一)。
    // 旧「N 位」条数行废除, 存量单已落库 fields 不回填
    const oldByPhone = new Map<string, SupplierContact>(s.contacts.map((c) => [c.phone, c]))
    const seenPhones = new Set<string>()
    const dashIfBlank = (v?: string): string => (v && v.trim() ? v : '—')
    const normRole = (r?: string): string => (r === '主对接人' || r === '备用对接人' ? r : '普通')
    const summaryOf = (c: SupplierContact): string =>
      [`${c.name} ${c.phone}`, c.title, normRole(c.role)].filter((v) => v && v.trim()).join(' · ')
    const fieldLabels = [
      { k: 'name', label: '姓名' }, { k: 'title', label: '职务' }, { k: 'email', label: '邮箱' },
      { k: 'wechat', label: '微信' }, { k: 'role', label: '角色' },
    ] as const
    for (const c of d.contacts) {
      seenPhones.add(c.phone)
      const old = oldByPhone.get(c.phone)
      if (!old) {
        fields.push({ k: `contacts.${c.phone}`, label: `联系人 · ${dashIfBlank(c.name)}`, from: '—', to: summaryOf(c) })
        continue
      }
      for (const f of fieldLabels) {
        const to = f.k === 'role' ? normRole(c.role) : c[f.k]
        const from = f.k === 'role' ? normRole(old.role) : old[f.k]
        if (dashIfBlank(from) !== dashIfBlank(to)) {
          fields.push({
            k: `contacts.${c.phone}.${f.k}`,
            label: `联系人 · ${dashIfBlank(c.name)} · ${f.label}`,
            from: dashIfBlank(from), to: dashIfBlank(to),
          })
        }
      }
    }
    for (const c of s.contacts) {
      if (!seenPhones.has(c.phone)) {
        fields.push({ k: `contacts.${c.phone}`, label: `联系人 · ${dashIfBlank(c.name)}`, from: summaryOf(c), to: '—' })
      }
    }
    const accFields: { key: 'bank' | 'bankNo' | 'acct' | 'holder' | 'remark' | 'def', label: string }[] = [
      { key: 'bank', label: '收款银行' },
      { key: 'bankNo', label: '银行行号' },
      { key: 'acct', label: '收款人账号' },
      { key: 'holder', label: '开户名' },
      { key: 'remark', label: '备注' },
      { key: 'def', label: '默认账户' },
    ]
    const acctSummary = (a: SupplierAccount): string => {
      const parts = [`${a.bank || '—'} ${a.acct || '—'}`]
      if (a.holder.trim()) parts.push(a.holder.trim())
      if (a.remark?.trim()) parts.push(a.remark.trim())
      if (a.def) parts.push('默认')
      return parts.join(' · ')
    }
    const acctTag = (a: SupplierAccount): string => {
      const clean = (a.acct || '').trim()
      const tail = clean.length > 4 ? `尾号${clean.slice(-4)}` : clean
      return [a.bank.trim(), tail].filter(Boolean).join(' ') || '—'
    }
    const matchedOld = new Set<SupplierAccount>()
    for (const a of d.accounts) {
      const old = s.accounts.find((x) => !matchedOld.has(x) && ((a.id && x.id === a.id) || (!!a.acct && x.acct === a.acct)))
      if (!old) {
        fields.push({ k: `accounts.${a.id || a.acct}`, label: `收款账户 · ${acctTag(a)}`, from: '—', to: acctSummary(a) })
        continue
      }
      matchedOld.add(old)
      const anchor = old.id || a.id || a.acct
      for (const r of accFields) {
        const cur = r.key === 'def' ? (old.def ? '是' : '否') : String(old[r.key] ?? '').trim() || '—'
        const next = r.key === 'def' ? (a.def ? '是' : '否') : String(a[r.key] ?? '').trim() || '—'
        if (next !== cur) {
          fields.push({ k: `accounts.${anchor}.${r.key}`, label: `收款账户 · ${acctTag(a)} · ${r.label}`, from: cur, to: next })
        }
      }
    }
    for (const old of s.accounts) {
      if (!matchedOld.has(old)) {
        fields.push({ k: `accounts.${old.id || old.acct}`, label: `收款账户 · ${acctTag(old)}`, from: acctSummary(old), to: '—' })
      }
    }
    // BP1 口径 (后端 SUP-0007 同判): 摘掉壳档预设状态行判业务字段, 全无 = 纯空单拒
    if (!fields.length || fields.every((f) => f.k === 'status')) throw new Error('没有需要提交的改动')
    s.changeReqs.push({
      id: `SR${Math.random().toString(36).slice(2, 10)}`,
      at: nowFull(),
      by: s.name,
      state: '待商务确认',
      fields,
      ...(filesSnap ? { files: filesSnap } : {}),
    })
    return s
  }
  return apiRow('提交变更申请', '/supplier/change-submit', saveBody(id, d, true))
}

/**
 * 变更驳回必填原因那句 (F106)。措辞单源在这一格: SRC `SupplierDetail.vue:270` 就是这一句、
 * 后端 SUP-0010 的 message 也是这一句, 视图的红字与用例的断言都从这里取 ——
 * 三处各写一遍的结果是改文案时校验还留着旧话。
 */
export const REJECT_REASON_MSG = '驳回要写明原因，让供应商知道该改什么'

/** 申请单上没留下原因时的兜底话 (SRC `biz/supplier.js:85`): 只给历史数据用, 新驳回一律有原因 */
export const REJECT_NOTE_FALLBACK = '商务驳回，变更不生效'

/**
 * 启用/停用的后果文案 (F106)。按「下一个状态」取词, 因为 ConfirmBox 要说的是点下去之后的世界。
 * 2026-11-02 提示文案精简: 每句只留动作后果; 「不顺手停门户账号」仍是行为事实, 只是不再写进文案。
 */
export const SUP_STATUS_CONSEQUENCE: Record<'启用' | '停用', string> = {
  停用: '停用后这家不再出现在新项目、结算的候选里；已有的项目、结算与历史记录不受影响。',
  启用: '启用后这家会重新出现在候选里，可以被加进新项目并参与结算。',
}

/** 停/启用那一句确认的措辞单源: 当前状态 → 下一状态 + 后果文案 (视图只管渲染, 不自拟句子) */
export function supStatusConfirm(status: string): { word: '启用' | '停用', consequence: string } {
  const word: '启用' | '停用' = status === SUPPLIER_STATES.disabled ? '启用' : '停用'
  return { word, consequence: SUP_STATUS_CONSEQUENCE[word] }
}

/** 商务确认/驳回变更申请 (原详情页 applyReq/rejectReq 搬迁; API 轨确认后启用由后端照 AGENTS 定稿修正)
 *  reason 必填只对 reject 判 (F106): confirm 带了也不落, 后端只在驳回那支写 note。 */
export async function reviewChangeReq(id: string, code: string, action: 'confirm' | 'reject', reason = ''): Promise<Supplier> {
  const why = reason.trim()
  if (action === 'reject' && !why) throw new Error(REJECT_REASON_MSG)
  if (!SUP_API_ON) {
    const s = requireRow(id)
    const q = s.changeReqs.find((r) => r.id === code)
    if (!q) throw new Error(MSG_NOT_FOUND)
    if (action === 'reject') {
      q.state = '已驳回'
      q.reviewedBy = '管理员'
      q.reviewedAt = nowText()
      q.rejectNote = why
      // to 串与后端 rejectPayload 逐字同格式 (契约 §2); from 两轨本就不同 (mock 记状态、后端记单号), 属既有差集
      s.logs.push({ at: nowText(), who: '管理员', field: '变更申请', from: '待商务确认', to: `已驳回 (${q.id}) · 原因：${why}` })
      return s
    }
    const at = nowText()
    for (const f of q.fields) {
      // 六附件组落库 (F104): writeField 对数组字段是空转的, 快照挂在申请单上 (ChangeReq.files)
      if (isSupFileKey(f.k)) {
        const snap = q.files?.[f.k]
        if (snap) s[f.k] = snap.map((x) => ({ ...x }))
      }
      writeField(s, f.k, f.to)
      s.logs.push({ at, who: '管理员', field: fieldLabel(f), from: f.from, to: dispVal(f.k, f.to) })
    }
    mirrorPersonIdNo(s)
    q.state = CHANGE_STATES.active
    q.reviewedBy = '管理员'
    q.reviewedAt = at
    return s
  }
  // 线上键是 `req` 不是 `code`：后端 SupplierReviewRequest(@NotBlank String req)，
  // 传 code 会被 COMMON-0001「req 不能为空」挡在门外（真库链实测，契约 §2 同口径）
  // reason (F106): 后端只在 reject 判必填 (SUP-0010)，confirm 带过去也不落 note
  return apiRow('确认变更', '/supplier/change-review', { id, req: code, action, reason: why })
}

/**
 * 侧栏「供应商管理」数字气泡的计数口径 (U02 / 甲方口头①): **有待商务确认变更单的档案家数**。
 * 数「家」不数「单」—— 甲方要的是「有几家供应商在等我」，一家挂三张单也只让人点进去一次；
 * 详情页「信息变更」页签那枚 badge 数的才是单数 (supplier/index.vue pendingCount)，两处粒度不同、各自单源。
 */
export function pendingChangeSupplierCount(): number {
  return SUPPLIERS.filter((s) => s.changeReqs.some((q) => q.state === CHANGE_STATES.pending)).length
}

/** 启用/停用 (原详情页 toggleStatus 搬迁; 待供应商完善态入口本就不出现, API 轨由后端 SUP-0005 兜底) */
export async function toggleSupplierStatus(id: string): Promise<Supplier> {
  if (!SUP_API_ON) {
    const s = requireRow(id)
    const to = s.status === SUPPLIER_STATES.disabled ? '启用' : '停用'
    s.logs.push({ at: nowText(), who: '管理员', field: '状态', from: s.status, to })
    s.status = to
    return s
  }
  return apiRow('切换状态', '/supplier/toggle', { id })
}

// —— 项目侧候选口径 (供应商完善闸 2026-10-18 + 材料过期闸 2026-10-19 B4: 启用 ∧ 材料未过期
//  才可入项目/发起结算) ——
// party 行不携带档案字段, 项目详情三处(候选弹窗/行内按钮/结算弹窗下拉)统一在这里 join SUPPLIERS
// 反查, 与后端 PRJ-0031/STL-0021(状态)/PRJ-0034/STL-0022(材料) 同一口径: 查无档案也算非启用/受限。

/** 启用档判定 (材料过期闸的状态半边; ProjAddSupplierModal 候选同判, 那边遍历的就是档案行) */
export function supEnabledOf(id: string): boolean {
  return SUPPLIERS.some((s) => s.id === id && s.status === SUPPLIER_STATES.active)
}

/**
 * 材料过期判定 (必填与展示统一 B4, 后端 PRJ-0034/STL-0022 同口径): 四源任一过期即受限。
 * 行源与详情「材料有效期」页签同一份 materialRows —— 判定与展示分家就会出现「列表红名、却能加项目」;
 * 合同行 mock 轨取已签合同最晚到期日, API 轨合同域暂无后端、恒空 = 不拦, 与后端三主档源天然同口径。
 * 未维护 (none) 与临近到期 (soon) 不拦; 查无档案视为受限 (照 supEnabledOf 的既有口径)。
 */
export function supMatExpiredOf(id: string): boolean {
  const s = SUPPLIERS.find((x) => x.id === id)
  // 合同行 2026-11-07 撤: 停登录只看真材料 (后端 OaExpiryUtils 传 contractExpiry=null 同口径)
  return !s || matLevel(materialRows(s)) === 'expired'
}

/** 「可入项目 / 可发起结算」完整闸 = 启用 ∧ 材料未过期 (候选弹窗/结算下拉/回落第一家同判) */
export function supUsableOf(id: string): boolean {
  return supEnabledOf(id) && !supMatExpiredOf(id)
}

/** 行内「发起结算」禁用时的提示 ('' = 可结算): 状态闸与后端 STL-0021 同句式;
 *  材料分支与后端 STL-0022 逐字同句。查无档案没有状态中文可拼, 借后端 PRJ-0031 的「档案不存在」词 */
export function settleBlockedTitle(id: string): string {
  const s = SUPPLIERS.find((x) => x.id === id)
  if (!supEnabledOf(id)) {
    return `供应商「${s?.name ?? id}」${s ? s.status : '档案不存在'}，需完善信息并通过确认后再发起结算`
  }
  if (supMatExpiredOf(id)) return `供应商「${s?.name ?? id}」材料已过期，更新材料后再发起结算`
  return ''
}

// ──── 子模块转发 (刀D2 拆分: 同域子模块转发是常驻域入口形态, arch-guard EXEMPT 已带理由登记;
//      与生成链 facade 清欠对象〔跨域借道〕不同类, 转手导出专刀不在其射程) ────

export { SUPPLIERS, SUP_API_ON, ensureSuppliersBoot, refreshSuppliers, isValidSupplierRow } from './supStore'
export {
  BOOL_KEYS, NUM_KEYS, DATE_KEYS, FIELD_LABELS, fieldLabel, dispVal,
  BASE_ROWS, QUAL_ROWS, FORM_ROWS, BASE_KV_ROWS, QUAL_KV_ROWS, fieldShown, formRowsOf,
} from './supFields'
export type { SupFieldRow } from './supFields'
export { SUP_FILE_GROUPS, ID_TYPE_OPTIONS, idCardBackShown, SUP_SECTIONS, fileNamesOf } from './supFiles'
export type { SupFileKey, SupSection } from './supFiles'
export { INVITE_NAME_MSG, draftErrs, draftError, draftErrAt } from './supChecks'
export type { DraftErr } from './supChecks'

