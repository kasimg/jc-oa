<script setup lang="ts">
// 社保公积金台账 /social — 管理侧登记簿桩 (契约照 server com.jc.oa.hros.social 实装)
// 形态 = 筛选条(员工/年月区间/险种/状态) + 分页表格 + 行内动作(编辑/停缴) + Drawer 写弹窗;
// 年月区间 startYm/endYm 收 yyyy-MM 与 yyyyMM 两形词面, 非法值后端同「未筛选」原样放行;
// 停缴走 ConfirmBox 二次确认, 停缴后改值/重复停缴 (SOC-1007) 一律服务端拒因原句上屏。
// 写反馈全走 submitWithToast 钦定收口; 读面失败行内 toast 服务端原句 (照 payroll 面板口径)。
import { computed, ref } from 'vue'
import { RefreshCw, SquarePlus } from 'lucide-vue-next'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import ConfirmBox from '@/components/ConfirmBox.vue'
import SocialRecordModal from '@/components/SocialRecordModal.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  FUND_KIND_OPTIONS, SOC_ROWS, SOC_STATUS_OPTIONS, loadSocialRecords,
  querySocialFacets, socStatusTone, stopSocialRecord,
} from '@/data/social'
import { money } from '@/utils/format'
import { submitWithToast, toast } from '@/stores/toast'

/** 读面失败提示 (写反馈仍收口 submitWithToast, 门面不吃读调用故这里手写 toast) */
function readFailText(e: unknown, fallback: string): string {
  return e instanceof Error && e.message ? e.message : fallback
}

// ──── 筛选与分页 (员工/年月区间/险种/状态; 空串 = 未筛选) ────

const keyword = ref('')

type SocRow = (typeof SOC_ROWS.rows)[number]

function rowIdOf(r: SocRow): string {
  return r.id
}

const socCols: OaCol<SocRow>[] = [
  { key: 'employeeName', title: '员工', strong: true, filterType: 'text' },
  { key: 'ymText', title: '缴纳年月', filterType: 'month' },
  { key: 'fundKindText', title: '险种', text: (r) => r.fundKindText || '—', filterType: 'enum' },
  { key: 'baseAmount', title: '缴纳基数', num: true, text: (r) => money(r.baseAmount), filterType: 'num' },
  { key: 'companyAmount', title: '公司部分', num: true, text: (r) => money(r.companyAmount), filterType: 'num' },
  { key: 'personalAmount', title: '个人部分', num: true, text: (r) => money(r.personalAmount), filterType: 'num' },
  { key: 'status', title: '状态', type: 'badge', text: (r) => r.statusText, tone: (r) => socStatusTone(r.status), filterType: 'enum' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'stop', t: '停缴', icon: 'lock', danger: true },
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
} = useServerTableFilter<SocRow>({
  cols: () => socCols,
  total: () => SOC_ROWS.total,
  topFilterKey: () => keyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    await loadSocialRecords({
      employeeId: '',
      startYm: '',
      endYm: '',
      fundKind: '',
      status: '',
      keyword: keyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
  },
  loadFacets: (colKey, kw, activeFilters) =>
    querySocialFacets({ keyword: keyword.value }, colKey, kw, activeFilters),
  onError: (e) => toast(readFailText(e, '读取社保公积金台账失败，请重试'), 'err'),
})
seedLabels('fundKindText', FUND_KIND_OPTIONS.map((k) => [String(k.code), k.label] as const))
seedLabels('status', SOC_STATUS_OPTIONS.map((s) => [String(s.code), s.label] as const))

function onReset(): void {
  keyword.value = ''
  resetAll()
}

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11, 含首挂): 台账按当前筛选重拉
useKeepAliveRefresh(() => void reload())

// ──── 登记/编辑弹窗 ────

const modalOpen = ref(false)
const editId = ref('')
function openCreate(): void {
  editId.value = ''
  modalOpen.value = true
}
function openEdit(id: string): void {
  editId.value = id
  modalOpen.value = true
}

// ──── 停缴 (终态动作, ConfirmBox 二次确认; 重复停缴/停缴后改值 SOC-1007 原句上屏) ────

const stopTarget = ref('')
const stopBusy = ref(false)
async function confirmStop(): Promise<void> {
  if (!stopTarget.value || stopBusy.value) return
  stopBusy.value = true
  if (await submitWithToast(() => stopSocialRecord(stopTarget.value), '已停缴')) {
    stopTarget.value = ''
  }
  stopBusy.value = false
}

// ──── 列表 (OaTable 统一壳, 列表控件统一刀2: 服务端分页区内滚, 金额三列右对齐走 num) ────

function onSocAct(row: SocRow, key: string): void {
  if (key === 'edit') openEdit(row.id)
  else if (key === 'stop') stopTarget.value = row.id
}

useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'reload', label: '重新拉取', icon: RefreshCw, disabled: loading.value, onClick: () => { void reload() } },
  { id: 'create', label: '登记缴纳记录', icon: SquarePlus, primary: true, onClick: openCreate },
]))

useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索员工',
  onUpdateSearch: (v) => { keyword.value = v },
  cols: visibleCols.value,
  priorityCols: ['ymText', 'fundKindText', 'status', 'employeeName'],
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: onReset,
})))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="社保公积金台账" />

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      hide-top-bar
      search-enabled
      search-placeholder="搜索员工"
      :cols="visibleCols"
      :rows="SOC_ROWS.rows"
      :total="SOC_ROWS.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="rowIdOf"
      empty-text="该筛选下还没有缴纳记录"
      @reset="onReset"
      @act="onSocAct"
    />

    <SocialRecordModal
      v-model:open="modalOpen"
      :edit-id="editId"
    />

    <ConfirmBox
      v-if="stopTarget"
      title="停缴"
      consequence="停缴后该记录进入「已停缴」终态：不能再改金额或状态，也不能重复停缴。"
      ok-text="确认停缴"
      :busy="stopBusy"
      @close="stopTarget = ''"
      @ok="confirmStop"
    />
  </div>
</template>
