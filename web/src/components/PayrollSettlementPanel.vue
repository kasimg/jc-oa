<script setup lang="ts">
// 离职结算子页 — 自 PayrollArchivePanel 整块抽出 (表头合并排序筛选 + 服务端交叉分面)。
import { computed, ref, shallowRef } from 'vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { OaCol } from '@/components/OaTable.vue'
import PayrollSettlementModal from '@/components/PayrollSettlementModal.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  SAL_SETTLEMENTS, deletePayrollSettlement, loadPayrollSettlements,
  queryPayrollSettlementsFacets, type PayrollSettlementRow,
} from '@/data/payrollArchive'
import { submitWithToast, toast } from '@/stores/toast'
import { money } from '@/utils/format'

function readFail(e: unknown, fallback: string): void {
  toast(e instanceof Error && e.message ? e.message : fallback, 'err')
}

const keyword = shallowRef('')

type SettlementRow = (typeof SAL_SETTLEMENTS.rows)[number]

function settlementIdOf(r: SettlementRow): string {
  return r.id
}

const settlementCols: OaCol<SettlementRow>[] = [
  { key: 'employeeName', title: '员工', strong: true, filterType: 'text' },
  { key: 'hireDate', title: '入职日期', filterType: 'date', text: (r) => r.hireDate || '—' },
  { key: 'formalDate', title: '转正日期', filterType: 'date', text: (r) => r.formalDate || '—' },
  { key: 'leaveDate', title: '离职日期', filterType: 'date', text: (r) => r.leaveDate || '—' },
  { key: 'settlementDate', title: '薪资结算日', filterType: 'date' },
  { key: 'totalAmount', title: '应结总额（元）', num: true, filterType: 'num', text: (r) => money(r.totalAmount) },
  {
    key: 'op', title: '操作', type: 'actions', width: 'w-28',
    acts: () => [
      { k: 'edit', t: '编辑', icon: 'pencil' },
      { k: 'del', t: '删除', icon: 'trash', danger: true },
    ],
  },
]

const {
  page, pageSize, colFilters, sort, filterEpoch,
  visibleCols, conflictCols, facetLoader, reload, resetAll,
} = useServerTableFilter<SettlementRow>({
  cols: () => settlementCols,
  total: () => SAL_SETTLEMENTS.total,
  topFilterKey: () => keyword.value,
  immediate: true,
  loadPage: (q) => loadPayrollSettlements({
    keyword: keyword.value,
    page: q.page,
    size: q.pageSize,
    colFilters: q.colFilters,
    sort: q.sort,
  }),
  loadFacets: (colKey, kw, active) => queryPayrollSettlementsFacets(colKey, kw, active, keyword.value),
  onError: (e) => readFail(e, '读取离职结算失败'),
})

function clearAll(): void {
  keyword.value = ''
  resetAll()
}

const settlementModalOpen = shallowRef(false)
const editSettlement = ref<PayrollSettlementRow | null>(null)
function openCreateSettlement(): void {
  editSettlement.value = null
  settlementModalOpen.value = true
}
/** 面板动作把手 (ListPane 化): 「登记结算」钮住薪酬页 #tab-actions, 开窗逻辑留本面板 */
export interface PayrollSettlementHandle { openCreateSettlement(): void }
defineExpose<PayrollSettlementHandle>({ openCreateSettlement })
function openEditSettlement(row: PayrollSettlementRow): void {
  editSettlement.value = row
  settlementModalOpen.value = true
}

const deleteSettlementId = shallowRef('')
async function removeSettlement(): Promise<void> {
  if (!deleteSettlementId.value) return
  if (await submitWithToast(() => deletePayrollSettlement(deleteSettlementId.value), '结算单已删除')) {
    deleteSettlementId.value = ''
    await reload()
  }
}

function onSettlementAct(row: SettlementRow, key: string): void {
  if (key === 'edit') openEditSettlement(row)
  else if (key === 'del') deleteSettlementId.value = row.id
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索员工姓名…',
  onUpdateSearch: (v) => { keyword.value = v },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: clearAll,
})))
</script>

<template>
  <ListPane
    v-model:search="keyword"
    v-model:col-filters="colFilters"
    v-model:sort="sort"
    v-model:page="page"
    v-model:page-size="pageSize"
    :hide-top-bar="hasFilterRail"
    header-filter
    search-enabled
    search-placeholder="搜索员工姓名…"
    :cols="visibleCols"
    :rows="SAL_SETTLEMENTS.rows"
    :total="SAL_SETTLEMENTS.total"
    :facet-loader="facetLoader"
    :conflict-cols="conflictCols"
    :filter-epoch="filterEpoch"
    :row-key="settlementIdOf"
    empty-text="还没有离职结算单"
    @reset="clearAll"
    @act="onSettlementAct"
  />

  <PayrollSettlementModal
    v-model:open="settlementModalOpen"
    :edit-row="editSettlement"
    @saved="reload()"
  />
  <ConfirmBox
    v-if="deleteSettlementId"
    title="删除这张结算单"
    consequence="删除后该员工的结算记录消失。"
    ok-text="确认删除"
    @close="deleteSettlementId = ''"
    @ok="removeSettlement"
  />
</template>
