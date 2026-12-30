// 登录链数据层 — 契约 docs/api-contracts/auth.md §1-A / §3
// 会话权威在 Spring Session Cookie (HttpOnly + SameSite=Lax, 8h); 前端只把「展示用身份」
// 存 localStorage (路由闸口看键在不在 + L25 起真轨还要求会话带 can/menus, 见 src/router), 禁 JWT。
// 双轨开关 AUTH_API_ON: C7 退役后缺省(未设置 VITE_API_DOMAINS)实 API, 'mock' 显式全 mock。
import { get as apiGet, post as apiPost } from '@/api/http'
import { unwrap, unwrapVoid, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { ROLE_LABELS } from '@/biz/flowView'

export const AUTH_API_ON: boolean = domainOn('auth')

// envelope 形状与判码收 @/data/helpers 单源 (OPT-19); 「每域自己判 code」的调用形状不变。
// data 恒为 null 的端点 (改密/登出) 不经 unwrap —— 判码就地写, 不硬套「data 缺失即失败」的形状。

/** §1-A POST /api/auth/login 的 data (id 经全局序列化成字符串) */
export interface LoginPayload {
  id: string
  username: string
  nickname: string
  mustChangePassword: boolean
  permissions: string[]
}

/** §1-D GET /api/sysadmin/me 里登录链要用的子集 (权限上下文其余键供未来 RBAC 闸口) */
interface MePayload {
  user?: { id?: number | string, username?: string, displayName?: string, mustChangePwd?: boolean }
  role?: { code?: string, base?: string, name?: string, can?: string[], menus?: string[], scope?: string, money?: boolean }
  /** 顶层客户可见键 (有效点集含 page:customers); F158 核对过: 原站视角句三段无「客户可见」位, 不消费 (见契约 §3-B) */
  custVisible?: boolean
  /** 顶层 roleNames (role_key → 中文名全表, R1): 流程页节点显示名活源 */
  roleNames?: Record<string, string>
}

/** 会话展示身份, 与 src/stores/auth.ts 的 Account 同形 */
export interface Session {
  user: string
  name: string
  role: string
  /** 当前账号 id (后端 /sysadmin/me 的 user.id, 序列化字符串化): 行级本人判定 (如树文件「删自己」钮) 直吃这一格,
   *  不再绕 SYS_ACCOUNTS 反查 (该表仅 system:user:list 权限可见, 普通账号为空; 盲审补 2026-12-17) */
  id?: string
  /** 角色基线 (后端 /sysadmin/me 的 role.base): 管理员免密/管理密码的前端判据与后端 gate.base()=="admin" 对齐 */
  base?: string
  /**
   * 角色权限点 (后端 role.can, 已剥 act: 前缀)。U02 侧栏气泡按 supplier.edit 判可见;
   * **缺省 undefined = 这一轨拿不到权限上下文**。L25 兜底收紧后:
   * mock 轨判定放行 (PROMPT【权限闸口】: mock 轨恒放行); 真轨不放行 —— 且真轨下
   * /me 回灌失败已让登录作废、老格式会话被路由守卫清掉, undefined 实际到不了判定层。
   */
  can?: string[]
  /**
   * 可见菜单键 (后端 role.menus, U10 / L3): 侧边栏据此不渲染无权项、路由守卫据此重定向。
   * 管理员是 `['*']` (全可见) 而不是一张 41 项清单; undefined 同 can 同律 (L25: mock 轨放行、
   * 真轨在守卫就被清)。键就是本仓 `src/menus.ts` 的 `name` (后端 sys_menu.path 去斜杠, 两侧同一套代号)。
   */
  menus?: string[]
  /** 数据范围 (后端 role.scope: all/mine/self): 工作台退役后暂无消费方, 缺省 undefined = 拿不到 */
  scope?: string
  /** 金额可见 (后端 role.money): 工作台退役后暂无消费方, 缺省 undefined = 拿不到 */
  money?: boolean
  /** 顶层 roleNames (role_key → 中文名, R1): 随会话落盘, 刷新恢复时回填流程页显示名活源 */
  roleNames?: Record<string, string>
}

/** R1: 角色显示名活源回填 (biz/flowView 的 ROLE_LABELS 槽, biz 不 import data 值故由 data 回填) */
export function applyRoleNames(names: Record<string, string> | undefined): void {
  if (names) Object.assign(ROLE_LABELS, names)
}

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}

/** 登录: 只建会话 + 最小身份; 权限上下文另接口 (契约 §5-B1) */
export async function apiLogin(username: string, password: string): Promise<LoginPayload> {
  const env = await apiPost<Envelope<LoginPayload>>('/auth/login', { username, password })
  return unwrap(env, '登录')
}

/**
 * 本人改密: ≥8 位且含字母+数字 (SYS-0005), 原密码错 SYS-0004。
 * 首登强制改密 (mustChangePassword=true) 时除 /api/auth/** 与 /api/ping 外一律 HTTP 403,
 * 故登录成功后必须先过这一步, 才能拉 /sysadmin/me。
 */
export async function apiChangePassword(oldPassword: string, newPassword: string): Promise<void> {
  const env = await apiPost<Envelope<null>>('/auth/password', { oldPassword, newPassword })
  unwrapVoid(env, '修改密码')
}

/** 权限上下文 → 会话身份 (角色取中文名, 与原站 /api/system/me 的 role.name 一致)。
 *  入参加宽为 Pick: 登录传 LoginPayload, 刷新回灌传旧会话的 {username, nickname} —— 本函数只消费这两格 */
export async function apiSession(login: Pick<LoginPayload, 'username' | 'nickname'>): Promise<Session> {
  try {
    const env = await apiGet<Envelope<MePayload>>('/sysadmin/me')
    const me = unwrap(env, '读取权限上下文')
    applyRoleNames(me.roleNames)
    return {
      user: text(me.user?.username) || login.username,
      name: text(me.user?.displayName) || login.nickname || login.username,
      role: text(me.role?.name),
      id: text(me.user?.id) || undefined,
      base: text(me.role?.base) || undefined,
      // U02 起接住权限点载体 (此前 apiSession 把 can 丢了): 侧栏「供应商管理」气泡按 supplier.edit 判可见。
      // U10 起再接住 menus (此前同样被丢掉): 无权菜单项不渲染 + 路由守卫重定向都吃这一格。
      // 拿不到就是拿不到 —— undefined 交给 menuVisible/hasPoint 放行, 不编造一份「谁都没有」的权限表
      can: Array.isArray(me.role?.can) ? me.role.can.map((p) => String(p)) : undefined,
      menus: Array.isArray(me.role?.menus) ? me.role.menus.map((m) => String(m)) : undefined,
      // F158 页头视角句的两枚真数 (工作台退役后暂无消费方, 随会话保留); 拿不到就是拿不到, 不编造
      scope: text(me.role?.scope) || undefined,
      money: typeof me.role?.money === 'boolean' ? me.role.money : undefined,
      roleNames: me.roleNames,
    }
  } catch (err) {
    // L25 兜底收紧: 真轨 /me 挂掉不再退登录身份 —— 无 can/menus 的会话过不了路由守卫,
    // 与其写一个「进不了内页」的半截会话, 不如登录直接作废, 错误顺 loginApi 链回登录页展示。
    // mock 轨此函数不可达 (login 只查本地表), 兜底保留原样保持该轨零变化。
    console.warn('[auth] /api/sysadmin/me 回灌失败，登录作废:', err)
    if (AUTH_API_ON) throw new Error('权限上下文读取失败，请重新登录')
    return { user: login.username, name: login.nickname || login.username, role: '' }
  }
}

/** 登出: 服务端即时失效; 本地清理由调用方 (store) 负责, 网络失败也照样放行 */
export async function apiLogout(): Promise<void> {
  try {
    const env = await apiPost<Envelope<null>>('/auth/logout', {})
    // 会话已失效 (AUTH-401) 等同已登出, 不告警; 其余业务失败与网络失败同走下方告警
    if (env.code !== 'AUTH-401') unwrapVoid(env, '登出')
  } catch (err) {
    console.warn('[auth] 登出未确认，仅清本地会话:', err)
  }
}
