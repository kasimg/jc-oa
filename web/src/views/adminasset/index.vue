<script setup lang="ts">
// 行政资产台账 /adminasset — 管理侧登记簿桩 (契约照 server com.jc.oa.hros.adminass 实装)
// 形态 = 筛选条(类别/状态/关键词) + 分页表格 + 行内四动作(编辑/领用/归还/报废) + Drawer 写弹窗;
// 状态只经 领用/归还/报废 三动作口流转 (登记/编辑不碰状态与领用人), 前置判据全在后端:
// 非法流转拒 ADM-1005 带「当前状态」词面、报废终态三拒 ADM-1006 —— 按钮不做前端显隐预判
// (红线 G 划界, 照 org/personnel/payroll), 拒因原句经 submitWithToast 门面弹回原地可见。
// 归还/报废走 ConfirmBox 二次确认 (报废为终态); 领用是「闲置→在用挂员工」带选人动作, 自成一窗。
import { computed, ref } from 'vue'
import { PackagePlus, RefreshCw } from 'lucide-vue-next'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import ConfirmBox from '@/components/ConfirmBox.vue'
import AdminAssetFormModal from '@/components/AdminAssetFormModal.vue'
import AdminAssetReceiveModal from '@/components/AdminAssetReceiveModal.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  ADM_ROWS, ASSET_CATEGORY_OPTIONS, ASSET_STATUS_OPTIONS, assetStatusTone,
  loadAdminAssets, queryAdminAssetFacets, returnAdminAsset, scrapAdminAsset,
} from '@/data/adminasset'
import { submitWithToast, toast } from '@/stores/toast'

/** 读面失败提示 (写反馈仍收口 submitWithToast, 门面不吃读调用故这里手写 toast) */
function readFailText(e: unknown, fallback: string): string {
  return e instanceof Error && e.message ? e.message : fallback
}

// ──── 筛选与分页 (类别/状态等值 + 关键词对编号/名称双列模糊; 空串 = 未筛选) ────

const keyword = ref('')

type AdmRow = (typeof ADM_ROWS.rows)[number]

function rowIdOf(r: AdmRow): string {
  return r.id
}

const admCols: OaCol<AdmRow>[] = [
  { key: 'assetNo', title: '编号', filterType: 'text' },
  { key: 'assetName', title: '名称', strong: true, filterType: 'text' },
  { key: 'categoryText', title: '类别', text: (r) => r.categoryText || '—', filterType: 'enum' },
  { key: 'status', title: '状态', type: 'badge', text: (r) => r.statusText, tone: (r) => assetStatusTone(r.status), filterType: 'enum' },
  { key: 'holderName', title: '领用人', text: (r) => r.holderName || '—', filterType: 'text' },
  { key: 'remark', title: '备注', text: (r) => r.remark || '—', tdClass: 'max-w-[200px]', filterType: 'text' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'receive', t: '领用', icon: 'hand' },
      { k: 'return', t: '归还', icon: 'undo' },
      { k: 'scrap', t: '报废', icon: 'trash', danger: true },
    ],
  },
]

const {
  page,
  pageSize,
  colFilters,
  sort,
  filterEpoch,
  loading,
  visibleCols,
  conflictCols,
  facetLoader,
  reload,
  resetAll,
  seedLabels,
} = useServerTableFilter<AdmRow>({
  cols: () => admCols,
  total: () => ADM_ROWS.total,
  topFilterKey: () => keyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    await loadAdminAssets({
      category: '',
      status: '',
      keyword: keyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryAdminAssetFacets({ keyword: keyword.value }, colKey, kw, activeFilters),
  onError: (e) => toast(readFailText(e, '读取行政资产台账失败，请重试'), 'err'),
})
seedLabels('categoryText', ASSET_CATEGORY_OPTIONS.map((c) => [String(c.code), c.label] as const))
seedLabels('status', ASSET_STATUS_OPTIONS.map((s) => [String(s.code), s.label] as const))

function onReset(): void {
  keyword.value = ''
  resetAll()
}

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): 台账按当前筛选页码重拉 (原 onMounted
// 挪 activated, KeepAlive 下首挂双触发不双请求); 登记猜「重查询」实扫 = selectPage 分页 LIMIT
// 有界读 + 一次批查领用人名, 代价与考勤流水同级 → 照常接不点名例外
useKeepAliveRefresh(() => void reload())

// ──── 登记/编辑弹窗 ────

const formOpen = ref(false)
const editId = ref('')
function openCreate(): void {
  editId.value = ''
  formOpen.value = true
}
function openEdit(id: string): void {
  editId.value = id
  formOpen.value = true
}

// ──── 领用 (闲置→在用挂员工, 需选人) ────

const receiveOpen = ref(false)
const receiveId = ref('')
function openReceive(id: string): void {
  receiveId.value = id
  receiveOpen.value = true
}

// ──── 归还 / 报废 (单 id 动作, ConfirmBox 二次确认; 非法前置与终态拒 ADM-1005/1006 原句上屏) ────

const actTarget = ref<'' | 'return' | 'scrap'>('')
const actId = ref('')
const actBusy = ref(false)
function askAct(kind: 'return' | 'scrap', id: string): void {
  actId.value = id
  actTarget.value = kind
}
async function runAct(): Promise<void> {
  if (!actId.value || actBusy.value || !actTarget.value) return
  actBusy.value = true
  const scrap = actTarget.value === 'scrap'
  const act = scrap ? () => scrapAdminAsset(actId.value) : () => returnAdminAsset(actId.value)
  if (await submitWithToast(act, scrap ? '资产已报废' : '资产已归还')) {
    actTarget.value = ''
  }
  actBusy.value = false
}

// ──── 列表 (OaTable 统一壳, 列表控件统一刀2: 服务端分页区内滚; 行四钮超三收更多) ────

function onAdmAct(row: AdmRow, key: string): void {
  if (key === 'edit') openEdit(row.id)
  else if (key === 'receive') openReceive(row.id)
  else if (key === 'return') askAct('return', row.id)
  else if (key === 'scrap') askAct('scrap', row.id)
}
const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索编号 / 名称',
  onUpdateSearch: (v) => { keyword.value = v },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  priorityCols: ['categoryText', 'status', 'holderName', 'assetNo', 'assetName'],
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: onReset,
})))

useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'reload',
    label: '重新拉取',
    icon: RefreshCw,
    disabled: loading.value,
    loading: loading.value,
    onClick: () => { void reload() },
  },
  {
    id: 'create',
    label: '登记资产',
    icon: PackagePlus,
    primary: true,
    onClick: openCreate,
  },
]))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="行政资产台账" />

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :search-enabled="!hasFilterRail"
      :hide-top-bar="hasFilterRail"
      search-placeholder="搜索编号 / 名称"
      :cols="visibleCols"
      :rows="ADM_ROWS.rows"
      :total="ADM_ROWS.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="rowIdOf"
      empty-text="该筛选下还没有资产"
      @reset="onReset"
      @act="onAdmAct"
    />

    <AdminAssetFormModal
      v-model:open="formOpen"
      :edit-id="editId"
    />
    <AdminAssetReceiveModal
      v-model:open="receiveOpen"
      :asset-id="receiveId"
    />

    <ConfirmBox
      v-if="actTarget"
      :title="actTarget === 'scrap' ? '报废资产' : '归还资产'"
      :consequence="actTarget === 'scrap'
        ? '报废是终态：资产置为「报废」并清空领用人，之后不能再编辑，也不能再领用/归还/重复报废。'
        : '归还将把「在用」资产置回「闲置」并清空领用人。'"
      :ok-text="actTarget === 'scrap' ? '确认报废' : '确认归还'"
      :busy="actBusy"
      @close="actTarget = ''"
      @ok="runAct"
    />
  </div>
</template>
