// 消息中心数据层 — 双轨 (D-msg, 契约 docs/api-contracts/message.md §1/§3)
// API 轨 (C7 退役后缺省实 API; 'mock' 显式全 mock): B8b 起 ensureMsgsBoot 走 GET /api/messages
// 读端点换水 (bootstrap 轨退役, 聚合侧留至 B9 删), 失败留空数组可重试; 行形状照原站 oa-index.js notify() 构造器。
// mock 轨: 空表换水后播「去处理」演示种子 (OPT-04) —— 种子逐条对齐各动作生产者当下该发的消息,
// 挂真实单据号与真实路由 link; API 轨不播 (后端无域 seed, 真相仍是空表)。
import { computed, reactive } from 'vue'
import { get, post } from '@/api/http'
import { makeBoot, unwrap, unwrapVoid, type Envelope } from '@/data/helpers'
import { MSG_AUDIENCE, MSG_KINDS } from '@/biz/messages'
import { domainOn } from '@/utils/apiDomains'
import { CUSTOMERS } from './customers'
import { RECEIVABLES } from './receivables'
import { arIsOverdue } from '@/biz/receivables'
import { REIMBURSEMENTS } from './reimbursements'
import { PAY_KINDS, SETTLE_APPLIES, payTodoRows, supName } from './settles'
import { flowStats } from './banks'
import { intFmt, nowStr, sessionName } from '@/utils/format'
import { REIM_STATES } from '@/biz/state-texts.gen';
import { APPLY_STATES } from '@/biz/state-texts.gen';

export interface Msg {
  /** mock 轨本地行为 number (Date.now 随机), API 轨后端 Long 序列化为 string — 两者都不做运算仅作 key */
  id: number | string
  type: string
  title: string
  body: string
  link: string
  to: string[]
  at: string
  createdAt: string
  read: boolean
}

/** 登录人视角的消息全量 (后端按 receiver 过滤; mock 轨为本地发布行) */
export const MSGS = reactive<Msg[]>([])

// —— 后端双轨接线: 开关/换水/预取, settles↔costledger 同款 (promise 去重 + 失败可重试) ——

export const MSG_API_ON = domainOn('msg')

// envelope 形状收 @/data/helpers 单源 (OPT-19); 「每域自己判 code」的调用形状不变

async function hydrateMsgs(): Promise<void> {
  // B8b 纯端点换水: rows=null 保持现值 (= 收件人视角整键不发, 不会发生), [] 合法真空态照常清空
  const shell = unwrap(await get<Envelope<{ rows?: Msg[] | null }>>('/messages'), '读取消息')
  if (shell.rows) {
    MSGS.splice(0, MSGS.length, ...shell.rows)
    hydrated = true
  }
}

/** API 轨是否已成功换水过一次 —— 播种子前的闸: 真 API 下永远以服务端为准, 不本地造行 */
let hydrated = false

/** 触发一次换水 (已开启域开关才有意义); 模块 import 自发一次, 视图 onMounted 兜一次 */
export const { boot: ensureMsgsBoot, reset: resetMsgsBoot } = makeBoot(MSG_API_ON, hydrateMsgs, 'msg')

void ensureMsgsBoot()

/**
 * 实时事件收到 message 后整表换水 (realtime.ts 钓进来的唯一入口): 作废 boot 备忘再重拉。
 * 幂等可重入、失败留旧数据 (makeBoot 失败槽复位, 下一次事件/露面自愈)。
 */
export async function refreshMsgs(): Promise<void> {
  resetMsgsBoot()
  await ensureMsgsBoot()
}

/**
 * 未读数 — 改 computed 后由 MSGS 变更驱动 (换水/本地写动作/实时重拉都自动跟随),
 * 任何读取点 (铃铛/菜单红点/消息中心/门户) 零改动地跟着换水。
 */
export const unreadCount = computed(() => MSGS.filter((m) => !m.read).length)

/** 本地新行 (原站 notify() 构造器: id=时间戳随机、at=刚刚、read=false) */
function localRow(title: string, body: string): Msg {
  return {
    id: Date.now() + Math.floor(Math.random() * 1e3),
    type: 'notice_broadcast',
    title,
    body,
    link: '',
    to: [sessionName()],
    at: '刚刚',
    createdAt: nowStr(),
    read: false,
  }
}

/**
 * 发布公告 — 三条校验照 SRC biz/messages.js checkNotice, 唯标题文案留本仓服务端 MSG-0001 同字
 * (API 轨同一条错误由后端返回, 前端换了文案就成两套)。
 * mock 轨: 本地 unshift 一行。API 轨: await 后端全员广播成功后重拉 GET /api/messages 换水收敛
 * (响应只回 {inserted}, 首行即后端真实 id, 供「去处理/标已读」原样回传); 重拉失败不回滚发布。
 * 受众与外部渠道两字段照 SRC 表单形态收着并参与校验, 但都不落库: sys_message 无受众/渠道列,
 * 后端 publish 恒对全部启用账号广播 → 缺口登契约 §5-C 与 S 线, 前端不假装已经按受众投递。
 */
export async function publishNotice(title: string, body: string, audience = '全员'): Promise<void> {
  if (!title.trim()) throw new Error('公告标题为必填')
  if (!body.trim()) throw new Error('内容必填 —— 一条没有正文的公告，收到的人不知道要做什么')
  if (!MSG_AUDIENCE[audience]) throw new Error('受众不对')
  if (MSG_API_ON) {
    const env = await post<Envelope<{ inserted?: number, updated?: number }>>('/msg/publish', { title, body })
    unwrapVoid(env, '发布公告')
    // 发布已成功, 重拉失败下次换水自愈 (不插假 id 行: 假 id 发 /msg/read 会打 MSG-0002)
    await hydrateMsgs().catch(() => undefined)
    return
  }
  MSGS.unshift(localRow(title, body))
}

/** 全部已读 — mock 轨本地置态; API 轨 await 后本地逐行置态 (幂等, {updated}) */
export async function markAllRead(): Promise<void> {
  if (MSG_API_ON) {
    const env = await post<Envelope<{ inserted?: number, updated?: number }>>('/msg/read-all', {})
    unwrapVoid(env, '全部已读')
  }
  for (const m of MSGS) m.read = true
}

/**
 * 单条标已读 —「去处理」跳转前调用 (处理过的单据不该还顶在未读里)。
 * L08 起 API 轨走 POST /msg/read (契约 §2 单条端点已补, {updated} 幂等, 他人/不存在
 * 回 MSG-0002「消息不存在」); mock 轨本地置态。已读行直接短路 (幂等端点少打一枪)。
 */
export async function markRead(id: Msg['id']): Promise<void> {
  const m = MSGS.find((x) => x.id === id)
  if (!m || m.read) return
  if (MSG_API_ON) {
    const env = await post<Envelope<{ updated?: number }>>('/msg/read', { id })
    unwrapVoid(env, '标已读')
  }
  m.read = true
}

// ============================== mock 轨「去处理」演示种子 (OPT-04) ==============================

/** 'YYYY-MM-DD HH:mm:ss' → 中文相对时间 (与后端 §5-B2 口径一致) */
function relAt(createdAt: string, now = Date.now()): string {
  const mins = Math.max(0, Math.floor((now - Date.parse(createdAt.replace(' ', 'T'))) / 60000))
  if (mins < 1) return '刚刚'
  if (mins < 60) return `${mins} 分钟前`
  if (mins < 24 * 60) return `${Math.floor(mins / 60)} 小时前`
  const days = Math.floor(mins / (24 * 60))
  return days > 30 ? createdAt.slice(0, 10) : `${days} 天前`
}

/** 种子行的时间锚: 距今 N 小时前的整点分秒 */
function agoStr(hours: number): string {
  return nowStr(new Date(Date.now() - hours * 3600 * 1000))
}

/**
 * 逐条对齐「各动作生产者当下该发的消息」(借鉴 SRC/biz/notify.js: link 由生产者随动作写死):
 * 报销提交→财务待办、结算申请→供应商确认、付款待办→AP 打款、AR 超期→催收 (银行待分流为 0 时不出)。
 * 单据号全部从各域 mock 现算 —— 与演示档案一致, 域数据变动则该行自动不出现。
 * link 用裸路径 (照 SRC), 由视图 '/' + link 解析; 'hr' 那条是真死链 —— 域已随人事裁剪切出,
 * 专门用来验证 hasRoute() 兜底不出死链。
 */
function seedRows(): Msg[] {
  const me = [sessionName()]
  const out: Msg[] = []
  const push = (type: string, title: string, body: string, link: string, hours: number, read = false): void => {
    const createdAt = agoStr(hours)
    out.push({
      id: 1_700_000_000_000 + out.length,
      type, title, body, link,
      to: me,
      at: relAt(createdAt),
      createdAt,
      read,
    })
  }

  const reim = REIMBURSEMENTS.find((r) => r.state === REIM_STATES.fin)
  if (reim) {
    push('待办', '报销待财务审批', `${reim.person || '—'} 提交报销 ${reim.id}，金额 ${reim.amount} 元`, `reim?doc=${reim.id}`, 2)
  }

  const supConfirm = SETTLE_APPLIES.filter((a) => a.state === APPLY_STATES.sup)
  const a = supConfirm[0]
  if (a) {
    push('结算', `${supConfirm.length} 条结算申请待供应商确认`,
      `${a.id}（${supName(a.sup)} · ${a.month}）等 ${supConfirm.length} 条在供应商侧待确认，超时未确认可去结算页催促`, 'settle', 5)
  }

  // 付款待办 (SRC paidNotices 同款两类: 结算付款/报销付款), 有则各出一条
  for (const kind of [PAY_KINDS.settle, PAY_KINDS.reim] as const) {
    const rows = payTodoRows().filter((r) => r.kind === kind && r.canMark)
    const r = rows[0]
    if (!r) continue
    const more = rows.length > 1 ? ` 等 ${rows.length} 笔` : ''
    push('结算', `${kind === PAY_KINDS.settle ? '结算单' : '报销单'}待付款`,
      `${r.id}${more}（${r.payee} · ${r.summary}）金额 ${r.amount} 元，到付款管理标记支付成功后自动落项目支出`, 'ap', kind === PAY_KINDS.settle ? 8 : 12)
  }

  const overdue = RECEIVABLES.filter((r) => arIsOverdue(r))
  const r0 = overdue[0]
  if (r0) {
    const total = overdue.reduce((s, r) => s + r.amount, 0)
    push('催收', `${overdue.length} 笔应收已超期`,
      `超期合计 ${intFmt(total)} 元，其中一笔 ${r0.id}（${CUSTOMERS.find((c) => c.id === r0.customer)?.short || r0.customer}，回款日 ${r0.due}），到收款管理登记催收`, 'ar', 26)
  }

  const unsorted = flowStats().unsortedCount
  if (unsorted) {
    push('待办', `${unsorted} 笔银行流水待分流`, '既无分类也无核销对象的流水要人工定档，去银行流水页处理未归类池', 'bank', 30)
  }

  push(MSG_KINDS.announce, '考勤月报已归档（迁移前老消息）', '这条消息带的 /hr 路径已随人事域剪切，用来验证死链兜底', 'hr', 120, true)
  return out
}

/**
 * 「去处理」演示种子播报: 仅 mock 轨、且当前无行时播一次 (API 轨换过水后不重播)。
 * 契约 message.md §1「本仓 seed 不种演示档」针对的是后端 bootstrap 域 seed (无 msg.sql),
 * 本地演示种子不喂后端、不改 API 轨真相, 属该条范围外。
 */
export function seedMsgsIfEmpty(): void {
  if (MSG_API_ON && !hydrated) return
  if (MSGS.length) return
  MSGS.push(...seedRows())
}
