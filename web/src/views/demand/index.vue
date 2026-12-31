<script setup lang="ts">
// 需求管理列表页 /demand — 四签 (我提交的 / 指派给我的 / 全部需求 / 统计) + 筛选 + 服务端分页。
// 数据只吃 GET /api/demand 一支端点 (tab 参数表达视图, all 需 act:demand.manage 否则服务端 DEMAND-1011,
// 无点连页签都不渲染); 状态/分类/关键字筛选与分页口径只在服务端一处。统计签 = DemandStatsPanel
// 自持 GET /api/demand/stats (切片5), 切签只重挂面板不发列表请求。
// 行操作 = biz/demand 的 demandActionsOf 纯函数 (状态×当事人×点位) 映射; 真闸仍在服务端。
// 写动作全部走弹窗 + submitWithToast; 列表写后由 data 层按最近查询态自拉 (D4①), 页面不手动补拉。
import { computed, shallowRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ClipboardList, Plus, RefreshCw } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import { useFilterRail } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import type { OaActIcon } from '@/components/oaActIcons'
import DemandFormModal from './DemandFormModal.vue'
import DemandActionModal from './DemandActionModal.vue'
import DemandRateModal from './DemandRateModal.vue'
import DemandStatsPanel from './DemandStatsPanel.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useSelfQueryWatch } from '@/composables/useSelfQueryWatch'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { useDemandActHost } from './useDemandActHost'
import {
  demandActionsOf, demandPriorityLabel, demandPriorityTone, demandStatusLabel,
  demandStatusTone, type DemandActionKey, type DemandActor,
} from '@/biz/demand'
import {
  DEMAND_ROWS, DEMAND_TABS, DEMAND_TOTAL, DEMAND_VIEWS, acceptDemand, fetchDemandDetail,
  loadDemands, queryDemandFacets, type DemandRow, type DemandView,
} from '@/data/demand'
import { shortTimeText } from '@/utils/format'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const canManageAll = computed(() => auth.hasPoint(PT['demand.manage']))
const canCreate = computed(() => auth.hasPoint(PT['demand.use']))
const tabs = computed(() => DEMAND_TABS.filter((t) => t.key !== DEMAND_VIEWS.all || canManageAll.value))
const listTabs = computed(() => tabs.value.filter((t) => t.key !== DEMAND_VIEWS.stats))

function parseDemandTab(raw: unknown): DemandView | null {
  const value = Array.isArray(raw) ? raw[0] : raw
  const text = typeof value === 'string' ? value : ''
  return tabs.value.some((t) => t.key === text) ? text as DemandView : null
}

const initialTab = parseDemandTab(route.query.tab ?? route.query.sub) ?? DEMAND_VIEWS.mine
const tab = shallowRef<DemandView>(initialTab)
const lastListTab = shallowRef<DemandView>(initialTab === DEMAND_VIEWS.stats ? DEMAND_VIEWS.mine : initialTab)
/** 统计签重挂键: 切签/露面刷新翻一位 → 面板重挂按当前月拉最新 (考勤月报同款) */
const statsEpoch = shallowRef(0)
const keyword = shallowRef('')

/** 当前会话在每行上的当事人身份 + 三点位 (显隐映射; 服务端仍按 userId 最终判定) */
const actor = computed<DemandActor>(() => ({
  name: auth.account?.name ?? '',
  canUse: auth.hasPoint(PT['demand.use']),
  canHandle: auth.hasPoint(PT['demand.handle']),
  canManage: auth.hasPoint(PT['demand.manage']),
}))

// ──── 行操作: 查看 + 纯函数动作清单 ────
const ACT_META: Record<DemandActionKey | 'view', {
  t: string
  icon: OaActIcon
  danger?: boolean
  primary?: boolean
}> = {
  view: { t: '查看', icon: 'eye' },
  edit: { t: '编辑', icon: 'pencil' },
  cancel: { t: '撤回', icon: 'undo', danger: true },
  accept: { t: '受理', icon: 'check', primary: true },
  reject: { t: '驳回', icon: 'x', danger: true },
  finish: { t: '完成', icon: 'flag', primary: true },
  verify: { t: '验收', icon: 'clipboardCheck', primary: true },
  return: { t: '退回', icon: 'undo' },
  forceFinish: { t: '强制完成', icon: 'check', danger: true },
  reassign: { t: '改派', icon: 'users' },
}

function rowActs(row: DemandRow): OaRowAct[] {
  const keys: (DemandActionKey | 'view')[] = ['view', ...demandActionsOf(row, actor.value)]
  return keys.map((k) => ({ k, ...ACT_META[k] }))
}

const demandCols = computed<OaCol<DemandRow>[]>(() => [
  { key: 'code', title: '单号', width: 'w-[150px]', strong: true, filterType: 'text', tdClass: 'whitespace-nowrap', aclFields: ['code'] },
  { key: 'title', title: '标题', filterType: 'text', tdClass: 'max-w-[260px]', aclFields: ['title'] },
  { key: 'category', title: '分类', width: 'w-[100px]', filterType: 'enum', text: (r) => r.category || '—', aclFields: ['category'] },
  { key: 'priority', title: '优先级', width: 'w-[86px]', type: 'badge', filterType: 'enum', text: (r) => r.priorityText, tone: (r) => demandPriorityTone(r.priority), filterLabel: demandPriorityLabel, aclFields: ['priority', 'priorityText'] },
  { key: 'status', title: '状态', width: 'w-[96px]', type: 'badge', filterType: 'enum', text: (r) => r.statusText, tone: (r) => demandStatusTone(r.status), filterLabel: demandStatusLabel, aclFields: ['status', 'statusText'] },
  { key: 'submitter', title: '提交人', width: 'w-[100px]', filterType: 'enum', text: (r) => r.submitterName || '—', tdClass: 'text-ink-2', aclFields: ['submitter', 'submitterName'] },
  { key: 'handler', title: '受理人', width: 'w-[100px]', filterType: 'enum', text: (r) => r.handlerName || '—', tdClass: 'text-ink-2', aclFields: ['handler', 'handlerName'] },
  { key: 'dueDate', title: '期望日期', width: 'w-[112px]', filterType: 'date', text: (r) => r.dueDate || '未设置', tdClass: 'whitespace-nowrap text-ink-2', aclFields: ['dueDate'] },
  { key: 'overdue', title: '逾期标记', width: 'w-[110px]', filterType: 'enum', text: (r) => (r.overdueVerify ? '逾期未验收' : '—'), aclFields: ['overdue', 'overdueVerify'] },
  { key: 'submittedAt', title: '提交时间', width: 'w-[150px]', filterType: 'date', text: (r) => shortTimeText(r.submittedAt), tdClass: 'whitespace-nowrap text-[12.5px] text-ink-2', aclFields: ['submittedAt'] },
  { key: 'acts', title: '操作', type: 'actions', width: 'w-[96px]', acts: rowActs },
])

const {
  page,
  pageSize,
  colFilters,
  sort,
  filterEpoch,
  loading: busy,
  visibleCols,
  conflictCols,
  facetLoader,
  hasActiveColFilters,
  reload,
  resetAll,
} = useServerTableFilter<DemandRow>({
  cols: () => demandCols.value,
  total: () => DEMAND_TOTAL.total,
  hiddenColumns: () => DEMAND_TOTAL.hiddenColumns,
  topFilterKey: () => [tab.value, keyword.value],
  initialPageSize: 20,
  loadPage: async (q) => {
    if (tab.value === DEMAND_VIEWS.stats) return
    await loadDemands({
      tab: tab.value,
      status: '',
      category: '',
      keyword: keyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryDemandFacets({ tab: tab.value, keyword: keyword.value }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取需求列表失败，请重试', 'err')
  },
})

// KeepAlive 露面重拉 (含首挂; 筛选/分页按当前态); 统计签露面翻 epoch 重挂面板 → onMounted 现拉
useKeepAliveRefresh(() => {
  if (tab.value === DEMAND_VIEWS.stats) statsEpoch.value += 1
  else void reload()
})

function switchTab(next: string): void {
  if (tab.value === next || !tabs.value.some((t) => t.key === next)) return
  // 同表列表视角切换（mine / assigned / all）保留有效关键词与列筛选，仅复位页码
  page.value = 1
  tab.value = next as DemandView
  if (next === DEMAND_VIEWS.stats) statsEpoch.value += 1
  else lastListTab.value = next as DemandView
}

useSelfQueryWatch('demand', () => route.query, (q) => {
  const next = parseDemandTab(q.tab ?? q.sub)
  if (next && next !== tab.value) switchTab(next)
})

function onResetAll(): void {
  keyword.value = ''
  resetAll()
}

// ──── 弹窗宿主 (列表/详情同域共用状态) ────
const {
  formOpen, formMode, formRow, actionOpen, actionKind, actionRow, rateOpen, rateRow,
  openCreate, openProxy, openEdit, openAction, openRate,
} = useDemandActHost()

/** 编辑要带附件: 列表行不带 attachments, 先取详情再开窗 */
async function onEdit(row: DemandRow): Promise<void> {
  await readWithToast(async () => {
    openEdit(await fetchDemandDetail(row.id))
  }, '读取需求详情失败，请重试')
}

async function onAccept(row: DemandRow): Promise<void> {
  // data 写函数自带写后列表重拉 (D4①), 页面不补拉; 失败拒因原句经门面弹回
  await submitWithToast(() => acceptDemand(row.id), '需求已受理')
}

function openDetail(row: DemandRow): void {
  void router.push(`/demand/${row.id}`)
}

function onAct(row: DemandRow, key: string): void {
  if (key === 'view') openDetail(row)
  else if (key === 'edit') void onEdit(row)
  else if (key === 'accept') void onAccept(row)
  else if (key === 'verify') openRate(row)
  else if (key === 'cancel' || key === 'reject' || key === 'finish'
    || key === 'return' || key === 'forceFinish' || key === 'reassign') openAction(key, row)
}

const filterDirty = computed(() => hasActiveColFilters.value || !!keyword.value.trim())
const emptyTitle = computed(() => {
  if (filterDirty.value) return '当前筛选下没有匹配的需求'
  if (tab.value === DEMAND_VIEWS.assigned) return '现在没有指派给你的需求'
  if (tab.value === DEMAND_VIEWS.all) return '还没有任何需求'
  return '你还没有提交过需求'
})

function shortLabelOf(key: string, fallback: string): string {
  if (key === DEMAND_VIEWS.mine) return '我提'
  if (key === DEMAND_VIEWS.assigned) return '指派'
  if (key === DEMAND_VIEWS.all) return '全部'
  if (key === DEMAND_VIEWS.stats) return '统计'
  return fallback
}

const hasSubTabs = useSubTabs(computed(() => [
  {
    name: 'list',
    title: '需求列表',
    shortLabel: '列表',
    active: tab.value !== DEMAND_VIEWS.stats,
    onSelect: () => {
      if (tab.value === DEMAND_VIEWS.stats) {
        const target = listTabs.value.some((t) => t.key === lastListTab.value)
          ? lastListTab.value
          : DEMAND_VIEWS.mine
        switchTab(target)
      }
    },
  },
  {
    name: DEMAND_VIEWS.stats,
    title: '需求统计',
    shortLabel: '统计',
    active: tab.value === DEMAND_VIEWS.stats,
    onSelect: () => switchTab(DEMAND_VIEWS.stats),
  },
]))

const hasFilterRail = useFilterRail(computed(() => {
  if (tab.value === DEMAND_VIEWS.stats) return null
  return {
    scopes: listTabs.value.map((t) => ({
      key: t.key,
      label: t.label,
      shortLabel: shortLabelOf(t.key, t.label),
    })),
    activeScope: tab.value,
    onSelectScope: switchTab,
    searchEnabled: true,
    search: keyword.value,
    searchPlaceholder: '搜单号 / 标题 / 描述…',
    onUpdateSearch: (v: string) => { keyword.value = v; page.value = 1 },
    cols: visibleCols.value,
    colFilters: colFilters.value,
    conflictCols: conflictCols.value,
    facetLoader,
    onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
    onClearAll: onResetAll,
  }
}))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    {
      id: 'demand-refresh',
      label: '刷新',
      icon: RefreshCw,
      disabled: busy.value,
      onClick: () => { void reload() },
    },
  ]
  if (canCreate.value) {
    items.push({
      id: 'demand-create',
      label: '提交需求',
      icon: Plus,
      primary: true,
      onClick: openCreate,
    })
  }
  if (canManageAll.value) {
    items.push({
      id: 'demand-proxy',
      label: '代录',
      icon: Plus,
      secondary: true,
      onClick: openProxy,
    })
  }
  return items
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader
      v-if="!hasSubTabs"
      title="需求管理"
    >
      <button
        class="btn ghost"
        :disabled="busy"
        @click="reload"
      >
        <RefreshCw class="mr-1 h-3.5 w-3.5" />刷新
      </button>
      <button
        v-if="canCreate"
        class="btn primary"
        @click="openCreate"
      >
        <Plus class="mr-1 h-3.5 w-3.5" />提交需求
      </button>
      <button
        v-if="canManageAll"
        class="btn"
        @click="openProxy"
      >
        <Plus class="mr-1 h-3.5 w-3.5" />代录
      </button>
    </PageHeader>

    <DataLoadBanner
      tag="demand"
      :retry="reload"
    />

    <OptionalPageTabs
      :enabled="!hasSubTabs"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="tabs"
      :active="tab"
      bounded
      @select="switchTab"
    >
      <div
        v-if="tab !== DEMAND_VIEWS.stats"
        class="flex min-h-0 flex-1 flex-col"
      >
        <ListPane
          v-model:page="page"
          v-model:page-size="pageSize"
          v-model:search="keyword"
          v-model:col-filters="colFilters"
          v-model:sort="sort"
          header-filter
          :hide-top-bar="hasFilterRail"
          search-enabled
          search-placeholder="搜单号 / 标题 / 描述…"
          :cols="visibleCols"
          :rows="DEMAND_ROWS"
          :total="DEMAND_TOTAL.total"
          :conflict-cols="conflictCols"
          :facet-loader="facetLoader"
          :filter-epoch="filterEpoch"
          :has-extra-active="keyword.trim() !== ''"
          :row-key="(r: DemandRow) => r.id"
          :row-click="openDetail"
          min-width="min-w-[1280px]"
          empty-text="暂无需求"
          @reset="onResetAll"
          @act="onAct"
        >
          <template #empty>
            <template v-if="!busy">
              <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
                <ClipboardList class="h-5 w-5 text-accent" />
              </div>
              <div class="mt-2.5 text-[13px] font-semibold text-ink">
                {{ emptyTitle }}
              </div>
              <button
                v-if="filterDirty"
                class="btn sm mt-2"
                type="button"
                @click="onResetAll"
              >
                清空全部筛选
              </button>
            </template>
          </template>
          <template #cell-title="{ row }">
            <div class="flex items-center gap-1.5">
              <span
                v-oa-tip="row.title"
                class="truncate font-semibold text-ink"
              >{{ row.title }}</span>
              <span
                v-if="row.proxy"
                class="tag-chip shrink-0"
              >代录</span>
            </div>
          </template>
          <template #cell-overdue="{ row }">
            <span
              v-if="row.overdueVerify"
              class="badge warn"
            >逾期未验收</span>
            <span
              v-else
              class="text-ink-3"
            >—</span>
          </template>
        </ListPane>
      </div>
      <DemandStatsPanel
        v-else
        :key="statsEpoch"
      />
    </OptionalPageTabs>

    <DemandFormModal
      v-model:open="formOpen"
      :mode="formMode"
      :row="formRow"
    />
    <DemandActionModal
      v-model:open="actionOpen"
      :kind="actionKind"
      :row="actionRow"
    />
    <DemandRateModal
      v-model:open="rateOpen"
      :row="rateRow"
    />
  </div>
</template>