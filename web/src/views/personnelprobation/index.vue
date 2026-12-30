<script setup lang="ts">
// 转正管理 /personnelprobation — 试用到期提醒 + 全部试用期员工 (契约照 server com.jc.oa.hros.personnel)
// 提醒表吃 GET /employee/probations (应转正日距今 <= 30 天, 含已逾期, 按到期日升序);
// 全量表吃 GET /employees?workStatus=1 服务端分页 (keyword 模糊姓名/工号/手机)。
// 转正经 PersonnelFormalizeModal (1 试用 → 2 正式, 日期留空 = 当天), 写后重拉本页两份名单。
import { computed, onMounted, ref, shallowRef } from 'vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useFilterRail } from '@/components/filterRailBridge'
import ProbationStatStrip from './ProbationStatStrip.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import PersonnelFormalizeModal from '@/components/PersonnelFormalizeModal.vue'
import PersonnelProbationAdjustModal from '@/components/PersonnelProbationAdjustModal.vue'
import { approvalStatusText, statusBadge } from '@/data/approval'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  PROBATIONS, PROBATION_LIST, PROBATION_STATUS_TEXT, ensureProbationBoot,
  loadProbationPage, loadProbationStats, loadProbations,
  queryProbationEmployeeFacets, type ProbationReminder,
} from '@/data/personnelFlows'
import { WORK_TYPE_OPTIONS, type PersonnelRow } from '@/data/personnel'
import { readWithToast } from '@/stores/toast'

onMounted(() => {
  void ensureProbationBoot()
})

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走 onMounted 原路 (boot =
// 试用期首页+提醒+统计一把灌), 这里跳过首挂; 再露面整页三路重拉 (保当前筛选页码, 照页头
// 「刷新」钮 reloadAll 口径)
let probationSeen = false
useKeepAliveRefresh(() => {
  if (!probationSeen) {
    probationSeen = true
    return
  }
  void ensureProbationBoot()
  void reloadAll()
})

const keyword = ref('')

type ProbListRow = (typeof PROBATION_LIST.rows)[number]

function listIdOf(r: ProbListRow): string {
  return r.id
}

const listCols: OaCol<ProbListRow>[] = [
  { key: 'empNo', title: '工号', text: (r) => r.empNo || '—', filterType: 'text' },
  { key: 'empName', title: '姓名', strong: true, filterType: 'text' },
  { key: 'departmentName', title: '部门', text: (r) => r.departmentName || '—', filterType: 'enum' },
  { key: 'positionName', title: '岗位', text: (r) => r.positionName || '—', filterType: 'enum' },
  { key: 'workTypeText', title: '用工性质', text: (r) => r.workTypeText || '—', filterType: 'enum' },
  { key: 'hireDate', title: '入职日期', text: (r) => r.hireDate || '—', filterType: 'date' },
  { key: 'status', title: '状态', type: 'badge', text: (r) => r.workStatusText, tone: () => 'warn', filterType: 'enum' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: (): OaRowAct[] => [
      { k: 'formalize', t: '确认转正', icon: 'check', primary: true },
      { k: 'adjust', t: '调整日期', icon: 'calendar' },
    ],
  },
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
  reload: reloadProbList,
  resetAll,
  seedLabels,
} = useServerTableFilter<ProbListRow>({
  cols: () => listCols,
  total: () => PROBATION_LIST.total,
  topFilterKey: () => keyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    await readWithToast(
      () => loadProbationPage({
        keyword: keyword.value,
        page: q.page,
        size: q.pageSize,
        colFilters: q.colFilters,
        sort: q.sort,
      }),
      '读取试用期员工失败，请重试',
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryProbationEmployeeFacets({ keyword: keyword.value }, colKey, kw, activeFilters),
})
seedLabels('workTypeText', WORK_TYPE_OPTIONS.map((w) => [String(w.code), w.label] as const))
seedLabels('status', [['1', PROBATION_STATUS_TEXT]])

function clearFilter(): void {
  keyword.value = ''
  resetAll()
}

// ──── 提醒派生 ────

function daysLeftText(daysLeft: number): string {
  if (daysLeft < 0) return `已逾期 ${-daysLeft} 天`
  if (daysLeft === 0) return '今天到期'
  return `${daysLeft} 天后`
}

function daysLeftClass(daysLeft: number): string {
  if (daysLeft < 0) return 'text-down'
  if (daysLeft <= 7) return 'text-warn'
  return 'text-ink-2'
}

function probationText(months: number | null): string {
  return months === null ? '—' : `${months} 个月`
}

// ──── 转正弹窗 (提醒行与全量行共用) ────

const formalOpen = ref(false)
const formalTarget = ref<{ id: string; empName: string; workStatusText: string } | null>(null)

function openFormalizeReminder(row: ProbationReminder): void {
  formalTarget.value = { id: row.employeeId, empName: row.empName, workStatusText: PROBATION_STATUS_TEXT }
  formalOpen.value = true
}

function openFormalizeRow(row: PersonnelRow): void {
  formalTarget.value = row
  formalOpen.value = true
}

/** 调整转正日期弹窗 (提醒行与全量行共用, 形态照目标站 p19) */
const adjustOpen = ref(false)
const adjustTarget = ref<{ id: string; empName: string; hireDate: string; probationMonths: number | null } | null>(null)

function openAdjustReminder(row: ProbationReminder): void {
  adjustTarget.value = {
    id: row.employeeId, empName: row.empName,
    hireDate: row.hireDate, probationMonths: row.probationMonths,
  }
  adjustOpen.value = true
}

function openAdjustRow(row: PersonnelRow): void {
  adjustTarget.value = {
    id: row.id, empName: row.empName,
    hireDate: row.hireDate, probationMonths: row.probationMonths,
  }
  adjustOpen.value = true
}

// ──── 列表列配置 (OaTable 统一壳, 列表控件统一刀2批2: 提醒表前端切片带统一分页, 全量表服务端分页;
// 剩余/审批状态两列按行变色走 cell 槽, 行钮确认转正实底、调整日期蓝) ────

const remindPage = shallowRef(1)
const remindSize = shallowRef(20)

type ReminderRow = ProbationReminder

function empIdOf(r: ReminderRow): string {
  return r.employeeId
}

const remindCols: OaCol<ReminderRow>[] = [
  { key: 'empName', title: '姓名', strong: true, filterType: 'text' },
  { key: 'empNo', title: '工号', text: (r) => r.empNo || '—', filterType: 'text' },
  { key: 'depName', title: '部门', text: (r) => r.depName || '—', filterType: 'enum' },
  { key: 'positionName', title: '岗位', text: (r) => r.positionName || '—', filterType: 'enum' },
  { key: 'hireDate', title: '入职日期', text: (r) => r.hireDate || '—', filterType: 'date' },
  { key: 'probation', title: '试用期', text: (r) => probationText(r.probationMonths), filterType: 'num' },
  { key: 'dueDate', title: '应转正日', text: (r) => r.dueDate || '—', filterType: 'date' },
  { key: 'daysLeft', title: '剩余', filterType: 'num' },
  { key: 'approval', title: '审批状态', filterType: 'enum', text: (r) => (r.pendingApprovalStatus !== null ? approvalStatusText(r.pendingApprovalStatus) : '—') },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: (): OaRowAct[] => [
      { k: 'formalize', t: '确认转正', icon: 'check', primary: true },
      { k: 'adjust', t: '调整日期', icon: 'calendar' },
    ],
  },
]

function onRemindAct(row: ReminderRow, key: string): void {
  if (key === 'formalize') openFormalizeReminder(row)
  else if (key === 'adjust') openAdjustReminder(row)
}

function onListAct(row: ProbListRow, key: string): void {
  if (key === 'formalize') openFormalizeRow(row)
  else if (key === 'adjust') openAdjustRow(row)
}

async function reloadAll(): Promise<void> {
  await Promise.all([
    reloadProbList(),
    readWithToast(() => loadProbations(), '读取试用到期提醒失败，请重试'),
    readWithToast(() => loadProbationStats(), '读取转正统计失败，请重试'),
  ])
}

useFilterRail(computed(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索姓名 / 工号 / 手机号',
  onUpdateSearch: (v: string) => { keyword.value = v },
  cols: visibleCols.value,
  priorityCols: ['departmentName', 'positionName', 'workTypeText', 'status', 'hireDate', 'empName', 'empNo'],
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
      tag="personnelProbation"
      :retry="ensureProbationBoot"
    />

    <!-- KPI 概览带 (子件 ProbationStatStrip): 与两张名单表分文件, 看板/概览件与表格壳不再同文件共现 -->
    <ProbationStatStrip />

    <!-- 到期提醒 (ListPane 无筛选签: 表格从卡顶开始; 原「重新拉取」纯读刷新钮删除,
         重载归露面刷新与弹窗回执) -->
    <h2 class="text-[13.5px] font-semibold text-ink">
      转正提醒
    </h2>
    <ListPane
      v-model:page="remindPage"
      v-model:page-size="remindSize"
      header-filter
      :cols="remindCols"
      :rows="PROBATIONS"
      :row-key="empIdOf"
      empty-text="暂无临期转正提醒；下一个 30 天窗口内没有人到期。"
      @act="onRemindAct"
    >
      <template #cell-daysLeft="{ row }">
        <span
          class="font-semibold"
          :class="daysLeftClass(row.daysLeft)"
        >{{ daysLeftText(row.daysLeft) }}</span>
      </template>
      <template #cell-approval="{ row }">
        <span
          v-if="row.pendingApprovalStatus !== null"
          class="badge"
          :class="statusBadge(row.pendingApprovalStatus)"
        >{{ approvalStatusText(row.pendingApprovalStatus) }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
    </ListPane>

    <!-- 全部试用期员工 (表头筛选 + 极简顶栏) -->
    <h2 class="text-[13.5px] font-semibold text-ink">
      全部试用期员工
    </h2>
    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      hide-top-bar
      search-enabled
      search-placeholder="搜索姓名 / 工号 / 手机号"
      :cols="visibleCols"
      :rows="PROBATION_LIST.rows"
      :total="PROBATION_LIST.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="listIdOf"
      empty-text="没有符合条件的试用期员工；确认入职时试用期大于 0 的员工会出现在这里。"
      @reset="clearFilter"
      @act="onListAct"
    />

    <PersonnelFormalizeModal
      v-model:open="formalOpen"
      :row="formalTarget"
      @done="reloadAll"
    />

    <PersonnelProbationAdjustModal
      v-model:open="adjustOpen"
      :row="adjustTarget"
      @done="reloadAll"
    />
  </div>
</template>
