<script setup lang="ts">
// 电子合同台账 /econtract — 管理侧登记簿桩 (契约照 server com.jc.oa.hros.contract 实装)
// 形态 = 筛选条(员工/类型/展示态) + 分页表格 + 行内动作(编辑/解除) + Drawer 写弹窗;
// 展示态四档里「即将到期/已到期」是后端读时按到期日现算的标注 (DB 只存 履行中/已解除), 前端只回显;
// 解除走 ConfirmBox 二次确认, 终态再操作 (重复解除/已解除改值 CON-1011) 一律服务端拒因原句上屏。
// 写反馈全走 submitWithToast 钦定收口; 读面失败行内 toast 服务端原句 (照 payroll 面板口径)。
import { computed, ref } from 'vue'
import { FilePlus2, RefreshCw } from 'lucide-vue-next'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import ConfirmBox from '@/components/ConfirmBox.vue'
import EcontractFormModal from '@/components/EcontractFormModal.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  CONTRACT_TYPE_OPTIONS, ECON_ROWS, ECON_STATUS_OPTIONS, TERM_TYPE_OPTIONS, econStatusTone,
  loadEcontracts, queryEcontractFacets, terminateEcontract,
} from '@/data/econtract'
import { submitWithToast, toast } from '@/stores/toast'

/** 读面失败提示 (写反馈仍收口 submitWithToast, 门面不吃读调用故这里手写 toast) */
function readFailText(e: unknown, fallback: string): string {
  return e instanceof Error && e.message ? e.message : fallback
}

// ──── 筛选与分页 (员工/类型/展示态等值过滤; 空串 = 未筛选, 非法值后端同未筛选) ────

const keyword = ref('')

type EconRow = (typeof ECON_ROWS.rows)[number]

function rowIdOf(r: EconRow): string {
  return r.id
}

const econCols: OaCol<EconRow>[] = [
  { key: 'employeeName', title: '员工', strong: true, filterType: 'text' },
  { key: 'contractNo', title: '合同编号', filterType: 'text' },
  { key: 'contractTypeText', title: '类型', text: (r) => r.contractTypeText || '—', filterType: 'enum' },
  { key: 'termTypeText', title: '期限', text: (r) => r.termTypeText || '—', filterType: 'enum' },
  { key: 'startDate', title: '起始日', text: (r) => r.startDate || '—', filterType: 'date' },
  { key: 'endDate', title: '到期日', text: (r) => r.endDate || '—', filterType: 'date' },
  { key: 'status', title: '状态', type: 'badge', text: (r) => r.statusText, tone: (r) => econStatusTone(r.status), filterType: 'enum' },
  { key: 'remark', title: '备注', text: (r) => r.remark || '—', tdClass: 'max-w-[200px] truncate', tip: (r) => r.remark, filterType: 'text' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'terminate', t: '解除', icon: 'x', danger: true },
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
} = useServerTableFilter<EconRow>({
  cols: () => econCols,
  total: () => ECON_ROWS.total,
  topFilterKey: () => keyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    await loadEcontracts({
      employeeId: '',
      contractType: '',
      status: '',
      keyword: keyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryEcontractFacets({ keyword: keyword.value }, colKey, kw, activeFilters),
  onError: (e) => toast(readFailText(e, '读取电子合同台账失败，请重试'), 'err'),
})
seedLabels('contractTypeText', CONTRACT_TYPE_OPTIONS.map((t) => [String(t.code), t.label] as const))
seedLabels('termTypeText', TERM_TYPE_OPTIONS.map((t) => [String(t.code), t.label] as const))
seedLabels('status', ECON_STATUS_OPTIONS.map((s) => [String(s.code), s.label] as const))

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

// ──── 解除 (终态动作, ConfirmBox 二次确认; 重复解除/解除后改值 CON-1011 原句上屏) ────

const terminateTarget = ref('')
const terminateBusy = ref(false)
async function confirmTerminate(): Promise<void> {
  if (!terminateTarget.value || terminateBusy.value) return
  terminateBusy.value = true
  if (await submitWithToast(() => terminateEcontract(terminateTarget.value), '合同已解除')) {
    terminateTarget.value = ''
  }
  terminateBusy.value = false
}

// ──── 列表 (OaTable 统一壳, 列表控件统一刀2: 服务端分页区内滚) ────

function onEconAct(row: EconRow, key: string): void {
  if (key === 'edit') openEdit(row.id)
  else if (key === 'terminate') terminateTarget.value = row.id
}

useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'reload', label: '重新拉取', icon: RefreshCw, disabled: loading.value, onClick: () => { void reload() } },
  { id: 'create', label: '登记合同', icon: FilePlus2, primary: true, onClick: openCreate },
]))

useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索员工 / 合同编号',
  onUpdateSearch: (v) => { keyword.value = v },
  cols: visibleCols.value,
  priorityCols: ['status', 'contractTypeText', 'termTypeText', 'endDate', 'employeeName'],
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: onReset,
})))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="电子合同台账" />

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      hide-top-bar
      search-enabled
      search-placeholder="搜索员工 / 合同编号"
      :cols="visibleCols"
      :rows="ECON_ROWS.rows"
      :total="ECON_ROWS.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="rowIdOf"
      empty-text="该筛选下还没有合同记录"
      @reset="onReset"
      @act="onEconAct"
    />

    <EcontractFormModal
      v-model:open="modalOpen"
      :edit-id="editId"
    />

    <ConfirmBox
      v-if="terminateTarget"
      title="解除合同"
      consequence="解除后该合同进入「已解除」终态，不能再编辑，也不能重复解除。"
      ok-text="确认解除"
      :busy="terminateBusy"
      @close="terminateTarget = ''"
      @ok="confirmTerminate"
    />
  </div>
</template>
