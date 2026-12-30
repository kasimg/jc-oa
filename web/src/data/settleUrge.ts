// 结算域·催促记录与催办站内信 (刀D2 自 data/settles.ts 拆出, 纯搬移零行为变化)
// 覆盖: 催促记录行聚合 (urgeRows, 按 PM 聚未完成申请 + 牵连等待供应商) + 预填文案 + 站内信预览/实发
//   (服务端按库内 settle_urge 模板组装, expect 逐字对账) + 渠道词 (恒站内消息, 企微/邮件 2026-11-07 拍板不做)。
// 台账 URGE_LOGS 与双轨接线件 (SETTLE_API_ON/unwrap/bodyOf) 住 settleStore (单向消费), 留痕行形状 UrgeLog 同。
import { post } from '@/api/http'
import type { Envelope } from '@/data/helpers'
import { SETTLE_RETURNED } from '@/biz/settle';
import { APPLY_STATES } from '@/biz/state-texts.gen';
import { nowStr, sessionName } from '@/utils/format'
import { SETTLE_API_ON, URGE_LOGS, bodyOf, unwrap } from './settleStore'
import type { UrgeLog } from './settleStore'
import type { SettleApply } from './settles'

/** 催促渠道: 恒为站内消息 (企业微信/邮件 2026-11-07 拍板不做, 弹窗渠道下拉已摘; 后端收到别的渠道值即拒) */
export const URGE_CHANNEL_INAPP = '站内消息'

/** 催促记录行: 选定月份按 PM 聚合未完成申请 */
export interface UrgeRow {
  pm: string
  undone: SettleApply[]
  total: number
  heldSups: string[] // 牵连等待的供应商**显示名** (B6 Q-C 吃申请行内 supplierName, 断奶主档拼): 同组里别人的申请已结算、这位 PM 的还没结完 → 那批的结算单在等他
}
export function urgeRows(applies: SettleApply[], month: string): UrgeRow[] {
  const map = new Map<string, UrgeRow>()
  for (const a of applies) {
    // ADR-0022: 草稿仅保存人可见, 催促看板与未完成口径不计草稿
    if (a.month !== month || a.state === APPLY_STATES.draft) continue
    let r = map.get(a.pm)
    if (!r) {
      r = { pm: a.pm, undone: [], total: 0, heldSups: [] }
      map.set(a.pm, r)
    }
    r.total += 1
    if (a.state !== APPLY_STATES.done && a.state !== SETTLE_RETURNED) {
      r.undone.push(a)
      // 牵连等待(SRC urgeRows.blocked 口径, 齐套许可删掉后由申请现算): 同一个「供应商 × 结算周期月」里
      // **别人**的申请已经结完、只有你这张还没结 —— 那批的结算单就在等你, 催的就是这一格。
      const held = applies.some((x) => x.sup === a.sup && x.month === month && x.pm !== a.pm && x.state === APPLY_STATES.done)
      const supText = a.supplierName || a.sup
      if (held && !r.heldSups.includes(supText)) r.heldSups.push(supText)
    }
  }
  return [...map.values()].filter((r) => r.undone.length > 0).sort((x, y) => x.pm.localeCompare(y.pm, 'zh'))
}
/** 催促说明的预填 (SRC openUrge): 有被牵连的供应商就说清楚在等谁，没有就一句「请尽快完成本月结算申请」 */
export function urgeNoteSeed(r: UrgeRow): string {
  return r.heldSups.length
    ? `${r.heldSups.join('、')} 的结算单生成正在等待你的申请完成`
    : '请尽快完成本月结算申请'
}
/** 催办站内信 (服务端按库内 settle_urge 模板 + 现算变量组装; 前端只展示, 不拼正文) */
export interface UrgeMessage {
  /** 这份组装用的说明 (已去首尾空白): 弹窗凭它判断预览是否还对得上输入框里那句 */
  note: string
  title: string
  body: string
}
interface UrgeResult { title: string, body: string, log: UrgeLog | null }

/**
 * 催办预览: 服务端用与实发同一组装函数出标题正文 (POST /settle/urge-pm preview=true, 不发不留痕);
 * 当月没东西可催 / 被催人无可用账号在这一步就报错。mock 轨没有服务端可组装 → null (演示轨本就不发消息)。
 */
export async function urgePreview(r: UrgeRow, month: string, rawNote: string): Promise<UrgeMessage | null> {
  if (!SETTLE_API_ON) return null
  const note = rawNote.trim()
  const env = await post<Envelope<UrgeResult>>('/settle/urge-pm', { pm: r.pm, month, channels: [URGE_CHANNEL_INAPP], note, preview: true })
  const out = unwrap(env, '生成催办预览')
  return { note, title: out.title, body: out.body }
}

/**
 * 点「确定」: 服务端组装站内信发给被催的项目负责人 (路由另挂 App 推送) + 落留痕 (API 轨 data.log push 重注);
 * expect = 弹窗刚展示的预览, 带回去逐字对账 —— 组装结果变了 (数据/模板刚更新) 服务端拒发, 发出去的必是看过的。
 */
export async function urgePm(r: UrgeRow, month: string, rawNote: string, expect: UrgeMessage | null = null): Promise<void> {
  const channels = [URGE_CHANNEL_INAPP]
  const note = rawNote.trim()
  if (!SETTLE_API_ON) {
    URGE_LOGS.push({ pm: r.pm, month, by: sessionName(), at: nowStr(), channels, note })
    return
  }
  const env = await post<Envelope<UrgeResult>>('/settle/urge-pm',
    bodyOf({ pm: r.pm, month, channels, note, expectTitle: expect?.title, expectBody: expect?.body }))
  const log = unwrap(env, '催促').log
  if (log) URGE_LOGS.push(log)
}
