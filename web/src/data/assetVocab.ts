// 资产域·词表与名称解析 (刀D2 自 data/assets.ts 拆出, 纯搬移零行为变化)
// 覆盖: 是否租赁/到期时间两值词 (AS6, 界面只有一个日期框、标签跟着来源走) + 是否易耗品 (AB4) +
//   字典行三认解析 (assetDictRows, W2 换 id 面; org/cat 字典名解析走 system DICT 单源 B9a 裁决) +
//   流程表单资产字段选项文案 (AB5) 与编码/名称反查 (V62 未命中存量回退原值显示, 不炸不洗)。
// 台账住 assetStore (单向消费); 状态词表 (ASSET_STATES/ASSET_HOLDERS facade) 留 hub assets.ts。
import { findDictRow } from '@/data/system'
import { keyedEntries } from '@/biz/dict'
import { ASSET_DEPT_SCOPE, ASSET_ITEMS } from './assetStore'
import { ORG_DEPT_TREE, type OrgDeptNode } from './org'
import type { AssetItem } from './assets'

export function assetDictRows(code: 'assetOrg' | 'assetCat'): { id: string; code: string; name: string }[] {
  return keyedEntries(findDictRow(code)).map((e) => ({ id: e.id, code: e.code, name: e.label }))
}

/** 组织树全量扁平化 (id/name, 未按可见范围裁; 名称反查用) */
function allDeptRows(): { id: string; name: string }[] {
  const out: { id: string; name: string }[] = []
  const walk = (nodes: OrgDeptNode[]): void => {
    for (const n of nodes) {
      out.push({ id: n.id, name: n.name })
      if (n.children.length) walk(n.children)
    }
  }
  walk(ORG_DEPT_TREE)
  // mock 轨 ORG_DEPT_TREE 初始空 (真轨等换水), 兜底回退 assetOrg 字典行 (mock 保留作夹具), 真轨树非空走树
  return out.length ? out : assetDictRows('assetOrg').map((o) => ({ id: o.id, name: o.name }))
}

// 使用部门 (org) 自 V306 改引组织树部门 (字典 assetOrg 后端退役): 候选 = 组织树扁平化 (id/name);
// 表单 value=部门 id 落库, 筛选/显示 value=部门名 (与 orgNameOf 同口径比较)。
// 候选按当前账号可见部门集过滤 (2026-12-17 GET /api/asset/dept-scope): null=不受限保全树,
// 数组=仅出可见部门 (建档/编辑/筛选下拉不暴露无权限部门; 服务端写闸仍兜底)。
export function deptRows(): { id: string; name: string }[] {
  const rows = allDeptRows()
  const scope = ASSET_DEPT_SCOPE.value
  return scope === null ? rows : rows.filter((r) => scope.includes(r.id))
}

// ============================== 是否租赁 与 到期时间 (AS6, oa-src 2792ce9 ①) ==============================
// 界面上**只有一个日期框**，标签跟着「是否租赁」走；库里分两个键存（leaseTo/useTo）。
// 为什么不合成一个键：这一栏的**意思**跟着来源变 ——「租赁到期」要催的是续租或归还，
// 「使用到期」说的是这台打算用到什么时候，混在一列里以后谁也说不清当初填的是哪个。
// 老 warrantyTo（保修至）2026-10-12 起不读了 —— 不借它的壳，借壳会让存量保修日期被当成
// 到期时间显示出来，而那是另一件事；存量也不清洗（后端 warranty_to 列保留）。

export const ASSET_LEASES = ['购买', '租赁'] as const
export type AssetLease = (typeof ASSET_LEASES)[number]

/** 存量老资产没有这一栏 —— 按「购买」理解，不写数据 */
export function assetLease(a: { lease?: boolean | null }): AssetLease {
  return a.lease ? '租赁' : '购买'
}

/** 这一件资产的到期时间落在库里哪个键上 */
export function assetDueKey(lease: AssetLease): 'leaseTo' | 'useTo' {
  return lease === '租赁' ? 'leaseTo' : 'useTo'
}

// ============================== 是否易耗品 (AB4, V50 consumable 列) ==============================
// 导入/导出与筛选共用的两值词 (后端 AssetConstants.CONSUMABLE_YES/NO 同词互为校验);
// null 按 FALSE 归一 (存量老档一律按否理解不回填, V44 lease 同款口径)。
// 交叉维度: 易耗品是资产的一个属性切片, 不进资产总数 —— 看板 (AB7) 只作脚注。

export const ASSET_CONSUMABLES = { yes: '是', no: '否' } as const

/** 存量老档没有这一栏 —— 按「否」理解, 不写数据 */
export function assetConsumable(a: { consumable?: boolean | null }): string {
  return a.consumable ? ASSET_CONSUMABLES.yes : ASSET_CONSUMABLES.no
}

// ============================== 是否公共 (V330 is_public 列) ==============================
// 纯性质标记: 空调/会议室电视这类公用设施 (与权限/数据域无关, 不改任何读写闸);
// 导入导出两值词与后端 AssetConstants.PUBLIC_YES/NO 同词互为校验; 存量按否不回填。

export const ASSET_PUBLICS = { yes: '是', no: '否' } as const

/** 存量老档没有这一栏 —— 按「否」理解, 不写数据 */
export function assetPublic(a: { isPublic?: boolean | null }): string {
  return a.isPublic ? ASSET_PUBLICS.yes : ASSET_PUBLICS.no
}

/** 界面上那一个日期框该叫什么 */
export function assetDueLabel(lease: AssetLease): string {
  return lease === '租赁' ? '租赁到期时间' : '使用到期时间'
}

/** 按当前来源取出那一个日期 */
export function assetDue(a: AssetItem): string {
  return a[assetDueKey(assetLease(a))] || ''
}

// —— 流程表单「资产」字段 (AB5, FIELD_TYPES.asset): 选项与回显文案单源, 发起/详情两处共用 ——

/** 发起下拉选项文案: 有型号带型号, 编号恒在括号里 (id=资产编号本体一物一码; 存 code 不手打) */
export function assetOptionLabel(a: Pick<AssetItem, 'id' | 'name' | 'model'>): string {
  return a.model ? `${a.name} · ${a.model}（${a.id}）` : `${a.name}（${a.id}）`
}

/** 详情/审批回显: 按 code 对台账现查名称 (不落副本); 资产已删/无此码显指名风格, 不猜名 */
export function assetNameByCode(code: string): string {
  const a = ASSET_ITEMS.find((x) => x.id === code)
  return a ? assetOptionLabel(a) : `${code}（资产已不存在）`
}

// ============================== 编码/名称解析 (W2 换 id 面) ==============================
// asset_item.cat 现值 = sys_dict_data 行 id 文本 (S3 V62 刷轨, 写侧归一三认落 id); org 自 V306
// 改引 hros_department.id 文本 (字典 assetOrg 退役)。反查按 id 命中显示名, 未命中存量 (中文名/空串
// 留原值) 回退原值显示 —— 不炸不洗, 与后端读兼容同语义。

export function catNameOf(cat: string): string {
  return assetDictRows('assetCat').find((c) => c.id === cat)?.name ?? cat
}

export function orgNameOf(a: Pick<AssetItem, 'org'>): string {
  return a.org ? allDeptRows().find((o) => o.id === a.org)?.name ?? a.org : ''
}

/** 流转/维修记录页签行显示: 按 id 对台账现查资产名 (不落副本), 台账已删/无此 id 回显 id 原值
 *  (原 views/assets/index.vue 页内助手, 巨页续拆 2026-11-01 随两页签抽件上提至此共用) */
export function assetName(id: string): string {
  return ASSET_ITEMS.find((a) => a.id === id)?.name ?? id
}
