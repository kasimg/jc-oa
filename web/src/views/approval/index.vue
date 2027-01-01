<script setup lang="ts">
// 审批中心 /approval — 契约照 server com.jc.oa.hros.approval 实装
// 五页签 (待我审批/我发起/已处理/流程设计/审批记录): 前三页签走 GET /api/approval/todo|mine|handled
// 服务端分页 + /facets 交叉分面懒加载 + 单列三态排序 + 单行融合极简顶栏。
// 写动作全走 coding-write-modal + submitWithToast, APR-1xxx 拒因原句单源后端、toast 上屏。
// 单据写成功后 data 层按最近 query 全量重拉三表 + 计数, 视图零接线。
import { computed, onMounted, ref, shallowRef, watch } from 'vue'
import { Download, Plus } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import FlowRecPanel from '@/components/FlowRecPanel.vue'
import ApprovalDetailDrawer from '@/components/ApprovalDetailDrawer.vue'
import ApprovalFlowDesigner from '@/components/ApprovalFlowDesigner.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useSubTabs } from '@/components/subTabsBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import {
  APPROVAL_HANDLED, APPROVAL_MINE, APPROVAL_STATES, APPROVAL_TODO,
  approvalActionLabel, approvalStatusLabel, dateRangeText, ensureApprovalBoot,
  formTypeFilterLabel, loadApprovalFlowDefs, loadHandledPage, loadMinePage,
  loadTodoPage, queryApprovalHandledFacets, queryApprovalMineFacets,
  queryApprovalTodoFacets, statusBadge, urgeApproval, type ApprovalRow,
} from '@/data/approval'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { submitWithToast, toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const auth = useAuthStore()
/** 管理员管理视角判据 (补录点 = admin 基线独占, admin 走 * 通配): 补录入口与全局列表范围共用 */
const adminSession = computed(() => auth.hasPoint(PT['approval.form.backfill']))

const TABS = [
  { key: 'todo', label: '待我审批' },
  { key: 'mine', label: '我发起的' },
  { key: 'handled', label: '已处理' },
  { key: 'design', label: '流程设计' },
  { key: 'flowrec', label: '审批记录' },
] as const
type TabKey = typeof TABS[number]['key']

const MINE_SCOPE_OPTIONS = [
  { value: 'mine', label: '我发起的' },
  { value: 'all', label: '全部人员' },
] as const

const tab = ref<TabKey>('todo')
const todoKw = shallowRef('')
const mineKw = shallowRef('')
const handledKw = shallowRef('')
const mineScope = shallowRef<'mine' | 'all'>('mine')

function onReadError(e: unknown): void {
  toast(e instanceof Error && e.message ? e.message : '读取审批列表失败，请重试', 'err')
}

function rowIdOf(r: ApprovalRow): string {
  return r.id
}

function handledKeyOf(r: (typeof APPROVAL_HANDLED.rows)[number]): string {
  return r.form.id + r.actedAt
}

// ──── 三签列配置 (与 ApprovalFilterRegistry 1:1 对齐；字段 ACL 隐列自动剔除) ────

const todoCols: OaCol<ApprovalRow>[] = [
  { key: 'formTypeText', title: '类型', strong: true, filterType: 'enum', filterLabel: formTypeFilterLabel, aclFields: ['formTypeText', 'formType'] },
  { key: 'reason', title: '申请事由', filterType: 'text', text: (r) => r.reason || '—', tip: (r) => r.reason, tdClass: 'max-w-[320px] truncate', aclFields: ['reason'] },
  { key: 'applicantName', title: '发起人', filterType: 'enum', text: (r) => r.applicantName || '—', aclFields: ['applicantName', 'applicantUserId'] },
  { key: 'dateRange', title: '日期', filterType: 'date', text: (r) => dateRangeText(r), aclFields: ['dateRange', 'startDate', 'endDate'] },
  { key: 'createdAt', title: '提交时间', filterType: 'date', text: (r) => r.createdAt || '—', aclFields: ['createdAt'] },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [{ k: 'review', t: '审批处理', icon: 'clipboardCheck', primary: true }],
  },
]

const mineCols = computed<OaCol<ApprovalRow>[]>(() => [
  { key: 'formTypeText', title: '类型', strong: true, filterType: 'enum', filterLabel: formTypeFilterLabel, aclFields: ['formTypeText', 'formType'] },
  { key: 'reason', title: '申请事由', filterType: 'text', text: (r) => r.reason || '—', tip: (r) => r.reason, tdClass: 'max-w-[320px] truncate', aclFields: ['reason'] },
  ...(mineScope.value === 'all'
    ? [{ key: 'applicantName', title: '发起人', filterType: 'enum' as const, text: (r: ApprovalRow) => r.applicantName || '—', aclFields: ['applicantName', 'applicantUserId'] }]
    : []),
  { key: 'dateRange', title: '日期', filterType: 'date', text: (r) => dateRangeText(r), aclFields: ['dateRange', 'startDate', 'endDate'] },
  { key: 'status', title: '状态', type: 'badge', filterType: 'enum', filterLabel: approvalStatusLabel, text: (r) => r.statusText, tone: (r) => statusBadge(r.status), aclFields: ['status', 'statusText'] },
  { key: 'createdAt', title: '提交时间', filterType: 'date', text: (r) => r.createdAt || '—', aclFields: ['createdAt'] },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: (r) => [
      ...(r.status === APPROVAL_STATES.running ? ([{ k: 'urge', t: '催办', icon: 'bell' }] as OaRowAct[]) : []),
      ...(r.status === APPROVAL_STATES.rejected ? ([{ k: 'resubmit', t: '重新提交', icon: 'send', primary: true }] as OaRowAct[]) : []),
      { k: 'view', t: r.status === APPROVAL_STATES.running ? '查看 / 撤销' : '查看', icon: 'eye' },
    ],
  },
])

type HandledRow = (typeof APPROVAL_HANDLED.rows)[number]

const handledCols: OaCol<HandledRow>[] = [
  { key: 'formTypeText', title: '类型', strong: true, filterType: 'enum', filterLabel: formTypeFilterLabel, text: (r) => r.form.formTypeText, aclFields: ['formTypeText', 'formType'] },
  { key: 'reason', title: '申请事由', filterType: 'text', text: (r) => r.form.reason || '—', tip: (r) => r.form.reason, tdClass: 'max-w-[260px] truncate', aclFields: ['reason'] },
  { key: 'applicantName', title: '发起人', filterType: 'enum', text: (r) => r.form.applicantName || '—', aclFields: ['applicantName', 'applicantUserId'] },
  { key: 'status', title: '单据状态', type: 'badge', filterType: 'enum', filterLabel: approvalStatusLabel, text: (r) => r.form.statusText, tone: (r) => statusBadge(r.form.status), aclFields: ['status', 'statusText'] },
  { key: 'actionText', title: '我的动作', filterType: 'enum', filterLabel: approvalActionLabel, text: (r) => r.actionText || '—', aclFields: ['action', 'actionText'] },
  { key: 'comment', title: '当时意见', filterType: 'text', text: (r) => r.comment || '—', tip: (r) => r.comment, tdClass: 'max-w-[200px] truncate', aclFields: ['comment'] },
  { key: 'actedAt', title: '处理时间', filterType: 'date', text: (r) => r.actedAt || '—', aclFields: ['actedAt'] },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: () => [{ k: 'view', t: '查看', icon: 'eye' }],
  },
]

// ──── 服务端分页表头筛选协作器（三签各自维护筛选与排序态） ────

const todoState = useServerTableFilter<ApprovalRow>({
  cols: () => todoCols,
  total: () => APPROVAL_TODO.total,
  hiddenColumns: () => APPROVAL_TODO.hiddenColumns,
  topFilterKey: () => todoKw.value,
  loadPage: async (q) => {
    await loadTodoPage({ kw: todoKw.value, colFilters: q.colFilters, sort: q.sort, page: q.page, size: q.pageSize })
    todoState.seedLabels('applicantName', APPROVAL_TODO.rows
      .filter((r) => r.applicantUserId && r.applicantName)
      .map((r) => [r.applicantUserId, r.applicantName] as const))
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryApprovalTodoFacets({ kw: todoKw.value }, colKey, kw, activeFilters),
  onError: onReadError,
})

const mineState = useServerTableFilter<ApprovalRow>({
  cols: () => mineCols.value,
  total: () => APPROVAL_MINE.total,
  hiddenColumns: () => APPROVAL_MINE.hiddenColumns,
  topFilterKey: () => [mineKw.value, mineScope.value],
  loadPage: async (q) => {
    await loadMinePage({
      kw: mineKw.value,
      all: mineScope.value === 'all',
      colFilters: q.colFilters,
      sort: q.sort,
      page: q.page,
      size: q.pageSize,
    })
    mineState.seedLabels('applicantName', APPROVAL_MINE.rows
      .filter((r) => r.applicantUserId && r.applicantName)
      .map((r) => [r.applicantUserId, r.applicantName] as const))
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryApprovalMineFacets({ kw: mineKw.value, all: mineScope.value === 'all' }, colKey, kw, activeFilters),
  onError: onReadError,
})

const handledState = useServerTableFilter<HandledRow>({
  cols: () => handledCols,
  total: () => APPROVAL_HANDLED.total,
  hiddenColumns: () => APPROVAL_HANDLED.hiddenColumns,
  topFilterKey: () => handledKw.value,
  loadPage: async (q) => {
    await loadHandledPage({ kw: handledKw.value, colFilters: q.colFilters, sort: q.sort, page: q.page, size: q.pageSize })
    handledState.seedLabels('applicantName', APPROVAL_HANDLED.rows
      .filter((r) => r.form.applicantUserId && r.form.applicantName)
      .map((r) => [r.form.applicantUserId, r.form.applicantName] as const))
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryApprovalHandledFacets({ kw: handledKw.value }, colKey, kw, activeFilters),
  onError: onReadError,
})

// 切回「我发起的」时清掉仅「全部人员」视角存在的发起人列条件，避免不可见条件残留
watch(mineScope, (next) => {
  if (next !== 'all') {
    if ('applicantName' in mineState.colFilters.value) {
      const nextFilters = { ...mineState.colFilters.value }
      delete nextFilters.applicantName
      mineState.colFilters.value = nextFilters
    }
    if (mineState.sort.value.key === 'applicantName') {
      mineState.sort.value = { key: '', dir: '' }
    }
  }
}, { flush: 'sync' })

async function reload(): Promise<void> {
  if (tab.value === 'todo') await todoState.reload()
  else if (tab.value === 'mine') await mineState.reload()
  else if (tab.value === 'handled') await handledState.reload()
}

onMounted(() => {
  void ensureApprovalBoot()
})

let approvalSeen = false
useKeepAliveRefresh(() => {
  if (!approvalSeen) {
    approvalSeen = true
    return
  }
  void ensureApprovalBoot()
  const t = tab.value
  if (t === 'todo' || t === 'mine' || t === 'handled') void reload()
})

function switchTab(next: TabKey): void {
  if (tab.value === next) return
  tab.value = next
  if (next === 'design') void loadApprovalFlowDefs()
  else if (next !== 'flowrec') void reload()
}

function resetTodo(): void {
  todoKw.value = ''
  todoState.clearColFilters()
}

function resetMine(): void {
  mineKw.value = ''
  mineState.clearColFilters()
}

function resetHandled(): void {
  handledKw.value = ''
  handledState.clearColFilters()
}

// ──── 详情抽屉与行动作接线 ────
const detailOpen = ref(false)
const detailId = ref('')
const detailCanReview = ref(false)
const detailCanUndo = ref(false)

function openDetail(row: ApprovalRow, canReview: boolean, canUndo: boolean): void {
  detailId.value = row.id
  detailCanReview.value = canReview
  detailCanUndo.value = canUndo
  detailOpen.value = true
}

function openMineDetail(row: ApprovalRow): void {
  openDetail(row, false, row.status === APPROVAL_STATES.running)
}

const applyOpen = ref(false)
const resubmitRow = ref<ApprovalRow | null>(null)

async function doUrge(row: ApprovalRow): Promise<void> {
  await submitWithToast(() => urgeApproval(row.id), '已催办，当前审批人会收到站内提醒')
}

function openResubmit(row: ApprovalRow): void {
  resubmitRow.value = row
  applyOpen.value = true
}

watch(applyOpen, (v) => {
  if (!v) resubmitRow.value = null
})

function onTodoAct(row: ApprovalRow, key: string): void {
  if (key === 'review') openDetail(row, true, false)
}

function onTodoRowClick(row: ApprovalRow): void {
  onTodoAct(row, 'review')
}

function onMineAct(row: ApprovalRow, key: string): void {
  if (key === 'urge') void doUrge(row)
  else if (key === 'resubmit') openResubmit(row)
  else if (key === 'view') openMineDetail(row)
}

function onMineRowClick(row: ApprovalRow): void {
  openMineDetail(row)
}

function onHandledAct(row: HandledRow, key: string): void {
  if (key === 'view') openDetail(row.form, false, false)
}

function onHandledRowClick(row: HandledRow): void {
  onHandledAct(row, 'view')
}

interface FlowRecHandle { exportRecs: () => void }
const flowRecRef = shallowRef<FlowRecHandle | null>(null)

interface DesignerHandle { openCreateFlow: () => void; listMode: boolean }
const designerRef = shallowRef<DesignerHandle | null>(null)

const lastDocScope = shallowRef<'todo' | 'mine' | 'handled'>('todo')
watch(tab, (next) => {
  if (next === 'todo' || next === 'mine' || next === 'handled') lastDocScope.value = next
})

const hasSubTabsRail = useSubTabs(computed(() => [
  {
    name: 'approval:docs',
    title: '审批单据',
    shortLabel: '单据',
    active: tab.value === 'todo' || tab.value === 'mine' || tab.value === 'handled',
    onSelect: () => switchTab(lastDocScope.value),
  },
  {
    name: 'approval:design',
    title: '流程设计',
    shortLabel: '流程',
    active: tab.value === 'design',
    onSelect: () => switchTab('design'),
  },
  {
    name: 'approval:flowrec',
    title: '审批记录',
    shortLabel: '记录',
    active: tab.value === 'flowrec',
    onSelect: () => switchTab('flowrec'),
  },
]))

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => {
  if (tab.value === 'design' || tab.value === 'flowrec') return null
  const scopes = [
    { key: 'todo', label: '待我审批', shortLabel: '待办' },
    { key: 'mine', label: '我发起的', shortLabel: '我发' },
    { key: 'handled', label: '已处理', shortLabel: '已办' },
  ]
  const onSelectScope = (key: string) => {
    if (key === 'todo' || key === 'mine' || key === 'handled') switchTab(key)
  }
  if (tab.value === 'todo') {
    return {
      scopes,
      activeScope: 'todo',
      onSelectScope,
      searchEnabled: true,
      search: todoKw.value,
      searchPlaceholder: '搜索单号 / 事由 / 发起人…',
      onUpdateSearch: (v: string) => { todoKw.value = v },
      cols: todoState.visibleCols.value,
      colFilters: todoState.colFilters.value,
      conflictCols: todoState.conflictCols.value,
      facetLoader: todoState.facetLoader,
      onUpdateColFilters: (next) => { todoState.colFilters.value = next },
      onClearAll: resetTodo,
    }
  }
  if (tab.value === 'mine') {
    return {
      scopes,
      activeScope: 'mine',
      onSelectScope,
      searchEnabled: true,
      search: mineKw.value,
      searchPlaceholder: '搜索单号 / 事由 / 发起人…',
      onUpdateSearch: (v: string) => { mineKw.value = v },
      cols: mineState.visibleCols.value,
      colFilters: mineState.colFilters.value,
      conflictCols: mineState.conflictCols.value,
      facetLoader: mineState.facetLoader,
      onUpdateColFilters: (next) => { mineState.colFilters.value = next },
      onClearAll: resetMine,
    }
  }
  return {
    scopes,
    activeScope: 'handled',
    onSelectScope,
    searchEnabled: true,
    search: handledKw.value,
    searchPlaceholder: '搜索单号 / 事由 / 发起人…',
    onUpdateSearch: (v: string) => { handledKw.value = v },
    cols: handledState.visibleCols.value,
    colFilters: handledState.colFilters.value,
    conflictCols: handledState.conflictCols.value,
    facetLoader: handledState.facetLoader,
    onUpdateColFilters: (next) => { handledState.colFilters.value = next },
    onClearAll: resetHandled,
  }
}))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = []
  if (tab.value === 'flowrec') {
    items.push({ id: 'approval-export', label: '导出', icon: Download, onClick: () => { flowRecRef.value?.exportRecs() } })
  }
  if (tab.value === 'design' && designerRef.value?.listMode) {
    items.push({ id: 'approval-new-flow', label: '新建流程', icon: Plus, primary: true, onClick: () => { designerRef.value?.openCreateFlow() } })
  }
  items.push({ id: 'approval-apply', label: '发起审批', icon: Plus, primary: true, onClick: () => { applyOpen.value = true } })
  return items
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader
      v-if="!hasSubTabsRail"
      title="审批中心"
    >
      <template
        v-if="tab === 'flowrec' || (tab === 'design' && designerRef?.listMode)"
        #tab-actions
      >
        <button
          v-if="tab === 'flowrec'"
          class="btn"
          @click="flowRecRef?.exportRecs()"
        >
          <Download class="mr-1 h-3.5 w-3.5" />导出
        </button>
        <button
          v-if="tab === 'design' && designerRef?.listMode"
          class="btn primary"
          @click="designerRef?.openCreateFlow()"
        >
          <Plus class="mr-1 h-3.5 w-3.5" />新建流程
        </button>
      </template>
      <button
        class="btn primary"
        @click="applyOpen = true"
      >
        <Plus class="mr-1 h-3.5 w-3.5" />发起审批
      </button>
    </PageHeader>

    <OptionalPageTabs
      :enabled="!hasSubTabsRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="switchTab"
    >
      <DataLoadBanner
        tag="approval"
        :retry="ensureApprovalBoot"
      />

      <template v-if="tab === 'todo'">
        <ListPane
          v-model:search="todoKw"
          v-model:col-filters="todoState.colFilters.value"
          v-model:sort="todoState.sort.value"
          v-model:page="todoState.page.value"
          v-model:page-size="todoState.pageSize.value"
          :hide-top-bar="hasFilterRail"
          header-filter
          search-enabled
          search-placeholder="搜索单号 / 事由 / 发起人…"
          :cols="todoState.visibleCols.value"
          :rows="APPROVAL_TODO.rows"
          :total="APPROVAL_TODO.total"
          :facet-loader="todoState.facetLoader"
          :conflict-cols="todoState.conflictCols.value"
          :filter-epoch="todoState.filterEpoch.value"
          :row-key="rowIdOf"
          :row-click="onTodoRowClick"
          empty-text="暂无待你处理的审批单；同事的请假/外出/加班单流转到你节点时出现在这里"
          @reset="resetTodo"
          @act="onTodoAct"
        />
      </template>

      <template v-else-if="tab === 'mine'">
        <div
          v-if="hasFilterRail && adminSession"
          class="mb-2 flex items-center"
        >
          <div
            class="inline-flex h-9 items-center rounded-[9px] bg-panel-2 p-[3px]"
            role="tablist"
            aria-label="审批范围"
          >
            <button
              v-for="opt in MINE_SCOPE_OPTIONS"
              :key="opt.value"
              type="button"
              role="tab"
              :aria-selected="mineScope === opt.value"
              class="cursor-pointer rounded-[7px] px-3 py-1 text-[12.5px] transition-colors"
              :class="mineScope === opt.value ? 'min-h-0 bg-bg font-semibold text-ink shadow-card' : 'text-ink-3 hover:text-ink'"
              @click="mineScope = opt.value"
            >
              {{ opt.label }}
            </button>
          </div>
        </div>
        <ListPane
          v-model:search="mineKw"
          v-model:col-filters="mineState.colFilters.value"
          v-model:sort="mineState.sort.value"
          v-model:page="mineState.page.value"
          v-model:page-size="mineState.pageSize.value"
          :hide-top-bar="hasFilterRail"
          header-filter
          search-enabled
          search-placeholder="搜索单号 / 事由 / 发起人…"
          :cols="mineState.visibleCols.value"
          :rows="APPROVAL_MINE.rows"
          :total="APPROVAL_MINE.total"
          :facet-loader="mineState.facetLoader"
          :conflict-cols="mineState.conflictCols.value"
          :filter-epoch="mineState.filterEpoch.value"
          :row-key="rowIdOf"
          :row-click="onMineRowClick"
          :empty-text="mineScope === 'all' ? '暂无审批单' : '没有你发起的审批单'"
          @reset="resetMine"
          @act="onMineAct"
        >
          <template
            v-if="adminSession"
            #top-left
          >
            <div
              class="inline-flex h-9 items-center rounded-[9px] bg-panel-2 p-[3px]"
              role="tablist"
              aria-label="审批范围"
            >
              <button
                v-for="opt in MINE_SCOPE_OPTIONS"
                :key="opt.value"
                type="button"
                role="tab"
                :aria-selected="mineScope === opt.value"
                class="cursor-pointer rounded-[7px] px-3 py-1 text-[12.5px] transition-colors"
                :class="mineScope === opt.value ? 'min-h-0 bg-bg font-semibold text-ink shadow-card' : 'text-ink-3 hover:text-ink'"
                @click="mineScope = opt.value"
              >
                {{ opt.label }}
              </button>
            </div>
          </template>
        </ListPane>
      </template>

      <template v-else-if="tab === 'handled'">
        <ListPane
          v-model:search="handledKw"
          v-model:col-filters="handledState.colFilters.value"
          v-model:sort="handledState.sort.value"
          v-model:page="handledState.page.value"
          v-model:page-size="handledState.pageSize.value"
          :hide-top-bar="hasFilterRail"
          header-filter
          search-enabled
          search-placeholder="搜索单号 / 事由 / 发起人…"
          :cols="handledState.visibleCols.value"
          :rows="APPROVAL_HANDLED.rows"
          :total="APPROVAL_HANDLED.total"
          :facet-loader="handledState.facetLoader"
          :conflict-cols="handledState.conflictCols.value"
          :filter-epoch="handledState.filterEpoch.value"
          :row-key="handledKeyOf"
          :row-click="onHandledRowClick"
          empty-text="你还没有处理过审批单；同意/驳回过的节点会留在这里（同人同单多节点各出一行）"
          @reset="resetHandled"
          @act="onHandledAct"
        />
      </template>

      <ApprovalFlowDesigner
        v-if="tab === 'design'"
        ref="designerRef"
      />
      <FlowRecPanel
        v-if="tab === 'flowrec'"
        ref="flowRecRef"
      />
    </OptionalPageTabs>

    <ApprovalApplyModal
      v-model:open="applyOpen"
      :resubmit-row="resubmitRow"
      :backfill-enabled="adminSession"
    />
    <ApprovalDetailDrawer
      v-model:open="detailOpen"
      :form-id="detailId"
      :can-review="detailCanReview"
      :can-undo="detailCanUndo"
    />
  </div>
</template>
