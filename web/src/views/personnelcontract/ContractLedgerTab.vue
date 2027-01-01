<script setup lang="ts">
// 合同台账页签 (已签 / 签订记录共用) — 筛选、分页、行动作与批量动作
// 两种模式只差数据源与筛选项: signed = 未结束合同 (含读时到期), records = 全状态历史;
// 动作只挂在已签台账上 (签订记录是留痕面), 可用性单源 data 层 contractActions。
// 写动作全走 coding-write-modal 钦定壳 + submitWithToast; 批量口逐条容错, 失败明细汇总上屏。
import { computed, onMounted, ref, watch } from 'vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import PersonnelContractRenewModal from '@/components/PersonnelContractRenewModal.vue'
import PersonnelContractFinalizeModal from '@/components/PersonnelContractFinalizeModal.vue'
import PersonnelContractEndModal from '@/components/PersonnelContractEndModal.vue'
import PersonnelContractTypeModal from '@/components/PersonnelContractTypeModal.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  CONTRACT_COMPANIES, CONTRACT_RECORDS, CONTRACT_SIGNED, CONTRACT_SIGNED_STATUS_OPTIONS,
  CONTRACT_STATUS_OPTIONS, CONTRACT_TYPES, contractActions, contractStatusBadge,
  loadRecords, loadSigned, queryRecordFacets, querySignedFacets, type ContractRow,
} from '@/data/personnelContract'
import { readWithToast } from '@/stores/toast'

const props = withDefaults(defineProps<{
  /** signed = 已签台账 / records = 签订记录 */
  mode: 'signed' | 'records'
  /** 待解除员工「去处理」带入的员工筛选 (两 prop 一起变, focusSeq 保证同一员工再点也生效) */
  focusEmployeeId?: string
  focusEmployeeName?: string
  focusSeq?: number
}>(), { focusEmployeeId: '', focusEmployeeName: '', focusSeq: 0 })

const list = computed(() => (props.mode === 'signed' ? CONTRACT_SIGNED : CONTRACT_RECORDS))
const statusOptions = computed(() => (props.mode === 'signed' ? CONTRACT_SIGNED_STATUS_OPTIONS : CONTRACT_STATUS_OPTIONS))
const keyword = ref('')
const expiring = ref(false)
const employeeId = ref('')
const showActions = computed(() => props.mode === 'signed')

const ledgerCols: OaCol<ContractRow>[] = [
  { key: 'contractNo', title: '合同编号', filterType: 'text' },
  { key: 'empName', title: '员工', strong: true, filterType: 'text' },
  { key: 'departmentName', title: '部门', text: (r) => r.departmentName || '—', filterType: 'enum' },
  { key: 'positionName', title: '岗位', text: (r) => r.positionName || '—', filterType: 'enum' },
  { key: 'contractTypeTitle', title: '类型', text: (r) => r.contractTypeTitle || '—', filterType: 'enum' },
  { key: 'contractCompanyName', title: '签约主体', text: (r) => r.contractCompanyName || '—', filterType: 'enum' },
  { key: 'startDate', title: '起始日', text: (r) => r.startDate || '—', filterType: 'date' },
  { key: 'endDate', title: '到期日', text: (r) => r.endDate || '长期', filterType: 'date' },
  { key: 'status', title: '状态', filterType: 'enum' },
  { key: 'signNum', title: '签署次数', text: (r) => (r.signNum === null ? '—' : `${r.signNum} 次`), filterType: 'num' },
]

const ledgerColsWithMode = computed<OaCol<ContractRow>[]>(() => {
  const cols = [...ledgerCols]
  if (props.mode === 'records') {
    cols.push({ key: 'finalizeDate', title: '办结 / 结束', text: (r) => r.finalizeDate || r.endDateActual || '—', filterType: 'date' })
  }
  if (showActions.value) {
    cols.push({
      key: 'op',
      title: '操作',
      type: 'actions',
      acts: (row): OaRowAct[] => {
        const a = contractActions(row)
        const acts: OaRowAct[] = []
        if (a.renew) acts.push({ k: 'renew', t: '续签', icon: 'file' })
        if (a.finalize) acts.push({ k: 'finalize', t: '办结', icon: 'flag' })
        if (a.remove) acts.push({ k: 'remove', t: '解除', icon: 'userMinus' })
        if (a.terminate) acts.push({ k: 'terminate', t: '终止', icon: 'x' })
        if (a.changeType) acts.push({ k: 'changeType', t: '调整类型', icon: 'pencil' })
        return acts
      },
    })
  }
  return cols
})

const {
  page,
  pageSize,
  selected,
  colFilters,
  sort,
  filterEpoch,
  visibleCols,
  conflictCols,
  facetLoader,
  reload,
  resetAll,
  seedLabels,
} = useServerTableFilter<ContractRow>({
  cols: () => ledgerColsWithMode.value,
  total: () => list.value.total,
  topFilterKey: () => [keyword.value, expiring.value, employeeId.value],
  initialPageSize: 20,
  loadPage: async (q) => {
    const query = {
      keyword: keyword.value,
      typeId: '',
      companyId: '',
      status: '',
      expiring: expiring.value,
      employeeId: employeeId.value,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    }
    await readWithToast(
      () => (props.mode === 'signed' ? loadSigned(query) : loadRecords(query)),
      '读取合同台账失败，请重试',
    )
    seedLabels('contractTypeTitle', CONTRACT_TYPES.map((t) => [t.id, t.title] as const))
    seedLabels('contractCompanyName', CONTRACT_COMPANIES.map((c) => [c.id, c.name] as const))
  },
  loadFacets: (colKey, kw, activeFilters) => {
    const base = { keyword: keyword.value, expiring: expiring.value, employeeId: employeeId.value }
    return props.mode === 'signed'
      ? querySignedFacets(base, colKey, kw, activeFilters)
      : queryRecordFacets(base, colKey, kw, activeFilters)
  },
})
seedLabels('status', statusOptions.value.map((s) => [String(s.code), s.label] as const))

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索合同编号 / 员工…',
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  priorityCols: ['status', 'contractTypeTitle', 'contractCompanyName', 'endDate'],
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: clearFilter,
})))

function applyFocus(): void {
  if (props.focusEmployeeId) {
    employeeId.value = props.focusEmployeeId
    page.value = 1
  }
}

onMounted(() => {
  applyFocus()
  void reload()
})

watch(() => props.focusSeq, () => {
  applyFocus()
  selected.value = []
})

function clearFilter(): void {
  keyword.value = ''
  expiring.value = false
  employeeId.value = ''
  resetAll()
}

const employeeFilterText = computed(() => {
  if (!employeeId.value) return ''
  const hit = list.value.rows.find((r) => r.employeeId === employeeId.value)
  return hit?.empName || props.focusEmployeeName || '指定员工'
})

// ──── 勾选与批量动作 (勾选列由 OaTable selectable 接管, 键 = row.id, 全选按 rows 全量算) ────

function rowIdOf(r: ContractRow): string {
  return r.id
}

function selectedRows(): ContractRow[] {
  return list.value.rows.filter((r) => selected.value.includes(String(r.id)))
}

const renewRows = ref<ContractRow[]>([])
const renewOpen = ref(false)
const finalizeRows = ref<ContractRow[]>([])
const finalizeOpen = ref(false)
const endMode = ref<'remove' | 'terminate'>('remove')
const endRows = ref<ContractRow[]>([])
const endOpen = ref(false)
const typeTarget = ref<ContractRow | null>(null)
const typeOpen = ref(false)

function openRenew(rows: ContractRow[]): void {
  renewRows.value = rows
  renewOpen.value = true
}

function openFinalize(rows: ContractRow[]): void {
  finalizeRows.value = rows
  finalizeOpen.value = true
}

function openEnd(mode: 'remove' | 'terminate', rows: ContractRow[]): void {
  endMode.value = mode
  endRows.value = rows
  endOpen.value = true
}

function openType(row: ContractRow): void {
  typeTarget.value = row
  typeOpen.value = true
}

/** 写成功: data 层已按最近查询重拉四本台账与概况, 这里只清选择 (行由 reactive 自动更新) */
function onSaved(): void {
  selected.value = []
}

// ──── 展示派生 ────

// ──── 列表动作处理 ────

function onLedgerAct(row: ContractRow, key: string): void {
  if (key === 'renew') openRenew([row])
  else if (key === 'finalize') openFinalize([row])
  else if (key === 'remove') openEnd('remove', [row])
  else if (key === 'terminate') openEnd('terminate', [row])
  else if (key === 'changeType') openType(row)
}
</script>

<template>
  <div class="flex min-h-0 flex-col gap-3">
    <!-- 列表签 (ListPane 一卡两段: 筛选条 + 表格同卡; 查询/清空内建, 选即查;
         checkbox 与待解除带入的员工筛选走 filter-* 逃生舱保留原控件与绑定; 批量动作归 OaTable 选中条) -->
    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:selected="selected"
      header-filter
      :hide-top-bar="hasFilterRail"
      :cols="visibleCols"
      :rows="list.rows"
      :total="list.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :has-extra-active="expiring || Boolean(employeeId)"
      :row-key="rowIdOf"
      :selectable="showActions"
      :empty-text="mode === 'signed' ? '没有符合条件的在册合同' : '没有符合条件的签订记录；解除/终止后的历史会保留在这里'"
      @reset="clearFilter"
      @act="onLedgerAct"
    >
      <template #top-left>
        <label class="inline-flex cursor-pointer items-center gap-1.5 rounded-md border border-line bg-panel px-2.5 py-1.5 text-[12.5px] text-ink-2">
          <input
            v-model="expiring"
            type="checkbox"
            class="h-3.5 w-3.5 accent-accent"
          >
          只看 30 天内到期
        </label>
        <span
          v-if="employeeFilterText"
          class="inline-flex items-center gap-1.5 text-[12px] text-ink-2"
        >
          <span class="badge warn">员工筛选：{{ employeeFilterText }}</span>
          <button
            type="button"
            class="btn xs"
            @click="employeeId = ''"
          >
            清除员工筛选
          </button>
        </span>
      </template>
      <!-- 批量动作 (勾 0 份时选中条整条不出现; 清空选择归选中条内建) -->
      <template #batch-actions>
        <button
          class="btn xs primary"
          @click="openRenew(selectedRows())"
        >
          批量续签
        </button>
        <button
          class="btn xs"
          @click="openFinalize(selectedRows())"
        >
          批量办结
        </button>
        <button
          class="btn xs"
          @click="openEnd('remove', selectedRows())"
        >
          批量解除
        </button>
        <button
          class="btn xs danger"
          @click="openEnd('terminate', selectedRows())"
        >
          批量终止
        </button>
      </template>
      <template #cell-empName="{ row }">
        <span class="font-semibold text-ink">{{ row.empName }}</span>
        <span class="ml-1 text-ink-3">{{ row.empNo ? `(${row.empNo})` : '' }}</span>
      </template>
      <template #cell-status="{ row }">
        <span
          class="badge"
          :class="contractStatusBadge(row.status)"
        >
          {{ row.statusText }}
        </span>
        <span
          v-if="row.expiring"
          class="badge warn ml-1"
        >临期</span>
      </template>
    </ListPane>

    <PersonnelContractRenewModal
      v-model:open="renewOpen"
      :rows="renewRows"
      @saved="onSaved"
    />
    <PersonnelContractFinalizeModal
      v-model:open="finalizeOpen"
      :rows="finalizeRows"
      @saved="onSaved"
    />
    <PersonnelContractEndModal
      v-model:open="endOpen"
      :mode="endMode"
      :rows="endRows"
      @saved="onSaved"
    />
    <PersonnelContractTypeModal
      v-model:open="typeOpen"
      :row="typeTarget"
      @saved="onSaved"
    />
  </div>
</template>
