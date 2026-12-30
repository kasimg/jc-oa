// 站内消息的口径 (借鉴 SRC/web/src/biz/messages.js) —— 类型色、图标、排序、受众都收在这里,
// 消息中心与顶栏铃铛浮层共用同一份: 两处各写一遍排序, 是「浮层里的第一条不是列表里的第一条」这类问题的根源。
// 校验留在数据层 src/data/messages.ts —— 标题文案要与服务端 MSG-0001 同字, 两条轨才不分裂成两套口径。

/** 排序只用得到的两列 (Msg 定义在 data 层, 这里按结构声明, 免得 biz ↔ data 互相 import 成环) */
interface MsgSortRow {
  id: number | string
  createdAt?: string
}

/** 消息模板分类词单源 (Q24 词表批二): system 模板表/图标/徽标三处同判 */
export const MSG_KINDS = { settle: '结算', urge: '催促', dun: '催收', announce: '公告' } as const
export const MSG_BADGE: Record<string, string> = { [MSG_KINDS.announce]: 'teal', [MSG_KINDS.urge]: 'warn' }

/** 列表页筛选下拉选项 (A3: 视图不定义标签映射; 值域 = MSG_KINDS 键, 词面派生自同一常量) */
export const MSG_KIND_OPTIONS: { v: string, t: string }[] = Object.entries(MSG_KINDS).map(([v, t]) => ({ v, t }))

/** 已读筛选两态 ('' = 不筛由占位词面表达, E8 不做「全部」选项)。
 * 词面带计数 (共识: 状态/视角折进筛选栏后, 选项可带计数) —— 未读数原住消息中心卡头手写 badge,
 * 2026-11-18 刀1 起由筛选选项承载: 页面把当前未读数传进来, 本函数出词面。 */
export function msgReadOptions(unread: number, total: number): { v: string, t: string }[] {
  return [{ v: 'unread', t: `未读（${unread}）` }, { v: 'read', t: `已读（${total - unread}）` }]
}

/**
 * 后端独立 msg_type 键 → MSG_KINDS 键 (只收 biz 已经认识成某一类的键: MSG_TONE/MSG_BADGE 同集的
 * 公告族与结算催办)。其余后端键 (结算各节点 / 任务 / 基地点结等) 属开集, 前端不替它编词。
 */
const MSG_KIND_ALIAS: Record<string, keyof typeof MSG_KINDS> = {
  notice_broadcast: 'announce',
  settle_urge: 'urge',
  supplier_change_submit: 'announce',
  supplier_change_approved: 'announce',
  supplier_change_rejected: 'announce',
}

const KIND_KEYS = Object.keys(MSG_KINDS) as (keyof typeof MSG_KINDS)[]

/** 行 type → MSG_KINDS 键 ('' = 认不出): 键 / 中文词面 / 历史独立键三形态归一, 筛选与显示同一口径 */
export function msgKindKey(type?: string): string {
  const s = (type ?? '').trim()
  if (!s) return ''
  if (KIND_KEYS.some((k) => k === s)) return s
  const byValue = KIND_KEYS.find((k) => MSG_KINDS[k] === s)
  return byValue ?? MSG_KIND_ALIAS[s] ?? ''
}

/** 行「类型」显示词: 归得回四类出中文, 认不出的原样回 (不当值改写) */
export function msgKindText(type?: string): string {
  const k = msgKindKey(type)
  return k ? MSG_KINDS[k as keyof typeof MSG_KINDS] : ((type ?? '').trim() || '—')
}

/** 行内读态 badge 词色 (A3/A3b: 状态词与色档单源住 biz): 未读 = warn, 已读 = mute */
export const msgReadText = (read: boolean): string => (read ? '已读' : '未读')
export const msgReadTone = (read: boolean): 'mute' | 'warn' => (read ? 'mute' : 'warn')

/** 本仓 badge 配色令牌名 (SRC MSG_TONE 的取值集); mute 在本仓就是 .badge 本体, 无独立配色 */
type MsgTone = 'info' | 'warn' | 'down' | 'teal' | 'mute'

/**
 * 类型色 (SRC biz/messages.js:25-26 六类逐字): 催收是坏消息 (down)、结算与催促要人动手 (warn)、公告是通知 (teal)。
 * 全写成一种颜色的话, 一屏消息扫过去分不出哪条是坏消息 —— 而分不出来的时候, 人读的就是第一条, 不是最要紧的那条。
 */
export const MSG_TONE: Record<string, MsgTone> = {
  验收: 'info', 结算: 'warn', 催收: 'down', 打款: 'info', 催促: 'warn', 公告: 'teal',
  // 供应商变更三枚 (V190 收编, msg_type 从借用「公告」换独立 key): 沿用原「公告」视觉不退化
  supplier_change_submit: 'teal', supplier_change_approved: 'teal', supplier_change_rejected: 'teal',
  // 结算催办 (V226 起真发站内信): 与「催促」同色 —— 要人动手
  settle_urge: 'warn',
}

export const msgTone = (type?: string): MsgTone => (type && MSG_TONE[type]) || 'mute'

/** 图标只分两种: 发出去的结果类 (send), 其余都是等你处理的 (bell); supplier 变更三枚从原「公告」键平移过来 */
const MSG_SEND_ICONS: ReadonlySet<string> = new Set([
  MSG_KINDS.announce, 'supplier_change_submit', 'supplier_change_approved', 'supplier_change_rejected',
])

export const msgIcon = (type?: string): 'send' | 'bell' => (type && MSG_SEND_ICONS.has(type) ? 'send' : 'bell')

/** 受众 → 收件角色 (SRC AUDIENCE): 全员是 '*', 其余按角色基座投递。
 * 键是显示值且受众不落库 (publish 只校验恒全员广播), 跟 R1 预置角色新显示名 (商务专员/项目经理), 只改键不改 role_key。 */
export const MSG_AUDIENCE: Record<string, string> = {
  全员: '*', 商务专员: 'business', 项目经理: 'pm', 财务: 'finance', 供应商: 'supplier',
}

/** 按时间倒序; 同一时刻按 id 倒序 —— 同一秒发的两条也要有稳定的先后。
 * id 比较走数值而不是字典序: API 轨的 id 是后端 Long 序列化的字符串, "9" 与 "40" 按字典序会把 9 排在 40 前。 */
export function messagesSorted<T extends MsgSortRow>(list: readonly T[] | undefined): T[] {
  return (list ?? []).slice().sort((a, b) => {
    const t = String(b.createdAt ?? '').replaceAll('T', ' ').localeCompare(String(a.createdAt ?? '').replaceAll('T', ' '))
    if (t) return t
    const na = Number(a.id)
    const nb = Number(b.id)
    if (Number.isFinite(na) && Number.isFinite(nb)) return nb - na
    return String(b.id).localeCompare(String(a.id))
  })
}

/** 顶栏铃铛浮层的行数上限 (SRC components/BellPop.vue BELL_MAX) —— 浮层是「看一眼」不是「读完全表」 */
export const BELL_MAX = 8

/** 浮层行的最小形状: 主站 Msg 与门户 PortalMsg 都结构满足它, 一个组件吃两处的数据 */
export interface BellRow extends MsgSortRow {
  type: string
  title: string
  body: string
  link: string
  at: string
  read: boolean
}

/** 浮层取数 = 列表页排序 + 切前 8 条, 不另写一遍排序 (SRC BellPop:24) */
export function bellRows<T extends BellRow>(list: readonly T[] | undefined): T[] {
  return messagesSorted(list).slice(0, BELL_MAX)
}
