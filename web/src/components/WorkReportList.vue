<script setup lang="ts">
// 工作汇报列表 (我的汇报 / 我收到的汇报 二视图共用件) — 表格 + 详情抽屉 (表头合并排序筛选)。
// 行集由父层按页签拉好 (MY_REPORTS / RECEIVED_REPORTS), 本组件只渲染; 详情抽屉纯只读。
import { computed, ref, shallowRef } from 'vue'
import { Paperclip } from 'lucide-vue-next'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import WorkReportDetailDrawer from '@/components/WorkReportDetailDrawer.vue'
import { useFilterRail, type FilterRailScopeItem } from '@/components/filterRailBridge'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { MY_REPORTS, RECEIVED_REPORTS, type WorkReportRow } from '@/data/report'

const props = defineProps<{
  mode: 'mine' | 'received'
  scopes?: FilterRailScopeItem[]
  activeScope?: string | null
  onSelectScope?: (key: string) => void
}>()

const rows = computed(() => (props.mode === 'received' ? RECEIVED_REPORTS : MY_REPORTS))
const listKeyword = shallowRef('')
const keywordFiltered = computed(() => {
  const q = listKeyword.value.trim().toLowerCase()
  if (!q) return rows.value
  return rows.value.filter((r) =>
    r.reporterName.toLowerCase().includes(q)
    || r.today.toLowerCase().includes(q)
    || r.plan.toLowerCase().includes(q),
  )
})
const detail = ref<WorkReportRow | null>(null)
const detailOpen = ref(false)

function openDetail(row: WorkReportRow): void {
  detail.value = row
  detailOpen.value = true
}

const page = shallowRef(1)
const pageSize = shallowRef(20)
const listActs = (): OaRowAct[] => [{ k: 'view', t: '查看', icon: 'eye' }]

const listCols = computed<OaCol<WorkReportRow>[]>(() => [
  { key: 'periodDate', title: '周期', width: 'w-[120px]', strong: true, filterType: 'date', text: (r) => r.periodDate || '—', tdClass: 'whitespace-nowrap' },
  ...(props.mode === 'received'
    ? [{ key: 'reporterName', title: '提交人', width: 'w-[120px]', filterType: 'enum' as const, text: (r: WorkReportRow) => r.reporterName || '—', tdClass: 'text-ink-2' }]
    : []),
  { key: 'today', title: '今日工作', filterType: 'text', text: (r) => r.today || '—', tdClass: 'max-w-[420px]' },
  { key: 'receivers', title: '汇报给', width: 'w-[220px]', filterType: 'multi', filterValues: (r) => r.receivers.map((u) => u.name) },
  { key: 'attachments', title: '附件', width: 'w-[90px]', num: true, filterType: 'num', text: (r) => (r.attachments.length ? String(r.attachments.length) : '—'), filterValue: (r) => (r.attachments.length ? r.attachments.length : null), tdClass: 'text-ink-2' },
  { key: 'updatedAt', title: '更新时间', width: 'w-[150px]', filterType: 'date', text: (r) => r.updatedAt || '—', tdClass: 'whitespace-nowrap text-[12.5px] text-ink-2' },
  { key: 'acts', title: '操作', type: 'actions', width: 'w-[80px]', acts: listActs },
])

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => keywordFiltered.value, () => listCols.value, {
  topFilterKey: () => [props.mode, listKeyword.value],
})

function resetListFilters(): void {
  listKeyword.value = ''
  clearColFilters()
}

const hasFilterRail = useFilterRail(computed(() => ({
  scopes: props.scopes,
  activeScope: props.activeScope,
  onSelectScope: props.onSelectScope,
  searchEnabled: true,
  search: listKeyword.value,
  searchPlaceholder: '提交人 / 今日工作 / 明日计划',
  onUpdateSearch: (v: string) => { listKeyword.value = v; page.value = 1 },
  cols: listCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
  onClearAll: resetListFilters,
})))

function defaultCompare(a: WorkReportRow, b: WorkReportRow): number {
  return b.periodDate.localeCompare(a.periodDate) || b.id.localeCompare(a.id)
}

function onListAct(row: WorkReportRow, key: string): void {
  if (key === 'view') openDetail(row)
}
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:search="listKeyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      header-filter
      :hide-top-bar="hasFilterRail"
      search-enabled
      search-placeholder="提交人 / 今日工作 / 明日计划"
      :cols="listCols"
      :rows="filteredRows"
      :conflict-cols="conflictCols"
      :facet-loader="facetLoader"
      :filter-epoch="filterEpoch"
      :default-compare="defaultCompare"
      :row-key="(r: WorkReportRow) => r.id"
      :row-click="openDetail"
      @act="onListAct"
      @reset="resetListFilters"
    >
      <template #empty>
        <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
          <Paperclip class="h-5 w-5 text-accent" />
        </div>
        <div class="mt-2.5 text-[13px] font-semibold text-ink">
          {{ mode === 'received' ? '还没有人给你汇报' : '你还没有提交过工作汇报' }}
        </div>
        <p
          v-if="mode === 'received'"
          class="mt-1 text-[12px] text-ink-3"
        >
          对方提交后这里会出现
        </p>
      </template>
      <template #cell-today="{ row }">
        <div class="truncate text-ink-2">
          {{ row.today }}
        </div>
        <div
          v-if="row.plan"
          class="truncate text-[12px] text-ink-3"
        >
          明日：{{ row.plan }}
        </div>
      </template>
      <template #cell-receivers="{ row }">
        <div class="flex flex-wrap gap-1">
          <span
            v-for="u in row.receivers"
            :key="u.id"
            class="tag-chip"
          >{{ u.name }}</span>
          <span
            v-if="!row.receivers.length"
            class="text-[12px] text-ink-3"
          >—</span>
        </div>
      </template>
    </ListPane>

    <WorkReportDetailDrawer
      v-model:open="detailOpen"
      :row="detail"
    />
  </div>
</template>
