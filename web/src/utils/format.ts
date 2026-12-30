// 通用格式化纯函数收敛于此 (R2 重构): 各页/各数据文件的重复定义改为 import 本文件。
// 原则: 只放格式化/取值这类小函数; 依赖业务 mock 档案的取名类函数 (如 supName) 仍留在 src/data/ 单源文件。
// 金额格式化委托 @/biz/money 十进制公共模块 (ADR 0005), 纯字符串运算不经过浮点。
import { moneyFormat, moneyFormatBlank, moneyFormatChart, moneyFormatMax } from '@/biz/money'
import type { DecLike } from '@/biz/decimal'

/** 金额: 千分位 + 固定两位小数, 如 1,234.50 (原各页 money 主流定义) */
/** 字符串金额 (后端 wire 形, 全局 Jackson BigDecimal→字符串两位小数) → 千分位展示 */
export function moneyText(v: string | null | undefined): string {
  return moneyFormat(v == null || String(v).trim() === '' ? 0 : v)
}

export function money(n: DecLike): string {
  return moneyFormat(n)
}

/** 金额: null / 0 → 空串, 其余同 money (SRC utils/format.js:11)。
 * 表格里 0 显示成空白是对的 —— 一屏 0.00 会淹掉有数的行; 图表标注别用它 (0 值条右边再空着像没渲染) */
export function money0(v: number | null | undefined): string {
  return moneyFormatBlank(v)
}

/** 金额: 千分位 + 最多两位小数, 不补零, 如 1,234.5 / 1,234 (原看板/图表类 money 定义) */
export function moneyMax(n: number): string {
  return moneyFormatMax(n)
}

/** 整数千分位, 如 1,234 (原 bank 页 intFmt / customers 等 money 定义) */
export function intFmt(n: number): string {
  return n.toLocaleString('en-US')
}

/** 数字码下拉桥接: OaSelect ❌ 清空回空串, 空串必须落 null —— `Number('') === 0` 会把「未选」
 *  冒充成合法码值 0 (字段变 0、下拉回显 "0"); 其余原样 Number ('0' → 0, 保住 0 的正确回显)。 */
export function numOrNull(v: string): number | null {
  return v === '' ? null : Number(v)
}

/** 图表/结论条金额: 四舍五入到元 + 千分位, 空值出 — (SRC utils/format.js moneyChart) */
export function moneyChart(n: number | null | undefined): string {
  return moneyFormatChart(n)
}

/** 'YYYY-MM-DD HH:mm:ss' 留痕时间戳 (本地时区, 原 projects.ts 定义) */
export function nowStr(d = new Date()): string {
  const p = (n: number): string => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

/** 今天 'YYYY-MM-DD' (按日粒度现算, 原 contracts.ts / banks.ts 各一份) */
export function todayText(): string {
  return nowStr().slice(0, 10)
}

/** 本月线上形 'YYYY-MM' (月选过滤单源) */
export function monthText(d = new Date()): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

/** 今天线上形 'YYYY-MM-DD' (同 todayText, 语义别名给日报提交默认值) */
export function todayDate(): string {
  return todayText()
}

/** 年份候选: 以 base 年为中心前 back 后 forward 的字符串数组 (年筛选统一口径; base 空 = 今天年;
 *  缺省近 13 年 + 今年 + 明年 = 15 年档, 留明年是假期/余额预建场景) */
export function yearCandidates(base: string, back = 13, forward = 1): string[] {
  const y = Number(base) || new Date().getFullYear()
  return Array.from({ length: back + forward + 1 }, (_, i) => String(y - back + i))
}

/** 毫秒时间戳 → 本地 'YYYY-MM-DD HH:mm:ss'; 空值出 — (留痕列表单源, 组件内不再散建) */
export function timeText(ms: number | null | undefined): string {
  return ms == null ? '—' : nowStr(new Date(ms))
}

/** 两个 YYYY-MM-DD 相差的天数 (b - a), 任一为空记 0 (原 biz/contracts.ts 定义, OPT-19 收口; 数据层 banks/receivables 的内联毫秒换算同此式) */
export function daysBetween(a: string, b: string): number {
  if (!a || !b) return 0
  return Math.round((new Date(b).getTime() - new Date(a).getTime()) / 86400000)
}

/** 当前登录会话账号快照 (localStorage 直读单源; 无/坏值返回 null) */
export function sessionAccount(): {
  user?: string; name?: string; role?: string; base?: string; menus?: string[]
} | null {
  try {
    const raw = typeof localStorage === 'undefined' ? null : localStorage.getItem('oa-copy.session')
    if (!raw) return null
    const parsed = JSON.parse(raw) as unknown
    return parsed && typeof parsed === 'object' ? parsed as {
      user?: string; name?: string; role?: string; base?: string; menus?: string[]
    } : null
  } catch {
    return null
  }
}

/** 当前操作人: 读登录 session, 无则回退「管理员」(原 projects.ts 定义, 读 localStorage) */
export function sessionName(): string {
  // 防御: 测试环境拆除后 localStorage 全局可能不可达 (kv-grid 拆栈后定时链落地踩过)
  const raw = typeof localStorage === 'undefined' ? null : localStorage.getItem('oa-copy.session')
  try {
    return (JSON.parse(raw || '{}') as { name?: string }).name || '管理员'
  } catch {
    return '管理员'
  }
}

/**
 * 当前操作人的登录账号 (`sys_user.username`) —— 审批流节点上「谁批的」那一半 (U08 / 0924-2 第 4 条)。
 * 与 `sessionName()` 的区别只有一条: 说不出口就留空串, **不回退成「管理员」** ——
 * 显示名错了还能猜是花名, 账号错了就是往别人头上记一次审批。空串由展示层显「—」。
 * 只喂本地 mock 轨的留痕; API 轨的账号由后端从会话反查 (`created_by`), 前端不上报 (见 `src/biz/settle.ts` `SettleActionCtx.acct`)。
 */
export function sessionUser(): string {
  return (JSON.parse(localStorage.getItem('oa-copy.session') || '{}') as { user?: string }).user || ''
}

/**
 * 「姓名（账号）」的唯一拼法 —— U08 在结算节点条上定稿，U09 起所有审批链共用同一份口径
 * (甲方 0924-2 第 4 条要的是「实际审批人（审批账号）而不仅仅是角色」)。
 * 三个分支各钉一件事:
 * ① 有账号 → `姓名（账号）`，括号只在账号已知时上 —— 防重名是它的全部职责;
 * ② 说不出账号（历史行 / 旧单 reviewer_id NULL / 后端那一格没记到）→ 纯姓名 (2026-10-19 翻案:
 *    旧稿 `姓名（—）` 的全角破折号被甲方读成「系统管理员(一)」像个人名，占位退役，
 *    对齐 ApprovalFlow fmt 先例; 不回填不猜);
 * ③ 只有账号没有姓名 → 显账号，不替这个人编一个名字出来。
 */
export function approverText(who: string, acct: string): string {
  if (!who) return acct
  return acct ? `${who}（${acct}）` : who
}

/** 字节数自适应文本 (B/KB): 附件大小展示单源 (ar/reim 两处同型收编) */
export function sizeText(b: number): string {
  return b < 1024 ? `${b} B` : `${Math.max(1, Math.round(b / 1024))} KB`
}

/**
 * 附件大小 KB 口径自适应文本 (B/KB/MB): 入参是后端统一 KB 值 (契约 §1, 读侧已 ÷1024),
 * 显示前 ×1024 还原字节走 SRC AttachBox fmtSize 同款三分段 —— <1KB 显「N B」整数,
 * <1MB 显「N KB」整数, 其余显「N.N MB」一位小数; 空值出空串。
 * 原 supplier 页与 SupplierChangeDrawer 两份同型本地实现收编
 * (F159: 64157 KB 曾被按字节口径印成「62.7 KB」; 字节口径别喂它, 那是 sizeText 的事)。
 */
export function fileSizeOfKb(kb?: number): string {
  if (kb == null) return ''
  const b = kb * 1024
  if (b < 1024) return `${b} B`
  if (b < 1048576) return `${(b / 1024).toFixed(0)} KB`
  return `${(b / 1048576).toFixed(1)} MB`
}

/** office 文档判定 (KB7 预览边界): 浏览器原生渲染不了的就走下载直链; kbfiles/员工详情附件同型收编 */
export function isOfficeFile(name: string): boolean {
  return /\.(doc|docx|xls|xlsx|ppt|pptx)$/i.test(name)
}

/**
 * 「数组优先, 空则回落单值」的名单读取 (0924-01, 照 SRC biz/project.js:214-219)。
 * 为什么要有这一层: pms/bizOwners 这些新键落库是数组, 但结算发起人/看板分组/服务端数据范围
 * 这些老读者认的是单值 pm/bizOwner, 存量行只有单值 —— 兜成一个元素的数组, 读者就不必分两种写法。
 * (2026-10 自 data/customers 上提 utils: biz/people 的 custBizOwners 也要吃它, utils 是共同下潜方向)
 */
export function nameList(arr?: string[] | string | null, one?: string | null): string[] {
  const raw: (string | null | undefined)[] = Array.isArray(arr) ? arr : String(arr ?? '').split(',')
  const list = [...new Set(raw.map((x) => String(x ?? '').trim()).filter(Boolean))]
  if (list.length) return list
  const v = String(one ?? '').trim()
  return v ? [v] : []
}

/**
 * 客户显示名: 简称优先, 简称为空回落「本账号可见的名称格」(R5 翻案 2026-11-07, 总板 280)。
 * 后端简称已保真下发 (空就是空, 装配期回退全称退役), 回退收在这一处显示函数:
 * 掩码档喂进来的 name 是服务端换好的代号 (项目负责人看到代号), 全称档看到全称 ——
 * 调用方把行上「该账号可见的名称格」喂进来即可, 本函数不做任何权限判定。
 * 保存侧补默认 (不填就用名称) 语义同式, data/customers 的 custShortDefault 委托这里。
 */
export function custShortText(short: string | null | undefined, name: string | null | undefined): string {
  return String(short ?? '').trim() || String(name ?? '').trim()
}

/** 「yyyy-MM-dd HH:mm[:ss]」(后端线上形) 与 datetime-local 的「T」形两边都认, 秒可缺 */
const DATE_TIME_RE = /^(\d{4}-\d{2}-\d{2})[ T](\d{2}:\d{2})(:\d{2})?$/

/**
 * 后端线上形「yyyy-MM-dd HH:mm[:ss]」→ 展示用分钟精度「yyyy-MM-dd HH:mm」(秒对任务/留痕列表无信息量);
 * 空值折「—」, 认不出的串原样回 (不当值改写)。展示单源, 组件内不再自行 slice。
 */
export function shortTimeText(v: string | null | undefined): string {
  const s = String(v ?? '').trim()
  if (!s) return '—'
  const m = DATE_TIME_RE.exec(s)
  return m ? `${m[1]} ${m[2]}` : s
}


/**
 * 后端线上形「yyyy-MM-dd HH:mm[:ss]」→ `datetime-local` 控件值「yyyy-MM-ddTHH:mm[:ss]」。
 * 认不出的串 (空 / 「未设置」「—」这类兜底文案) 一律回空串 —— 控件显空, 文案不当值回填。OaDateTimeField 单源用。
 */
export function dateTimeLocalOf(text: string): string {
  const m = DATE_TIME_RE.exec(text.trim())
  return m ? `${m[1]}T${m[2]}${m[3] || ''}` : ''
}

/**
 * `datetime-local` 控件值「yyyy-MM-ddTHH:mm[:ss]」→ 后端要的「yyyy-MM-dd HH:mm:ss」(秒缺省补 00);
 * 空 / 认不出回空串 (控件清空 = 字段清空)。与 dateTimeLocalOf 互为逆, 调用方永远不见「T」形。
 */
export function dateTimeTextOf(local: string): string {
  const m = DATE_TIME_RE.exec(local.trim())
  return m ? `${m[1]} ${m[2]}${m[3] || ':00'}` : ''
}
