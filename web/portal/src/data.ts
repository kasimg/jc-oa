// 门户数据层单源 (2026-11-07 起正名 data.ts: 本文件就是门户的 data 层, 视图只许经它与主站
// src/data 双轨模块取数, 禁直连 @/api —— 红线 A16 对门户同闸; 旧名 api.ts 会让人误读成 api 层文件)。
// D-portal 契约 docs/api-contracts/portal.md —— 只收门户自有三端点
// (login/invite-info/activate); 结算与资料保存直接复用主站 src/data 双轨写函数
// (SETTLE_API_ON/SUP_API_ON 各自读同一 env), 本文件不重复封装。
// 域开关独立于主站同一 env: C7 退役后缺省(未设置 VITE_API_DOMAINS)实 API, 'mock' 显式全 mock,
// 逗号清单只开清单内域 —— 统一解析复用主站 utils (portal 本就以 @ alias 共享主站 src)。
import { get, post } from '@/api/http'
import { unwrap, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'

/** 门户自有端点开关: 关闭时登录/邀约走 mock 轨 (演示账号+token 恒有效), 不发请求 */
export const PORTAL_API_ON = domainOn('portal')

/** 邀约链接三态探测 (匿名可调): state valid|used|expired, 未知 token 一律 expired */
interface InviteInfo {
  supplierName: string
  account: string
  state: 'valid' | 'used' | 'expired'
  /** 账号已激活 (sys_user 已有 s00xx 行=密码已设): 链接语义实为重置密码, 落地页文案跟随 (B0-①) */
  activated?: boolean
}

export async function fetchInviteInfo(token: string): Promise<InviteInfo> {
  return unwrap(await get<Envelope<InviteInfo>>(`/portal/invite-info?token=${encodeURIComponent(token)}`), '读取邀约信息')
}

/** 激活入驻: 自设密码 (不携带 profile —— 初始填报在资料页首填走 change-submit, 契约 §5-B1) */
export async function activateInvite(token: string, password: string): Promise<{ supplierName: string, account: string }> {
  return unwrap(await post<Envelope<{ supplierName: string, account: string }>>('/portal/activate', { token, password }), '激活入驻')
}

/** 门户登录响应 (PortalLoginView): mustChangePassword=true 时调用方不写门户会话、就地切改密卡 (与主门户同口径) */
export interface PortalLoginOut {
  user: string
  name: string
  sid: string
  mustChangePassword: boolean
}

/** 门户登录: s00xx + BCrypt → 会话 Cookie + {user,name,sid,mustChangePassword 实值下发} (sid=S-00xx) */
export async function portalLogin(account: string, password: string): Promise<PortalLoginOut> {
  const d = unwrap(await post<Envelope<{ user: string, name: string, sid: string, mustChangePassword?: boolean }>>('/portal/login', { account, password }), '门户登录')
  return { user: d.user, name: d.name, sid: d.sid, mustChangePassword: d.mustChangePassword === true }
}

/** 本人改密 (主站共用端点 /api/auth/password): 校验原密码, 成功后同会话刷新主体解锁 (T-915) */
export async function changePassword(oldPassword: string, newPassword: string): Promise<void> {
  const env = await post<Envelope<null>>('/auth/password', { oldPassword, newPassword })
  unwrapVoid(env, '修改密码')
}

/** 会话探活 (F8): 直敲 URL 全页刷新时问后端一次, 401/异常 = 会话失效 */
export async function sessionAlive(): Promise<boolean> {
  try {
    // 探活打 /auth/me (MustChangePasswordFilter 白名单内恒可达): 打 /bootstrap 会被改密闸 403, 误判会话死
    const env = await get<Envelope<unknown>>('/auth/me')
    return env.code === 'OK'
  } catch {
    return false
  }
}

/** 当前会话的功能点全集 (/auth/me 的 permissions 是原样点串, 带 `act:` 前缀)。
 *  门户登录响应不带点集, 越权按钮显隐只能问这一格; 取不到 = 空集 (按「都没有」处理, 宁可少给) */
export async function sessionPoints(): Promise<string[]> {
  const d = unwrap(await get<Envelope<{ permissions?: string[] }>>('/auth/me'), '读取权限点')
  return Array.isArray(d.permissions) ? d.permissions.map((p) => String(p)) : []
}

/** 点集里有没有某个动作点 —— `/auth/me` 下发的是原样点串 (`act:` 前缀), 判定侧只认这一个写法 */
export function holdsPoint(points: readonly string[], point: string): boolean {
  return points.includes(`act:${point}`)
}
