// 项目域·纯派生块 (刀D3 自 data/projects.ts 拆出, 纯搬移零行为变化)
// 覆盖: 计价行有效完成量派生 (itemDoneDerived, 照 biz/pricing 区间口径) + 门户对账行 (PortalRecon) +
//   三组多人派生 (projPms/projBizOwners/projAssistants/isProjPm/pmText/projShownMembers) +
//   客户名短名派生与项目名查重 (CITY/GENERIC/custAliases/projNameWarn/projNameIssue)。
// 纯函数叶: 不吃 PROJECTS 台账 (supplierTagProjects/derivedCapTags/nextProjId/projectChanges 留 hub)。
import { itemApNow } from '@/biz/pricing'
import { DICT_ROWS } from '@/data/system'
import { nameList } from '@/utils/format'
import type { Project, ProjParty } from './projects'

export function itemDoneDerived(p: Pick<Project, 'daily'>, party: ProjParty): number[] {
  const m = new Map<string, number>()
  for (const d of p.daily ?? []) {
    if (d.sup !== party.sup) continue
    for (const q of d.items) {
      const k = `${q.type}|${q.unit}`
      m.set(k, (m.get(k) ?? 0) + (+q.qty || 0))
    }
  }
  const used = new Set<string>()
  return party.items.map((i) => {
    const k = `${i.type}|${i.unit}`
    if (used.has(k)) return 0
    used.add(k)
    return (i.baseDone ?? 0) + (m.get(k) ?? 0)
  })
}
/** 门户月度对账行 (F140, SRC biz/portal reconRows): 已确认日报 × 执行单价(itemApNow 当前生效价),
 *  只认日报里的量 —— 对账单上出现一条我方还没认的量, 双方会各自以为对方认了;
 *  qty=该月同类型+单位日报合计, 一档没有价 amount=null(不是 0, 用 0 填会被读成「这一档不要钱」); qty=0 不出行。
 *  拆迁分出同类型+单位多环节行时, 日报量只记第一行（与 itemDoneDerived 同口径），不因环节行翻倍 */
export interface PortalReconRow {
  key: string
  type: string
  unit: string
  stage: string
  qty: number
  ap: number | null
  amount: number | null
}
export function portalReconRows(p: Pick<Project, 'daily'>, party: ProjParty, month: string): PortalReconRow[] {
  const mine = (p.daily ?? []).filter((d) => d.sup === party.sup && d.date.slice(0, 7) === month)
  const used = new Set<string>()
  return party.items
    .map((i, idx) => {
      const dim = `${i.type}|${i.unit}`
      const qty = used.has(dim)
        ? 0
        : mine.reduce((s, d) => s + d.items.filter((q) => `${q.type}|${q.unit}` === dim).reduce((x, q) => x + (+q.qty || 0), 0), 0)
      used.add(dim)
      const key = i.comboId ? i.comboId : `${dim}|${i.stage}|${idx}`
      const ap = itemApNow(i)
      return { key, type: i.type, unit: i.unit, stage: i.stage, qty, ap, amount: ap == null ? null : qty * ap }
    })
    .filter((r) => r.qty > 0)
}
/** 对账合计: 有一行算不出金额时合计也不给 —— 一个少算了一档的总数比没有总数更糟 (SRC reconTotal) */
export function portalReconTotal(rows: PortalReconRow[]): number | null {
  return rows.length && rows.every((r) => r.amount != null) ? rows.reduce((s, r) => s + (r.amount ?? 0), 0) : null
}


/* ═══════════ 三组多人 (0924-01 项目负责人/商务负责人 · 0925-01 第 2 条项目助理) ═══════════
 *
 * 落库是数组 (pms / bizOwners / assistants), 同时把第一位写回单值 pm / bizOwner ——
 * 结算发起人、看板分组、服务端数据范围这些老读者都认单值 (SRC web/src/biz/project.js:207-219)。
 * **判"是不是负责人"一律走下面的函数读数组**, 不要直接读 p.pm。
 * 存量行只有单值: nameList ( customers.ts 单源 ) 兜成一人数组, 读者不用分两种写法。
 */
/** 项目负责人 (显示名数组) */
export const projPms = (p?: Project | null): string[] => (p ? nameList(p.pms, p.pm) : [])
/** 项目商务负责人 (显示名数组) */
export const projBizOwners = (p?: Project | null): string[] => (p ? nameList(p.bizOwners, p.bizOwner) : [])
/** 项目助理 (显示名数组); 后端按它放行数据范围, 前端不做角色闸 (本轮裁决) */
export const projAssistants = (p?: Project | null): string[] => (p ? nameList(p.assistants) : [])
/** 这个人是不是项目负责人之一 */
export const isProjPm = (p: Project | undefined | null, me: string): boolean => !!me && projPms(p).includes(me)
/** 负责人拼成一句给人看: 「赵一凡、孙晓」 */
export const pmText = (p?: Project | null): string => projPms(p).join('、')
/** 成员页签列出的人 = 负责人 ∪ 成员 (SRC ProjectDetail.vue:282)。
 *  0924 起新建不再把负责人写进 members (负责人另存 pms), 只列 members 的话负责人自己不在名单上 */
export const projShownMembers = (p?: Project | null): string[] => (p ? [...new Set([...projPms(p), ...(p.members ?? [])])] : [])

/** 客户显示名 (留痕要比对"客户"这个可读值): B3 断奶吃行字段, 缺格回落 id (mock 轨新建行无行字段) */

const CITY = /^(北京|上海|广州|深圳|杭州|成都|西安|南京|武汉|重庆|天津|苏州|无锡|合肥|长沙|郑州|青岛|马鞍山|镇江|毕节)/
const GENERIC = /(科技|信息|技术|网络|数据|互联|服务|集团|股份|有限公司|公司|（.*?）|\(.*?\))/g
function custAliases(name: string, short: string): string[] {
  const out = new Set<string>()
  for (const n of [name, short]) {
    if (!n) continue
    out.add(n)
    const core = String(n).replace(CITY, '').replace(GENERIC, '').trim()
    if (core.length >= 2) out.add(core)
  }
  return [...out].filter((x) => x.length >= 2)
}
/** 撞名判定单源 (BR-PRO-9): 2026-10-29 升级为阻断——新建撞名即拦 (ProjNewModal), 编辑改名才拦
 *  (ProjEditDrawer, 名字一字未改放行); server PRJ-0036 为判算法真值, 本函数与 app 逐字照抄。
 *  客户名单由调用方传入 (B3 断奶: 写侧表单组件在 arch-guard 白名单内自持主档, 数据层不 import customers) */
export function projNameWarn(name: string, custs: { name: string; short: string; code: string }[]): string {
  const n = String(name || '')
  if (!n) return ''
  const hit = custs
    .filter((c) => custAliases(c.name, c.short).some((a) => n.includes(a)))
    .map((c) => ({ label: c.short || c.name, code: c.code }))
  if (!hit.length) return ''
  return `项目名里出现了客户信息「${hit.map((c) => c.label).join('、')}」。`
    + `项目名应改用客户代号（如 ${hit[0]?.code || 'K1'}-语音标注一期）。`
}

/** 提交阻断判据 (PRJ-0036 同闸): 命中且项目名相对打开时快照有改动才拦——名字一字未改的存量编辑
 *  放行 (存量脏项目改别字段不卡死, server update 同口径); 新建快照传空串即全量复查 */
export function projNameIssue(
  name: string,
  origName: string,
  custs: { name: string; short: string; code: string }[],
): string {
  const warn = projNameWarn(name, custs)
  return warn && name.trim() !== origName.trim() ? warn : ''
}

/** 供应商参与的项目及其标签 (能力标签「派生」口径的唯一事实源) */

export const CUSTOMER_DANGLING = new Set(['PMU4WIUUS', 'project-20260806-1'])

/** 未配价警示文案 (E3 单源): 详情页警示条 + 三入口 (添加供应商/填报日报/发起结算) 拦截 toast 同吃一句;
 *  判据同后端 requireSelfRows (PRJ-0033): pricing = 自身行, 空 = 未配置计价 */
export const NO_PRICING_NOTICE = '项目尚未配置计价，添加供应商、填报日报、发起结算暂不可用'

// —— 表单选项 (原站新建项目弹窗实测) ——
/** 计价单位 = 字典 unit (2026-10-21 迁字典轨, 同 PROJ_DATA_TYPES 模式; 硬编码 5 值曾漏「手」) */
export const PROJ_UNITS = DICT_ROWS.find((d) => d.code === 'unit')?.values ?? []
// 验收环节选项已迁字典轨 acceptStage (CT4), 消费方 findDictRow('acceptStage') 现读
/** 数据类型 = 字典 dataType。T3 显式保持: 这里持 reactive 行内 values 数组引用 (data 层内部消费,
 *  不算「外部摸字段」) —— applyDict overwrite 原地换水, 捕获引用靠它活着; 改 dictLabels 产新数组会断活性 */
export const PROJ_DATA_TYPES = DICT_ROWS.find((d) => d.code === 'dataType')?.values ?? []

// ════════════════════════════════════════════════════════════════════════════
// 后端双轨接线 (D-proj) —— 契约 docs/api-contracts/projects.md §2/§3
// 三条硬约束: ① 读路径零 await (视图仍直接遍历 PROJECTS); ② 开关关闭时行为与纯 mock 完全一致
// (写函数本地 mutate + 留痕文案与原视图逐字一致); ③ 零共享文件: 预取在模块 import 时自发,
// 不改 main.ts / 路由守卫 / vite.config
// ════════════════════════════════════════════════════════════════════════════

