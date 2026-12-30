<script setup lang="ts">
// 人事花名册 /personnel — 企微人事口径 (契约照 server com.jc.oa.hros.personnel 实装)
// 标杆迁移 (ADR 0018 / Ticket 03): 撤除旧顶栏列级下拉及未展示字段（性别/学历/职级/合同到期日），
// 仅保留跨字段关键词搜索、在册/待入职/已离职范围切换与同列合并筛选胶囊；9 个展示列 1:1 对接
// PersonnelRosterFilterRegistry 表头排序筛选与交叉分面，导出严格跟随当前生效的顶栏与表头条件。
// 行内动作复用 data/personnel 状态机函数，编辑前回拉完整主档，失败经 submitWithToast 上屏。
import { computed, ref, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Download, Plus, RefreshCw, Upload } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import PersonnelEmployeeModal from '@/components/PersonnelEmployeeModal.vue'
import PersonnelEntryModal from '@/components/PersonnelEntryModal.vue'
import PersonnelFormalizeModal from '@/components/PersonnelFormalizeModal.vue'
import PersonnelLeaveModal from '@/components/PersonnelLeaveModal.vue'
import PersonnelTransferModal from '@/components/PersonnelTransferModal.vue'
import PersonnelRosterImportModal from '@/components/PersonnelRosterImportModal.vue'
import {
  confirmLeaveForEmployee, personnelActions, removeEmployee, type PersonnelRow,
} from '@/data/personnel'
import { fetchEmployeeFullDetail, type EmployeeAges } from '@/data/personnelDetail'
import {
  ROSTER_LIST, ROSTER_SCOPE_OPTIONS, exportRosterWorkbook, loadRosterPage,
  queryRosterFacets, rosterStatusLabel, statusBadgeClass, toPersonnelRow, workTypeLabel,
  type RosterRow,
} from '@/data/personnelRoster'
import { submitWithToast, toast } from '@/stores/toast'

const keyword = shallowRef('')
const scopeType = shallowRef('')

const viewRows = computed(() => ROSTER_LIST.rows.map((row) => {
  const actionRow = toPersonnelRow(row)
  return { row, actionRow, acts: personnelActions(actionRow) }
}))

type RosterViewRow = (typeof viewRows.value)[number]

function rowIdOf(item: RosterViewRow): string {
  return item.row.id
}

function departmentText(row: RosterRow): string {
  return row.departmentPath || row.departmentName || '—'
}

function credentialsText(row: RosterRow): string {
  if (!row.credentialsTypeText && !row.credentialsNo) return '—'
  return [row.credentialsTypeText, row.credentialsNo].filter(Boolean).join(' ')
}

// ──── 列表列配置 (9 个展示列 1:1 对齐 PersonnelRosterFilterRegistry；字段 ACL 隐列自动剔除) ────
const rosterCols: OaCol<RosterViewRow>[] = [
  { key: 'empNo', title: '工号', filterType: 'text', text: ({ row }) => row.empNo || '—', aclFields: ['empNo'] },
  { key: 'empName', title: '姓名', filterType: 'text', strong: true, text: ({ row }) => row.empName || '—', aclFields: ['empName'] },
  { key: 'mobile', title: '手机', filterType: 'text', text: ({ row }) => row.mobile || '—', aclFields: ['mobile'] },
  {
    key: 'department',
    title: '部门',
    filterType: 'enum',
    text: ({ row }) => departmentText(row),
    aclFields: ['department', 'depId', 'depName', 'depName1', 'depName2', 'depName3'],
  },
  {
    key: 'positionName',
    title: '岗位',
    filterType: 'enum',
    text: ({ row }) => row.positionName || '—',
    aclFields: ['positionName', 'jobTitleName'],
  },
  {
    key: 'workTypeText',
    title: '用工性质',
    filterType: 'enum',
    text: ({ row }) => row.workTypeText || '—',
    filterLabel: workTypeLabel,
    aclFields: ['workTypeText', 'workType'],
  },
  {
    key: 'status',
    title: '状态',
    type: 'badge',
    filterType: 'enum',
    text: ({ row }) => row.workStatusText || '—',
    tone: ({ row }) => statusBadgeClass(row.workStatus),
    filterLabel: rosterStatusLabel,
    aclFields: ['status', 'workStatus'],
  },
  { key: 'hireDate', title: '入职日期', filterType: 'date', text: ({ row }) => row.hireDate || '—', aclFields: ['hireDate'] },
  {
    key: 'credentials',
    title: '证件',
    filterType: 'text',
    text: ({ row }) => credentialsText(row),
    aclFields: ['credentials', 'credentialsType', 'credentialsNo'],
  },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: ({ acts }): OaRowAct[] => {
      const list: OaRowAct[] = [{ k: 'detail', t: '详情', icon: 'eye' }]
      if (acts.edit) list.push({ k: 'edit', t: '编辑', icon: 'pencil', disabled: editBusy.value })
      if (acts.confirmEntry) list.push({ k: 'confirmEntry', t: '确认入职', icon: 'check' })
      if (acts.formalize) list.push({ k: 'formalize', t: '转正', icon: 'check' })
      if (acts.leave) list.push({ k: 'leave', t: '办理离职', icon: 'userMinus' })
      if (acts.transfer) list.push({ k: 'transfer', t: '异动', icon: 'branch' })
      if (acts.confirmLeave) list.push({ k: 'confirmLeave', t: '确认离职', icon: 'check', primary: true })
      if (acts.del) list.push({ k: 'del', t: '删除', icon: 'trash', danger: true })
      return list
    },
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
  reload,
  clearColFilters,
  seedLabels,
} = useServerTableFilter<RosterViewRow>({
  cols: () => rosterCols,
  total: () => ROSTER_LIST.total,
  hiddenColumns: () => ROSTER_LIST.hiddenColumns,
  topFilterKey: () => [keyword.value, scopeType.value],
  initialPageSize: 20,
  loadPage: async (q) => {
    await loadRosterPage(
      {
        type: scopeType.value,
        keyword: keyword.value,
        colFilters: q.colFilters,
        sort: q.sort,
      },
      q.page,
      q.pageSize,
    )
    seedLabels(
      'department',
      ROSTER_LIST.rows
        .filter((r) => r.departmentId && departmentText(r) !== '—')
        .map((r) => [r.departmentId, departmentText(r)] as const),
    )
    seedLabels(
      'positionName',
      ROSTER_LIST.rows
        .filter((r) => r.positionId && r.positionName)
        .map((r) => [r.positionId, r.positionName] as const),
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryRosterFacets({ type: scopeType.value, keyword: keyword.value }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取花名册失败，请重试', 'err')
  },
})

// 切换在册/待入职/已离职范围时清除与范围绑定的状态列筛选，避免必然空集
watch(scopeType, () => {
  if ('status' in colFilters.value) {
    const next = { ...colFilters.value }
    delete next.status
    colFilters.value = next
  }
}, { flush: 'sync' })

// KeepAlive 全缓存: 首启与每次露面重拉当页数据，同时保留当前筛选、范围与排序状态
useKeepAliveRefresh(() => {
  void reload()
})

function resetAllFilters(): void {
  keyword.value = ''
  clearColFilters()
}

function onRosterAct(item: RosterViewRow, key: string): void {
  if (key === 'detail') openDetail(item.actionRow)
  else if (key === 'edit') void openEdit(item.row)
  else if (key === 'confirmEntry') openEntry(item.actionRow)
  else if (key === 'formalize') openFormalize(item.actionRow)
  else if (key === 'leave') openLeave(item.actionRow)
  else if (key === 'transfer') openTransfer(item.actionRow)
  else if (key === 'confirmLeave') leaveConfirmTarget.value = item.actionRow
  else if (key === 'del') delTarget.value = item.actionRow
}

// ──── 弹窗接线 ────

const empModalOpen = ref(false)
const editRow = ref<PersonnelRow | null>(null)
const editAccount = ref('')
const editSeatNo = ref('')
const editAges = ref<EmployeeAges | null>(null)
const editBusy = ref(false)

function openCreate(): void {
  editRow.value = null
  editAccount.value = ''
  editSeatNo.value = ''
  editAges.value = null
  empModalOpen.value = true
}

async function openEdit(row: RosterRow): Promise<void> {
  if (editBusy.value) return
  editBusy.value = true
  try {
    // 完整主档回填 (花名册行缺 sex/email/remark/account/seatNo, 直接保存会把它们写空)
    const detail = await fetchEmployeeFullDetail(row.id)
    editRow.value = detail.employee
    editAccount.value = detail.account
    editSeatNo.value = detail.seatNo
    editAges.value = detail.ages
    empModalOpen.value = true
  } catch (e) {
    toast(e instanceof Error && e.message ? e.message : '读取员工主档失败，请重试', 'err')
  } finally {
    editBusy.value = false
  }
}

const entryTarget = ref<PersonnelRow | null>(null)
const entryOpen = ref(false)
const formalTarget = ref<PersonnelRow | null>(null)
const formalOpen = ref(false)
const leaveTarget = ref<PersonnelRow | null>(null)
const leaveOpen = ref(false)
const transferTarget = ref<PersonnelRow | null>(null)
const transferOpen = ref(false)

const router = useRouter()
function openDetail(row: PersonnelRow): void {
  void router.push(`/personnel/detail/${row.id}`)
}

function openEntry(row: PersonnelRow): void {
  entryTarget.value = row
  entryOpen.value = true
}
function openFormalize(row: PersonnelRow): void {
  formalTarget.value = row
  formalOpen.value = true
}
function openLeave(row: PersonnelRow): void {
  leaveTarget.value = row
  leaveOpen.value = true
}
function openTransfer(row: PersonnelRow): void {
  transferTarget.value = row
  transferOpen.value = true
}

// ──── 删除 / 确认离职 (无表单动作, ConfirmBox 直确认) ────

const delTarget = ref<PersonnelRow | null>(null)
const delBusy = ref(false)

async function confirmDelete(): Promise<void> {
  const row = delTarget.value
  if (!row || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => removeEmployee(row.id), '员工已删除')) {
    delTarget.value = null
  }
  delBusy.value = false
}

const leaveConfirmTarget = ref<PersonnelRow | null>(null)
const leaveConfirmBusy = ref(false)

async function confirmLeave(): Promise<void> {
  const row = leaveConfirmTarget.value
  if (!row || leaveConfirmBusy.value) return
  leaveConfirmBusy.value = true
  if (await submitWithToast(() => confirmLeaveForEmployee(row.id), '离职已确认')) {
    leaveConfirmTarget.value = null
  }
  leaveConfirmBusy.value = false
}

/** 任一写动作成功: 列表换水 */
function onWritten(): void {
  void reload()
}

// ──── 导入导出 ────

const importOpen = ref(false)
const exportBusy = ref(false)

async function exportRoster(): Promise<void> {
  if (exportBusy.value) return
  exportBusy.value = true
  await submitWithToast(() => exportRosterWorkbook({
    type: scopeType.value,
    keyword: keyword.value,
    colFilters: colFilters.value,
    sort: sort.value,
  }), '花名册已导出')
  exportBusy.value = false
}

useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    onClick: () => { void reload() },
  },
  {
    id: 'export',
    label: exportBusy.value ? '导出中…' : '导出花名册',
    icon: Download,
    disabled: exportBusy.value,
    loading: exportBusy.value,
    onClick: () => { void exportRoster() },
  },
  {
    id: 'import',
    label: '导入花名册',
    icon: Upload,
    secondary: true,
    onClick: () => { importOpen.value = true },
  },
  {
    id: 'create',
    label: '新增员工',
    icon: Plus,
    primary: true,
    onClick: openCreate,
  },
]))

useFilterRail(computed<FilterRailConfig>(() => ({
  scopes: ROSTER_SCOPE_OPTIONS.map((opt) => ({ key: opt.value, label: opt.label })),
  activeScope: scopeType.value,
  scopeLabel: ROSTER_SCOPE_OPTIONS.find((opt) => opt.value === scopeType.value)?.label ?? '',
  onSelectScope: (key) => { scopeType.value = key },
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索姓名 / 工号 / 手机号…',
  onUpdateSearch: (v) => { keyword.value = v },
  cols: visibleCols.value,
  priorityCols: ['department', 'positionName', 'workTypeText', 'status', 'hireDate', 'empName', 'empNo', 'mobile', 'credentials'],
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetAllFilters,
})))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="员工管理" />

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      hide-top-bar
      search-enabled
      search-placeholder="搜索姓名 / 工号 / 手机号…"
      :cols="visibleCols"
      :rows="viewRows"
      :total="ROSTER_LIST.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="rowIdOf"
      empty-text="没有符合条件的员工"
      @reset="resetAllFilters"
      @act="onRosterAct"
    >
      <template #cell-empName="{ row }">
        {{ row.row.empName }}
        <span
          v-if="row.row.isIncorrect"
          class="badge warn ml-1"
        >异常</span>
        <span
          v-if="row.row.isSecrecy"
          class="badge info ml-1"
        >保密</span>
      </template>
    </ListPane>

    <PersonnelEmployeeModal
      v-model:open="empModalOpen"
      :edit-row="editRow"
      :edit-account="editAccount"
      :edit-seat-no="editSeatNo"
      :edit-ages="editAges"
      @saved="onWritten"
    />
    <PersonnelEntryModal
      v-model:open="entryOpen"
      :row="entryTarget"
      @done="onWritten"
    />
    <PersonnelFormalizeModal
      v-model:open="formalOpen"
      :row="formalTarget"
      @done="onWritten"
    />
    <PersonnelLeaveModal
      v-model:open="leaveOpen"
      :row="leaveTarget"
      @done="onWritten"
    />
    <PersonnelTransferModal
      v-model:open="transferOpen"
      :row="transferTarget"
      @done="onWritten"
    />
    <PersonnelRosterImportModal
      v-model:open="importOpen"
      @imported="onWritten"
    />

    <ConfirmBox
      v-if="delTarget"
      title="删除员工"
      :consequence="`将删除「${delTarget.empName}」（工号 ${delTarget.empNo || '—'}，状态 ${delTarget.workStatusText}）。`"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delTarget = null"
      @ok="confirmDelete"
    />

    <ConfirmBox
      v-if="leaveConfirmTarget"
      title="确认离职"
      :consequence="`将确认「${leaveConfirmTarget.empName}」的离职单并置为「已离职」（状态 待离职 → 已离职）。`"
      ok-text="确认离职"
      ok-variant="primary"
      :busy="leaveConfirmBusy"
      @close="leaveConfirmTarget = null"
      @ok="confirmLeave"
    />
  </div>
</template>
