<script setup lang="ts">
// 基地任务总表 (基地优化 A: /bases 第二页签) — 全量任务平铺, 仿项目列表形态
// (ListPane 一卡两段: 搜索 + 三 OaSelect 筛选 + OaTable)。数据 = GET /api/base/tasks?tab=byProject
// (项目号留空 = 全量), 筛选全在前端做 (量级小, 避免每次筛选一发请求)。
// 行点击进任务详情。刷新钮住父页 /bases 页头 #tab-actions (defineExpose reload 把手, 照 mine 考勤签先例)。
import { computed, onMounted, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  BASE_TASK_ROWS, BASE_TASK_VIEWS, baseTaskStatusBadge, loadBaseTasks,
  type BaseTaskRow,
} from '@/data/base'

const router = useRouter()
const busy = shallowRef(false)
const keyword = shallowRef('')
const page = shallowRef(1)
const pageSize = shallowRef(20)

const baseFiltered = computed(() => {
  const kw = keyword.value.trim()
  if (!kw) return [...BASE_TASK_ROWS]
  return BASE_TASK_ROWS.filter((t) =>
    t.title.includes(kw) || t.projectName.includes(kw) || t.baseName.includes(kw) || t.leaderName.includes(kw))
})

const taskCols: OaCol<BaseTaskRow>[] = [
  { key: 'title', title: '任务', strong: true, filterType: 'text' },
  { key: 'projectName', title: '项目', width: 'w-[150px]', filterType: 'enum', tdClass: 'text-ink-2' },
  { key: 'baseName', title: '基地', width: 'w-[130px]', filterType: 'enum', tdClass: 'text-ink-2' },
  {
    key: 'status',
    title: '状态',
    width: 'w-[90px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (t) => t.statusText,
    text: (t) => t.statusText,
    tone: (t) => baseTaskStatusBadge(t.status),
  },
  { key: 'leaderName', title: '负责人', width: 'w-[110px]', filterType: 'enum', filterValue: (t) => t.leaderName || '', tdClass: 'text-ink-2', text: (t) => t.leaderName || '—' },
  { key: 'comboText', title: '计价组合', width: 'w-[170px]', filterType: 'enum', filterValue: (t) => t.comboText || '', tdClass: 'text-ink-2', text: (t) => t.comboText || '—' },
  { key: 'floorQty', title: '保底量/日', width: 'w-[110px]', num: true, filterType: 'num', filterValue: (t) => t.floorQty, sortValue: (t) => t.floorQty, tdClass: 'text-ink-2' },
  { key: 'memberCount', title: '在册成员', width: 'w-[100px]', num: true, filterType: 'num', filterValue: (t) => t.memberCount, sortValue: (t) => t.memberCount, tdClass: 'text-ink-2' },
]

const taskFilter = useTableHeaderFilter<BaseTaskRow>(() => baseFiltered.value, () => taskCols)

function clearFilters(): void {
  keyword.value = ''
  taskFilter.clearColFilters()
  page.value = 1
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜任务 / 项目 / 基地 / 负责人…',
  onUpdateSearch: (v) => { keyword.value = v; page.value = 1 },
  cols: taskCols,
  colFilters: taskFilter.colFilters.value,
  conflictCols: taskFilter.conflictCols.value,
  facetLoader: taskFilter.facetLoader,
  priorityCols: ['status', 'baseName', 'projectName'],
  onUpdateColFilters: (next) => { taskFilter.colFilters.value = next; page.value = 1 },
  onClearAll: clearFilters,
})))

async function reload(): Promise<void> {
  if (busy.value) return
  busy.value = true
  await loadBaseTasks({ tab: BASE_TASK_VIEWS.byProject, projectCode: '', baseId: '', status: '' })
  busy.value = false
}

// 切签即挂载 (父层 v-else), 首拉走 onMounted; KeepAlive 露面回访的重拉由父层调台账函数
onMounted(() => {
  void reload()
})

function onRow(row: BaseTaskRow): void {
  void router.push({ path: `/base-task/${row.id}`, query: { from: 'bases' } })
}

/** 面板动作把手 (ToolRow 退役, 刀3): 「刷新」钮住 /bases 页头 #tab-actions, 重拉逻辑留本面板 */
export interface BaseTaskListHandle { reload(): void }
defineExpose<BaseTaskListHandle>({ reload })
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-4">
    <DataLoadBanner
      tag="baseTask"
      :retry="reload"
    />

    <!-- 一卡两段 (表头合并排序筛选 + 极简顶栏搜索) -->
    <ListPane
      v-model:search="keyword"
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:col-filters="taskFilter.colFilters.value"
      :hide-top-bar="hasFilterRail"
      header-filter
      search-enabled
      search-placeholder="搜任务 / 项目 / 基地 / 负责人…"
      :cols="taskCols"
      :rows="baseFiltered"
      :row-key="(t: BaseTaskRow) => t.id"
      :row-click="onRow"
      empty-text="还没有基地任务"
      @reset="clearFilters"
    >
      <!-- 拉取中不显空态词面 (原 v-if !busy 抑制) -->
      <template #empty>
        <span v-if="!busy">还没有基地任务</span>
      </template>
    </ListPane>
  </div>
</template>
