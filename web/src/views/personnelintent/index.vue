<script setup lang="ts">
// 入职管理 /personnelintent — 前端入口层 (契约照 server com.jc.oa.hros.personnel.PersonnelIntentController)
// 两个页签: 待入职 (-1) / 放弃入职 (-2), 均吃 GET /intent/list|give-up-list 服务端分页 + keyword 模糊;
// 行动作: 编辑（建档资料）/ 确认入职（批量口单人化）/ 放弃入职 / 删除（池内逻辑删）;
// 批量: 勾选后一次确认入职 / 放弃 / 删除, 后端逐条容错, 失败行明细经一段汇总错误 toast 上屏。
// 「入职登记表字段」抽屉只读展示 GET /entry-sign/fields 的分块配置。
// 写动作全走 coding-write-modal 钦定壳 + submitWithToast, PER-1xxx 后端原句上屏 (data 层只抛异常)。
// 按钮不做前端权限显隐 (红线 G 划界, 照 org/personnel 口径): 写点仅 admin 基线且写闸在后端。
import { computed, onMounted, ref, watch } from 'vue'
import { Plus } from 'lucide-vue-next'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { RailSubTab } from '@/layouts/railLayout'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import PersonnelIntentModal from '@/components/PersonnelIntentModal.vue'
import PersonnelEntrySignDrawer from '@/components/PersonnelEntrySignDrawer.vue'
import PersonnelEntryLinkDrawer from '@/components/PersonnelEntryLinkDrawer.vue'
import PersonnelEmployeeDrawer from '@/components/PersonnelEmployeeDrawer.vue'
import PersonnelEntryConfirmModal from '@/components/PersonnelEntryConfirmModal.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  GIVE_UP_LIST, HIRED_LIST, INTENT_LIST, bulkConfirmEntry, deleteIntents, ensureIntentBoot,
  giveUpIntents, hiredStatusBadge, intentStatusBadge, intentStatusText,
  loadGiveUpPage, loadHiredPage, loadIntentPage,
  queryGiveUpFacets, queryHiredFacets, queryIntentFacets, type IntentRow,
} from '@/data/personnelIntent'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { WORK_TYPE_OPTIONS, type PersonnelRow } from '@/data/personnel'
import { readWithToast, submitWithToast } from '@/stores/toast'

onMounted(() => {
  void ensureIntentBoot()
})

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走 onMounted 原路 (boot =
// 待入职首页一把灌), 这里跳过首挂; 再露面按当前页签按现筛选重拉 (照切签口径)
let intentSeen = false
useKeepAliveRefresh(() => {
  if (!intentSeen) {
    intentSeen = true
    return
  }
  void ensureIntentBoot()
  void reloadActive()
})

// ──── 页签与查询 ────

const TABS = [
  { key: 'pool', label: '待入职' },
  { key: 'giveup', label: '放弃入职' },
  { key: 'hired', label: '已入职' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = ref<TabKey>('pool')

function tabCount(key: TabKey): number {
  if (key === 'pool') return INTENT_LIST.total
  if (key === 'giveup') return GIVE_UP_LIST.total
  return HIRED_LIST.total
}

/** 分段签清单 (计数走「· N」尾巴, 0 时藏 — 项目详情「结算申请 · 10」同款口径) */
const tabItems = computed(() => TABS.map((t) => {
  const n = tabCount(t.key)
  return { key: t.key, label: n > 0 ? `${t.label} · ${n}` : t.label }
}))

const poolKeyword = ref('')
const giveUpKeyword = ref('')
const hiredKeyword = ref('')

function makePoolCols(mode: 'pool' | 'giveup'): OaCol<IntentRow>[] {
  return [
    { key: 'empName', title: '姓名', strong: true, filterType: 'text' },
    { key: 'mobile', title: '手机', text: (r) => r.mobile || '—', filterType: 'text' },
    { key: 'hireDate', title: '预计入职日', text: (r) => r.hireDate || '—', filterType: 'date' },
    { key: 'workTypeText', title: '用工性质', text: (r) => r.workTypeText || '—', filterType: 'enum' },
    { key: 'probation', title: '试用期', text: probationText, filterType: 'num' },
    { key: 'departmentName', title: '部门', text: (r) => r.departmentName || '—', filterType: 'enum' },
    { key: 'positionName', title: '岗位', text: (r) => r.positionName || '—', filterType: 'enum' },
    { key: 'status', title: '状态', type: 'badge', text: intentStatusText, tone: intentStatusBadge, filterType: 'enum' },
    {
      key: mode === 'pool' ? 'addDt' : 'giveUpDt',
      title: mode === 'pool' ? '登记时间' : '放弃时间',
      text: (r) => (mode === 'pool' ? (r.addDt || '—') : (r.giveUpDt || '—')),
      filterType: 'date',
    },
    {
      key: 'op',
      title: '操作',
      type: 'actions',
      acts: (): OaRowAct[] => mode === 'pool'
        ? [
            { k: 'edit', t: '编辑', icon: 'pencil' },
            { k: 'entryLink', t: '登记链接', icon: 'link' },
            { k: 'entryConfirm', t: '确认入职', icon: 'check' },
            { k: 'giveUp', t: '放弃', icon: 'x' },
            { k: 'delete', t: '删除', icon: 'trash', danger: true },
          ]
        : [{ k: 'delete', t: '删除', icon: 'trash', danger: true }],
    },
  ]
}

const poolCols = makePoolCols('pool')
const giveUpCols = makePoolCols('giveup')

const hiredCols: OaCol<PersonnelRow>[] = [
  { key: 'empNo', title: '工号', text: (r) => r.empNo || '—', filterType: 'text' },
  { key: 'empName', title: '姓名', strong: true, filterType: 'text' },
  { key: 'departmentName', title: '部门', text: (r) => r.departmentName || '—', filterType: 'enum' },
  { key: 'positionName', title: '岗位', text: (r) => r.positionName || '—', filterType: 'enum' },
  { key: 'workTypeText', title: '用工性质', text: (r) => r.workTypeText || '—', filterType: 'enum' },
  { key: 'status', title: '在职状态', type: 'badge', text: (r) => r.workStatusText, tone: (r) => hiredStatusBadge(r.workStatus), filterType: 'enum' },
  { key: 'hireDate', title: '入职日期', text: (r) => r.hireDate || '—', filterType: 'date' },
  { key: 'formalDate', title: '转正日期', text: (r) => r.formalDate || '—', filterType: 'date' },
  { key: 'leaveDate', title: '离职日期', text: (r) => r.leaveDate || '—', filterType: 'date' },
  { key: 'op', title: '操作', type: 'actions', acts: (): OaRowAct[] => [{ k: 'detail', t: '详情', icon: 'eye' }] },
]

const poolTable = useServerTableFilter<IntentRow>({
  cols: () => poolCols,
  total: () => INTENT_LIST.total,
  topFilterKey: () => poolKeyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    await readWithToast(
      () => loadIntentPage({
        keyword: poolKeyword.value, page: q.page, size: q.pageSize,
        colFilters: q.colFilters, sort: q.sort,
      }),
      '读取待入职列表失败，请重试',
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryIntentFacets({ keyword: poolKeyword.value }, colKey, kw, activeFilters),
})

const giveUpTable = useServerTableFilter<IntentRow>({
  cols: () => giveUpCols,
  total: () => GIVE_UP_LIST.total,
  topFilterKey: () => giveUpKeyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    await readWithToast(
      () => loadGiveUpPage({
        keyword: giveUpKeyword.value, page: q.page, size: q.pageSize,
        colFilters: q.colFilters, sort: q.sort,
      }),
      '读取放弃入职列表失败，请重试',
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryGiveUpFacets({ keyword: giveUpKeyword.value }, colKey, kw, activeFilters),
})

const hiredTable = useServerTableFilter<PersonnelRow>({
  cols: () => hiredCols,
  total: () => HIRED_LIST.total,
  topFilterKey: () => hiredKeyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    await readWithToast(
      () => loadHiredPage({
        keyword: hiredKeyword.value, page: q.page, size: q.pageSize,
        colFilters: q.colFilters, sort: q.sort,
      }),
      '读取已入职列表失败，请重试',
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryHiredFacets({ keyword: hiredKeyword.value }, colKey, kw, activeFilters),
})

const workTypeSeeds = WORK_TYPE_OPTIONS.map((w) => [String(w.code), w.label] as const)
poolTable.seedLabels('workTypeText', workTypeSeeds)
poolTable.seedLabels('status', [['-1', '待入职']])
giveUpTable.seedLabels('workTypeText', workTypeSeeds)
giveUpTable.seedLabels('status', [['-2', '放弃入职']])
hiredTable.seedLabels('workTypeText', workTypeSeeds)
hiredTable.seedLabels('status', [['1', '试用期'], ['2', '正式'], ['3', '待离职'], ['4', '已离职']])

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => {
  if (tab.value === 'hired') {
    return {
      searchEnabled: true,
      search: hiredKeyword.value,
      searchPlaceholder: '搜索姓名 / 工号 / 手机…',
      cols: hiredTable.visibleCols.value,
      colFilters: hiredTable.colFilters.value,
      conflictCols: hiredTable.conflictCols.value,
      facetLoader: hiredTable.facetLoader,
      priorityCols: ['departmentName', 'positionName', 'workTypeText', 'status', 'hireDate'],
      onUpdateColFilters: (next) => { hiredTable.colFilters.value = next },
      onClearAll: clearHiredFilter,
    }
  }
  if (tab.value === 'pool') {
    return {
      searchEnabled: true,
      search: poolKeyword.value,
      searchPlaceholder: '搜索姓名 / 手机…',
      cols: poolTable.visibleCols.value,
      colFilters: poolTable.colFilters.value,
      conflictCols: poolTable.conflictCols.value,
      facetLoader: poolTable.facetLoader,
      priorityCols: ['departmentName', 'positionName', 'workTypeText', 'status', 'hireDate'],
      onUpdateColFilters: (next) => { poolTable.colFilters.value = next },
      onClearAll: clearPoolFilter,
    }
  }
  return {
    searchEnabled: true,
    search: giveUpKeyword.value,
    searchPlaceholder: '搜索姓名 / 手机…',
    cols: giveUpTable.visibleCols.value,
    colFilters: giveUpTable.colFilters.value,
    conflictCols: giveUpTable.conflictCols.value,
    facetLoader: giveUpTable.facetLoader,
    priorityCols: ['departmentName', 'positionName', 'workTypeText', 'status', 'hireDate'],
    onUpdateColFilters: (next) => { giveUpTable.colFilters.value = next },
    onClearAll: clearGiveUpFilter,
  }
}))

async function reloadActive(): Promise<void> {
  if (tab.value === 'pool') await poolTable.reload()
  else if (tab.value === 'giveup') await giveUpTable.reload()
  else await hiredTable.reload()
}

function clearPoolFilter(): void {
  poolKeyword.value = ''
  poolTable.resetAll()
}

function clearGiveUpFilter(): void {
  giveUpKeyword.value = ''
  giveUpTable.resetAll()
}

function clearHiredFilter(): void {
  hiredKeyword.value = ''
  hiredTable.resetAll()
}

watch(tab, () => {
  if (tab.value === 'hired') void reloadActive()
})

// ──── 勾选 (OaTable selectable 接管表头全选与行勾选, 键 = row.id) ────

function rowsByIds(ids: string[]): IntentRow[] {
  const all = [...INTENT_LIST.rows, ...GIVE_UP_LIST.rows]
  return ids.map((id) => all.find((r) => r.id === id)).filter((r): r is IntentRow => Boolean(r))
}

function namesText(ids: string[]): string {
  const names = rowsByIds(ids).map((r) => r.empName)
  if (!names.length) return `所选 ${ids.length} 条记录`
  return names.length <= 3 ? names.join('、') : `${names.slice(0, 3).join('、')} 等 ${names.length} 人`
}

// ──── 建档/编辑弹窗 ────

const intentModalOpen = ref(false)
const editRow = ref<IntentRow | null>(null)

function openCreate(): void {
  editRow.value = null
  intentModalOpen.value = true
}

function openEdit(row: IntentRow): void {
  editRow.value = row
  intentModalOpen.value = true
}

function onSaved(): void {
  poolTable.selected.value = []
  giveUpTable.selected.value = []
  if (tab.value === 'giveup') void reloadActive()
}

// ──── 确认动作 (单条与批量同一条路) ────

type PoolAction = 'confirm' | 'giveUp' | 'delete'
const pendingAction = ref<PoolAction | null>(null)
const pendingIds = ref<string[]>([])
const actionBusy = ref(false)

function askAction(action: PoolAction, ids: string[]): void {
  if (!ids.length) return
  pendingAction.value = action
  pendingIds.value = ids
}

/** 办理入职弹窗 (行内单员工; 批量保持 ConfirmBox 快捷路径) */
const entryConfirmOpen = ref(false)
const entryConfirmRow = ref<IntentRow | null>(null)

function openEntryConfirm(row: IntentRow): void {
  entryConfirmRow.value = row
  entryConfirmOpen.value = true
}

const confirmTitle = computed(() => {
  if (pendingAction.value === 'confirm') return '确认入职'
  if (pendingAction.value === 'giveUp') return '放弃入职'
  return '删除待入职记录'
})

const confirmConsequence = computed(() => {
  const who = namesText(pendingIds.value)
  if (pendingAction.value === 'confirm') {
    return `将确认 ${who} 入职：试用期大于 0 转「试用」，等于 0 直接转「正式」。`
  }
  if (pendingAction.value === 'giveUp') {
    return `将把 ${who} 标记为「放弃入职」。`
  }
  return `将删除 ${who} 的待入职记录（逻辑删除，不进员工回收站）。`
})

const confirmOkText = computed(() => {
  if (pendingAction.value === 'confirm') return '确认入职'
  if (pendingAction.value === 'giveUp') return '放弃入职'
  return '确认删除'
})

const confirmVariant = computed<'danger' | 'primary'>(() => (pendingAction.value === 'delete' ? 'danger' : 'primary'))

async function runAction(): Promise<void> {
  const action = pendingAction.value
  const ids = [...pendingIds.value]
  if (!action || !ids.length || actionBusy.value) return
  actionBusy.value = true
  const act = action === 'confirm'
    ? () => bulkConfirmEntry(ids)
    : action === 'giveUp' ? () => giveUpIntents(ids) : () => deleteIntents(ids)
  const okMsg = action === 'confirm' ? '已确认入职' : action === 'giveUp' ? '已放弃入职' : '待入职记录已删除'
  if (await submitWithToast(act, okMsg)) {
    pendingAction.value = null
    pendingIds.value = []
    poolTable.selected.value = []
    giveUpTable.selected.value = []
    if (tab.value === 'giveup') void reloadActive()
  }
  actionBusy.value = false
}

// ──── 展示派生 ────

function probationText(row: IntentRow): string {
  return row.probationMonths === null ? '—' : `${row.probationMonths} 个月`
}

const signDrawerOpen = ref(false)

// ──── 入职登记链接 (候选人自助填报) ────

const entryLinkOpen = ref(false)
const entryLinkRow = ref<IntentRow | null>(null)

function openEntryLink(row: IntentRow): void {
  entryLinkRow.value = row
  entryLinkOpen.value = true
}

// ──── 已入职行详情 (花名册行, 只读抽屉同花名册页) ────

const hiredDetailOpen = ref(false)
const hiredDetailRow = ref<PersonnelRow | null>(null)

function openHiredDetail(row: PersonnelRow): void {
  hiredDetailRow.value = row
  hiredDetailOpen.value = true
}

// ──── 列表列配置 (OaTable 统一壳, 列表控件统一刀2批2; 勾选列走 selectable, 姓名带性别尾缀走 cell 槽) ────

function rowIdOf(r: IntentRow | PersonnelRow): string {
  return r.id
}

function onPoolAct(row: IntentRow, key: string): void {
  if (key === 'edit') openEdit(row)
  else if (key === 'entryLink') openEntryLink(row)
  else if (key === 'entryConfirm') openEntryConfirm(row)
  else if (key === 'giveUp') askAction('giveUp', [row.id])
  else if (key === 'delete') askAction('delete', [row.id])
}

function onHiredAct(row: PersonnelRow, key: string): void {
  if (key === 'detail') openHiredDetail(row)
}

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    { id: 'intent-sign-fields', label: '入职登记表字段', secondary: tab.value === 'pool', onClick: () => { signDrawerOpen.value = true } },
  ]
  if (tab.value === 'pool') {
    items.push({ id: 'intent-create', label: '新增待入职', icon: Plus, primary: true, onClick: openCreate })
  }
  return items
}))
const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => tabItems.value.map((t) => ({
  name: `personnelintent:${t.key}`,
  title: t.label,
  shortLabel: t.label.slice(0, 2),
  active: tab.value === t.key,
  onSelect: () => { tab.value = t.key },
}))))
</script>

<template>
  <div class="page-bounded">
    <!-- 中心子页自绘骨架 (两中心退役: TabCenter 对 personnel 退役): 标题 + 中心签 + 页级动作 -->
    <PageHeader
      v-if="!hasTopbarActions"
      title="员工管理"
    >
      <button
        class="btn"
        @click="signDrawerOpen = true"
      >
        入职登记表字段
      </button>
      <!-- 签级动作 (仅待入职池签渲染; 文案/handler 原样) -->
      <template
        v-if="tab === 'pool'"
        #tab-actions
      >
        <button
          class="btn primary"
          @click="openCreate"
        >
          <Plus class="h-4 w-4" />新增待入职
        </button>
      </template>
    </PageHeader>

    <DataLoadBanner
      tag="personnelIntent"
      :retry="ensureIntentBoot"
    />

    <!-- 页签 + 面板槽 (分段签视觉单源 Tabs.vue); bounded 让视口帽收缩链穿透到列表 -->
    <OptionalPageTabs
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="tabItems"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <!-- 已入职: 花名册行 (状态 1/2/3/4), 只读 + 详情抽屉 -->
      <ListPane
        v-if="tab === 'hired'"
        v-model:search="hiredKeyword"
        v-model:col-filters="hiredTable.colFilters.value"
        v-model:sort="hiredTable.sort.value"
        v-model:page="hiredTable.page.value"
        v-model:page-size="hiredTable.pageSize.value"
        header-filter
        :hide-top-bar="hasFilterRail"
        :cols="hiredTable.visibleCols.value"
        :rows="HIRED_LIST.rows"
        :total="HIRED_LIST.total"
        :facet-loader="hiredTable.facetLoader"
        :conflict-cols="hiredTable.conflictCols.value"
        :filter-epoch="hiredTable.filterEpoch.value"
        :row-key="rowIdOf"
        empty-text="还没有已入职员工；确认入职后，员工会以同一份档案出现在这里。"
        @reset="clearHiredFilter"
        @act="onHiredAct"
      >
        <template #cell-empName="{ row }">
          {{ row.empName }}
          <span class="ml-1 font-normal text-ink-3">{{ row.sexText || '—' }}</span>
        </template>
      </ListPane>
      <!-- 待入职池 -->
      <ListPane
        v-else-if="tab === 'pool'"
        v-model:search="poolKeyword"
        v-model:col-filters="poolTable.colFilters.value"
        v-model:sort="poolTable.sort.value"
        v-model:page="poolTable.page.value"
        v-model:page-size="poolTable.pageSize.value"
        v-model:selected="poolTable.selected.value"
        header-filter
        :hide-top-bar="hasFilterRail"
        :cols="poolTable.visibleCols.value"
        :rows="INTENT_LIST.rows"
        :total="INTENT_LIST.total"
        :facet-loader="poolTable.facetLoader"
        :conflict-cols="poolTable.conflictCols.value"
        :filter-epoch="poolTable.filterEpoch.value"
        :row-key="rowIdOf"
        selectable
        empty-text="待入职池为空"
        @reset="clearPoolFilter"
        @act="onPoolAct"
      >
        <template #batch-actions>
          <button
            class="btn xs primary"
            @click="askAction('confirm', [...poolTable.selected.value].map(String))"
          >
            批量确认入职
          </button>
          <button
            class="btn xs"
            @click="askAction('giveUp', [...poolTable.selected.value].map(String))"
          >
            放弃入职
          </button>
          <button
            class="btn xs danger"
            @click="askAction('delete', [...poolTable.selected.value].map(String))"
          >
            删除
          </button>
        </template>
        <template #cell-empName="{ row }">
          {{ row.empName }}
          <span class="ml-1 font-normal text-ink-3">{{ row.sexText || '—' }}</span>
        </template>
      </ListPane>
      <!-- 放弃入职池 -->
      <ListPane
        v-else
        v-model:search="giveUpKeyword"
        v-model:col-filters="giveUpTable.colFilters.value"
        v-model:sort="giveUpTable.sort.value"
        v-model:page="giveUpTable.page.value"
        v-model:page-size="giveUpTable.pageSize.value"
        v-model:selected="giveUpTable.selected.value"
        header-filter
        :hide-top-bar="hasFilterRail"
        :cols="giveUpTable.visibleCols.value"
        :rows="GIVE_UP_LIST.rows"
        :total="GIVE_UP_LIST.total"
        :facet-loader="giveUpTable.facetLoader"
        :conflict-cols="giveUpTable.conflictCols.value"
        :filter-epoch="giveUpTable.filterEpoch.value"
        :row-key="rowIdOf"
        selectable
        empty-text="还没有放弃入职的记录；在待入职页签里放弃后会出现在这里"
        @reset="clearGiveUpFilter"
        @act="onPoolAct"
      >
        <template #batch-actions>
          <button
            class="btn xs danger"
            @click="askAction('delete', [...giveUpTable.selected.value].map(String))"
          >
            删除
          </button>
        </template>
        <template #cell-empName="{ row }">
          {{ row.empName }}
          <span class="ml-1 font-normal text-ink-3">{{ row.sexText || '—' }}</span>
        </template>
      </ListPane>
    </OptionalPageTabs>

    <PersonnelIntentModal
      v-model:open="intentModalOpen"
      :edit-row="editRow"
      @saved="onSaved"
    />
    <PersonnelEntrySignDrawer v-model:open="signDrawerOpen" />
    <PersonnelEntryLinkDrawer
      v-model:open="entryLinkOpen"
      :employee-id="entryLinkRow?.id ?? ''"
      :employee-name="entryLinkRow?.empName ?? ''"
    />
    <PersonnelEmployeeDrawer
      v-model:open="hiredDetailOpen"
      :row="hiredDetailRow"
    />

    <PersonnelEntryConfirmModal
      v-model:open="entryConfirmOpen"
      :row="entryConfirmRow"
      @done="void reloadActive()"
    />

    <ConfirmBox
      v-if="pendingAction"
      :title="confirmTitle"
      :consequence="confirmConsequence"
      :ok-text="confirmOkText"
      :ok-variant="confirmVariant"
      :busy="actionBusy"
      @close="pendingAction = null"
      @ok="runAction"
    />
  </div>
</template>
