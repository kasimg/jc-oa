<script setup lang="ts">
// 基地详情 /bases/:id — 基地优化 A: 真详情壳 (页头 + 概览签 + 任务签)。
// 钦定样板 (仓根模板映射表引用): 详情页概览照此 —— 概览签内容抽 BaseOverviewTab 子件
// (三栏: 左 col-span-2 = KvGrid 基础信息卡 + KpiStrip 指标卡, 右栏 = 最近任务/状态摘要),
// 父页不再 KpiStrip 与表格壳共现; 禁把筛选条与数据表塞进右栏。
// 任务签 = 原任务清单 (tab=byBase) 原样降级 (ListPane 一卡两段)。V233 开支汇总页签已随任务域去金额化退役。
// 维护基础信息 = act:base.edit (含改挂接组织, 后端 BASE-1041/1003/1004 闸)。
import { computed, shallowRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ClipboardList, LayoutDashboard, ListTodo, Pencil, RefreshCw } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useDetailHeader, useDetailRail, type DetailHeaderBadge } from '@/components/detailRailBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { KvRow } from '@/components/KvGrid.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import type { OaCol } from '@/components/OaTable.vue'
import BaseEditModal from './BaseEditModal.vue'
import BaseOverviewTab from './BaseOverviewTab.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { deptPathText, ensureOrgBoot } from '@/data/org'
import {
  BASE_ROWS, BASE_TASK_ROWS, BASE_TASK_STATES, baseStatusBadge, baseTaskStatusBadge,
  loadBaseTasks, loadBases, type BaseRow, type BaseTaskRow,
} from '@/data/base'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const baseId = String(route.params.id ?? '')
const busy = shallowRef(false)
const taskLoading = shallowRef(false)

const TABS = [
  { key: 'overview', label: '概览' },
  { key: 'tasks', label: '任务' },
] as const
const tab = shallowRef<'overview' | 'tasks'>('overview')

const row = computed(() => BASE_ROWS.find((r) => r.id === baseId) ?? null)
const canEdit = computed(() => auth.hasPoint(PT['base.edit']))

// ──── 概览 (KvGrid + KpiStrip + 右栏最近任务) ────
const deptText = computed(() => (row.value?.deptId ? deptPathText(row.value.deptId) : ''))

const baseKv = computed<KvRow[]>(() => [
  { k: '基地编码', v: row.value?.code || '—' },
  { k: '挂接组织', v: deptText.value || '未挂接', wide: true },
  { k: '状态', v: row.value?.statusText || '—' },
  { k: '基地经营核算', v: row.value?.operatingEnabled ? '已启用' : '未启用' },
  { k: '进行中任务', v: String(row.value?.runningTasks ?? 0) },
  { k: '备注', v: row.value?.remark || '—', wide: true },
])

const members = computed(() => BASE_TASK_ROWS.reduce((n, t) => n + t.memberCount, 0))
const runningCount = computed(() => BASE_TASK_ROWS.filter((t) => t.status === BASE_TASK_STATES.running).length)
const settledMonths = computed(() => BASE_TASK_ROWS.reduce((n, t) => n + t.settledMonths, 0))

const recentTasks = computed(() => [...BASE_TASK_ROWS]
  .sort((a, b) => Number(b.status === BASE_TASK_STATES.running) - Number(a.status === BASE_TASK_STATES.running))
  .slice(0, 5))

/** 任务概况指标 (概览签 BaseOverviewTab 吃 props 渲染, 数字仍在父页单源现算) */
const overviewKpis = computed<KpiStripItem[]>(() => [
  { label: '任务总数', value: BASE_TASK_ROWS.length },
  { label: '进行中', value: runningCount.value, tone: 'accent' },
  { label: '在册成员', value: members.value },
  { label: '已点结月数', value: settledMonths.value },
])

// ──── 任务签 (前端全量切片 + 表头合并排序筛选) ────
const taskKeyword = shallowRef('')
const page = shallowRef(1)
const pageSize = shallowRef(20)
const filteredTasks = computed(() => {
  const q = taskKeyword.value.trim()
  if (!q) return BASE_TASK_ROWS
  return BASE_TASK_ROWS.filter((t) =>
    t.title.includes(q) || t.projectName.includes(q) || t.leaderName.includes(q) || t.comboText.includes(q))
})

const taskCols: OaCol<BaseTaskRow>[] = [
  { key: 'title', title: '任务', strong: true, filterType: 'text' },
  { key: 'projectName', title: '项目', width: 'w-[130px]', filterType: 'enum', tdClass: 'text-ink-2' },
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
  { key: 'comboText', title: '计价组合', width: 'w-[180px]', filterType: 'enum', filterValue: (t) => t.comboText || '', tdClass: 'text-ink-2', text: (t) => t.comboText || '—' },
  { key: 'floorQty', title: '保底量/日', width: 'w-[110px]', num: true, filterType: 'num', filterValue: (t) => t.floorQty, sortValue: (t) => t.floorQty, tdClass: 'text-ink-2' },
  { key: 'memberCount', title: '在册成员', width: 'w-[110px]', num: true, filterType: 'num', filterValue: (t) => t.memberCount, sortValue: (t) => t.memberCount, tdClass: 'text-ink-2' },
  {
    key: 'op',
    title: '操作',
    width: 'w-[86px]',
    type: 'actions',
    acts: () => [{ k: 'view', t: '查看', icon: 'eye' }],
  },
]

const taskFilter = useTableHeaderFilter<BaseTaskRow>(() => filteredTasks.value, () => taskCols)

function clearTaskFilters(): void {
  taskKeyword.value = ''
  taskFilter.clearColFilters()
  page.value = 1
}

function onTaskAct(row: BaseTaskRow): void {
  openTask(row)
}

async function reload(): Promise<void> {
  if (busy.value) return
  busy.value = true
  await Promise.all([
    loadBases(),
    loadBaseTasks({ tab: 'byBase', projectCode: '', baseId, status: '' }),
  ])
  busy.value = false
}

/** 任务签单拉 (横幅重试与切签回访; 首拉含在 reload) */
async function reloadTasks(): Promise<void> {
  if (taskLoading.value) return
  taskLoading.value = true
  await loadBaseTasks({ tab: 'byBase', projectCode: '', baseId, status: '' })
  taskLoading.value = false
}

useKeepAliveRefresh(() => {
  void reload()
  void ensureOrgBoot().catch(() => {}) // 挂接组织路径 (概览 KvGrid) 吃组织树
})

function switchTab(next: 'overview' | 'tasks'): void {
  if (tab.value === next) return
  tab.value = next
  if (next === 'tasks') void reloadTasks()
}

function openTask(row: { id: string }): void {
  void router.push({
    path: `/base-task/${row.id}`,
    query: { from: 'base', baseId },
  })
}

/** 概览签最近任务点击 (BaseOverviewTab emit 行 id 回跳任务详情) */
function openTaskById(id: string): void {
  openTask({ id })
}

// ──── 维护基础信息 (含改挂接) ────
const editOpen = shallowRef(false)
const editRow = computed<BaseRow | null>(() => row.value)

useDetailHeader(computed(() => {
  const r = row.value
  const badges: DetailHeaderBadge[] = []
  if (r) {
    badges.push({ label: r.statusText, tone: baseStatusBadge(r.status) })
    if (r.operatingEnabled) badges.push({ label: '独立核算', tone: 'up' })
  }
  return {
    title: r?.baseName ?? '基地详情',
    backTo: '/bases',
    badges,
  }
}))

const hasDetailRail = useDetailRail(computed(() => ({
  items: [
    { name: 'base-detail:overview', title: '概览', shortLabel: '概览', icon: LayoutDashboard },
    { name: 'base-detail:tasks', title: '任务', shortLabel: '任务', icon: ListTodo },
  ],
  activeKey: tab.value,
  onSelect: (k: string) => switchTab(k === 'tasks' ? 'tasks' : 'overview'),
})))

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => (
  tab.value === 'tasks'
    ? {
      searchEnabled: true,
      search: taskKeyword.value,
      searchPlaceholder: '搜任务 / 项目 / 负责人…',
      onUpdateSearch: (v) => { taskKeyword.value = v; page.value = 1 },
      cols: taskCols,
      colFilters: taskFilter.colFilters.value,
      conflictCols: taskFilter.conflictCols.value,
      facetLoader: taskFilter.facetLoader,
      priorityCols: ['status', 'projectName'],
      onUpdateColFilters: (next) => { taskFilter.colFilters.value = next; page.value = 1 },
      onClearAll: clearTaskFilters,
    }
    : null
)))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = []
  if (auth.hasPoint(PT['basetask.member'])) {
    items.push({
      id: 'base-detail-fill',
      label: '填报总览',
      icon: ClipboardList,
      onClick: () => { void router.push('/base-fill') },
    })
  }
  if (canEdit.value) {
    items.push({
      id: 'base-detail-edit',
      label: '维护基础信息',
      icon: Pencil,
      onClick: () => { editOpen.value = true },
    })
  }
  items.push({
    id: 'base-detail-refresh',
    label: '刷新',
    icon: RefreshCw,
    disabled: busy.value,
    loading: busy.value,
    onClick: () => { void reload() },
  })
  return items
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader
      v-if="!hasDetailRail"
      :title="row?.baseName ?? '基地详情'"
      :subtitle="row ? `${row.code} · ${deptText || '未挂接组织'}` : undefined"
      back="/bases"
    >
      <!-- 页面级动作钉页头默认槽最右 (页面模板统一线刀3: ToolRow 退役, 显隐条件/词面/禁用语义原样) -->
      <button
        v-if="auth.hasPoint(PT['basetask.member'])"
        class="btn"
        @click="router.push('/base-fill')"
      >
        <ClipboardList class="h-4 w-4" />填报总览
      </button>
      <!-- 维护基础信息上提页头默认槽 (样式漏网清剿刀A: 原住概览签基础信息卡头) -->
      <button
        v-if="canEdit"
        class="btn"
        @click="editOpen = true"
      >
        <Pencil class="h-4 w-4" />维护基础信息
      </button>
      <button
        class="btn"
        :disabled="busy"
        @click="reload"
      >
        <RefreshCw
          class="h-4 w-4"
          :class="busy ? 'animate-spin' : ''"
        />刷新
      </button>
    </PageHeader>

    <OptionalPageTabs
      :enabled="!hasDetailRail"
      wrapper-class="flex min-h-0 flex-1 flex-col gap-4"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="switchTab"
    >
      <template v-if="tab === 'overview'">
        <DataLoadBanner
          tag="base"
          :retry="reload"
        />
        <DataLoadBanner
          tag="baseTask"
          :retry="reload"
        />

        <!-- 概览 = 看板形态 (抽子件 BaseOverviewTab, 消 KpiStrip 与表格壳同文件共现) -->
        <BaseOverviewTab
          :rec="row"
          :kv="baseKv"
          :kpis="overviewKpis"
          :recent-tasks="recentTasks"
          @open-task="openTaskById"
        />
      </template>

      <template v-else>
        <DataLoadBanner
          tag="baseTask"
          :retry="reloadTasks"
        />
        <!-- 任务签 (ListPane 一卡两段, 无筛选签从表格开始; 分页/行点击经 $attrs 透传 OaTable) -->
        <ListPane
          v-model:search="taskKeyword"
          v-model:page="page"
          v-model:page-size="pageSize"
          v-model:col-filters="taskFilter.colFilters.value"
          :hide-top-bar="hasFilterRail"
          header-filter
          search-enabled
          search-placeholder="搜任务 / 项目 / 负责人…"
          :cols="taskCols"
          :rows="filteredTasks"
          :row-key="(t: BaseTaskRow) => t.id"
          :row-click="openTask"
          empty-text="该基地还没有任务"
          @reset="clearTaskFilters"
          @act="onTaskAct"
        >
          <template #empty>
            <span v-if="!busy">该基地还没有任务</span>
          </template>
        </ListPane>
      </template>
    </OptionalPageTabs>

    <BaseEditModal
      v-model:open="editOpen"
      :edit-id="baseId"
      :row="editRow"
    />
  </div>
</template>
