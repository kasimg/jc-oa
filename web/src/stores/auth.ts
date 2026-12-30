import { defineStore } from 'pinia'
import { ref } from 'vue'
import { type LoginPayload, apiLogin, apiLogout, apiSession, applyRoleNames, AUTH_API_ON } from '@/data/auth'
import { isAdmin as isAdminMenus, menuVisible } from '@/menus'
import { clearToasts } from '@/stores/toast'

export interface Account {
  user: string
  name: string
  role: string
  /** 当前账号 id (后端 /sysadmin/me 的 user.id): 行级本人判定吃这格 (盲审补 2026-12-17) */
  id?: string
  /** 角色基线 (后端 /sysadmin/me 的 role.base): admin 免密/密码管理判据 (与后端 gate.base() 同口径) */
  base?: string
  /** 角色权限点 (后端 /sysadmin/me 的 role.can, 已剥 act: 前缀); undefined = 这一轨拿不到权限上下文 */
  can?: string[]
  /** 可见菜单键 (后端 /sysadmin/me 的 role.menus, 管理员为 `['*']`); U10 侧栏过滤与路由守卫吃这一格 */
  menus?: string[]
  /** 数据范围 (后端 /sysadmin/me 的 role.scope: all/mine/self); 工作台退役后暂无消费方, 随会话保留 */
  scope?: string
  /** 金额可见 (后端 role.money); 工作台退役后暂无消费方, 随会话保留 */
  money?: boolean
  /** roleNames 全表 (R1): 随会话落盘, 刷新恢复时回填流程页显示名活源 */
  roleNames?: Record<string, string>
}

// mock 阶段: 账号体系照 oa-test/sites/oa.yaml; 后端接好后换 /api/auth/login
const LOCAL_ACCOUNTS: Account[] = [
  { user: 'admin', name: '管理员', role: '管理员' },
  { user: 'zhoumin', name: '周敏', role: '财务' },
  { user: 'linchuan', name: '林川', role: '商务专员' },
]

const SESSION_KEY = 'oa-copy.session'

/** 切页软刷新节流窗 (2026-11-08 刀1): 距上次快照落位不足该窗不真发, 防高频 alt-tab 抖动;
 *  窗口内恰好改权限的场景 F5 兜底仍可接受 (拍板口径) */
const SOFT_REFRESH_MIN_INTERVAL_MS = 60_000

function loadSession(): Account | null {
  const raw = localStorage.getItem(SESSION_KEY)
  if (!raw) return null
  try {
    const parsed = JSON.parse(raw) as unknown
    // 字段级形状守卫 (先例 stores/tabs.ts loadSaved): LS 值可被手改或旧版污染, 形状不对
    // 当没有会话。守卫覆盖主消费面 MainLayout 会话卡片吃到的 user/name/role 三键
    // (其余可选键可缺省, 消费侧已有各自兜底)。
    if (
      typeof parsed !== 'object' || parsed === null ||
      !['user', 'name', 'role'].every((f) => typeof (parsed as Record<string, unknown>)[f] === 'string')
    ) return null
    const account = parsed as Account
    applyRoleNames(account.roleNames) // R1: 刷新后流程页显示名活源随会话恢复
    return account
  } catch {
    return null
  }
}

/** 登录结果: mustChangePassword=true 时 account 为空, 由登录页就地切出改密卡 (契约 §3-6) */
interface LoginOutcome {
  account: Account | null
  mustChangePassword: boolean
}

export const useAuthStore = defineStore('auth', () => {
  const account = ref<Account | null>(loadSession())

  /** 上次快照落位时刻 (adopt 成功即刷; 登录/冷启回灌/切页软刷新共用一份节流锚) */
  let lastSnapAt = 0

  /** 写会话: localStorage 是路由闸口唯一读的门禁, 三键形状照 mock 轨不变 */
  function adopt(next: Account): Account {
    lastSnapAt = Date.now()
    account.value = next
    localStorage.setItem(SESSION_KEY, JSON.stringify(next))
    return next
  }

  /** mock 轨登录 (缺省): 只查本地表, 零网络 */
  function login(user: string, password: string): Account | null {
    const hit = LOCAL_ACCOUNTS.find((a) => a.user === user)
    if (!hit || password !== 'oa@2026') return null
    return adopt(hit)
  }

  /**
   * API 轨登录: /api/auth/login 建 Cookie 会话 → /api/sysadmin/me 取中文角色名。
   * 首登强制改密时不拉 /me (MustChangePasswordFilter 会 403), 交给登录页走改密卡。
   */
  async function loginApi(user: string, password: string): Promise<LoginOutcome> {
    const hit: LoginPayload = await apiLogin(user, password)
    if (hit.mustChangePassword) return { account: null, mustChangePassword: true }
    return { account: adopt(await apiSession(hit)), mustChangePassword: false }
  }

  /** 清本地会话 (登出与回灌失败共用一份口径) */
  function clearSession(): void {
    account.value = null
    localStorage.removeItem(SESSION_KEY)
    clearToasts() // 登出清残留 toast: toast 模块单例跨登录存活, 旧会话提示不该挂到换号后
  }

  /** 登出: API 轨顺带清服务端会话 (失败也只清本地), 路由闸口立刻就能挡住 */
  function logout(): void {
    if (AUTH_API_ON) void apiLogout()
    clearSession()
  }

  /**
   * 刷新回灌 (权限刷新生效刀 2026-10-20): 重拉 /me 刷权限快照, 权限变更刷新即生效免重登。
   * Q4 定案: 真轨失败不分错误类一律作废会话 —— 401 走 http 层 401 单点出口已清跳;
   * 其余错误在此清本地, 守卫见空会话自动回登录页。mock 轨/无会话直通零变化。
   */
  async function refresh(): Promise<void> {
    if (!AUTH_API_ON || !account.value) return
    try {
      adopt(await apiSession({ username: account.value.user, nickname: account.value.name }))
    } catch {
      clearSession()
    }
  }

  /**
   * 切页软刷新 (2026-11-08 刀1): visibilitychange 切回页签重拉 /me 刷权限快照 —— 后端改权限
   * 最多隔一次切页即生效, 不必 F5。与冷启 refresh() 语义刻意两分: 失败静默保旧快照不清会话
   * —— 切页遇网络抖动把在线用户踢下线不可接受; 401 已由 http 层单点出口清跳, 这里无需兜。
   * 节流: 距上次快照落位不足 minIntervalMs 不真发 (登录/冷启回灌算落位); 失败不更新落位
   * 时刻, 下次切页自然重试。mock 轨/无会话直通零变化。
   */
  async function refreshSoft(minIntervalMs: number = SOFT_REFRESH_MIN_INTERVAL_MS): Promise<void> {
    if (!AUTH_API_ON || !account.value) return
    if (Date.now() - lastSnapAt < minIntervalMs) return
    try {
      adopt(await apiSession({ username: account.value.user, nickname: account.value.name }))
    } catch { /* 静默保旧快照; 展示层无感知, 401 走 http 层单点出口 */ }
  }

  /**
   * 持有点判定 (U02 侧栏气泡用)。会话里没有 can 数组 = 拿不到权限上下文。
   * L25 兜底收紧: mock 轨恒放行不变 (登记行原样带这句防假红); 真轨不再放行 ——
   * 且真轨下 /me 回灌失败登录作废、老格式会话被路由守卫清掉, 缺 can 的会话到不了这里。
   * 真闸口在后端写闸 (无权调用 /change-review 恒 403), 前端这层只管「要不要给人看这个数字」。
   */
  function hasPoint(point: string): boolean {
    const acct = account.value
    // 管理员放行: 后端 PointGate 对 menus 含 '*' 的管理员全放行, 前端同口径 (只放宽显示, 不新造权限体系)
    if (isAdminMenus(acct?.menus)) return true
    const can = acct?.can
    if (!Array.isArray(can)) return !AUTH_API_ON
    return can.includes(point)
  }

  /** 任一持有点判定 (P2 按钮闸): 多点位写端点同款 —— /project/advance 挂 5 个 status 点、后端任一放行 */
  function hasAnyPoint(points: string[]): boolean {
    return points.some((p) => hasPoint(p))
  }

  /** 管理员会话判定: 后端免密/密码管理判据 = base==='admin' (自定义角色亦可配 base=admin);
   *  menus 含 '*' 同判 (admin 角色通配菜单)。视图/组件层禁散摸会话权限表 → 一律走本 store 出口 */
  function isAdminSession(): boolean {
    return account.value?.base === 'admin' || isAdminMenus(account.value?.menus)
  }

  /** 菜单/详情页可见判定 (复用 menus.menuVisible 单源, 视图/组件层统一经 auth store 读取) */
  function hasMenu(key: string): boolean {
    return menuVisible(account.value?.menus, key)
  }

  return { account, login, loginApi, logout, refresh, refreshSoft, adopt, hasPoint, hasAnyPoint, hasMenu, isAdminSession }
})
