<script setup lang="ts">
// 薪酬操作记录面板 (V150 刀1): 全模块写动作业务面留痕分页表 (表头筛选排序 + 翻页)。
// 只读页 —— 无写动作, 读失败走页内警示条。
import { computed, ref } from 'vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { OaCol } from '@/components/OaTable.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  OP_MODULE_OPTIONS, SAL_OP_LOGS, loadPayrollOpLogs, queryPayrollOpLogFacets,
} from '@/data/payrollOpLog'

const keyword = ref('')
const loadError = ref('')

type OpLogRow = (typeof SAL_OP_LOGS.rows)[number]

function opLogId(r: OpLogRow): string {
  return r.id
}

const opLogCols: OaCol<OpLogRow>[] = [
  { key: 'createdAt', title: '时间', filterType: 'date' },
  { key: 'module', title: '模块', type: 'badge', filterType: 'enum', text: (r) => r.moduleText, tone: () => 'mute' },
  { key: 'action', title: '动作', type: 'badge', filterType: 'enum', text: (r) => r.actionText, tone: () => 'info' },
  { key: 'target', title: '对象', strong: true, filterType: 'text' },
  { key: 'detail', title: '摘要', filterType: 'text', text: (r) => r.detail || '—' },
  { key: 'operatorName', title: '操作人', filterType: 'text', text: (r) => r.operatorName || '—' },
]

const {
  page, pageSize, colFilters, sort, filterEpoch,
  visibleCols, conflictCols, facetLoader, seedLabels, resetAll,
} = useServerTableFilter<OpLogRow>({
  cols: () => opLogCols,
  total: () => SAL_OP_LOGS.total,
  topFilterKey: () => keyword.value,
  immediate: true,
  loadPage: async (q) => {
    await loadPayrollOpLogs({
      keyword: keyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    loadError.value = ''
  },
  loadFacets: (colKey, kw, active) => queryPayrollOpLogFacets(colKey, kw, active, { keyword: keyword.value }),
  onError: (e) => {
    loadError.value = e instanceof Error && e.message ? e.message : '读取操作记录失败，请重试'
  },
})

seedLabels('module', OP_MODULE_OPTIONS.map((o) => [String(o.code), o.label] as const))

function clearAll(): void {
  keyword.value = ''
  resetAll()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索对象 / 摘要 / 操作人…',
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
  <div class="flex min-h-0 flex-col gap-4">
    <div
      v-if="loadError"
      class="flex-none rounded-[10px] border border-down/30 bg-down-soft px-4 py-3 text-[12.5px] text-down"
    >
      {{ loadError }}
    </div>

    <ListPane
      v-else
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      :hide-top-bar="hasFilterRail"
      header-filter
      search-enabled
      search-placeholder="搜索对象 / 摘要 / 操作人…"
      :cols="visibleCols"
      :rows="SAL_OP_LOGS.rows"
      :total="SAL_OP_LOGS.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="opLogId"
      empty-text="还没有操作记录；对工资项目/模板/薪资组/计薪单做一次写动作后，这里会留下「谁·对什么·做了什么」"
      @reset="clearAll"
    />
  </div>
</template>
