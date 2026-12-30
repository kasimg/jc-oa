// 固定资产 — /assets 页单源 (2026-09-23 原站侦察: docs/dom/assets.md; 种子照抄
// docs/api-samples/assets-bootstrap.json 两键, 脏数据照抄不修正: cat 混存编码与中文名、
// 编号三格式并存; _v 键按 E 线裁决不带入; 折旧四键已随 AS2 下线)。
// AS6 字段集改造 (oa-src 2792ce9): 是否租赁 lease + 到期时间分 leaseTo/useTo 两键 (界面一个日期框,
// 标签跟来源变); 保修至 warrantyTo 停止读写 (不借壳, 存量不清洗); 领用人/使用区域 (原使用部门) datalist 放开手打;
// 库存预警配置 assetWarn 第三键; 导入只建不覆盖 (编号人工化: 编号列必读判重, 判重 SN 优先跳行)。
// 双轨接线 (上线线 L21, 后端契约 docs/api-contracts/asset.md):
//   读 = B8a 起四键各走 GET /api/<键> 读端点 (assetItems/assetLogs/assetWarn/assetRepairs, bootstrap 轨退役)
//   makeBoot 单飞预取 + 整组 splice 原地覆写 (状态/持有人/统计全从这两数组现算, 引用不能换);
//   写 = POST /api/asset/save|remove|import|warn|repairClose (手工流转 flow 端点 2026-10-20 随弹窗退役,
//   流转登记一律走申请单钩子; 审核 audit 已随 AS5 下线), 返回「写后整键」原地重注
//   (L05 exptree 先例), 业务失败折服务端原句抛出、由页面落行内/弹窗文案; 编号人工手输
//   (2026-10-20 编号人工化: 建档必填判重, 服务端不再发号)。L23 起真轨数组初始空 (seedRows), 换水失败
//   挂 BOOT_ERRORS 显式警示 (DataLoadBanner), 不回落种子。mock 轨 ('mock' 显式) 零网络、种子照旧。
// 核心语义照抄: 一物一码 · 持有人和状态由流转记录算出来不手改 (日志只增不改); 折旧直线法现算已随 AS2 整体下线。
// 刀D2 拆分 (2026-11-09): 台账与接线件 (assetStore) 词表与名称解析 (assetVocab) 留痕推演与派生表
//   (assetDerived) 维修记录 (assetRepair) 批量导入解析与文件端点 (assetCsv) 各住子模块 ——
//   本文件保留行形状 + 状态词面 facade + 库存预警 + 读端点换水 boot + 写动作 + 导出/落库段 + 文尾汇总转发
//   (引用方 import 不变)。
import { reactive } from 'vue'
import { get, fetchBlob } from '@/api/http'
import { seedRows, makeBoot, unwrap, type Envelope } from '@/data/helpers'
import { nowStr, sessionName, todayText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'
import { csvRow, downloadBlob, downloadCsv } from '@/utils/csv'
import { ASSET_API_ON, ASSET_ITEMS, ASSET_LOGS, applyAssetDeptScope, applyAssetItems, applyAssetLogs, applyBoth, postKey, toAssetItem, type AssetItemDto, type AssetLogDto } from './assetStore'
import { assetConsumable, assetDue, assetLease, assetPublic, catNameOf, orgNameOf } from './assetVocab'
import { holderOf, logsOf, statusOf, normalizeHolder } from './assetDerived'
import { ASSET_REPAIRS, REPAIR_STATES, applyAssetRepairs, type AssetRepairDto } from './assetRepair'
import { LEDGER_CSV_ALL_COLS, type AssetImportParsed } from './assetCsv'

export interface AssetItem {
  id: string
  name: string
  org: string // 使用部门 (界面词 2026-11-02 由「公司」改名): V306 起为 hros_department.id 文本 (字典 assetOrg 退役), '' = 旧档无归属
  cat: string // 类别编码或中文名 (原站混存)
  sn: string
  model: string
  dept: string // 使用区域 (界面词 2026-11-02 由「使用部门」改名, 键/逻辑不动): 自由文本, '' = 不限
  project: string // 使用项目 id, '' = 公共设备
  projectName: string // 使用项目显示名 (B8a Q-C: 服务端解析进行, '' = 悬空/公共设备)
  place: string // 存放地
  buyOn: string // 购入日期 YYYY-MM-DD
  price: number // 价格 (不含税; AS2 折旧下线后台账唯一金额)
  lease: boolean // 是否租赁: true=租赁, false=购买 (存量老档一律按购买理解, 不回填)
  consumable: boolean // 是否易耗品: true=易耗品, false=固定资产 (AB4; 存量按否不回填; 交叉维度不进总数)
  isPublic: boolean // 是否公共: true=公用设施 (空调/会议室电视等, V330 纯性质标记, 与权限无关; 存量按否不回填)
  leaseTo: string // 租赁到期时间 (lease=true 时界面那个日期框落的键), '' = 未填
  useTo: string // 使用到期时间 (lease=false 时界面那个日期框落的键), '' = 未填
  note: string
  at: string // 建档时间
  by: string // 建档人
}

export type FlowKind = '领用' | '归还' | '调拨' | '送修' | '修复' | '报废' | '丢失' | '盘点'

export interface AssetLog {
  id: string
  assetId: string
  kind: FlowKind
  who: string // 领用人/接收人, '' = 无关人动作
  at: string // 日期 YYYY-MM-DD
  note: string
  by: string // 登记人
  dueOn?: string // 预计归还日期, 仅领用/调拨行可能带 (AB3); 缺键/'' = 长期配发或无关人动作
}

/** 资产状态键控单源 + 徽标色 (Q24 词表批二): 词面收编 C2 生成链 (state-texts.gen.ts), re-export 保原名,
 *  比较引键 (ASSET_STATES.inUse 式), 徽标色单源 ASSET_BADGE。
 *  ASSET_HOLDERS = 持有人哨兵两值 (2026-11-02 公共持有人刀, 前后端同源 asset.holder 族):
 *  inStock「在库」= 空持有人的显示/导入值; public「公共」= 公共设备 (空调等) 哨兵 —— 存储与流转和人名
 */

// ============================== 库存预警配置 (AS6, oa-src 2792ce9 ③) ==============================
// 新表 asset_warn_cfg (V44), 一行一个资产类别 ↔ 最低值。口径两条: 行键用类别编码 (字典标识,
// 名称随时能改, 按名称存等于改名就丢配置); 空 = 不预警 (不是 0)。本轮只存配置、不做任何展示。

export interface AssetWarnRow {
  assetCat: string // 资产类别 = 字典行 id (sys_dict_data.id 存文本, S3 V62 刷轨; W2 前端提交 dict_code), 不是中文名
  minQty: number | null // 最低值 (件); null = 不预警
}

export const ASSET_WARN = reactive<AssetWarnRow[]>(seedRows('asset', []))

/** 后端配置行按 unknown 收 (缺键出空串/null, 不把 undefined 写进数组) */
function toAssetWarnRow(r: Record<string, unknown>): AssetWarnRow {
  return { assetCat: text(r['assetCat']), minQty: r['minQty'] == null ? null : num(r['minQty']) }
}

/** 预警配置整组覆写 (OPT-18 口径同两键: 非数组保留现值, [] 是合法真空态) */
export function applyAssetWarn(raw: unknown): void {
  const rows = listOf<Record<string, unknown>>(raw)
  if (!rows) return
  ASSET_WARN.splice(0, ASSET_WARN.length, ...rows.map(toAssetWarnRow))
}

/** 保存预警配置: 整组提交 (一类一行, 未设值 null), 服务端按提交集同步 (提交集外删行);
 *  mock 轨本地原地重注。返回同 applyBoth 风格: API 轨吃回包 {assetWarn} 重注 */
export async function saveAssetWarn(rows: AssetWarnRow[]): Promise<void> {
  if (!ASSET_API_ON) {
    ASSET_WARN.splice(0, ASSET_WARN.length, ...rows.map((r) => ({ ...r })))
    return
  }
  const d = recordOf(await postKey('/asset/warn', { rows }, '保存库存预警设置'))
  applyAssetWarn(d['assetWarn'])
}

async function hydrateAsset(): Promise<void> {
  // B8a 纯端点换水: 四键各走 GET /api/<键> 读端点 (rows=null 保持现值, [] 合法真空态照常清空),
  // bootstrap 轨退役 (聚合侧留至 B9 删); asset 域退出 bootstrap 读取
  const items = unwrap(await get<Envelope<{ rows?: AssetItemDto[] | null }>>('/assetItems'), '读取资产台账')
  if (items.rows) applyAssetItems(items.rows)
  const logs = unwrap(await get<Envelope<{ rows?: AssetLogDto[] | null }>>('/assetLogs'), '读取流转日志')
  if (logs.rows) applyAssetLogs(logs.rows)
  const warn = unwrap(await get<Envelope<{ rows?: Record<string, unknown>[] | null }>>('/assetWarn'), '读取库存预警')
  if (warn.rows) applyAssetWarn(warn.rows)
  const repairs = unwrap(await get<Envelope<{ rows?: AssetRepairDto[] | null }>>('/assetRepairs'), '读取维修记录')
  if (repairs.rows) applyAssetRepairs(repairs.rows)
  // 可见部门集 (2026-12-17 建档/筛选候选过滤): 读失败走 unwrap 抛错 (同其余读键, 进 BOOT_ERRORS 可重试)
  const scope = unwrap(await get<Envelope<{ deptIds?: string[] | null }>>('/asset/dept-scope'), '读取部门可见范围')
  applyAssetDeptScope(scope.deptIds)
}

/** bootstrap 预取 (单飞, makeBoot 样板): 失败清槽可重试 + 挂域级错误(BOOT_ERRORS) + 降级日志 (L23) */
export const { boot: ensureAssetBoot, reset: resetAssetBoot } = makeBoot(ASSET_API_ON, hydrateAsset, 'asset')

/** 露面真重拉 (进页即拉治理刀 2026-11-11, K1 同 refreshSettles): 作废 boot 备忘再换水, 失败静默走 BOOT_ERRORS */
export async function refreshAssets(): Promise<void> {
  resetAssetBoot()
  await ensureAssetBoot()
}

// ============================== 我的资产 (员工中心刀2, 2026-11-15) ==============================
// GET /api/asset/self: 行裁在服务端 (holder 由日志现算 = 会话人姓名), 行形状同 AssetItemView ——
// 复用 AssetItem 类型与 toAssetItem 归一。只服务员工中心「我的资产」面板一个消费方, 故不建
// makeBoot 单飞 (面板 onMounted 直拉; 单一消费方没有会话级去重需求)。

export const SELF_ASSETS = reactive<AssetItem[]>([])

const selfSeq = reqSeq()

/** 我的资产整组覆写 (reqSeq 竞态守卫: 连点刷新/切签重拉只认最后一次)。
 *  mock 轨零网络: 无会话人身份可裁, 留空列表 (真轨才有行裁语义) */
export async function loadSelfAssets(): Promise<void> {
  if (!ASSET_API_ON) return
  const my = selfSeq.next()
  const shell = unwrap(await get<Envelope<{ rows?: AssetItemDto[] | null }>>('/asset/self'), '读取我的资产')
  if (!selfSeq.isLatest(my)) return
  const rows = Array.isArray(shell.rows) ? shell.rows : []
  SELF_ASSETS.splice(0, SELF_ASSETS.length, ...rows.map(toAssetItem))
}

// 模块作用域自挂第一枪 (main.ts / router 属禁改清单); 页面另有 onMounted await 同一 Promise。
if (ASSET_API_ON) void ensureAssetBoot()

// ════════════════ 写动作 (双轨: API 轨打 POST /api/asset/*, 开关关走本地 mutate) ════════════════

export interface AssetForm {
  code: string // 编号 (人工化 2026-10-20: 新建必填手输 ≤32 判重; 编辑不回传 —— 后端本就忽略, 建档后锁定)
  org: string
  name: string
  cat: string
  model: string
  sn: string
  buyOn: string
  price: number
  lease: boolean
  consumable: boolean
  isPublic: boolean
  leaseTo: string
  useTo: string
  place: string
  dept: string
  project: string
  note: string
}

export async function createAsset(f: AssetForm): Promise<AssetItem> {
  if (!ASSET_API_ON) {
    const a: AssetItem = {
      id: f.code,
      name: f.name, org: f.org, cat: f.cat, sn: f.sn, model: f.model, dept: f.dept, project: f.project,
      projectName: '', // mock 轨无项目主档解析, 空串与「公共设备」空挂同形 (真轨行名走服务端)
      place: f.place, buyOn: f.buyOn, price: f.price, lease: f.lease, consumable: f.consumable, isPublic: f.isPublic,
      leaseTo: f.leaseTo, useTo: f.useTo,
      note: f.note, at: nowStr(), by: sessionName(),
    }
    ASSET_ITEMS.push(a)
    return a
  }
  // 编号人工化 (2026-10-20): 表单手输编号原样上送, 服务端判重; 成功后按编号找回新行 (一物一码)
  applyBoth(await postKey('/asset/save', { ...f }, '保存资产'))
  const fresh = ASSET_ITEMS.find((x) => x.id === f.code)
  if (!fresh) throw new Error('保存成功但未取回新资产行 —— 请刷新页面后再试')
  return fresh
}

export async function updateAsset(id: string, patch: Partial<AssetItem>): Promise<void> {
  if (!ASSET_API_ON) {
    const row = ASSET_ITEMS.find((x) => x.id === id)
    if (row) Object.assign(row, patch, { id })
    return
  }
  // 编辑按编号定位 live 行、全字段覆写但 code/建档事实不动 (契约 §2 save)
  applyBoth(await postKey('/asset/save', { ...patch, id }, '保存资产'))
}

export async function removeAsset(id: string): Promise<void> {
  if (!ASSET_API_ON) {
    const i = ASSET_ITEMS.findIndex((x) => x.id === id)
    if (i >= 0) ASSET_ITEMS.splice(i, 1)
    // 流转日志只增不改, 删除台账不级联 (SRC Assets.vue:263-264); 有日志的档
    // 页面上已被 assetCanDelete 拦下, 日志不会变成孤儿
    return
  }
  // 服务端拦截 (有流转 AST-0011; 审核腿已随 AS5 下线) 折原句抛出; 软删后整键重注
  applyBoth(await postKey('/asset/remove', { id }, '删除资产'))
}

// 手工登记流转 addFlow 已随 2026-10-20 流转收口整体退役: 流转登记一律走申请单
// (V52 四单 + V70 归还单) 审批通过后由服务端钩子落账, 前端不再有流转写链。

/** 受限登记修复 (2026-10-20): 维修闭环唯一手工入口, 权限独立闸 asset.repairClose (暂仅 admin)。
 *  服务端同事务落 kind=5 修复流转 + 在修维修记录置已完成; 返回「写后整键」重注两数组,
 *  维修记录第四键不在回包里 —— 顺带重读 /assetRepairs (repairsNewestFirst 消费同组数据)。
 *  mock 轨本地同语义落账; 被拦 (非维修中 AST-0026 / 越权 403) 折服务端原句抛出 */
export async function repairCloseAsset(assetCode: string, note = ''): Promise<void> {
  if (!ASSET_API_ON) {
    ASSET_LOGS.push({ id: `AL${Date.now().toString(36).toUpperCase()}`, assetId: assetCode, kind: '修复', who: sessionName(), at: todayText(), note, by: sessionName() })
    for (const r of ASSET_REPAIRS) {
      if (r.assetCode === assetCode && r.state === REPAIR_STATES.repairing) {
        r.state = REPAIR_STATES.done
        r.doneOn = todayText()
      }
    }
    return
  }
  applyBoth(await postKey('/asset/repairClose', { assetCode, note }, '登记修复'))
  const repairs = unwrap(await get<Envelope<{ rows?: AssetRepairDto[] | null }>>('/assetRepairs'), '读取维修记录')
  if (repairs.rows) applyAssetRepairs(repairs.rows)
}

// —— 手动分配 (2026-10-22 手工流转「分配」方向正规化复活): 台账行受限直写, 权限独立闸 asset.issue。
// 与申请单领用钩子同判据 (服务端 ISSUE.allowedFrom「闲置」闸 + 在借拦截 AST-0031/0032), 落 kind=领用
// 流转 (dueOn 恒空 = 长期配发, 带了日期会被 loanOf 现算成租借在外); 收回走既有归还申请单 ——

const MSG_ISSUE_WHO_EMPTY = '使用人不能为空'
const msgIssueWhoTooLong = (who: string): string => `使用人「${who}」超过 100 个字符`

export interface AssetIssueInput { assetCode: string; who: string; issueOn: string; note: string }

/** 手动分配: 使用人必填/列宽 100 (asset_log.who, 与导入「当前持有人」同列同拦; 经 normalizeHolder 归一,
 *  「公共」哨兵与人名同路); 真轨落「写后整键」重注两数组 (无第四键牵连), mock 轨原地落一条领用日志 */
export async function issueAsset(input: AssetIssueInput): Promise<void> {
  const draft = { ...input, who: normalizeHolder(input.who), note: input.note.trim() }
  if (!draft.who) throw new Error(MSG_ISSUE_WHO_EMPTY)
  if (draft.who.length > 100) throw new Error(msgIssueWhoTooLong(draft.who))
  if (!ASSET_API_ON) {
    ASSET_LOGS.push({ id: `AL${Date.now().toString(36).toUpperCase()}`, assetId: draft.assetCode, kind: '领用', who: draft.who, at: draft.issueOn || todayText(), note: draft.note, by: sessionName() })
    return
  }
  applyBoth(await postKey('/asset/issue', draft, '分配资产'))
}

// ============================== 导出台账 / 落库段 (解析住 assetCsv) ==============================

/** 起提日期现算 (后端 AssetMapping.firstUseOf 同判据): 持有人为空 → 空串; 否则最早一条建立持有关系的
 *  「领用/调拨」日志日 (调拨单独建持有也导得出日期 —— 回导自洽, 不出现「有持有人无起提日期」的死行)
 *  (mock 轨 ASSET_LOGS 按登记序 push, find 即首条) */
function firstUseOf(a: AssetItem): string {
  if (!holderOf(a)) return ''
  return logsOf(a).find((l) => l.kind === '领用' || l.kind === '调拨')?.at ?? ''
}

export function exportLedgerCsv(): string {
  // 状态只导出不导入 —— 它由流转记录算, 表里填了也会被忽略 (持有人/起提日期 2026-10-21 起可导, 回导自洽)
  const lines = [csvRow(LEDGER_CSV_ALL_COLS)]
  for (const a of ASSET_ITEMS) {
    lines.push(csvRow([
      a.id, orgNameOf(a), a.name, catNameOf(a.cat), a.model, a.sn, a.buyOn, a.price, assetLease(a), assetConsumable(a), assetPublic(a), assetDue(a),
      a.place, a.dept, a.projectName, a.note, holderOf(a), firstUseOf(a), statusOf(a),
    ]))
  }
  return lines.join('\n')
}

/** 落库 (AS6 只建不覆盖): 坏行跳过, 其余照常; 编号人工化后每行用表里自带的编号落库。
 *  API 轨整单发后端 /asset/import (csv=原始文本, 口径服务端同判据), 落库与计数以后端为准;
 *  预览仍走本地同源解析 —— 两轨同判据互为校验 (L19 leaf 先例)。 */
export async function applyImport(p: AssetImportParsed, csv = ''): Promise<{ created: number; skipped: number }> {
  if (!ASSET_API_ON) {
    const bad = new Set(p.issues.map((i) => i.lineNo))
    let created = 0
    for (const r of p.rows) {
      if (bad.has(r.lineNo)) continue
      const f = r.patch
      await createAsset({
        code: r.id,
        org: f.org ?? '', name: f.name ?? '', cat: f.cat ?? '', model: f.model ?? '', sn: f.sn ?? '',
        buyOn: f.buyOn ?? '', price: f.price ?? 0, lease: f.lease ?? false, consumable: f.consumable ?? false, isPublic: f.isPublic ?? false,
        leaseTo: f.leaseTo ?? '',
        useTo: f.useTo ?? '', place: f.place ?? '', dept: f.dept ?? '', project: f.project ?? '', note: f.note ?? '',
      })
      // 持有人非空 ⇒ 同事务补记一条「领用」(真轨 AssetWriteService.apply 同判): who=表内原文本,
      // at=起提日期 —— 状态/持有人由现算口径自动成立
      if (r.holder) {
        ASSET_LOGS.push({ id: `AL${Date.now().toString(36).toUpperCase()}${r.lineNo}`, assetId: r.id, kind: '领用',
          who: r.holder, at: r.firstOn, note: '批量导入补记（线下首次领用）', by: sessionName() })
      }
      created++
    }
    return { created, skipped: bad.size }
  }
  const raw = await postKey('/asset/import', { csv }, '批量导入')
  applyBoth(raw)
  const d = recordOf(raw)
  return { created: num(d['created']), skipped: num(d['skipped']) }
}

/** 导出台账 (真轨 xlsx 二进制直出 / mock 轨本地 CSV 回落) */
export async function exportLedger(): Promise<void> {
  if (!ASSET_API_ON) {
    downloadCsv('固定资产台账.csv', exportLedgerCsv())
    return
  }
  downloadBlob('固定资产台账.xlsx', await fetchBlob('/asset/ledger-export?template=false', { method: 'POST' }))
}

/** 下载模板 (真轨 xlsx 带四列下拉 / mock 轨只给 CSV 列头) —— 与导出台账同一副 17 列列头 */
export async function downloadAssetTemplate(): Promise<void> {
  if (!ASSET_API_ON) {
    downloadCsv('资产导入模板.csv', csvRow(LEDGER_CSV_ALL_COLS))
    return
  }
  downloadBlob('资产导入模板.xlsx', await fetchBlob('/asset/ledger-export?template=true', { method: 'POST' }))
}

// ──── 行归一化 (照仓内惯例本地一份; 预警配置与落库段消费) ────

function text(v: unknown): string {
  return v === null || v === undefined ? '' : String(v)
}
function num(v: unknown): number {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? v as T[] : null
}
function recordOf(v: unknown): Record<string, unknown> {
  return v && typeof v === 'object' && !Array.isArray(v) ? v as Record<string, unknown> : {}
}

// ──── 子模块转发 (刀D2 拆分: 同域子模块转发是常驻域入口形态, arch-guard EXEMPT 已带理由登记;
//      与生成链 facade 清欠对象〔跨域借道〕不同类, 转手导出专刀不在其射程) ────

export { ASSET_API_ON, ASSET_ITEMS, ASSET_LOGS, applyAssetItems, applyAssetLogs } from './assetStore'
export {
  assetDictRows, deptRows, ASSET_LEASES, assetLease, assetDueKey, ASSET_CONSUMABLES, assetConsumable,
  ASSET_PUBLICS, assetPublic,
  assetDueLabel, assetDue, assetOptionLabel, assetNameByCode, catNameOf, orgNameOf, assetName,
} from './assetVocab'
export type { AssetLease } from './assetVocab'
export {
  ASSET_RETIRED, ASSET_BADGE, assetLoan, statusOf, holderOf, loanOf, personHoldOf, heldSince,
  assetRepairAllowed, assetReturnAllowed,
  DUE_STATES, daysToDue, dueState, loanDueState, LOAN_STATES, assetCanDelete, ledgerStats,
  ASSET_LEFT_EMPLOYEES, holderFlagOf, normalizeHolder, groupByHolder,
} from './assetDerived'
export type { AssetStatus, AssetLoan, AssetDerived, DueState, AssetStats, HolderGroup } from './assetDerived'
export {
  FLOW_CODE_ASSET_REPAIR, FLOW_CODE_ASSET_ISSUE, FLOW_CODE_ASSET_LOAN, FLOW_CODE_ASSET_SCRAP,
  FLOW_CODE_ASSET_RETURN, REPAIR_STATES, ASSET_REPAIRS, repairsNewestFirst,
  applyAssetRepairs,
} from './assetRepair'
export type { AssetRepairRow } from './assetRepair'
export {
  LEDGER_CSV_COLS, LEDGER_CSV_ALL_COLS, importDate, parseImportCsv, importPreview, importDiffText,
  previewVm, assetImportPreview, assetImportFile,
} from './assetCsv'
export type {
  AssetImportRow, AssetImportIssue, AssetImportParsed, AssetImportPreview,
  ImportIssueRow, ImportChangedRow, ImportPreviewVM,
} from './assetCsv'
