// 系统管理 mock + 双轨接线 — 账号/角色/数据范围基线照原站 2026-09-21 快照
// 来源: docs/api-samples/sysadmin-users.json (/api/sys/users) 与 docs/api-samples/sysadmin-roles.json (/api/sys/roles)
// 权限功能点目录树拆到 src/data/perm-tree.ts; 角色 points 引用其节点 k; 账号行序=原站默认(id 倒序)
// 接线契约见 docs/api-contracts/auth.md §3 (C7 退役后缺省实 API, 'mock' 显式全 mock; 三张表 reactive 供视图 computed 原地读)
import { reactive } from 'vue'
import { get as apiGet, post as apiPost } from '@/api/http'
import { logHydrate, unwrap, type Envelope } from '@/data/helpers'
import { AUTH_API_ON } from '@/data/auth'
import { PERM_TREE, type PermNode } from '@/data/perm-tree'
import { useAuthStore } from '@/stores/auth'
import { ROLE_LABELS } from '@/biz/flowView'

interface SysLog {
  at: string
  who: string
  field: string
  from: string
  to: string
}

export interface SysAccount {
  id: number
  user: string
  name: string
  role: string // 角色 code, 展示名用 roleName()
  type: 'internal' | 'supplier'
  supplierId: string | null
  /** 所属供应商名称 (后端由 sup_contact/s00xx 绑定反查; mock 轨由种子名表补齐) */
  supplierName?: string | null
  phone: string
  email: string
  enabled: boolean
  locked: boolean
  lastLogin: string
  createdBy: string
  logs: SysLog[]
}

export interface SysRole {
  code: string
  name: string
  base: string // 数据范围基线 code → SYS_BASES
  parent: string | null // 自定义角色继承的父角色 code, 只支持一级
  desc: string
  preset: boolean
  enabled: boolean
  users: number
  points: string[] // 自选功能点 (权限树节点 k); 有效权限 = 父角色 points ∪ points
  /** 自选工作汇报部门范围节点 id (含下级由查询端子树展开; 有效范围并集父角色) */
  reportDeptIds?: string[]
}

export interface SysBase {
  code: string
  name: string
  scope: 'all' | 'mine' | 'self'
  money: boolean // 金额是否可见
}


/** reactive: 视图一律 computed 读同一份, API 轨 hydrate 时不换数组引用 (契约 §3-1)
 *  出厂恒空 (2026-10-21 演示值清出 src): 三张表内容一律由 /sysadmin 两个读接口换水灌入,
 *  请求失败保持空 + 页面挂错误 —— 不再演演示值 (演示行住 web/tests/fixtures/sysadmin.seed.ts) */
export const SYS_BASES = reactive<SysBase[]>([])

// 原站角色表「数据范围」列文案: scope 描述 · 金额口径
const SCOPE_LABEL = { all: '全局', mine: '本人项目', self: '本人（供应商）' } as const
export function baseLabel(b: SysBase): string {
  return `${SCOPE_LABEL[b.scope]} · ${b.money ? '金额可见' : '金额脱敏'}`
}


export const SYS_ROLES = reactive<SysRole[]>([])

/** R1: 角色显示名活源回填 (biz/flowView 的 ROLE_LABELS 槽) — 种子初始化与真轨 applyRoles 后同步;
 *  export 供 data/flows 模块加载时兜底调一次 (flows 链路不经过本模块, mock 轨直开流程页的时序兜底) */
function syncRoleLabels(): void {
  for (const r of SYS_ROLES) ROLE_LABELS[r.code] = r.name
}
syncRoleLabels()

export function roleName(code: string): string {
  return SYS_ROLES.find((r) => r.code === code)?.name ?? code
}

export function rolePoints(code: string): string[] {
  const r = SYS_ROLES.find((x) => x.code === code)
  if (!r) return []
  const parent = r.parent ? SYS_ROLES.find((x) => x.code === r.parent) : null
  return [...new Set([...(parent?.points ?? []), ...r.points])]
}

/** R2: 自定义角色标识服务端现算为权威 (role_+类内最小未占用号, 创建后锁死); 本地同规则算灰显预览, mock 轨落值同源 */
export function nextRoleCode(): string {
  const used = new Set<number>()
  for (const r of SYS_ROLES) {
    const m = /^role_(\d+)$/.exec(r.code)
    if (m) used.add(Number(m[1]))
  }
  let n = 1
  while (used.has(n)) n += 1
  return `role_${n}`
}


export const SYS_ACCOUNTS = reactive<SysAccount[]>([])
// 供应商编号 → 名称补齐 (SUPPLIER_NAMES 名表) 随 mock 种子一起退役: 真轨由 /sysadmin/users 行直出 supplierName

export function sysNowText(): string {
  const d = new Date()
  const p = (n: number): string => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}

// ============================== 双轨接线 (契约 docs/api-contracts/auth.md §2/§3) ==============================
// 读: AUTH_API_ON (缺省实 API, 'mock' 显式全 mock) 时模块自挂预取 (users + roles 两接口, 抓包原站亦为两个专用读接口),
//     逐字段映射后原地 splice 回灌同一份 reactive 数组 —— 视图读仍是同步的, 不换引用。
// 写: 9 个动作函数 = 9 个端点, 两轨共用同一份本地应用函数 (applyAccountRow/applyRoleRow),
//     失败一律 throw Error(envelope.message) 让组件行内错误条显示, 数组不动。
// mock 轨 (缺省): 零网络, 本地算留痕, 行为与接线前逐键一致。

// envelope 形状与判码收 @/data/helpers 单源 (OPT-19); 「每域自己判 code」的调用形状不变

/** §1-B users 行 (键全集与前端 SysAccount 一一对应, 差异只在命名) */
interface UserLogDto {
  at?: string
  who?: string
  field?: string
  from?: string
  to?: string
}

interface UserRowDto {
  id?: number
  username?: string
  displayName?: string
  role?: string
  type?: string
  supplierId?: string | null
  supplierName?: string | null
  phone?: string
  email?: string
  enabled?: boolean
  locked?: boolean
  lastLoginAt?: string | null
  createdAt?: string | null
  createdBy?: string
  logs?: UserLogDto[]
}

/** §1-C roles 行 (预置行的 parent 键缺席; _v/inherited/resolved 只读展示用, 不进 SysRole) */
interface RoleRowDto {
  code?: string
  name?: string
  base?: string
  parent?: string | null
  desc?: string
  preset?: boolean
  enabled?: boolean
  users?: number
  points?: string[]
  reportDeptIds?: string[]
}

interface BaseDto {
  code?: string
  name?: string
  scope?: string
  money?: boolean
}

interface PermNodeDto {
  k?: string
  t?: string
  group?: boolean
  enabled?: boolean
  children?: PermNodeDto[]
}

/** 建号入参 (与后端 /api/sysadmin/user-create 同形) */
interface AccountInput {
  user: string
  name: string
  role: string
  phone: string
  email: string
  password: string
}

/** 改号入参: enabled 必传 (后端 @NotNull), 供应商账号的角色由后端按库内原值兜住 */
interface AccountPatch {
  name: string
  role: string
  phone: string
  email: string
  enabled: boolean
}

/** 建角色 / 改角色入参 (code 定位; 预置角色只有 name/desc 可改, base 输入框已 disabled) */
interface RoleInput {
  code: string
  name: string
  base: string
  parent: string | null
  desc: string
}

/** 改角色入参 */
type RolePatch = Omit<RoleInput, 'code'>

const USER_RE = /^[a-z][a-z0-9._-]{2,31}$/
// 角色标识规则照 SRC SysAdmin.vue:316: 小写字母开头, 总长 2~32 位 (F121)
const ROLE_CODE_RE = /^[a-z][a-z0-9_]{1,31}$/

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}

function asList<T>(v: unknown): T[] {
  return Array.isArray(v) ? v as T[] : []
}



/** 原地覆写数组内容 —— 不换引用, 视图 computed 与任何跨模块捕获的数组都跟着变 */
function overwrite<T>(target: T[], next: T[]): void {
  target.splice(0, target.length, ...next)
}

/** 留痕操作人: 照接线前 drawer/view 的 auth.account?.name || '管理员' (无 pinia 时退回) */
function whoName(): string {
  try {
    return useAuthStore().account?.name || '管理员'
  } catch {
    return '管理员'
  }
}

/** 后端 lastLoginAt (ISO-8601 UTC) → 本地 'yyyy-MM-dd HH:mm'; null → '从未登录' */
function toLocalTime(iso: string | null | undefined): string {
  if (!iso) return '从未登录'
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return String(iso)
  const p = (n: number): string => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`
}

function toAccount(row: UserRowDto): SysAccount {
  return {
    id: Number(row.id) || 0,
    user: text(row.username),
    name: text(row.displayName),
    role: text(row.role),
    type: row.type === 'supplier' ? 'supplier' : 'internal',
    supplierId: row.supplierId == null ? null : text(row.supplierId),
    supplierName: row.supplierName == null ? null : text(row.supplierName),
    phone: text(row.phone),
    email: text(row.email),
    enabled: row.enabled === true,
    locked: row.locked === true,
    lastLogin: toLocalTime(row.lastLoginAt),
    createdBy: text(row.createdBy),
    logs: asList<UserLogDto>(row.logs).map((l) => ({
      at: text(l.at), who: text(l.who), field: text(l.field), from: text(l.from), to: text(l.to),
    })),
  }
}

function toRole(row: RoleRowDto): SysRole {
  return {
    code: text(row.code),
    name: text(row.name),
    base: text(row.base),
    parent: row.parent == null ? null : text(row.parent),
    desc: text(row.desc),
    preset: row.preset === true,
    enabled: row.enabled === true,
    users: Number(row.users) || 0,
    points: asList<string>(row.points).map(text),
    reportDeptIds: asList<string>(row.reportDeptIds).map(text),
  }
}

function toBase(row: BaseDto): SysBase {
  const scope = text(row.scope)
  return {
    code: text(row.code),
    name: text(row.name),
    scope: scope === 'mine' || scope === 'self' ? scope : 'all',
    money: row.money === true,
  }
}

/** group/children 键的「有或无」要跟抓包一致 —— SysPermPanel 按 children 是否存在决定缩进层级 */
function toPermNode(row: PermNodeDto): PermNode {
  const node: PermNode = { k: text(row.k), t: text(row.t) }
  if (row.group === true) node.group = true
  if (row.enabled === false) node.enabled = false
  const children = asList<PermNodeDto>(row.children).map(toPermNode)
  if (children.length > 0) node.children = children
  return node
}

/** 后端行 → 本地行: 同 user/id 命中就复用原对象 (视图持有的编辑中引用不失效) */
function applyAccountRow(row: UserRowDto): SysAccount {
  const data = toAccount(row)
  // 先按登录账号命中 (两轨 id 不同源, 见契约 §3 过渡态), 再退回 id
  const raw = SYS_ACCOUNTS.find((a) => data.user !== '' && a.user === data.user)
    ?? SYS_ACCOUNTS.find((a) => a.id === data.id)
  if (raw) return Object.assign(raw, data)
  SYS_ACCOUNTS.unshift(data) // 列表 id DESC: 新行在最前
  return data
}

function applyRoleRow(row: RoleRowDto): SysRole {
  const data = toRole(row)
  const raw = SYS_ROLES.find((r) => r.code === data.code)
  if (raw) return Object.assign(raw, data)
  SYS_ROLES.push(data)
  return data
}

/** 后端不回「这一行原来长啥样」, 空表意味着没灌 seed / 权限不足 —— 保留 mock 比白屏好 */
function applyUsers(rows: UserRowDto[]): void {
  if (rows.length === 0) return
  overwrite(SYS_ACCOUNTS, rows.map(applyAccountRow))
}

function applyRoles(rows: RoleRowDto[]): void {
  if (rows.length === 0) return
  overwrite(SYS_ROLES, rows.map(applyRoleRow))
  syncRoleLabels()
}

function applyBases(rows: BaseDto[]): void {
  if (rows.length === 0) return
  overwrite(SYS_BASES, rows.map(toBase))
}

function applyTree(rows: PermNodeDto[]): void {
  if (rows.length === 0) return
  overwrite(PERM_TREE, rows.map(toPermNode))
}

async function hydrateSysadmin(): Promise<void> {
  const [users, roles] = await Promise.all([
    apiGet<Envelope<{ users?: UserRowDto[] }>>('/sysadmin/users'),
    apiGet<Envelope<{ tree?: PermNodeDto[], roles?: RoleRowDto[], bases?: BaseDto[] }>>('/sysadmin/roles'),
  ])
  applyUsers(asList<UserRowDto>(unwrap(users, '读取系统账号').users))
  const r = unwrap(roles, '读取角色与权限点')
  applyTree(asList<PermNodeDto>(r.tree))
  applyRoles(asList<RoleRowDto>(r.roles))
  applyBases(asList<BaseDto>(r.bases))
}

let prefetch: Promise<void> | null = null

/**
 * 两读接口预取 (单飞): 并发调用共用同一请求; 失败清槽, 下一处调用可重试。
 * 返回 rejected promise 让页面 onMounted 能把错误落成行内文案, 内部另挂 catch 兜住「模块自挂」那一路。
 */
export function ensureSysadmin(): Promise<void> {
  if (!AUTH_API_ON) return Promise.resolve()
  const p = prefetch ?? (prefetch = hydrateSysadmin())
  p.catch((err: unknown) => {
    prefetch = null
    logHydrate('sysadmin', err)
  })
  return p
}

// 模块作用域自挂第一枪 (main.ts / router 属禁改清单); 页面另有 onMounted await 同一 Promise。
if (AUTH_API_ON) void ensureSysadmin()

/** mock 轨新行 id: 照接线前 Math.max(...)+1 */
function nextAccountId(): number {
  return SYS_ACCOUNTS.reduce((max, a) => Math.max(max, a.id), 0) + 1
}

function localAccount(id: number): SysAccount {
  const raw = SYS_ACCOUNTS.find((a) => a.id === id)
  if (!raw) throw new Error('账号不存在')
  return raw
}

function localRole(code: string): SysRole {
  const raw = SYS_ROLES.find((r) => r.code === code)
  if (!raw) throw new Error('角色不存在')
  return raw
}

/** 关联账号数: 后端每次读都按库内真实绑定算, mock 轨得自己跟着增删改走 (评审报告 L88 同源债) */
function bumpRoleUsers(code: string | null, delta: number): void {
  const role = SYS_ROLES.find((r) => r.code === code)
  if (role) role.users = Math.max(0, role.users + delta)
}

function checkAccountInput(name: string, phone: string): void {
  if (!name) throw new Error('姓名必填')
  if (phone && !/^\d{11}$/.test(phone)) throw new Error('手机号需为 11 位数字')
}

/** 逐字段 diff 留痕, 顺序照接线前 (后写的排最前 = 新→旧) */
function accountDiffs(a: SysAccount, next: { name: string, role: string, phone: string, email: string, enabled: boolean }): SysLog[] {
  const at = sysNowText()
  const who = whoName()
  const out: SysLog[] = []
  if (a.name !== next.name) out.push({ at, who, field: '姓名', from: a.name || '—', to: next.name })
  if (a.role !== next.role) out.push({ at, who, field: '角色', from: roleName(a.role), to: roleName(next.role) })
  if (a.phone !== next.phone) out.push({ at, who, field: '手机号', from: a.phone || '—', to: next.phone || '—' })
  if (a.email !== next.email) out.push({ at, who, field: '邮箱', from: a.email || '—', to: next.email || '—' })
  if (a.enabled !== next.enabled) {
    out.push({ at, who, field: '状态', from: a.enabled ? '启用' : '停用', to: next.enabled ? '启用' : '停用' })
  }
  return out
}

/** 建号: 初始口令 ≥6 位, 首登强制改密 (后端置 must_change_password, 登录页出改密卡) */
export async function createAccount(input: AccountInput): Promise<SysAccount> {
  const user = input.user.trim()
  const name = input.name.trim()
  const phone = input.phone.trim()
  const email = input.email.trim()
  checkAccountInput(name, phone)
  // 四条空值/必选文案照 SRC SysAdmin.vue:250-259 逐字、顺序同源: 姓名 → 登录账号 → 初始密码 → 角色;
  // 格式与查重在四条之后兜底 (SRC 交给后端, mock 轨自己带)
  if (!user) throw new Error('登录账号必填')
  if (input.password.length < 6) throw new Error('初始密码至少 6 位')
  if (!input.role) throw new Error('角色必选')
  if (!USER_RE.test(user)) {
    throw new Error('登录账号需字母开头、3~32 位，仅小写字母 / 数字 / . _ -')
  }
  if (SYS_ACCOUNTS.some((a) => a.user === user)) throw new Error('登录账号已存在 —— 全局唯一')
  if (!AUTH_API_ON) {
    const acc: SysAccount = {
      id: nextAccountId(), user, name, role: input.role, type: 'internal', supplierId: null,
      phone, email, enabled: true, locked: false, lastLogin: '从未登录', createdBy: whoName(),
      logs: [{
        at: sysNowText(),
        who: whoName(),
        field: '创建账号',
        from: '—',
        to: `${user} / ${name} / ${roleName(input.role)}`,
      }],
    }
    bumpRoleUsers(input.role, 1)
    SYS_ACCOUNTS.unshift(acc)
    return acc
  }
  const env = await apiPost<Envelope<UserRowDto>>('/sysadmin/user-create', {
    user, name, role: input.role, phone, email, password: input.password,
  })
  return applyAccountRow(unwrap(env, '新建账号'))
}

/** 改号: 后端逐字段 diff 留痕并回整行; 供应商账号不改角色 */
export async function updateAccount(id: number, patch: AccountPatch): Promise<SysAccount> {
  const raw = localAccount(id)
  const isSupplier = raw.type === 'supplier'
  const next = {
    name: patch.name.trim(),
    phone: patch.phone.trim(),
    email: patch.email.trim(),
    role: isSupplier ? raw.role : patch.role,
    enabled: patch.enabled,
  }
  checkAccountInput(next.name, next.phone)
  if (!AUTH_API_ON) {
    for (const log of accountDiffs(raw, next)) raw.logs.unshift(log)
    if (raw.role !== next.role) {
      bumpRoleUsers(raw.role, -1)
      bumpRoleUsers(next.role, 1)
    }
    Object.assign(raw, next)
    return raw
  }
  const env = await apiPost<Envelope<UserRowDto>>('/sysadmin/user-update', { id, ...next })
  return applyAccountRow(unwrap(env, '保存账号'))
}

/** 启停: 缺省取反当前 (后端同语义) */
export async function toggleAccount(id: number): Promise<SysAccount> {
  if (!AUTH_API_ON) {
    const raw = localAccount(id)
    raw.logs.unshift({
      at: sysNowText(), who: whoName(), field: '状态',
      from: raw.enabled ? '启用' : '停用', to: raw.enabled ? '停用' : '启用',
    })
    raw.enabled = !raw.enabled
    return raw
  }
  const env = await apiPost<Envelope<UserRowDto>>('/sysadmin/user-toggle', { id })
  return applyAccountRow(unwrap(env, '切换账号状态'))
}

/** 重置口令: 后端顺带清失败计数 + 解锁, 并要求本人首登改密 */
export async function resetAccountPassword(id: number, newPassword: string): Promise<void> {
  if (newPassword.length < 6) throw new Error('新密码至少 6 位')
  if (!AUTH_API_ON) {
    const raw = localAccount(id)
    raw.logs.unshift({ at: sysNowText(), who: whoName(), field: '重置密码', from: '******', to: '******' })
    raw.locked = false
    return
  }
  const env = await apiPost<Envelope<UserRowDto>>('/sysadmin/user-reset-password', { id, newPassword })
  applyAccountRow(unwrap(env, '重置密码'))
}

/** 建角色: 自定义角色, 可选单级预置父角色 */
export async function createRole(input: RoleInput): Promise<SysRole> {
  const code = input.code.trim() || nextRoleCode()
  const name = input.name.trim()
  const desc = input.desc.trim()
  if (!ROLE_CODE_RE.test(code)) {
    throw new Error('角色标识：小写字母开头，只含小写字母 / 数字 / 下划线')
  }
  if (SYS_ROLES.some((r) => r.code === code)) throw new Error('角色标识已存在 —— 全局唯一')
  if (!name) throw new Error('角色名称为必填')
  // 建/改角色后端都兜名称唯一 (E2 ① 补齐对称, 见契约 auth.md §4.1); mock 轨同规则, 免得两轨报错不一致
  if (SYS_ROLES.some((r) => r.name === name)) throw new Error('角色名称已存在')
  const parent = input.parent || null
  if (!AUTH_API_ON) {
    const role: SysRole = { code, name, base: input.base, parent, desc, preset: false, enabled: true, users: 0, points: [], reportDeptIds: [] }
    SYS_ROLES.unshift(role)
    return role
  }
  const env = await apiPost<Envelope<RoleRowDto>>('/sysadmin/role-create', {
    code, name, base: input.base, parent, desc,
  })
  return applyRoleRow(unwrap(env, '新建角色'))
}

/** 改角色: 预置角色也可改名称/描述 (后端护栏只在 code/base/点集), code 不可改 */
export async function updateRole(code: string, patch: RolePatch): Promise<SysRole> {
  const raw = localRole(code)
  const next = {
    name: patch.name.trim(),
    base: patch.base,
    parent: patch.parent || null,
    desc: patch.desc.trim(),
  }
  if (!next.name) throw new Error('角色名称为必填')
  // E2 ①: 改名与建角色对称兜名称唯一 (后端同口径 SYS-0011); 名称未变不算撞自己
  if (next.name !== raw.name && SYS_ROLES.some((r) => r.name === next.name)) {
    throw new Error('角色名称已存在')
  }
  if (!AUTH_API_ON) {
    Object.assign(raw, next)
    return raw
  }
  const env = await apiPost<Envelope<RoleRowDto>>('/sysadmin/role-update', { code, ...next })
  return applyRoleRow(unwrap(env, '保存角色'))
}

/** 角色启停: 停用后从账号页角色下拉与继承目录消失 */
export async function toggleRole(code: string): Promise<SysRole> {
  if (!AUTH_API_ON) {
    const raw = localRole(code)
    raw.enabled = !raw.enabled
    return raw
  }
  const env = await apiPost<Envelope<RoleRowDto>>('/sysadmin/role-toggle', { code })
  return applyRoleRow(unwrap(env, '切换角色状态'))
}

/** 删角色 (逻辑删): 预置与已挂账号者拒 */
export async function deleteRole(code: string): Promise<void> {
  const raw = localRole(code)
  if (raw.preset) throw new Error('预置角色不可删除')
  if (SYS_ACCOUNTS.some((a) => a.role === code)) throw new Error('角色已关联账号, 不可删除 (可停用)')
  if (!AUTH_API_ON) {
    const i = SYS_ROLES.findIndex((r) => r.code === code)
    if (i >= 0) SYS_ROLES.splice(i, 1)
    return
  }
  const env = await apiPost<Envelope<null>>('/sysadmin/role-delete', { code })
  unwrap(env, '删除角色')
  const i = SYS_ROLES.findIndex((r) => r.code === code)
  if (i >= 0) SYS_ROLES.splice(i, 1)
}

/** 存权限点 + 工作汇报部门范围 (reportDeptIds 缺省 = 不提交不改, 保留现值; 数组 = 整组替换) */
export async function saveRolePoints(code: string, points: string[], reportDeptIds?: string[]): Promise<SysRole> {
  const raw = localRole(code)
  if (!AUTH_API_ON) {
    raw.points = [...points]
    if (reportDeptIds !== undefined) raw.reportDeptIds = [...reportDeptIds]
    return raw
  }
  const body: Record<string, unknown> = { code, points }
  if (reportDeptIds !== undefined) body.reportDeptIds = reportDeptIds
  const env = await apiPost<Envelope<RoleRowDto>>('/sysadmin/role-points', body)
  return applyRoleRow(unwrap(env, '保存权限点'))
}

// ============================== 字段 ACL 覆盖行 (FA5, 端点 = FA4 /api/sysadmin/role-field-acl) ==============================
// 后端已直出「覆盖行原文 + 全登记字段生效态/来源层」, 判定全在服务端 (resolveTraced 单源) —— 界面只消费形状。
// mock 轨没有登记簿可算, 显式报错不回落 (L23 换水纪律)。

/** 登记字段生效行 (后端 FieldStateRow): state = resolve 结果, source = 来源层 */
interface FieldAclStateRow {
  readKey: string
  field: string
  state: string // HIDE / MASK / VISIBLE
  source: string // override / baseline / registered (money 格已随 R1 翻案废)
  category?: string // 二级分类 (B1b 起后端随行透出; 缺/null = 未分类)
}

/** 二级分类界面文案 (server FieldAclCategoryConstants 六类镜像, 一一对应改一处必改另一处; 键缺 = 归「未分类」组) */
export const FIELD_CATEGORY_LABELS: Record<string, string> = {
  money: '金额',
  identity: '身份',
  contact: '联系',
  biz: '业务内容',
  note: '备注',
  system: '系统键',
}

/** 读端点视图 (后端 FieldAclView): 覆盖行原文 + 全登记字段生效态与来源层 */
export interface RoleFieldAcl {
  role: string
  base: string
  money: boolean
  override: { key: string, state: string }[]
  fields: FieldAclStateRow[]
}

/** 三态界面文案 (红线 A3: 标签映射住 data 层) */
export const FIELD_STATE_LABELS: Record<string, string> = { HIDE: '隐藏', MASK: '掩码', VISIBLE: '明文' }
/** 来源层界面文案 (R1 翻案: money 短路已废, 判定只剩覆盖/基线/登记三层) */
export const FIELD_SOURCE_LABELS: Record<string, string> = {
  override: '角色覆盖',
  baseline: '基线默认',
  registered: '登记默认',
}

/** 读: 某角色的覆盖行原文 + 全登记字段生效态/来源层 */
export async function fetchRoleFieldAcl(code: string): Promise<RoleFieldAcl> {
  if (!AUTH_API_ON) throw new Error('字段权限配置需要连接后端（mock 轨未提供）')
  const env = await apiGet<Envelope<RoleFieldAcl>>(`/sysadmin/role-field-acl?code=${encodeURIComponent(code)}`)
  return unwrap(env, '读取字段权限配置')
}

/** 写: 整角色覆盖行保存 (空表 = 删覆盖行回落基线默认); SYS-0112/0113/0114/0115 文案走 envelope message 原文上抛 */
export async function saveRoleFieldAcl(code: string, fields: Record<string, string>): Promise<RoleFieldAcl> {
  if (!AUTH_API_ON) throw new Error('字段权限配置需要连接后端（mock 轨未提供）')
  const env = await apiPost<Envelope<RoleFieldAcl>>('/sysadmin/role-field-acl', { code, fields })
  return unwrap(env, '保存字段权限配置')
}

// ============================== 账号组织数据域 (orgscope 刀 2026-10-27, governance §12 方案 D) ==============================
// 端点 = GET/POST /api/sysadmin/user-data-scope (写闸树点 act:sysadmin.datascope, can 形 sysadmin.datascope)。
// 档位语义单源 = hros OrgScopeConstants (sys_user.data_scope): 1 全部 / 2 手动清单 / 3 本部门 /
// 4 本部门及以下 / 5 仅个人 / 6 所在分公司子树; 档位=2 的清单 = 勾选节点子树并集 (sys_user_scope_node)。
// userId/nodeIds 线上是字符串 (Long 全局转字符串出参), 本层收数后折数字 (照 toAccount 的 Number(row.id) 同规),
// 存档发数字由 Jackson Long 收; mock 轨没有档位可算, 显式报错不回落 (同 FA5 换水纪律)。

/** 六档单选源 (value = 档位码; label = 界面文案单源住本层, 红线 A3; 档位说明句已随 2026-11-02 提示文案精简刀摘除) */
export const DATA_SCOPE_OPTIONS: { value: number; label: string }[] = [
  { value: 1, label: '全部' },
  { value: 2, label: '手动清单' },
  { value: 3, label: '本部门' },
  { value: 4, label: '本部门及以下' },
  { value: 5, label: '仅个人' },
  { value: 6, label: '所在分公司子树' },
]

/** 读/写端点共用视图 (照后端 UserDataScope; 写后回读同形) */
export interface UserDataScopeView {
  userId: number
  username: string
  nickname: string
  scope: number
  nodeIds: number[]
}

interface UserDataScopeDto {
  userId?: unknown
  username?: unknown
  nickname?: unknown
  scope?: unknown
  nodeIds?: unknown
}

function toUserDataScope(row: UserDataScopeDto): UserDataScopeView {
  return {
    userId: Number(row.userId) || 0,
    username: text(row.username),
    nickname: text(row.nickname),
    scope: Number(row.scope) || 1,
    nodeIds: Array.isArray(row.nodeIds)
      ? row.nodeIds.map((v) => Number(v)).filter((n) => Number.isFinite(n))
      : [],
  }
}

/** 读: 某账号当前档位与手动清单节点 */
export async function fetchUserDataScope(userId: number): Promise<UserDataScopeView> {
  if (!AUTH_API_ON) throw new Error('数据域配置需要连接后端（mock 轨未提供）')
  const env = await apiGet<Envelope<UserDataScopeDto>>(`/sysadmin/user-data-scope?userId=${encodeURIComponent(String(userId))}`)
  return toUserDataScope(unwrap(env, '读取数据域配置'))
}

/** 写: 整档保存; 档位=2 时 nodeIds 必填 (SYS-0117), 其余档清单由服务端清空, 拒因原文上抛 */
export async function saveUserDataScope(payload: { userId: number; scope: number; nodeIds: number[] }): Promise<UserDataScopeView> {
  if (!AUTH_API_ON) throw new Error('数据域配置需要连接后端（mock 轨未提供）')
  const env = await apiPost<Envelope<UserDataScopeDto>>('/sysadmin/user-data-scope', payload)
  return toUserDataScope(unwrap(env, '保存数据域配置'))
}

