// 供应商口径 (F107, 借 SRC/web/src/biz/supplier.js 的分层): 材料有效期与能力标签两件事被
// 列表页、详情页同时用到, 各写一遍就会出现「同一档在列表红名、点进详情显示正常」。
// 数据由调用方传进来, 本文件不 import reactive 数组 (biz 分层约定, daily.ts / OPT-13 同款)。
import { todayText } from '@/utils/format'
import { CHANGE_STATES, SUPPLIER_STATES } from '@/biz/state-texts.gen'
import type { Supplier } from '@/data/suppliers'

/** 提醒提前量: 原站四行统一 30 天 (SRC biz/supplier.js:19-22 MAT_FALLBACK) */
export const MAT_LEAD_DAYS = 30

/** 供应商档案状态 (待供应商完善=邀约后未自助填报; 启用/停用=档案开关) / 变更单状态 (供应商发起 →
 *  商务确认; 驳回即终态) —— 词面收编 C2 生成链 (state-texts.gen.ts), re-export 保原名, 比较一律引键 (Q25 二期) */

export type SupMatKey = 'credit' | 'license' | 'legalId'
/** none = 没有这一项到期日 (未维护 / 本来就不需要), 不是过期 */
type SupMatState = 'none' | 'expired' | 'soon' | 'ok'

export interface SupMatRow {
  k: SupMatKey
  /** 中文行名, 列表 tooltip 与详情「材料有效期」页签同一份 */
  label: string
  exp: string
  /** 距到期还剩几天; null = 未维护 */
  left: number | null
  state: SupMatState
}

/** 到期日 − 今天, 按整日取整; 空串 = null (未维护) */
export function matDaysLeft(exp: string, today = todayText()): number | null {
  if (!exp) return null
  return Math.round(
    (new Date(`${exp}T00:00:00`).getTime() - new Date(`${today}T00:00:00`).getTime()) / 86400000,
  )
}

/**
 * 三行材料的到期状态 (SRC biz/supplier.js materialStatus 的本仓口径; 合同行 2026-11-07 撤 ——
 * 合同台账无后端表, 假台账判「合同已过期」会把没签合同的在合作档全锁在门外; 后端停登录闸
 * OaExpiryUtils 传 contractExpiry=null 同口径, 真材料=信用报告/营业执照/法人证件)。
 *
 * 个人类型没有营业执照, 这一项是 none 而不是 expired ——
 * 把「本来就不需要」判成「过期了」, 会把一批个人供应商全部锁在门外。
 * 证件行按团队类型取列 (2026-10-30 并轨, 后端 OaExpiryUtils 同判): 企业=法人证件有效期
 * (legalIdExp, V185 起), 个人=本人证件有效期 (idExp)。
 */
export function materialRows(s: Supplier, today = todayText()): SupMatRow[] {
  const defs: Array<{ k: SupMatKey; label: string; exp: string }> = [
    { k: 'credit', label: '信用报告', exp: s.creditExp },
    { k: 'license', label: '营业执照', exp: s.type === '个人' ? '' : s.licenseExp },
    { k: 'legalId', label: '法人证件', exp: s.type === '个人' ? s.idExp : s.legalIdExp },
  ]
  return defs.map((d) => {
    const left = matDaysLeft(d.exp, today)
    const state: SupMatState =
      left == null ? 'none' : left < 0 ? 'expired' : left <= MAT_LEAD_DAYS ? 'soon' : 'ok'
    return { k: d.k, label: d.label, exp: d.exp, left, state }
  })
}

/** 列表左标用: 'expired' / 'soon' / null (SRC matLevel) */
export function matLevel(rows: SupMatRow[]): 'expired' | 'soon' | null {
  if (rows.some((r) => r.state === 'expired')) return 'expired'
  if (rows.some((r) => r.state === 'soon')) return 'soon'
  return null
}

/** 材料行的状态徽标 (详情「材料有效期」页签一列; 列表控件统一刀3批2 自视图下沉, A3 取色单源 data/biz):
 *  未维护=info / 已过期=down / 提前量内=warn / 正常=up —— 档位判据与 materialRows 同一把钟 */
export function matBadge(left: number | null): { cls: string, text: string } {
  if (left == null) return { cls: 'badge info', text: '未维护' }
  if (left < 0) return { cls: 'badge down', text: '已过期' }
  if (left <= MAT_LEAD_DAYS) return { cls: 'badge warn', text: '临近到期' }
  return { cls: 'badge up', text: '正常' }
}

/** 临近到期行 (详情「临近到期」横幅同源) */
export const soonMats = (rows: SupMatRow[]): SupMatRow[] => rows.filter((r) => r.state === 'soon')

/** 悬停文案: 只列临近/过期, 「{材料} {日期} 已过期」「… 还有 N 天」以「；」相连 (SRC matText) */
export function matText(rows: SupMatRow[]): string {
  return rows
    .filter((r) => r.state === 'expired' || r.state === 'soon')
    .map((r) => `${r.label} ${r.exp}${r.state === 'expired' ? ' 已过期' : ` 还有 ${r.left} 天`}`)
    .join('；')
}

/** 能力标签 = 参与项目派生 ∪ 主档申请通过 (SRC biz/supplier.js:120-121 supTags), 去重保序 */
export function capTags(derived: string[], applied: string[]): string[] {
  return [...new Set([...derived, ...applied])]
}

/** 筛选池 = 全供应商最终能力标签的全集, 中文序 (SRC biz/supplier.js:124-126 allSupTags) */
export function capTagPool(rows: Array<string[]>): string[] {
  return [...new Set(rows.flat())].sort((a, b) => a.localeCompare(b, 'zh'))
}

/** 使用手册地址 = 邀请链接同源的 /guide.html (门户产物根; 测试/正式环境各自成链, 不另配地址) */
export const guideUrlOf = (inviteUrl: string): string => inviteUrl.replace(/\/invite\/[^/]*$/, '/guide.html')

/** 发给供应商的整段邀约消息 (邀约完成/重发两弹窗共用; 链接+账号+自设密码提示+使用手册一条转发) */
export const inviteMessage = (name: string, account: string, url: string): string =>
  [
    '【嘉创科技供应商门户入驻邀请】',
    `供应商：${name}`,
    `登录账号：${account}`,
    `入驻链接：${url}`,
    '请用浏览器打开上方入驻链接，核对登录账号后自行设置登录密码（至少 6 位），随后请一次填完并提交贵司资料；我方商务确认后即可正常登录使用。',
    `使用手册（第一次使用建议先看）：${guideUrlOf(url)}`,
    '链接 7 天内有效、仅可使用一次；如已失效请联系我方商务重新发送。',
    '如有疑问，请联系您的商务对接人。',
  ].join('\n')

/** 供应商主档状态徽标 (详情页头部标题旁一档; 刀3批2 自视图下沉, A3 单源): 启用=up / 停用=down / 待完善=warn */
export function supStatusBadge(s: Pick<Supplier, 'status'>): string {
  if (s.status === SUPPLIER_STATES.active) return 'badge up'
  if (s.status === SUPPLIER_STATES.disabled) return 'badge down'
  return 'badge warn'
}

/** 变更申请状态徽标 (详情「信息变更」列表与抽屉两处共用; 刀3批2 自视图下沉): 待确认=warn / 已驳回=down / 已生效=up */
export function changeReqBadge(state: string): string {
  if (state === CHANGE_STATES.pending) return 'badge warn'
  if (state === CHANGE_STATES.rejected) return 'badge down'
  return 'badge up'
}
