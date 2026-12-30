<script setup lang="ts">
// 人事动态 /personneldynamic — 全员人事留痕 (契约照 server com.jc.oa.hros.personnel)
// 吃 GET /employee/hr-history 服务端分页 (时间倒序, 可按 employeeId 过滤), 行是中文动词句 + 时间串;
// 员工下拉取花名册前 200 条 (fetchEmployeeOptions), 只用于筛人, 不写花名册共享分页态。
import { computed, onMounted, ref } from 'vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useFilterRail } from '@/components/filterRailBridge'
import type { OaCol } from '@/components/OaTable.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { HR_HISTORY, ensureDynamicBoot, loadHistoryPage, queryHistoryFacets } from '@/data/personnelFlows'
import { readWithToast } from '@/stores/toast'

const keyword = ref('')

type HistoryRow = (typeof HR_HISTORY.rows)[number]

const historyCols: OaCol<HistoryRow>[] = [
  { key: 'addDt', title: '时间', text: (r) => r.addDt || '—', filterType: 'date' },
  { key: 'content', title: '动态', text: (r) => r.content || '—', tdClass: 'max-w-[240px] truncate', tip: (r) => r.content, filterType: 'text' },
  { key: 'remark', title: '备注', text: (r) => r.remark || '—', tdClass: 'max-w-[200px] truncate', tip: (r) => r.remark, filterType: 'text' },
]

const {
  page,
  pageSize,
  colFilters,
  sort,
  filterEpoch,
  visibleCols,
  conflictCols,
  facetLoader,
  reload: reloadList,
  resetAll,
} = useServerTableFilter<HistoryRow>({
  cols: () => historyCols,
  total: () => HR_HISTORY.total,
  topFilterKey: () => keyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    await readWithToast(
      () => loadHistoryPage({
        employeeId: '',
        keyword: keyword.value,
        page: q.page,
        size: q.pageSize,
        colFilters: q.colFilters,
        sort: q.sort,
      }),
      '读取人事动态失败，请重试',
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryHistoryFacets({ keyword: keyword.value }, colKey, kw, activeFilters),
})

onMounted(() => {
  void ensureDynamicBoot()
})

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走 onMounted 原路 (boot =
// 动态首页一把灌), 这里跳过首挂; 再露面重拉留痕台账 (保当前筛选页码)
let dynamicSeen = false
useKeepAliveRefresh(() => {
  if (!dynamicSeen) {
    dynamicSeen = true
    return
  }
  void ensureDynamicBoot()
  void reloadList()
})

function clearFilter(): void {
  keyword.value = ''
  resetAll()
}

useFilterRail(computed(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索员工姓名或动态内容',
  onUpdateSearch: (v: string) => { keyword.value = v },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: clearFilter,
})))
</script>

<template>
  <div class="page-bounded">
    <!-- 中心子页自绘骨架 (两中心退役: TabCenter 对 personnel 退役): 标题 + 中心签 -->
    <PageHeader title="员工管理" />

    <DataLoadBanner
      tag="personnelDynamic"
      :retry="ensureDynamicBoot"
    />

    <!-- 人事留痕列表 (ListPane 一卡两段: 筛选条 + 表格同卡; 选人即查;
         原「重新拉取」纯读刷新钮删除, 重载归查询) -->
    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      hide-top-bar
      search-enabled
      search-placeholder="搜索员工姓名或动态内容"
      :cols="visibleCols"
      :rows="HR_HISTORY.rows"
      :total="HR_HISTORY.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      empty-text="暂无动态；确认入职、转正、调岗、离职等动作发生后会在这里留痕。"
      @reset="clearFilter"
    />
  </div>
</template>
