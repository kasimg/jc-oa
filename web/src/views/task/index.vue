<script setup lang="ts">
// 任务中心 /tasks — 契约照 server com.jc.oa.task (V188/V189)
// 一个菜单三页签 (我收到的/我发起的/全部任务), 数据只吃 GET /api/tasks 一支端点:
// 行集 + 三张统计数一次返回, 逾期/临期/批内进度/提醒文案全由服务端算好 (前端不比时间)。
// 筛选走服务端 (tab/status/keyword), 口径只在服务端一处。
// 全部任务 = 管理视图, 需功能点 task.manage (无点后端 TASK-1015), 不持点连页签都不渲染;
// 管理视图只读, 完成/撤回回到对应当事人页签操作 (动作归属由后端当事人闸最终判定)。
// 写动作全走 coding-write-modal 钦定壳 + submitWithToast, data 层写后按最近查询态自拉 (D4①)。
// 消息中心深链 /tasks?focus=<id>: 当前页签找不到就去「我发起的」再找一次, 找到翻页滚到位, 找不到吐一句人话。
import { computed, nextTick, ref, shallowRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ClipboardList, Plus, RefreshCw } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useFilterRail } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import TaskCreateDrawer from './TaskCreateDrawer.vue'
import TaskDetailDrawer from './TaskDetailDrawer.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useSelfQueryWatch } from '@/composables/useSelfQueryWatch'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  TASK_ROWS, TASK_TABS, TASK_VIEWS,
  batchText, dueMark, focusIdOf, isRunning, loadTasks, priorityTone, statusBadge,
  type TaskRow,
} from '@/data/task'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const auth = useAuthStore()
/** 「全部任务」页签 = 管理视图, 持点才出现 (权限页可配; 真闸在后端 TASK-1015) */
const canManageAll = computed(() => auth.hasPoint(PT['task.manage']))
const tabs = computed(() => TASK_TABS.filter((t) => t.key !== TASK_VIEWS.all || canManageAll.value))

const tab = ref<string>(TASK_VIEWS.recv)
const keyword = ref('')
const busy = ref(false)
const page = shallowRef(1)
const pageSize = shallowRef(20)

function currentQuery(): { view: string, status: string, keyword: string } {
  return { view: tab.value, status: '', keyword: '' }
}

/** 手动重拉/筛选共用一条路 (失败已由 data 层挂 DataLoadBanner, 这里不重复弹) */
async function reload(): Promise<void> {
  if (busy.value) return
  busy.value = true
  await loadTasks(currentQuery())
  busy.value = false
}

// 任务表 (表头合并排序筛选 + 交叉分面): 三签共用一表, 「发起人/目标人」列头随签走 computed 列配置
const taskActs = (r: TaskRow): OaRowAct[] => [
  { k: 'view', t: isRunning(r) && tab.value !== TASK_VIEWS.all ? '去处理' : '查看', icon: 'flag' },
]
const taskCols = computed<OaCol<TaskRow>[]>(() => [
  { key: 'title', title: '任务', filterType: 'text', filterValue: (r) => r.title, tdClass: 'max-w-[380px]' },
  { key: 'priority', title: '紧急程度', width: 'w-[86px]', filterType: 'enum', filterValue: (r) => r.priorityText, sortValue: (r) => r.priority },
  { key: 'who', title: tab.value === TASK_VIEWS.recv ? '发起人' : '目标人', width: 'w-[150px]', filterType: 'enum', filterValue: (r) => (tab.value === TASK_VIEWS.recv ? (r.initiatorName || '') : (r.assigneeName || '')), tdClass: 'text-ink-2' },
  { key: 'dueAt', title: '期望完成', width: 'w-[170px]', filterType: 'date', filterValue: (r) => r.dueAt || '', tdClass: 'whitespace-nowrap' },
  { key: 'status', title: '状态', width: 'w-[90px]', type: 'badge', filterType: 'enum', filterValue: (r) => r.statusText, text: (r) => r.statusText, tone: (r) => statusBadge(r.status) },
  { key: 'createdAt', title: '发起时间', width: 'w-[150px]', filterType: 'date', filterValue: (r) => r.createdAt || '', text: (r) => r.createdAt || '—', tdClass: 'whitespace-nowrap text-[12.5px] text-ink-2' },
  { key: 'acts', title: '操作', type: 'actions', width: 'w-[86px]', acts: taskActs },
])
function onTaskAct(r: TaskRow, key: string): void {
  if (key === 'view') openDetail(r)
}

const baseTaskRows = computed(() => {
  const q = keyword.value.trim()
  if (!q) return TASK_ROWS
  return TASK_ROWS.filter((r) =>
    r.title.includes(q) || r.description.includes(q)
    || r.initiatorName.includes(q) || r.assigneeName.includes(q) || r.assigneeDept.includes(q))
})

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  hasActiveColFilters,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseTaskRows.value, () => taskCols.value, {
  topFilterKey: () => [tab.value, keyword.value],
})

function clearFilter(): void {
  keyword.value = ''
  clearColFilters()
}

function switchTab(next: string): void {
  if (tab.value === next || !tabs.value.some((t) => t.key === next)) return
  tab.value = next
  page.value = 1
  void reload()
}

// ──── 深链聚焦 (?focus=<id> & ?tab=/?sub=<view>) ────
const route = useRoute()
const router = useRouter()
const focusId = ref('')
let landing = false

function parseTaskTab(raw: unknown): string | null {
  const value = Array.isArray(raw) ? raw[0] : raw
  const text = typeof value === 'string' ? value : ''
  return tabs.value.some((t) => t.key === text) ? text : null
}

function applyQueryTab(): void {
  const next = parseTaskTab(route.query.tab ?? route.query.sub)
  if (next && next !== tab.value) tab.value = next
}

function indexOf(id: string): number {
  return TASK_ROWS.findIndex((r) => r.id === id)
}

async function landFocus(): Promise<void> {
  // 自域守卫: 失活期 watch 照常触发, 别页的 ?focus= (如 /kbfiles 复制链接) 会被当成本页深链,
  // 找不到就抹掉别人 query 并弹错 (2026-11-16 与 settle 同根因)
  if (route.name !== 'task') return
  if (landing) return
  landing = true
  try {
    applyQueryTab()
    const id = focusIdOf(route.query)
    if (!id) {
      await reload()
      return
    }
    focusId.value = id
    await loadTasks(currentQuery())
    // 消息中心的完成/撤回通知可能落在「我发起的」—— 当前页签找不到就去那边再找一次
    if (indexOf(id) < 0 && tab.value === TASK_VIEWS.recv) {
      tab.value = TASK_VIEWS.init
      await loadTasks(currentQuery())
      if (indexOf(id) < 0) {
        tab.value = TASK_VIEWS.recv
        await loadTasks(currentQuery())
      }
    }
    const idx = indexOf(id)
    if (idx < 0) {
      focusId.value = ''
      void router.replace({ query: {} })
      toast('这条任务可能已被撤回，或不在你当前能看到的范围', 'err')
      return
    }
    page.value = Math.floor(idx / pageSize.value) + 1
    void router.replace({ query: {} })
    void nextTick(() => {
      document.querySelector(`[data-taskfocus="${CSS.escape(id)}"]`)?.scrollIntoView({ block: 'center' })
    })
  } finally {
    landing = false
  }
}

// KeepAlive 每次露面重拉 (含首启, 不双请求) + 滚动随签存/恢复
useKeepAliveRefresh(() => void landFocus())
// 页签缓存期间再点一条消息深链: 路由 query 变了但组件不会重新激活, 靠这只看门
useSelfQueryWatch('task', () => route.query, (q) => {
  if (focusIdOf(q)) {
    void landFocus()
    return
  }
  const next = parseTaskTab(q.tab ?? q.sub)
  if (next && next !== tab.value) switchTab(next)
})

// ──── 抽屉 ────
const createOpen = ref(false)
const detailOpen = ref(false)
const detailId = ref('')
const detailRow = computed(() => TASK_ROWS.find((r) => r.id === detailId.value) ?? null)
const detailCanComplete = computed(() => !!detailRow.value && tab.value === TASK_VIEWS.recv && isRunning(detailRow.value))
const detailCanManage = computed(() => !!detailRow.value && tab.value === TASK_VIEWS.init && isRunning(detailRow.value))

function openDetail(row: TaskRow): void {
  detailId.value = row.id
  detailOpen.value = true
}

const filterDirty = computed(() => hasActiveColFilters.value || !!keyword.value)

function shortLabelOf(key: string, fallback: string): string {
  if (key === TASK_VIEWS.recv) return '收到'
  if (key === TASK_VIEWS.init) return '发起'
  if (key === TASK_VIEWS.all) return '全部'
  return fallback
}

const hasFilterRail = useFilterRail(computed(() => ({
  scopes: tabs.value.map((t) => ({
    key: t.key,
    label: t.label,
    shortLabel: shortLabelOf(t.key, t.label),
  })),
  activeScope: tab.value,
  onSelectScope: switchTab,
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜标题 / 说明 / 双方姓名…',
  onUpdateSearch: (v: string) => { keyword.value = v; page.value = 1 },
  cols: taskCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
  onClearAll: clearFilter,
})))

useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'task-refresh',
    label: '刷新',
    icon: RefreshCw,
    disabled: busy.value,
    onClick: () => { void reload() },
  },
  {
    id: 'task-create',
    label: '发起任务',
    icon: Plus,
    primary: true,
    onClick: () => { createOpen.value = true },
  },
]))

/** 空态文案随页签 / 筛选变化 (说清楚为什么空, 比一句「暂无数据」有用) */
const emptyTitle = computed(() => {
  if (filterDirty.value) return '当前筛选下没有匹配的任务'
  if (tab.value === TASK_VIEWS.init) return '你还没有下发过任务'
  if (tab.value === TASK_VIEWS.all) return '还没有任何任务'
  return '现在没有派给你的任务'
})
</script>

<template>
  <!-- 刀3批5 视口帽: 页根 page-bounded + PageTabs bounded 收缩链, 列表卡 flex-1 内滚, 筛选钉住 -->
  <div class="page-bounded">
    <!-- 动作宿主 (2026-11-17 页面模板统一): 页面级动作进标题行右侧默认槽, 钉最右;
         「刷新」保留 (本域无实时通道, 露面重拉之外没有别的入水口; 常驻 page-bounded 期间手动补拉仍是唯一途径) -->
    <PageHeader
      v-if="!hasFilterRail"
      title="任务中心"
    >
      <button
        class="btn ghost"
        :disabled="busy"
        @click="reload"
      >
        <RefreshCw class="mr-1 h-3.5 w-3.5" />刷新
      </button>
      <button
        class="btn primary"
        @click="createOpen = true"
      >
        <Plus class="mr-1 h-3.5 w-3.5" />发起任务
      </button>
    </PageHeader>

    <DataLoadBanner
      tag="task"
      :retry="() => loadTasks(currentQuery())"
    />

    <OptionalPageTabs
      :enabled="!hasFilterRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="tabs"
      :active="tab"
      bounded
      @select="switchTab"
    >
      <div class="flex min-h-0 flex-1 flex-col">
        <ListPane
          v-model:search="keyword"
          v-model:col-filters="colFilters"
          v-model:sort="sort"
          v-model:page="page"
          v-model:page-size="pageSize"
          header-filter
          :hide-top-bar="hasFilterRail"
          search-enabled
          search-placeholder="搜标题 / 说明 / 双方姓名…"
          :cols="taskCols"
          :rows="filteredRows"
          :facet-loader="facetLoader"
          :conflict-cols="conflictCols"
          :filter-epoch="filterEpoch"
          :row-key="(r: TaskRow) => r.id"
          :row-click="openDetail"
          :row-class="(r: TaskRow) => (r.id === focusId ? 'bg-accent-soft/60' : '')"
          @reset="clearFilter"
          @act="onTaskAct"
        >
          <template #empty>
            <template v-if="!busy">
              <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
                <ClipboardList class="h-5 w-5 text-accent" />
              </div>
              <div class="mt-2.5 text-[13px] font-semibold text-ink">
                {{ emptyTitle }}
              </div>
            </template>
          </template>
          <template #cell-title="{ row }">
            <div
              class="flex items-center gap-1.5"
              :data-taskfocus="row.id"
            >
              <span
                v-oa-tip="row.title"
                class="truncate font-semibold text-ink"
              >{{ row.title }}</span>
              <span
                v-if="row.self"
                class="tag-chip shrink-0"
              >我自己</span>
              <span
                v-if="batchText(row)"
                class="tag-chip shrink-0"
              >{{ batchText(row) }}</span>
            </div>
            <div
              v-if="row.description"
              v-oa-tip="row.description"
              class="mt-0.5 truncate text-[12px] text-ink-3"
            >
              {{ row.description }}
            </div>
          </template>
          <template #cell-priority="{ row }">
            <span
              class="text-[12.5px] font-semibold"
              :class="priorityTone(row.priority) === 'down' ? 'text-down' : priorityTone(row.priority) === 'warn' ? 'text-warn' : 'text-ink-2'"
            >{{ row.priorityText }}</span>
          </template>
          <template #cell-who="{ row }">
            <div class="truncate">
              {{ tab === TASK_VIEWS.recv ? (row.initiatorName || '—') : (row.assigneeName || '—') }}
            </div>
            <div
              v-if="tab !== TASK_VIEWS.recv && row.assigneeDept"
              class="truncate text-[11.5px] text-ink-3"
            >
              {{ row.assigneeDept }}
            </div>
          </template>
          <template #cell-dueAt="{ row }">
            <div class="text-ink-2">
              {{ row.dueAt || '未设置' }}
            </div>
            <span
              v-if="dueMark(row)"
              class="badge mt-0.5"
              :class="dueMark(row) === '逾期' ? 'down' : 'warn'"
            >{{ dueMark(row) }}</span>
          </template>
        </ListPane>
      </div>
    </OptionalPageTabs>

    <TaskCreateDrawer v-model:open="createOpen" />
    <TaskDetailDrawer
      v-model:open="detailOpen"
      :task-id="detailId"
      :can-complete="detailCanComplete"
      :can-manage="detailCanManage"
    />
  </div>
</template>
