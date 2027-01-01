<script setup lang="ts">
// 合同管理 /personnelcontract — 前端合同全族 (契约照 server com.jc.oa.hros.contract)
// 四页签:
//   已签合同 / 签订记录 → ContractLedgerTab.vue (筛选 + 分页 + 续签/办结/解除/终止/调整类型);
//   未签员工 → GET /contract/not-signed (在职/试用且无有效合同, 行内直接去签订);
//   待解除 → GET /contract/need-terminate (离职流程联动入口, 「去处理」带员工筛选跳已签台账)。
// 写动作全走 coding-write-modal 钦定壳 + submitWithToast, CTR-1xxx 后端原句上屏 (data 层只抛异常)。
// 按钮不做前端权限显隐 (红线 G 划界, 照 org/personnel 口径): 写点仅 admin 基线且写闸在后端。
import { computed, onMounted, ref, watch } from 'vue'
import { Plus } from 'lucide-vue-next'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { RailSubTab } from '@/layouts/railLayout'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import PersonnelContractSignModal from '@/components/PersonnelContractSignModal.vue'
import ContractLedgerTab from './ContractLedgerTab.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  CONTRACT_NEED_TERMINATE, CONTRACT_NOT_SIGNED,
  ensureContractBoot, loadNeedTerminate, loadNotSigned,
  queryNeedTerminateFacets, queryNotSignedFacets,
} from '@/data/personnelContract'
import { WORK_TYPE_OPTIONS } from '@/data/personnel'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { readWithToast } from '@/stores/toast'

/** 台账子组件 (已签/记录两签的 ContractLedgerTab) 重挂键: 露面刷新时翻一位 → 自拉最新 */
const ledgerEpoch = ref(0)

onMounted(() => {
  void ensureContractBoot()
})

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走 onMounted 原路 (boot =
// 字典+概况+已签首页一把灌), 这里跳过首挂; 再露面按当前页签最小化重拉 ——
// 台账两签翻 epoch 重挂自拉, 未签/待解除按现筛选重查 (切签惰性首拉口径不变)
let contractSeen = false
useKeepAliveRefresh(() => {
  if (!contractSeen) {
    contractSeen = true
    return
  }
  void ensureContractBoot()
  if (tab.value === 'signed' || tab.value === 'records') ledgerEpoch.value++
  else if (tab.value === 'notSigned') void runNotSignedQuery()
  else void runNeedQuery()
})

const TABS = [
  { key: 'signed', label: '已签合同' },
  { key: 'records', label: '签订记录' },
  { key: 'notSigned', label: '未签员工' },
  { key: 'needTerminate', label: '待解除' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = ref<TabKey>('signed')

// ──── 未签员工 ────

type NotSignedRow = (typeof CONTRACT_NOT_SIGNED.rows)[number]
type NeedRow = (typeof CONTRACT_NEED_TERMINATE.rows)[number]

function empIdOf(r: { employeeId: string }): string {
  return r.employeeId
}

const notSignedCols: OaCol<NotSignedRow>[] = [
  { key: 'empNo', title: '工号', text: (r) => r.empNo || '—', filterType: 'text' },
  { key: 'empName', title: '姓名', strong: true, filterType: 'text' },
  { key: 'departmentName', title: '部门', text: (r) => r.departmentName || '—', filterType: 'enum' },
  { key: 'positionName', title: '岗位', text: (r) => r.positionName || '—', filterType: 'enum' },
  { key: 'hireDate', title: '入职日期', text: (r) => r.hireDate || '—', filterType: 'date' },
  { key: 'status', title: '状态', type: 'badge', text: (r) => r.workStatusText || '—', tone: () => 'warn', filterType: 'enum' },
  { key: 'workTypeText', title: '用工性质', text: (r) => r.workTypeText || '—', filterType: 'enum' },
  { key: 'lastContractEndDate', title: '历史末份合同结束日', text: (r) => r.lastContractEndDate || '无合同记录', filterType: 'date' },
  { key: 'op', title: '操作', type: 'actions', acts: (): OaRowAct[] => [{ k: 'sign', t: '去签订', icon: 'send' }] },
]

const notSignedKeyword = ref('')
const notSignedLoaded = ref(false)
const {
  page: notSignedPage,
  pageSize: notSignedSize,
  colFilters: notSignedColFilters,
  sort: notSignedSort,
  filterEpoch: notSignedEpoch,
  visibleCols: notSignedVisibleCols,
  conflictCols: notSignedConflictCols,
  facetLoader: notSignedFacetLoader,
  reload: runNotSignedQuery,
  resetAll: resetNotSigned,
  seedLabels: seedNotSignedLabels,
} = useServerTableFilter<NotSignedRow>({
  cols: () => notSignedCols,
  total: () => CONTRACT_NOT_SIGNED.total,
  topFilterKey: () => notSignedKeyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    if (await readWithToast(() => loadNotSigned({
      keyword: notSignedKeyword.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    }), '读取未签员工失败，请重试')) {
      notSignedLoaded.value = true
    }
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryNotSignedFacets({ keyword: notSignedKeyword.value }, colKey, kw, activeFilters),
})
seedNotSignedLabels('workTypeText', WORK_TYPE_OPTIONS.map((w) => [String(w.code), w.label] as const))
seedNotSignedLabels('status', [['1', '试用期'], ['2', '正式'], ['3', '待离职'], ['4', '已离职']])

function clearNotSignedFilter(): void {
  notSignedKeyword.value = ''
  resetNotSigned()
}

// ──── 待解除 ────

const needCols: OaCol<NeedRow>[] = [
  { key: 'empNo', title: '工号', text: (r) => r.empNo || '—', filterType: 'text' },
  { key: 'empName', title: '姓名', strong: true, filterType: 'text' },
  { key: 'leaveDate', title: '离职日期', text: (r) => r.leaveDate || '—', filterType: 'date' },
  { key: 'contractCount', title: '有效合同数', filterType: 'num' },
  { key: 'minDate', title: '最早结束日', text: (r) => r.minContractEndDate || '长期', filterType: 'date' },
  { key: 'maxDate', title: '最晚结束日', text: (r) => r.maxContractEndDate || '长期', filterType: 'date' },
  { key: 'op', title: '操作', type: 'actions', acts: (): OaRowAct[] => [{ k: 'handle', t: '去处理', icon: 'flag', primary: true }] },
]

const needKeyword = ref('')
const needLoaded = ref(false)
const {
  page: needPage,
  pageSize: needSize,
  colFilters: needColFilters,
  sort: needSort,
  filterEpoch: needEpoch,
  visibleCols: needVisibleCols,
  conflictCols: needConflictCols,
  facetLoader: needFacetLoader,
  reload: runNeedQuery,
  resetAll: resetNeed,
} = useServerTableFilter<NeedRow>({
  cols: () => needCols,
  total: () => CONTRACT_NEED_TERMINATE.total,
  topFilterKey: () => needKeyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    if (await readWithToast(
      () => loadNeedTerminate({
        keyword: needKeyword.value,
        page: q.page,
        size: q.pageSize,
        colFilters: q.colFilters,
        sort: q.sort,
      }),
      '读取待解除员工失败，请重试',
    )) {
      needLoaded.value = true
    }
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryNeedTerminateFacets({ keyword: needKeyword.value }, colKey, kw, activeFilters),
})

function clearNeedFilter(): void {
  needKeyword.value = ''
  resetNeed()
}

const hasContractFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => {
  if (tab.value === 'notSigned') {
    return {
      searchEnabled: true,
      search: notSignedKeyword.value,
      searchPlaceholder: '搜索姓名 / 工号 / 手机…',
      cols: notSignedVisibleCols.value,
      colFilters: notSignedColFilters.value,
      conflictCols: notSignedConflictCols.value,
      facetLoader: notSignedFacetLoader,
      priorityCols: ['departmentName', 'positionName', 'status', 'workTypeText'],
      onUpdateColFilters: (next) => { notSignedColFilters.value = next },
      onClearAll: clearNotSignedFilter,
    }
  }
  if (tab.value === 'needTerminate') {
    return {
      searchEnabled: true,
      search: needKeyword.value,
      searchPlaceholder: '搜索姓名 / 工号…',
      cols: needVisibleCols.value,
      colFilters: needColFilters.value,
      conflictCols: needConflictCols.value,
      facetLoader: needFacetLoader,
      priorityCols: ['departmentName', 'positionName', 'leaveDate', 'leaveTypeText'],
      onUpdateColFilters: (next) => { needColFilters.value = next },
      onClearAll: clearNeedFilter,
    }
  }
  return null
}))

// 页签首次进入才拉 (已签台账由 ContractLedgerTab 自己拉)
watch(tab, (t) => {
  if (t === 'notSigned' && !notSignedLoaded.value) void runNotSignedQuery()
  if (t === 'needTerminate' && !needLoaded.value) void runNeedQuery()
})

// ──── 已签台账的员工筛选跳转 (待解除「去处理」) ────

const focusEmployeeId = ref('')
const focusEmployeeName = ref('')
const focusSeq = ref(0)

function goHandle(row: { employeeId: string; empName: string }): void {
  focusEmployeeId.value = row.employeeId
  focusEmployeeName.value = row.empName
  focusSeq.value += 1
  tab.value = 'signed'
}

// ──── 签订弹窗 (页头新增 + 未签员工行内带入) ────

const signOpen = ref(false)
const signPresetEmployeeId = ref('')

function openSign(employeeId = ''): void {
  signPresetEmployeeId.value = employeeId
  signOpen.value = true
}

// ──── 未签员工 / 待解除动作处理 ────

function onNotSignedAct(row: NotSignedRow, key: string): void {
  if (key === 'sign') openSign(row.employeeId)
}

function onNeedAct(row: NeedRow, key: string): void {
  if (key === 'handle') goHandle(row)
}

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'contract-sign', label: '签订合同', icon: Plus, primary: true, onClick: () => openSign() },
]))
const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => TABS.map((t) => ({
  name: `personnelcontract:${t.key}`,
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
        class="btn primary"
        @click="openSign()"
      >
        <Plus class="h-4 w-4" />签订合同
      </button>
    </PageHeader>

    <DataLoadBanner
      tag="personnelContract"
      :retry="ensureContractBoot"
    />

    <!-- 页签 + 面板槽 (分段签视觉单源 Tabs.vue); 四级签保持子页首元素 (两行签贴成一叠) -->
    <OptionalPageTabs
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <!-- 已签 / 签订记录 (key 带 epoch: 露面刷新翻一位 → 重挂自拉最新) -->
      <ContractLedgerTab
        v-if="tab === 'signed'"
        :key="`signed-${ledgerEpoch}`"
        mode="signed"
        :focus-employee-id="focusEmployeeId"
        :focus-employee-name="focusEmployeeName"
        :focus-seq="focusSeq"
      />
      <ContractLedgerTab
        v-else-if="tab === 'records'"
        :key="`records-${ledgerEpoch}`"
        mode="records"
      />

      <!-- 未签员工 (表头筛选 + 极简顶栏) -->
      <template v-else-if="tab === 'notSigned'">
        <ListPane
          v-model:search="notSignedKeyword"
          v-model:col-filters="notSignedColFilters"
          v-model:sort="notSignedSort"
          v-model:page="notSignedPage"
          v-model:page-size="notSignedSize"
          header-filter
          :hide-top-bar="hasContractFilterRail"
          :cols="notSignedVisibleCols"
          :rows="CONTRACT_NOT_SIGNED.rows"
          :total="CONTRACT_NOT_SIGNED.total"
          :facet-loader="notSignedFacetLoader"
          :conflict-cols="notSignedConflictCols"
          :filter-epoch="notSignedEpoch"
          :row-key="empIdOf"
          empty-text="没有待签的员工；试用/正式员工都有覆盖当天的有效合同"
          @reset="clearNotSignedFilter"
          @act="onNotSignedAct"
        />
      </template>

      <!-- 待解除 (表头筛选 + 极简顶栏) -->
      <template v-else-if="tab === 'needTerminate'">
        <ListPane
          v-model:search="needKeyword"
          v-model:col-filters="needColFilters"
          v-model:sort="needSort"
          v-model:page="needPage"
          v-model:page-size="needSize"
          header-filter
          :hide-top-bar="hasContractFilterRail"
          :cols="needVisibleCols"
          :rows="CONTRACT_NEED_TERMINATE.rows"
          :total="CONTRACT_NEED_TERMINATE.total"
          :facet-loader="needFacetLoader"
          :conflict-cols="needConflictCols"
          :filter-epoch="needEpoch"
          :row-key="empIdOf"
          empty-text="没有待解除的合同；离职员工名下的合同都已收尾"
          @reset="clearNeedFilter"
          @act="onNeedAct"
        />
      </template>

      <PersonnelContractSignModal
        v-model:open="signOpen"
        :preset-employee-id="signPresetEmployeeId"
      />
    </OptionalPageTabs>
  </div>
</template>
