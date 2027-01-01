<script setup lang="ts">
// 关怀通知 /personnelcare — 轻台账 (只列名单, 不发短信/不建消息)
// 四个页签: 生日关怀 / 入职周年 / 试用到期 / 合同到期, 全部按「今天起 30 天内」口径:
//   生日、入职周年由在职员工全集现算 (见 data/personnelCare);
//   试用到期吃 GET /employee/probations (含已逾期); 合同到期吃 /contract/signed?expiring=1。
// 试用到期页签可直接办理转正 (PersonnelFormalizeModal), 写后重拉本页名单。
import { computed, ref, shallowRef } from 'vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import type { RailSubTab } from '@/layouts/railLayout'
import ListPane from '@/components/ListPane.vue'
import PageHeader from '@/components/PageHeader.vue'
import CareStatStrip from './CareStatStrip.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import PersonnelFormalizeModal from '@/components/PersonnelFormalizeModal.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import {
  CARE_ANNIVERSARIES, CARE_BIRTHDAYS, CARE_CONTRACTS, ensureCareBoot, loadCareBoard,
} from '@/data/personnelCare'
import { PROBATIONS, PROBATION_STATUS_TEXT, type ProbationReminder } from '@/data/personnelFlows'
import { readWithToast } from '@/stores/toast'
import { daysBetween, todayText } from '@/utils/format'

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂走 ensureCareBoot 单飞 (hydrate 即
// loadCareBoard, 再直拉会双发), 这里跳过首挂; 再露面重拉四名单 (生日/周年/试用/合同露面见最新,
// 失败人话 toast 照页头刷新钮口径)
let careSeen = false
useKeepAliveRefresh(() => {
  void ensureCareBoot()
  if (!careSeen) {
    careSeen = true
    return
  }
  void readWithToast(loadCareBoard, '刷新关怀名单失败，请重试')
})

const TABS = [
  { key: 'birthday', label: '生日关怀' },
  { key: 'anniversary', label: '入职周年' },
  { key: 'probation', label: '试用到期' },
  { key: 'contract', label: '合同到期' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = ref<TabKey>('birthday')

function tabCount(key: TabKey): number {
  if (key === 'birthday') return CARE_BIRTHDAYS.length
  if (key === 'anniversary') return CARE_ANNIVERSARIES.length
  if (key === 'probation') return PROBATIONS.length
  return CARE_CONTRACTS.length
}

/** 分段签清单 (计数走「· N」尾巴, 0 时藏 — 项目详情「结算申请 · 10」同款口径) */
const tabItems = computed(() => TABS.map((t) => {
  const n = tabCount(t.key)
  return { key: t.key, label: n > 0 ? `${t.label} · ${n}` : t.label }
}))

const today = ref(todayText())

function daysText(daysLeft: number): string {
  if (daysLeft === 0) return '今天'
  return `${daysLeft} 天后`
}

function daysClass(daysLeft: number): string {
  if (daysLeft === 0) return 'text-up'
  if (daysLeft <= 7) return 'text-warn'
  return 'text-ink-2'
}

function contractDays(row: { endDate: string }): number {
  return daysBetween(today.value, row.endDate)
}

// ──── 试用到期 → 办理转正 ────

const formalOpen = ref(false)
const formalTarget = ref<{ id: string; empName: string; workStatusText: string } | null>(null)

function openFormalize(row: ProbationReminder): void {
  formalTarget.value = { id: row.employeeId, empName: row.empName, workStatusText: PROBATION_STATUS_TEXT }
  formalOpen.value = true
}

async function refreshAll(): Promise<void> {
  await readWithToast(loadCareBoard, '刷新关怀名单失败，请重试')
}

// ──── 列表列配置 (OaTable 统一壳, 列表控件统一刀2批2: 四签互斥共用一对分页状态, 前端切片;
// 剩余列按行变色走 cell 槽) ────

const carePage = shallowRef(1)
const careSize = shallowRef(20)

function careIdOf(r: { id: string }): string {
  return r.id
}

function probIdOf(r: ProbationReminder): string {
  return r.employeeId
}

type BirthdayRow = (typeof CARE_BIRTHDAYS)[number]

const birthdayCols: OaCol<BirthdayRow>[] = [
  { key: 'empName', title: '姓名', strong: true, filterType: 'text' },
  { key: 'departmentName', title: '部门', text: (r) => r.departmentName || '—', filterType: 'enum' },
  { key: 'anchorDate', title: '生日', filterType: 'text' },
  { key: 'nextDate', title: '下次生日', filterType: 'date' },
  { key: 'daysLeft', title: '剩余', filterType: 'num' },
]

type AnniversaryRow = (typeof CARE_ANNIVERSARIES)[number]

const anniversaryCols: OaCol<AnniversaryRow>[] = [
  { key: 'empName', title: '姓名', strong: true, filterType: 'text' },
  { key: 'departmentName', title: '部门', text: (r) => r.departmentName || '—', filterType: 'enum' },
  { key: 'anchorDate', title: '入职日期', filterType: 'date' },
  { key: 'nextDate', title: '周年日', filterType: 'date' },
  { key: 'years', title: '周年数', text: (r) => `第 ${r.years} 年`, filterType: 'num' },
  { key: 'daysLeft', title: '剩余', filterType: 'num' },
]

const probCols: OaCol<ProbationReminder>[] = [
  { key: 'empName', title: '姓名', strong: true, filterType: 'text' },
  { key: 'depName', title: '部门', text: (r) => r.depName || '—', filterType: 'enum' },
  { key: 'positionName', title: '岗位', text: (r) => r.positionName || '—', filterType: 'enum' },
  { key: 'hireDate', title: '入职日期', text: (r) => r.hireDate || '—', filterType: 'date' },
  { key: 'dueDate', title: '应转正日', text: (r) => r.dueDate || '—', filterType: 'date' },
  { key: 'daysLeft', title: '剩余', filterType: 'num' },
  { key: 'op', title: '操作', type: 'actions', acts: (): OaRowAct[] => [{ k: 'formalize', t: '办理转正', icon: 'check', primary: true }] },
]

function onProbAct(row: ProbationReminder, key: string): void {
  if (key === 'formalize') openFormalize(row)
}

type ContractCareRow = (typeof CARE_CONTRACTS)[number]

const contractCareCols: OaCol<ContractCareRow>[] = [
  { key: 'empName', title: '员工', strong: true, filterType: 'text' },
  { key: 'departmentName', title: '部门', text: (r) => r.departmentName || '—', filterType: 'enum' },
  { key: 'contractTypeTitle', title: '合同类型', text: (r) => r.contractTypeTitle || '—', filterType: 'enum' },
  { key: 'contractNo', title: '合同编号', text: (r) => r.contractNo || '—', filterType: 'text' },
  { key: 'endDate', title: '结束日期', text: (r) => r.endDate || '—', filterType: 'date' },
  { key: 'daysLeft', title: '剩余', filterType: 'num' },
  { key: 'status', title: '状态', type: 'badge', text: (r) => r.statusText, tone: () => 'warn', filterType: 'enum' },
]
const birthdayHf = useTableHeaderFilter(() => CARE_BIRTHDAYS, () => birthdayCols)
const anniversaryHf = useTableHeaderFilter(() => CARE_ANNIVERSARIES, () => anniversaryCols)
const probHf = useTableHeaderFilter(() => PROBATIONS, () => probCols)
const contractHf = useTableHeaderFilter(() => CARE_CONTRACTS, () => contractCareCols)

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => {
  if (tab.value === 'birthday') {
    return {
      cols: birthdayCols,
      colFilters: birthdayHf.colFilters.value,
      conflictCols: birthdayHf.conflictCols.value,
      facetLoader: birthdayHf.facetLoader,
      priorityCols: ['departmentName', 'nextDate', 'daysLeft'],
      onUpdateColFilters: (next) => { birthdayHf.colFilters.value = next },
      onClearAll: birthdayHf.clearColFilters,
    }
  }
  if (tab.value === 'anniversary') {
    return {
      cols: anniversaryCols,
      colFilters: anniversaryHf.colFilters.value,
      conflictCols: anniversaryHf.conflictCols.value,
      facetLoader: anniversaryHf.facetLoader,
      priorityCols: ['departmentName', 'nextDate', 'years', 'daysLeft'],
      onUpdateColFilters: (next) => { anniversaryHf.colFilters.value = next },
      onClearAll: anniversaryHf.clearColFilters,
    }
  }
  if (tab.value === 'probation') {
    return {
      cols: probCols,
      colFilters: probHf.colFilters.value,
      conflictCols: probHf.conflictCols.value,
      facetLoader: probHf.facetLoader,
      priorityCols: ['depName', 'positionName', 'dueDate', 'daysLeft'],
      onUpdateColFilters: (next) => { probHf.colFilters.value = next },
      onClearAll: probHf.clearColFilters,
    }
  }
  return {
    cols: contractCareCols,
    colFilters: contractHf.colFilters.value,
    conflictCols: contractHf.conflictCols.value,
    facetLoader: contractHf.facetLoader,
    priorityCols: ['departmentName', 'contractTypeTitle', 'endDate', 'daysLeft', 'status'],
    onUpdateColFilters: (next) => { contractHf.colFilters.value = next },
    onClearAll: contractHf.clearColFilters,
  }
}))

const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => tabItems.value.map((t) => ({
  name: `personnelcare:${t.key}`,
  title: t.label,
  shortLabel: t.label.slice(0, 2),
  active: tab.value === t.key,
  onSelect: () => { tab.value = t.key },
}))))
</script>

<template>
  <div class="page-bounded">
    <!-- 中心子页自绘骨架 (两中心退役: TabCenter 对 personnel 退役): 标题 + 中心签 -->
    <PageHeader title="员工管理" />

    <DataLoadBanner
      tag="personnelCare"
      :retry="ensureCareBoot"
    />

    <!-- 页签 + 面板槽 (分段签视觉单源 Tabs.vue; 每签的计数卡随签归位) -->
    <OptionalPageTabs
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="tabItems"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <!-- 名单列表 (ListPane 无筛选签: 表格从卡顶开始; 原「刷新名单」纯读刷新钮删除,
           重载归露面刷新与转正弹窗回执) -->
      <!-- KPI 概览带 (子件 CareStatStrip): 与名单表分文件, 看板/概览件与表格壳不再同文件共现 -->
      <CareStatStrip :tab="tab" />

      <!-- 生日关怀 -->
      <ListPane
        v-if="tab === 'birthday'"
        v-model:page="carePage"
        v-model:page-size="careSize"
        v-model:col-filters="birthdayHf.colFilters.value"
        v-model:sort="birthdayHf.sort.value"
        header-filter
        :hide-top-bar="hasFilterRail"
        :cols="birthdayCols"
        :rows="birthdayHf.filteredRows.value"
        :facet-loader="birthdayHf.facetLoader"
        :conflict-cols="birthdayHf.conflictCols.value"
        :filter-epoch="birthdayHf.filterEpoch.value"
        :row-key="careIdOf"
        empty-text="未来 30 天没有在职员工过生日；生日取自员工档案的出生日期，未填则不出行。"
        @reset="birthdayHf.clearColFilters"
      >
        <template #cell-daysLeft="{ row }">
          <span
            class="font-semibold"
            :class="daysClass(row.daysLeft)"
          >{{ daysText(row.daysLeft) }}</span>
        </template>
      </ListPane>

      <!-- 入职周年 -->
      <ListPane
        v-else-if="tab === 'anniversary'"
        v-model:page="carePage"
        v-model:page-size="careSize"
        v-model:col-filters="anniversaryHf.colFilters.value"
        v-model:sort="anniversaryHf.sort.value"
        header-filter
        :hide-top-bar="hasFilterRail"
        :cols="anniversaryCols"
        :rows="anniversaryHf.filteredRows.value"
        :facet-loader="anniversaryHf.facetLoader"
        :conflict-cols="anniversaryHf.conflictCols.value"
        :filter-epoch="anniversaryHf.filterEpoch.value"
        :row-key="careIdOf"
        empty-text="未来 30 天没有在职员工的入职周年。"
        @reset="anniversaryHf.clearColFilters"
      >
        <template #cell-daysLeft="{ row }">
          <span
            class="font-semibold"
            :class="daysClass(row.daysLeft)"
          >{{ daysText(row.daysLeft) }}</span>
        </template>
      </ListPane>

      <!-- 试用到期 -->
      <ListPane
        v-else-if="tab === 'probation'"
        v-model:page="carePage"
        v-model:page-size="careSize"
        v-model:col-filters="probHf.colFilters.value"
        v-model:sort="probHf.sort.value"
        header-filter
        :hide-top-bar="hasFilterRail"
        :cols="probCols"
        :rows="probHf.filteredRows.value"
        :facet-loader="probHf.facetLoader"
        :conflict-cols="probHf.conflictCols.value"
        :filter-epoch="probHf.filterEpoch.value"
        :row-key="probIdOf"
        empty-text="未来 30 天没有试用期员工到应转正日。"
        @reset="probHf.clearColFilters"
        @act="onProbAct"
      >
        <template #cell-daysLeft="{ row }">
          <span
            class="font-semibold"
            :class="row.daysLeft < 0 ? 'text-down' : daysClass(row.daysLeft)"
          >{{ row.daysLeft < 0 ? `已逾期 ${-row.daysLeft} 天` : daysText(row.daysLeft) }}</span>
        </template>
      </ListPane>

      <!-- 合同到期 -->
      <ListPane
        v-else
        v-model:page="carePage"
        v-model:page-size="careSize"
        v-model:col-filters="contractHf.colFilters.value"
        v-model:sort="contractHf.sort.value"
        header-filter
        :hide-top-bar="hasFilterRail"
        :cols="contractCareCols"
        :rows="contractHf.filteredRows.value"
        :facet-loader="contractHf.facetLoader"
        :conflict-cols="contractHf.conflictCols.value"
        :filter-epoch="contractHf.filterEpoch.value"
        :row-key="careIdOf"
        empty-text="未来 30 天没有执行中合同到期。"
        @reset="contractHf.clearColFilters"
      >
        <template #cell-daysLeft="{ row }">
          <span
            class="font-semibold"
            :class="daysClass(contractDays(row))"
          >{{ daysText(contractDays(row)) }}</span>
        </template>
      </ListPane>
    </OptionalPageTabs>

    <PersonnelFormalizeModal
      v-model:open="formalOpen"
      :row="formalTarget"
      @done="refreshAll"
    />
  </div>
</template>
