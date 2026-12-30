// 门户登录态: 与主站 session 键分开 (两个 app 各自独立); 待改密会话不落地 (登录页就地切卡, 与主门户同口径)
interface PortalSession {
  user: string
  name: string
  sid: string
}

const KEY = 'oa-copy.portal-session'

export function loadSession(): PortalSession | null {
  try {
    const raw = localStorage.getItem(KEY)
    return raw ? JSON.parse(raw) as PortalSession : null
  } catch {
    return null
  }
}

export function saveSession(s: PortalSession): void {
  localStorage.setItem(KEY, JSON.stringify(s))
}

export function clearSession(): void {
  localStorage.removeItem(KEY)
}
