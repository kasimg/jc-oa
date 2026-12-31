// 系统配置域·打卡与补卡参数子模块 — 从 system.ts 拆出控文件长
// 读 GET /api/config (checkin.* / attendance.patch_card_* 六键回灌);
// 写 POST /api/system/checkin*Save / patchCard*Save。
import { get as apiGet, post as apiPost } from '@/api/http'
import { unwrap, unwrapVoid, type Envelope } from '@/data/helpers'
import { reqSeq } from '@/utils/reqSeq'
import { SYSTEM_API_ON } from './systemShared'

/** 打卡需拍照开关: 关 = 范围内打卡免拍, 外勤必拍不受影响。
 *  API 轨由 /config 的 checkin.photo_required 回灌; 缺键回落 true */
export const CHECKIN_PHOTO = { required: true }

/** 打卡需活体开关: 关 = 跳过活体段; 活体仍依赖人脸通道。
 *  API 轨由 /config 的 checkin.liveness_required 回灌; 缺键回落 true */
export const CHECKIN_LIVENESS = { required: true }

export type CheckinLocationProvider = 'amap' | 'system'

/** 打卡定位方式: amap = 高德定位 (GCJ02), system = 手机系统定位 (WGS84)。
 *  API 轨由 /config 的 checkin.location_provider 回灌; 缺键/脏值回落 amap */
export const CHECKIN_LOCATION_PROVIDER: { provider: CheckinLocationProvider } = { provider: 'amap' }

/** 可疑打卡通知接收人: sys_user id 字符串数组, 空 = 未配置 (发送时服务端回落人事 hr 角色启用账号)。
 *  API 轨由 /config 的 checkin.suspicious_notify_users 回灌; 缺键/脏值回落空表 */
export const CHECKIN_SUSPICIOUS_NOTIFY = { userIds: [] as string[] }

/** 补卡时限与当月限制: 全局默认值, 考勤组级「可补最近几天」优先。
 *  API 轨由 /config 的 attendance.patch_card_days / attendance.patch_card_current_month_only 回灌; 缺键/脏值保守回落 7/true */
export const PATCH_CARD_LIMIT = { days: 7, currentMonthOnly: true }

/** sys_config 读键 → CHECKIN_PHOTO: 仅显式 'false' 才关, 缺键/脏值保守回落 true */
function applyCheckinPhoto(raw: unknown): void {
  CHECKIN_PHOTO.required = String(raw ?? '').trim() !== 'false'
}

/** sys_config 读键 → CHECKIN_LIVENESS: 仅显式 'false' 才关, 缺键/脏值保守回落 true */
function applyCheckinLiveness(raw: unknown): void {
  CHECKIN_LIVENESS.required = String(raw ?? '').trim() !== 'false'
}

/** sys_config 读键 → CHECKIN_LOCATION_PROVIDER: 仅显式 'system' 才切手机定位, 缺键/脏值回落 amap */
function applyCheckinLocationProvider(raw: unknown): void {
  CHECKIN_LOCATION_PROVIDER.provider = String(raw ?? '').trim() === 'system' ? 'system' : 'amap'
}

/** sys_config 读键 → CHECKIN_SUSPICIOUS_NOTIFY: JSON 字符串数组; 缺键/脏值保守回落空表 (= hr 角色回落) */
function applyCheckinSuspiciousNotify(raw: unknown): void {
  let parsed: unknown
  try {
    parsed = JSON.parse(String(raw ?? '[]'))
  } catch {
    parsed = null
  }
  const list: unknown[] = Array.isArray(parsed) ? parsed : []
  CHECKIN_SUSPICIOUS_NOTIFY.userIds = list.filter((x): x is string => typeof x === 'string')
}

/** sys_config 读键 → PATCH_CARD_LIMIT.days: 仅收 ≥0 整数, 缺键/脏值保守回落 7 */
function applyPatchCardDays(raw: unknown): void {
  const s = String(raw ?? '').trim()
  const n = Number(s)
  PATCH_CARD_LIMIT.days = s !== '' && Number.isInteger(n) && n >= 0 ? n : 7
}

/** sys_config 读键 → PATCH_CARD_LIMIT.currentMonthOnly: 仅显式 'false' 才关, 缺键/脏值保守回落 true */
function applyPatchCardCurrentMonth(raw: unknown): void {
  PATCH_CARD_LIMIT.currentMonthOnly = String(raw ?? '').trim() !== 'false'
}

/** 供 system.ts 全量 bootstrap 阶段回灌打卡基础三键 */
export function applyCheckinBootstrapConfig(rows: Record<string, unknown>): void {
  applyCheckinPhoto(rows['checkin.photo_required'])
  applyCheckinLiveness(rows['checkin.liveness_required'])
  applyCheckinLocationProvider(rows['checkin.location_provider'])
}

/** 打卡参数 (拍照/活体开关 + 定位方式 + 可疑卡通知接收人 + 补卡时限/当月限制) 聚焦换水 */
const checkinParamsSeq = reqSeq()

export async function loadCheckinParams(): Promise<void> {
  if (!SYSTEM_API_ON) return
  const my = checkinParamsSeq.next()
  const shell = unwrap(await apiGet<Envelope<{ rows?: Record<string, unknown> | null }>>('/config'), '读取系统参数')
  if (shell.rows && checkinParamsSeq.isLatest(my)) {
    applyCheckinPhoto(shell.rows['checkin.photo_required'])
    applyCheckinLiveness(shell.rows['checkin.liveness_required'])
    applyCheckinLocationProvider(shell.rows['checkin.location_provider'])
    applyCheckinSuspiciousNotify(shell.rows['checkin.suspicious_notify_users'])
    applyPatchCardDays(shell.rows['attendance.patch_card_days'])
    applyPatchCardCurrentMonth(shell.rows['attendance.patch_card_current_month_only'])
  }
}

/** 维护打卡需拍照开关: 落 sys_config checkin.photo_required, 免重启 */
export async function saveCheckinPhoto(required: boolean): Promise<void> {
  if (!SYSTEM_API_ON) {
    CHECKIN_PHOTO.required = required
    return
  }
  const env = await apiPost<Envelope<boolean>>('/system/checkinPhotoSave', { required })
  unwrapVoid(env, '保存打卡需拍照开关')
  CHECKIN_PHOTO.required = env.data ?? required
}

/** 维护打卡需活体开关: 落 sys_config checkin.liveness_required, 免重启 */
export async function saveCheckinLiveness(required: boolean): Promise<void> {
  if (!SYSTEM_API_ON) {
    CHECKIN_LIVENESS.required = required
    return
  }
  const env = await apiPost<Envelope<boolean>>('/system/checkinLivenessSave', { required })
  unwrapVoid(env, '保存打卡需活体开关')
  CHECKIN_LIVENESS.required = env.data ?? required
}

/** 维护打卡定位方式: 落 sys_config checkin.location_provider, 免重启 */
export async function saveCheckinLocationProvider(provider: CheckinLocationProvider): Promise<void> {
  if (!SYSTEM_API_ON) {
    CHECKIN_LOCATION_PROVIDER.provider = provider
    return
  }
  const env = await apiPost<Envelope<string>>('/system/checkinLocationProviderSave', { provider })
  const saved = unwrap(env, '保存打卡定位方式')
  CHECKIN_LOCATION_PROVIDER.provider = saved === 'system' ? 'system' : 'amap'
}

/** 维护可疑打卡通知接收人: 落 sys_config checkin.suspicious_notify_users, 免重启 */
export async function saveCheckinSuspiciousNotify(userIds: string[]): Promise<void> {
  if (!SYSTEM_API_ON) {
    CHECKIN_SUSPICIOUS_NOTIFY.userIds = [...userIds]
    return
  }
  const env = await apiPost<Envelope<string[]>>('/system/checkinSuspiciousNotifySave', { userIds })
  unwrapVoid(env, '保存可疑打卡通知接收人')
  CHECKIN_SUSPICIOUS_NOTIFY.userIds = env.data ?? [...userIds]
}

/** 维护补卡时限天数: 落 sys_config attendance.patch_card_days, 免重启 */
export async function savePatchCardDays(days: number): Promise<void> {
  if (!SYSTEM_API_ON) {
    PATCH_CARD_LIMIT.days = days
    return
  }
  const env = await apiPost<Envelope<number>>('/system/patchCardDaysSave', { days })
  unwrapVoid(env, '保存补卡时限天数')
  PATCH_CARD_LIMIT.days = env.data ?? days
}

/** 维护补卡仅限当月开关: 落 sys_config attendance.patch_card_current_month_only, 免重启 */
export async function savePatchCardCurrentMonth(required: boolean): Promise<void> {
  if (!SYSTEM_API_ON) {
    PATCH_CARD_LIMIT.currentMonthOnly = required
    return
  }
  const env = await apiPost<Envelope<boolean>>('/system/patchCardCurrentMonthSave', { required })
  unwrapVoid(env, '保存补卡仅限当月开关')
  PATCH_CARD_LIMIT.currentMonthOnly = env.data ?? required
}
