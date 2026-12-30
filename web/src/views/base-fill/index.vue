<script setup lang="ts">
// 填报总览 /base-fill/:taskId? — 任务负责人视图 (刀A-2, 2026-11-12; 设计定案 8/9/20):
// 组头 = 任务段 (任务名/态/保底提示/预估 X 已报 Y/点结钮), 行 = 人×任务 (填报天数/缺填天数/
// 合计量/修改次数), 点行展开单行迷你矩阵 (31 日期格直用 OaEditableCell, 格级即时保存走
// /task/daily 传 empId 代改, 已点结月锁灰) + 考勤对照行; 点结 = 定稿核对弹窗 (settle-recon)。
// 非菜单路由 (基地管理/薪资月表预警条进入; perm 吃容器键 page:base); 汇总/展开判据住 biz/baseFill.ts。
// 刀3切片4: ToolRow「刷新」迁页头默认槽 (词面/禁用语义原样), 操作列空表头补「操作」。
import { computed, shallowRef, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { RefreshCw } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import Banner from '@/components/Banner.vue'
import ListPane from '@/components/ListPane.vue'
import OaRangeField from '@/components/OaRangeField.vue'
import BaseSettleReconModal from '@/components/BaseSettleReconModal.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import FillMatrix from './FillMatrix.vue'
import { useFilterRail } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  filterTableRows,
  isColumnFilterActive,
  sortTableRows,
} from '@/biz/tableFilter'
import {
  fetchBaseFillOverview, saveBaseDaily, type BaseFillGroup,
} from '@/data/base'
import {
  fillListRows, type FillListRow,
} from '@/biz/baseFill'
import { monthText } from '@/utils/format'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const canMember = computed(() => auth.hasPoint(PT['basetask.member']))

// ──── 筛选 (成员关键词/任务/日期区间, 默认当月; 汇总按区间聚合, 编辑锁态按月判) ────
const ym = monthText()
const kw = shallowRef('')
const taskFilter = shallowRef(String(route.params.taskId ?? ''))
const rangeFrom = shallowRef(`${ym}-01`)
const rangeTo = shallowRef(`${ym}-${String(new Date(Number(ym.slice(0, 4)), Number(ym.slice(5, 7)), 0).getDate()).padStart(2, '0')}`)

const groups = shallowRef<BaseFillGroup[]>([])
const loading = shallowRef(false)
const loadErr = shallowRef('')

async function load(): Promise<void> {
  if (loading.value) return
  loading.value = true
  loadErr.value = ''
  try {
    const rows = await fetchBaseFillOverview({
      taskId: taskFilter.value || undefined,
      from: rangeFrom.value,
      to: rangeTo.value,
    })
    groups.value = rows
  } catch (e) {
    groups.value = []
    loadErr.value = e instanceof Error && e.message ? e.message : '读取填报总览失败'
  }
  loading.value = false
}

watch([rangeFrom, rangeTo], ([f, t]) => {
  if (f && t && f <= t) void load()
})

watch(() => route.params.taskId, (v) => {
  const next = String(v ?? '')
  if (next !== taskFilter.value) {
    taskFilter.value = next
    void load()
  }
})

useKeepAliveRefresh(() => void load())

const page = shallowRef(1)
const pageSize = shallowRef(20)

function memberMatchKw(r: FillListRow, q: string): boolean {
  if (!q) return true
  if (r.kind !== 'member') return false
  return r.m.empName.includes(q) || r.g.task.title.includes(q) || r.g.task.projectName.includes(q)
}

// ──── 列表列 (组头行与成员行同列对齐: 数值列组头显组内合计, 名称列组头显任务段) ────
const listCols: OaCol<FillListRow>[] = [
  {
    key: 'name',
    title: '任务 / 成员',
    filterType: 'text',
    filterValue: (r) => (r.kind === 'task' ? (r.g.task.title || r.g.task.projectName) : r.m.empName),
    sortValue: (r) => (r.kind === 'task' ? (r.g.task.title || r.g.task.projectName) : r.m.empName),
  },
  {
    key: 'filledDays',
    title: '填报天数',
    num: true,
    width: 'w-[96px]',
    filterType: 'num',
    filterValue: (r) => (r.kind === 'task' ? r.filledDays : r.m.filledDays),
    sortValue: (r) => (r.kind === 'task' ? r.filledDays : r.m.filledDays),
    text: (r) => String(r.kind === 'task' ? r.filledDays : r.m.filledDays),
  },
  {
    key: 'missingDays',
    title: '缺填天数',
    num: true,
    width: 'w-[96px]',
    filterType: 'num',
    filterValue: (r) => (r.kind === 'task' ? r.missingDays : r.m.missingDays),
    sortValue: (r) => (r.kind === 'task' ? r.missingDays : r.m.missingDays),
    text: (r) => String(r.kind === 'task' ? r.missingDays : r.m.missingDays),
  },
  {
    key: 'totalQty',
    title: '合计量',
    num: true,
    width: 'w-[110px]',
    filterType: 'num',
    filterValue: (r) => (r.kind === 'task' ? r.g.totalQty : r.m.totalQty),
    sortValue: (r) => (r.kind === 'task' ? r.g.totalQty : r.m.totalQty),
    text: (r) => (r.kind === 'task' ? r.g.totalQty : r.m.totalQty),
  },
  {
    key: 'editCount',
    title: '修改次数',
    num: true,
    width: 'w-[96px]',
    filterType: 'num',
    filterValue: (r) => (r.kind === 'task' ? r.editCount : r.m.editCount),
    sortValue: (r) => (r.kind === 'task' ? r.editCount : r.m.editCount),
    text: (r) => String(r.kind === 'task' ? r.editCount : r.m.editCount),
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[150px]',
    type: 'actions',
    acts: (r) => r.kind === 'task'
      ? (canMember.value ? ([{ k: 'settle', t: '点结', icon: 'check' }] as OaRowAct[])  : [])
      : [{ k: 'expand', t: expanded.value.includes(r.key) ? '收起' : '展开', icon: 'chev' }],
  },
]

const allFillRows = computed<FillListRow[]>(() => fillListRows(groups.value))
const memberBaseRows = computed<FillListRow[]>(() => {
  const q = kw.value.trim()
  return allFillRows.value.filter((r) => r.kind === 'member' && memberMatchKw(r, q))
})

const {
  colFilters,
  sort,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => memberBaseRows.value, () => listCols, {
  topFilterKey: () => [kw.value, rangeFrom.value, rangeTo.value, taskFilter.value],
})

const hasAnyColFilter = computed(() => Object.values(colFilters.value).some((f) => isColumnFilterActive(f)))

/** 分组保序输出：仅对成员行做搜索/列筛选/组内排序，组头行始终锚定在其匹配成员上方 */
const rows = computed<FillListRow[]>(() => {
  const q = kw.value.trim()
  const active = hasAnyColFilter.value || q !== ''
  const out: FillListRow[] = []
  let curTask: FillListRow | null = null
  let curMembers: FillListRow[] = []

  const flushGroup = (): void => {
    if (!curTask) return
    const kwMatched = curMembers.filter((r) => memberMatchKw(r, q))
    const colMatched = filterTableRows(kwMatched, listCols, colFilters.value)
    const sorted = sortTableRows(colMatched, listCols, sort.value)
    if (!active || sorted.length > 0) {
      out.push(curTask, ...sorted)
    }
    curTask = null
    curMembers = []
  }

  for (const r of allFillRows.value) {
    if (r.kind === 'task') {
      flushGroup()
      curTask = r
    } else {
      curMembers.push(r)
    }
  }
  flushGroup()
  return out
})

function clearFilters(): void {
  kw.value = ''
  clearColFilters()
  sort.value = { key: '', dir: '' }
  if (taskFilter.value) {
    taskFilter.value = ''
    void router.replace('/base-fill')
    void load()
  }
}

function rowText(r: FillListRow): string {
  if (r.kind === 'task') {
    const est = r.g.task.estQty ? `预估 ${r.g.task.estQty}` : '未设预估'
    const floor = r.g.task.floorQty === '0' || !r.g.task.floorQty ? '无保底' : `保底 ${r.g.task.floorQty}/日`
    return `已报 ${r.g.totalQty} · ${est} · ${floor}`
  }
  return ''
}

// ──── 展开键集 (OaTable expandedKeys 受控; 人×任务行多行同展) ────
const expanded = shallowRef<string[]>([])

function toggleExpand(key: string): void {
  expanded.value = expanded.value.includes(key)
    ? expanded.value.filter((x) => x !== key)
    : [...expanded.value, key]
}

function onAct(row: FillListRow, key: string): void {
  if (key === 'expand') toggleExpand(row.key)
  else if (key === 'settle') openSettle(row.g.task.id)
}

// ──── 点结 (定稿核对弹窗; 月份 = 筛选区间起始月 —— 汇总与点结同看一个月) ────
const reconOpen = shallowRef(false)
const reconTaskId = shallowRef('')
const reconYm = shallowRef(ym)

function openSettle(taskId: string): void {
  reconTaskId.value = taskId
  reconYm.value = rangeFrom.value.slice(0, 7)
  reconOpen.value = true
}

// ──── 格级保存 (OaEditableCell onSave 通道: /task/daily 传 empId 代改; 成功后重拉 ——
//      缺填天数/合计只有服务端重算才是真值, 整页刷新即行内回灌 D4①) ────
async function saveCell(taskId: string, empId: string, date: string, qty: number): Promise<void> {
  await saveBaseDaily({ taskId, empId, reportDate: date, qty })
  await load()
}

const hasFilterRail = useFilterRail(computed(() => ({
  searchEnabled: true,
  search: kw.value,
  searchPlaceholder: '搜成员姓名 / 任务…',
  onUpdateSearch: (v: string) => { kw.value = v; page.value = 1 },
  cols: listCols,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
  onClearAll: clearFilters,
})))

useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'base-fill-refresh',
    label: '刷新',
    icon: RefreshCw,
    disabled: loading.value,
    onClick: () => { void load() },
  },
]))
</script>

<template>
  <div class="page-bounded">
    <PageHeader
      v-if="!hasFilterRail"
      title="填报总览"
      back="/bases"
      hide-title
    >
      <!-- 页面级动作钉页头默认槽最右 (刀3切片4: ToolRow 退役, 词面/禁用语义原样) -->
      <button
        class="btn"
        :disabled="loading"
        @click="load"
      >
        <RefreshCw class="h-4 w-4" />刷新
      </button>
    </PageHeader>

    <!-- 读失败警示条: 手写横幅 utility 串 → 展示件 Banner (无签页位置 = PageHeader 正下第一元素) -->
    <Banner
      v-if="loadErr"
      tone="down"
    >
      {{ loadErr }}
    </Banner>

    <div
      v-if="hasFilterRail"
      class="flex flex-none items-center justify-between gap-2 pb-1"
    >
      <OaRangeField
        v-model:start="rangeFrom"
        v-model:end="rangeTo"
        kind="date"
        class="iw-fill"
      />
    </div>

    <ListPane
      v-model:search="kw"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:expanded-keys="expanded"
      header-filter
      :hide-top-bar="hasFilterRail"
      search-enabled
      search-placeholder="搜成员姓名 / 任务…"
      :cols="listCols"
      :rows="rows"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :has-extra-active="Boolean(taskFilter)"
      :row-key="(r: FillListRow) => r.key"
      :row-class="(r: FillListRow) => r.kind === 'task' ? 'bg-panel-2' : ''"
      empty-text="名下任务在筛选区间内还没有成员报量"
      @reset="clearFilters"
      @act="onAct"
    >
      <template
        v-if="!hasFilterRail"
        #top-left
      >
        <OaRangeField
          v-model:start="rangeFrom"
          v-model:end="rangeTo"
          kind="date"
          class="iw-fill"
        />
      </template>
      <!-- 名称列: 组头 = 任务段 (名+态+组合+已报/预估/保底); 成员行 = 姓名 -->
      <template #cell-name="{ row }">
        <template v-if="row.kind === 'task'">
          <span class="font-semibold text-ink">{{ row.g.task.title || row.g.task.projectName }}</span>
          <span class="badge ml-2">{{ row.g.task.statusText }}</span>
          <div class="text-[12px] text-ink-3">
            {{ rowText(row) }}
          </div>
        </template>
        <template v-else>
          <span class="font-semibold text-ink">{{ row.m.empName }}</span>
        </template>
      </template>
      <!-- 展开: 该人该任务的迷你矩阵 (格级保存) + 考勤对照行 -->
      <template #expand="{ row }">
        <FillMatrix
          v-if="row.kind === 'member'"
          :task-id="row.g.task.id"
          :emp-id="row.m.empId"
          :dailies="row.m.dailies"
          :from="rangeFrom"
          :to="rangeTo"
          :save="(date: string, qty: number) => saveCell(row.g.task.id, row.m.empId, date, qty)"
        />
      </template>
    </ListPane>

    <BaseSettleReconModal
      v-model:open="reconOpen"
      :task-id="reconTaskId"
      :ym="reconYm"
      @saved="load"
    />
  </div>
</template>
