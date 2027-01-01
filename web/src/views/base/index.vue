<script setup lang="ts">
// 基地管理 /bases — 契约照 server com.jc.oa.base (V219)
// 钦定样板 (仓根模板映射表引用): 列表页双页签照此 —— PageTabs bounded + 第一签原列表 + 第二签
// 全量平铺台账 (搜索 + OaSelect md 筛选 + OaTable, 前端过滤); 禁两签各挂一套筛选与独立刷新钮。
// 基地档案 = 组织树边界节点 (分公司/子公司/分支机构) 的一一对应; 列表轻快不带任务数字
// (任务清单看第二页签与基地详情; V233 开支报表退役, 基地总支出后置由薪酬域/报表域出)。
// 行级数据域过滤在后端。
// 新建/编辑/启停 = act:base.edit (V219 默认 admin); 写走 coding-write-modal 钦定壳。
// 页面级动作 (填报总览/刷新/新建基地) 钉页头默认槽; 第二签刷新走 #tab-actions 签级把手 (刀3)。
import { computed, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import { Building2, ClipboardList, ListTodo, Plus, RefreshCw } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useSubTabs } from '@/components/subTabsBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import BaseEditModal from './BaseEditModal.vue'
import BaseTaskListPanel from './BaseTaskListPanel.vue'
import type { BaseTaskListHandle } from './BaseTaskListPanel.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  BASE_ROWS, baseStatusBadge, loadBases, loadBaseTasks, toggleBase, toggleBaseOperating,
  type BaseRow,
} from '@/data/base'
import { submitWithToast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const auth = useAuthStore()
const router = useRouter()
const keyword = shallowRef('')
const busy = shallowRef(false)
const page = shallowRef(1)
const pageSize = shallowRef(20)

const TABS = [
  { key: 'bases', label: '基地列表' },
  { key: 'tasks', label: '任务列表' },
] as const
const tab = shallowRef<'bases' | 'tasks'>('bases')

/** 任务签面板把手 (ToolRow 退役, 刀3): 第二签「刷新」钮住页头 #tab-actions, 重拉逻辑留面板 */
const taskListRef = shallowRef<BaseTaskListHandle | null>(null)

// ──── 列表 (表头合并排序筛选 + 交叉分面联动, 整行进详情走 rowClick, 行钮编辑/停启走 acts) ────
const baseList = computed(() => {
  const q = keyword.value.trim()
  if (!q) return BASE_ROWS
  return BASE_ROWS.filter((r) => r.baseName.includes(q) || r.code.includes(q) || r.remark.includes(q))
})

const baseCols: OaCol<BaseRow>[] = [
  { key: 'baseName', title: '基地', width: 'w-[140px]', filterType: 'text' },
  { key: 'code', title: '编码', width: 'w-[140px]', filterType: 'text', tdClass: 'font-mono text-[12.5px] text-ink-2' },
  {
    key: 'status',
    title: '状态',
    width: 'w-[90px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => r.statusText,
    text: (r) => r.statusText,
    tone: (r) => baseStatusBadge(r.status),
  },
  {
    key: 'operatingEnabled',
    title: '基地经营核算',
    width: 'w-[120px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => (r.operatingEnabled ? '已启用' : '未启用'),
    text: (r) => (r.operatingEnabled ? '已启用' : '未启用'),
    tone: (r) => (r.operatingEnabled ? 'up' : 'mute'),
  },
  { key: 'runningTasks', title: '进行中任务', width: 'w-[110px]', num: true, filterType: 'num', filterValue: (r) => r.runningTasks, sortValue: (r) => r.runningTasks, tdClass: 'text-ink-2' },
  { key: 'remark', title: '备注', width: 'w-[180px]', filterType: 'text', filterValue: (r) => r.remark || '', tdClass: 'max-w-[200px] truncate text-[12.5px] text-ink-3', text: (r) => r.remark || '—', tip: (r) => r.remark ?? '' },
  {
    key: 'op',
    title: '操作',
    width: 'w-[200px]',
    type: 'actions',
    acts: (r) => [
      ...(auth.hasPoint(PT['base.edit']) ? ([{ k: 'edit', t: '编辑', icon: 'pencil' }] as OaRowAct[])  : []),
      ...(auth.hasPoint(PT['base.edit']) ? ([{ k: 'flip', t: r.status === 1 ? '停用' : '启用', icon: r.status === 1 ? 'lock' : 'play' }] as OaRowAct[]) : []),
      ...(auth.hasPoint(PT['base.edit']) ? ([{
        k: 'operating',
        t: r.operatingEnabled ? '停用经营' : '启用经营',
        icon: r.operatingEnabled ? 'lock' : 'play',
      }] as OaRowAct[]) : []),
    ],
  },
]

const baseFilter = useTableHeaderFilter<BaseRow>(() => baseList.value, () => baseCols)

function onBaseAct(row: BaseRow, key: string): void {
  if (key === 'edit') openEdit(row)
  else if (key === 'flip') void flip(row)
  else if (key === 'operating') askOperatingToggle(row)
}

async function reload(): Promise<void> {
  if (busy.value) return
  busy.value = true
  await loadBases()
  busy.value = false
}

function clearFilters(): void {
  keyword.value = ''
  baseFilter.clearColFilters()
  page.value = 1
}

/** 任务签重拉: 首切由面板自身 onMounted 拉 (切签即挂载); 这里只管 KeepAlive 露面回访 */
useKeepAliveRefresh(() => {
  void reload()
  if (tab.value === 'tasks') void loadBaseTasks({ tab: 'byProject', projectCode: '', baseId: '', status: '' })
})

function switchTab(next: 'bases' | 'tasks'): void {
  if (tab.value === next) return
  tab.value = next
}

// ──── 新建/编辑弹窗 ────
const editOpen = shallowRef(false)
const editId = shallowRef('')
const editRow = computed(() => BASE_ROWS.find((r) => r.id === editId.value) ?? null)

function openCreate(): void {
  editId.value = ''
  editOpen.value = true
}

function openEdit(row: { id: string }): void {
  editId.value = row.id
  editOpen.value = true
}

// ──── 启停 (行内开关, 成功回执走 submitWithToast) ────
async function flip(row: { id: string, status: number }): Promise<void> {
  const next = row.status === 1 ? 2 : 1
  await submitWithToast(() => toggleBase(row.id, next), next === 1 ? '基地已启用' : '基地已停用')
}

// ──── 基地经营核算独立开关 ────
const operatingTarget = shallowRef<BaseRow | null>(null)
const operatingBusy = shallowRef(false)
function askOperatingToggle(row: BaseRow): void {
  operatingTarget.value = row
}
async function confirmOperatingToggle(): Promise<void> {
  const target = operatingTarget.value
  if (!target || operatingBusy.value) return
  operatingBusy.value = true
  const next = !target.operatingEnabled
  const msg = next ? '已启用基地经营核算' : '已停用基地经营核算'
  if (await submitWithToast(() => toggleBaseOperating(target.id, next), msg)) {
    operatingTarget.value = null
  }
  operatingBusy.value = false
}

function openDetail(row: { id: string }): void {
  void router.push(`/bases/${row.id}`)
}

const hasSubTabsRail = useSubTabs(computed(() => [
  {
    name: 'base:bases',
    title: '基地列表',
    shortLabel: '基地',
    icon: Building2,
    active: tab.value === 'bases',
    onSelect: () => switchTab('bases'),
  },
  {
    name: 'base:tasks',
    title: '任务列表',
    shortLabel: '任务',
    icon: ListTodo,
    active: tab.value === 'tasks',
    onSelect: () => switchTab('tasks'),
  },
]))

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => (
  tab.value === 'bases'
    ? {
      searchEnabled: true,
      search: keyword.value,
      searchPlaceholder: '搜编码 / 基地名称…',
      onUpdateSearch: (v) => { keyword.value = v; page.value = 1 },
      cols: baseCols,
      colFilters: baseFilter.colFilters.value,
      conflictCols: baseFilter.conflictCols.value,
      facetLoader: baseFilter.facetLoader,
      priorityCols: ['status', 'operatingEnabled'],
      onUpdateColFilters: (next) => { baseFilter.colFilters.value = next; page.value = 1 },
      onClearAll: clearFilters,
    }
    : null
)))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = []
  if (auth.hasPoint(PT['basetask.member'])) {
    items.push({
      id: 'base-fill',
      label: '填报总览',
      icon: ClipboardList,
      onClick: () => { void router.push('/base-fill') },
    })
  }
  items.push({
    id: 'base-refresh',
    label: '刷新',
    icon: RefreshCw,
    disabled: tab.value === 'bases' ? busy.value : false,
    loading: tab.value === 'bases' ? busy.value : false,
    onClick: () => {
      if (tab.value === 'tasks') taskListRef.value?.reload()
      else void reload()
    },
  })
  if (auth.hasPoint(PT['base.edit'])) {
    items.push({
      id: 'base-create',
      label: '新建基地',
      icon: Plus,
      primary: true,
      onClick: openCreate,
    })
  }
  return items
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader
      v-if="!hasSubTabsRail"
      title="基地管理"
    >
      <!-- 签级动作: 第二签「刷新」走面板 reload 把手 (照 mine 考勤签先例; 第一签刷新在默认槽恒显) -->
      <template #tab-actions>
        <button
          v-if="tab === 'tasks'"
          class="btn"
          @click="taskListRef?.reload()"
        >
          <RefreshCw class="h-4 w-4" />刷新
        </button>
      </template>
      <!-- 页面级动作钉页头默认槽最右 (页面模板统一线刀3: ToolRow 退役, 显隐条件/词面/禁用语义原样) -->
      <button
        v-if="auth.hasPoint(PT['basetask.member'])"
        class="btn"
        @click="router.push('/base-fill')"
      >
        <ClipboardList class="h-4 w-4" />填报总览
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
      <button
        v-if="auth.hasPoint(PT['base.edit'])"
        class="btn primary"
        @click="openCreate"
      >
        <Plus class="h-4 w-4" />新建基地
      </button>
    </PageHeader>

    <OptionalPageTabs
      :enabled="!hasSubTabsRail"
      wrapper-class="flex min-h-0 flex-1 flex-col gap-4"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="switchTab"
    >
      <template v-if="tab === 'bases'">
        <DataLoadBanner
          tag="base"
          :retry="reload"
        />

        <ListPane
          v-model:search="keyword"
          v-model:page="page"
          v-model:page-size="pageSize"
          v-model:col-filters="baseFilter.colFilters.value"
          :hide-top-bar="hasFilterRail"
          header-filter
          search-enabled
          search-placeholder="搜编码 / 基地名称…"
          :cols="baseCols"
          :rows="baseList"
          :row-key="(r: BaseRow) => r.id"
          :row-click="openDetail"
          empty-text="还没有基地档案"
          @reset="clearFilters"
          @act="onBaseAct"
        >
          <!-- 基地列: 图标块 + 加粗名 (原形态) -->
          <template #cell-baseName="{ row }">
            <div class="flex items-center gap-2">
              <span class="grid h-7 w-7 shrink-0 place-items-center rounded-[8px] bg-accent-soft">
                <Building2 class="h-3.5 w-3.5 text-accent" />
              </span>
              <span class="font-semibold text-ink">{{ row.baseName }}</span>
            </div>
          </template>
          <!-- 拉取中不显空态词面 (原 v-if !busy 抑制) -->
          <template #empty>
            <template v-if="!busy">
              <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
                <Building2 class="h-5 w-5 text-accent" />
              </div>
              <div class="mt-2.5 text-[13px] font-semibold text-ink">
                还没有基地档案
              </div>
              <p class="mt-1 text-[12px] text-ink-3">
                新建基地需挂接组织树上的分公司/子公司/分支机构节点
              </p>
            </template>
          </template>
        </ListPane>
      </template>

      <BaseTaskListPanel
        v-else
        ref="taskListRef"
      />
    </OptionalPageTabs>

    <BaseEditModal
      v-model:open="editOpen"
      :edit-id="editId"
      :row="editRow"
    />

    <ConfirmBox
      v-if="operatingTarget"
      :title="operatingTarget.operatingEnabled ? `停用「${operatingTarget.baseName}」基地经营核算？` : `启用「${operatingTarget.baseName}」基地经营核算？`"
      :ok-text="operatingTarget.operatingEnabled ? '停用' : '启用'"
      :ok-variant="operatingTarget.operatingEnabled ? 'danger' : 'primary'"
      :consequence="operatingTarget.operatingEnabled
        ? '停用后该基地将从「基地经营」菜单隐藏，已落库历史数据保持不变。'
        : '开启前系统将校验该基地一对一绑定分公司/子公司/分支机构节点且不与他基地或「镇江保密区」子树重叠。'"
      :busy="operatingBusy"
      @close="operatingTarget = null"
      @ok="confirmOperatingToggle"
    />
  </div>
</template>
