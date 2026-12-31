<script setup lang="ts">
// 我的资产 (2026-11-15 员工中心刀2) — 会话人名下资产只读列表 + 行级报修(43)/归还(42) +
// 面板级领用(40)/租借(41) 快捷入口 (已在自己名下的资产没法再领用/租借, 所以这两个只能是面板级)。
// 行裁在服务端 (GET /api/asset/self: holder 由流转日志现算 = 会话人姓名, 前端零参数); 状态仍由
// 资产域日志现算 (statusOf), 与台账/看板同一判据, 行钮显隐吃 assetDerived 的 allowedFrom 同表函数。
// 本面板只发起申请, 审批走既有链路; 不显示价格/序列号/存放地等管理端列 —— 员工看自己的东西不需要。
// 2026-11-18 页面模板统一刀1: ToolRow 退役, 领用/租借两钮上提员工中心 PageHeader #tab-actions,
// 本面板经 defineExpose 暴露 openApply 把手 (动作归页头, 面板不自绘按钮); 列表迁 ListPane 一卡两段。
import { computed, onMounted, shallowRef } from 'vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  ASSET_BADGE, SELF_ASSETS, assetRepairAllowed, assetReturnAllowed, catNameOf, heldSince,
  loadSelfAssets, statusOf, type AssetItem,
} from '@/data/assets'
import { ASSET_REPAIR_FORM_TYPE, ASSET_RETURN_FORM_TYPE } from '@/data/approval'
import { readWithToast } from '@/stores/toast'

const kw = shallowRef('')
const page = shallowRef(1)
const size = shallowRef(20)

const baseAssets = computed(() => {
  const q = kw.value.trim()
  if (!q) return SELF_ASSETS
  return SELF_ASSETS.filter((a) =>
    a.id.includes(q) || a.name.includes(q) || catNameOf(a.cat).includes(q) || a.projectName.includes(q))
})

/** 发起弹窗: 面板级两钮与行级两动作共用一个实例, 打开前设好类型与资产编号 */
const applyOpen = shallowRef(false)
const applyType = shallowRef<number | null>(null)
const applyCode = shallowRef('')

function openApply(type: number, code = ''): void {
  applyType.value = type
  applyCode.value = code
  applyOpen.value = true
}

/** 提交成功回执: 重拉自有资产 (批后才落流转, 列表按服务端现状刷新) */
function onApplied(): void {
  void readWithToast(() => loadSelfAssets(), '刷新我的资产失败')
}

function rowKeyOf(a: AssetItem): string {
  return a.id
}

const cols: OaCol<AssetItem>[] = [
  { key: 'id', title: '编号', strong: true, filterType: 'text' },
  { key: 'name', title: '名称', filterType: 'text' },
  { key: 'cat', title: '类别', filterType: 'enum', filterValue: (a) => catNameOf(a.cat), text: (a) => catNameOf(a.cat) },
  { key: 'status', title: '状态', type: 'badge', filterType: 'enum', filterValue: (a) => statusOf(a), text: (a) => statusOf(a), tone: (a) => `plain ${ASSET_BADGE[statusOf(a)]}` },
  { key: 'project', title: '项目', filterType: 'enum', filterValue: (a) => a.projectName || '', text: (a) => a.projectName || '—' },
  { key: 'since', title: '领用日期', filterType: 'date', filterValue: (a) => heldSince(a) || '', text: (a) => heldSince(a) || '—' },
  { key: 'op', title: '操作', width: 'w-[88px]', type: 'actions', acts: (a) => {
    const acts: OaRowAct[] = []
    if (assetRepairAllowed(a)) acts.push({ k: 'repair', t: '报修', icon: 'wrench' })
    if (assetReturnAllowed(a)) acts.push({ k: 'return', t: '归还', icon: 'undo' })
    return acts
  } },
]

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseAssets.value, () => cols, {
  topFilterKey: () => kw.value,
})

function resetFilters(): void {
  kw.value = ''
  clearColFilters()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: kw.value,
  searchPlaceholder: '搜编号 / 资产名称 / 项目…',
  onUpdateSearch: (v: string) => { kw.value = v },
  cols,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetFilters,
})))

function onAct(a: AssetItem, k: string): void {
  if (k === 'repair') openApply(ASSET_REPAIR_FORM_TYPE, a.id)
  else if (k === 'return') openApply(ASSET_RETURN_FORM_TYPE, a.id)
}

onMounted(() => { void readWithToast(() => loadSelfAssets(), '读取我的资产失败') })

/** 面板级动作把手 (ToolRow 退役): 按钮住员工中心页头, 开窗逻辑留本面板 (类型常量与 assets 域同源) */
export interface MyAssetHandle { openApply: (type: number) => void }
defineExpose<MyAssetHandle>({ openApply })
</script>

<template>
  <!-- 一卡两段 (表头合并排序筛选 + 主框架下筛选收归左侧筛选域) -->
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:search="kw"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="size"
      :hide-top-bar="hasFilterRail"
      header-filter
      :search-enabled="!hasFilterRail"
      search-placeholder="搜编号 / 资产名称 / 项目…"
      :cols="cols"
      :rows="filteredRows"
      :conflict-cols="conflictCols"
      :facet-loader="facetLoader"
      :filter-epoch="filterEpoch"
      :row-key="rowKeyOf"
      empty-text="你名下暂无在册资产"
      @reset="resetFilters"
      @act="onAct"
    />

    <ApprovalApplyModal
      v-model:open="applyOpen"
      :initial-type="applyType ?? undefined"
      :initial-asset-code="applyCode"
      @done="onApplied"
    />
  </div>
</template>
