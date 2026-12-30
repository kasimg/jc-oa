// 资产域·台账与双轨接线 (刀D2 自 data/assets.ts 拆出, 纯搬移零行为变化)
// 覆盖: 域开关 + 两台账 (ASSET_ITEMS/ASSET_LOGS, splice 原地覆写不换引用) + Dto 行归一化
//   (脏数据照抄契约 §1) + 整组覆写 apply 入口 + 六条写链共用的一次 POST (postKey) 与
//   「写后整键」重注 (applyBoth)。读端点换水 boot 留 hub (还要灌 core 的预警与 repair 的维修记录)。
// 拆分缘由: 词表/派生/导入各子域与写动作都消费台账与接线件, 住 hub 即子模块回指环。
import { reactive, shallowRef } from 'vue'
import { post } from '@/api/http'
import { seedRows, unwrapVoid, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { ASSET_ITEMS_SEED, ASSET_LOGS_SEED } from './assets.seed'
import type { AssetItem, AssetLog, FlowKind } from './assets'

/** 域开关: 缺省(未设置)实 API / 'mock' 全 mock / 域清单只开清单内域 (apiDomains.ts) */
export const ASSET_API_ON = domainOn('asset')

/** 当前账号在资产域可见使用部门 id 集 (GET /api/asset/dept-scope, 2026-12-17 建档候选过滤):
 *  null = 不受限 (全部档/admin 或 mock 轨未拉) → 候选保全树; 数组 = 受限部门集 (空数组 = 全拒)。
 *  与读侧行裁/写侧覆盖闸同源 OrgDataScopeService.visibleDeptIdsOrNull (仅候选过滤, 服务端闸仍兜底)。 */
export const ASSET_DEPT_SCOPE = shallowRef<string[] | null>(null)

/** 接口回包 → 可见部门集 (null/缺键 = 不受限; 非数组兜回 null) */
export function applyAssetDeptScope(raw: unknown): void {
  ASSET_DEPT_SCOPE.value = Array.isArray(raw) ? raw.map(String) : null
}

export const ASSET_ITEMS = reactive<AssetItem[]>(seedRows('asset', ASSET_ITEMS_SEED))

export const ASSET_LOGS = reactive<AssetLog[]>(seedRows('asset', ASSET_LOGS_SEED))

/** 后端响应行按 unknown 收, 逐键取值再落形状 (缺键出空串/0, 不把 undefined 写进数组) */
export interface AssetItemDto {
  id?: unknown; name?: unknown; org?: unknown; cat?: unknown; sn?: unknown; model?: unknown
  dept?: unknown; project?: unknown; projectName?: unknown; place?: unknown; buyOn?: unknown; price?: unknown
  lease?: unknown; consumable?: unknown; isPublic?: unknown; leaseTo?: unknown; useTo?: unknown; note?: unknown
  at?: unknown; by?: unknown
}
export interface AssetLogDto {
  id?: unknown; assetId?: unknown; kind?: unknown; who?: unknown; at?: unknown; note?: unknown; by?: unknown
  dueOn?: unknown
}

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

const FLOW_KIND_LIST: FlowKind[] = ['领用', '归还', '调拨', '送修', '修复', '报废', '丢失', '盘点']

/** 后端台账行 → AssetItem: cat/编号混形态原样照抄不归一 (契约 §1「脏数据照抄」);
 *  折旧四键/审核三键已下线; warrantyTo 停止读写 (AS6); lease 原值 null→false (购买);
 *  consumable null→false (否, AB4 归一); projectName 为 B8a Q-C 行内显示名 (缺键出空串) */
export function toAssetItem(r: AssetItemDto): AssetItem {
  return {
    id: text(r.id), name: text(r.name), org: text(r.org), cat: text(r.cat), sn: text(r.sn),
    model: text(r.model), dept: text(r.dept), project: text(r.project), projectName: text(r.projectName),
    place: text(r.place),
    buyOn: text(r.buyOn), price: num(r.price), lease: r.lease === true, consumable: r.consumable === true,
    isPublic: r.isPublic === true,
    leaseTo: text(r.leaseTo), useTo: text(r.useTo),
    note: text(r.note), at: text(r.at), by: text(r.by),
  }
}

/** 后端流转行 → AssetLog: kind 服务端发中文, 认不出归「盘点」(唯一不改状态的核对动作, acct dir 同款归一口径);
 *  dueOn AB3 追加键 (缺键出 '' = 长期配发/无关人动作, 前端零感知兼容) */
function toAssetLog(r: AssetLogDto): AssetLog {
  const k = text(r.kind)
  return {
    id: text(r.id), assetId: text(r.assetId),
    kind: (FLOW_KIND_LIST as string[]).includes(k) ? k as FlowKind : '盘点',
    who: text(r.who), at: text(r.at), note: text(r.note), by: text(r.by),
    dueOn: text(r.dueOn),
  }
}

/** 台账整组覆写 (非数组 = 保持现值不清空, OPT-18 口径; [] 是合法真空态照常清空) */
export function applyAssetItems(raw: unknown): void {
  const rows = listOf<AssetItemDto>(raw)
  if (!rows) return
  ASSET_ITEMS.splice(0, ASSET_ITEMS.length, ...rows.map(toAssetItem))
}

/** D1 重排键 (F7 纠偏): 真轨日志 id = 「AL+主键」(AssetQueryService 出口, 实抓 AL1~AL14) ——
 *  剥非数字前缀取主键数值; 纯数字 id (mock 钉子) 直取; base36 种子 (ALMU45EQH2) 剥后仍含字母
 *  → NaN, 排序时任一端 NaN 判等保原序 (吃水数据恒同形状不混) */
function logSeqOf(id: string): number {
  return Number(id.replace(/^[^\d]+/, ''))
}

/** 流转整组覆写 (同上)。吃水按 id 升序重排 (D1, 2026-10-17): 后端 bootstrap 沿「业务单据倒序」
 *  全局裁决下发, 而状态机/在借现算按日志序消费 (lastStateLog .at(-1) / assetLoan / personHoldOf
 *  顺序扫) —— 倒序进槽多日志资产全算反。重排键 = id 自增序 (真实发生序, 见 logSeqOf), 不用
 *  created_at (业务 at 落零点有交叠陷阱, T5-AL10)。 */
export function applyAssetLogs(raw: unknown): void {
  const rows = listOf<AssetLogDto>(raw)
  if (!rows) return
  const ordered = rows.map(toAssetLog).sort((a, b) => {
    const x = logSeqOf(a.id)
    const y = logSeqOf(b.id)
    return Number.isNaN(x) || Number.isNaN(y) ? 0 : x - y
  })
  ASSET_LOGS.splice(0, ASSET_LOGS.length, ...ordered)
}

/** 六条写链共用的一次 POST: 判 code → 返回「写后整键」{assetItems, assetLogs} (L05 exptree 同款) */
export async function postKey(path: string, body: Record<string, unknown>, action: string): Promise<unknown> {
  const env = await post<Envelope<unknown>>(path, body)
  unwrapVoid(env, action)
  return env.data
}

/** 「写后整键」原地重注两数组 */
export function applyBoth(raw: unknown): void {
  const d = recordOf(raw)
  applyAssetItems(d['assetItems'])
  applyAssetLogs(d['assetLogs'])
}
