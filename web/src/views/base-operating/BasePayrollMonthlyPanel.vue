<script setup lang="ts">
// 基地薪酬·月度算薪、自动绩效与封账面板 (V463/V465 ticket 07/08):
// 消费已封账纯基地考勤组快照算薪，不读写 HQ 社保/公积金；
// 接入基地项目绩效引擎（只读 + 可点击核对抽屉）、依据变更显著提示（重算/直封）、封账冻结与核对导出。
// 后续 hook:
//   - Ticket 09: 接入反封账、工资条批次、发薪确认回执与支出单据联动
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { AlertTriangle, Calculator, CheckCircle2, Download, FileSpreadsheet, Lock, RefreshCw, Unlock, Upload } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import BasePayrollMonthlyDrawers from './BasePayrollMonthlyDrawers.vue'
import {
  BASE_PAYROLL_GROUP_OPTS,
  BASE_PAYROLL_MONTHLIES,
  BASE_PAYROLL_MONTHLY_GRID,
  BASE_PAYROLL_MONTHLY_STATS,
  calculateBasePayrollMonthlies,
  cancelConfirmBasePayrollMonthlies,
  confirmBasePayrollMonthlies,
  downloadBaseMonthlyTemplate,
  editBasePayrollMonthlyValue,
  exportBasePayrollMonthlies,
  fetchBasePayrollMonthlyDetail,
  importBasePayrollMonthlyValues,
  loadBasePayrollGroupOptions,
  loadBasePayrollMonthlies,
  loadBasePayrollMonthlyGrid,
  loadBasePayrollMonthlyStats,
  queryBasePayrollMonthlyGridFacets,
  type BasePayrollMonthlyColumn,
  type BasePayrollMonthlyDetail,
  type BasePayrollMonthlyGridRow,
} from '@/data/baseOperatingPayroll'
import {
  BASE_PAYROLL_PERF_SNAPSHOT,
  exportBasePayrollPerfReconcile,
  loadBasePayrollPerfSnapshot,
  resetBasePayrollPerfSnapshot,
  type BasePerfEmpSnapshot,
} from '@/data/baseOperatingPayrollPerf'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'
import { money } from '@/utils/format'

const props = defineProps<{ baseId: string }>()

const now = new Date()
const filterValues = reactive({
  groupId: '',
  year: String(now.getFullYear()),
  month: String(now.getMonth() + 1),
})
const selectedGroupId = computed(() => filterValues.groupId)
const year = computed(() => Number(filterValues.year) || now.getFullYear())
const month = computed(() => Number(filterValues.month) || now.getMonth() + 1)
const busy = shallowRef(false)
const confirmSealOpen = shallowRef(false)
const unsealOpen = shallowRef(false)
const unsealForm = reactive({ reason: '', notifyAck: false })
const detailOpen = shallowRef(false)
const detail = ref<BasePayrollMonthlyDetail | null>(null)
const perfDrawerOpen = shallowRef(false)
const selectedPerfEmpId = shallowRef('')
const fileInput = ref<HTMLInputElement | null>(null)
const manualInputs = reactive<Record<string, number>>({})

useResetOnOpen(unsealOpen, () => {
  unsealForm.reason = ''
  unsealForm.notifyAck = false
})
useResetOnOpen(detailOpen, () => {
  for (const key of Object.keys(manualInputs)) {
    delete manualInputs[key]
  }
})

const yearOptions = computed(() => {
  const cur = now.getFullYear()
  return [cur - 1, cur, cur + 1].map((y) => ({ v: String(y), t: `${String(y)} 年` }))
})

const monthOptions = computed(() =>
  Array.from({ length: 12 }, (_, idx) => ({ v: String(idx + 1), t: `${String(idx + 1)} 月` })),
)

const groupOptions = computed(() =>
  BASE_PAYROLL_GROUP_OPTS.map((g) => ({
    v: g.id,
    t: g.enabled ? g.name : `${g.name} (已停用)`,
  })),
)

const gridHeaders = computed<BasePayrollMonthlyColumn[]>(() => {
  const first = BASE_PAYROLL_MONTHLY_GRID[0]
  return first ? first.columns : []
})

const perfItemId = computed(() =>
  gridHeaders.value.find((c) => c.valueKind === 17)?.itemId ?? '',
)

const perfEmpMap = computed(() => {
  const m = new Map<string, BasePerfEmpSnapshot>()
  for (const e of BASE_PAYROLL_PERF_SNAPSHOT.employees) {
    m.set(e.employeeId, e)
  }
  return m
})

const selectedPerfEmployee = computed<BasePerfEmpSnapshot | null>(() =>
  selectedPerfEmpId.value ? (perfEmpMap.value.get(selectedPerfEmpId.value) ?? null) : null,
)

const monthlyCols = computed<OaCol<BasePayrollMonthlyGridRow>[]>(() => [
  { key: 'employeeName', title: '姓名', strong: true, width: 'w-[120px]', filterType: 'text' },
  ...gridHeaders.value.map((col): OaCol<BasePayrollMonthlyGridRow> => ({
    key: col.valueKind === 17 ? 'basePerf' : `col_${col.itemId}`,
    title: col.editable ? col.itemName : `${col.itemName} (只读)`,
    num: true,
    filterType: 'num',
    tdClass: col.valueKind === 17 ? 'text-ink-2' : '',
    text: (r) => money(r.columns.find((c) => c.itemId === col.itemId)?.amount ?? 0),
  })),
  { key: 'grossAmount', title: '应发工资', num: true, filterType: 'num', text: (r) => money(r.grossAmount) },
  { key: 'taxAmount', title: '个人所得税', num: true, filterType: 'num', text: (r) => money(r.taxAmount) },
  { key: 'netAmount', title: '实发工资', num: true, filterType: 'num', strong: true, text: (r) => money(r.netAmount) },
  {
    key: 'status',
    title: '状态',
    type: 'badge',
    filterType: 'enum',
    text: (r) => r.statusText || (r.status === 3 ? '已确认锁定' : r.status === 2 ? '已计算' : '待计算'),
    tone: (r) => (r.status === 3 ? 'up' : 'warn'),
  },
  {
    key: 'actions',
    title: '操作',
    type: 'actions',
    acts: (r) => [
      { k: 'perf', t: '绩效明细', icon: 'eye' },
      { k: 'detail', t: r.status === 3 ? '查看明细' : '手填/明细', icon: r.status === 3 ? 'eye' : 'pencil' },
    ],
  },
])

function openPerfDrawer(employeeId: string): void {
  selectedPerfEmpId.value = employeeId
  perfDrawerOpen.value = true
}

function perfAmountOf(row: BasePayrollMonthlyGridRow): number {
  return row.columns.find((c) => c.itemId === perfItemId.value)?.amount ?? 0
}

function onMonthlyAct(row: BasePayrollMonthlyGridRow, key: string): void {
  if (key === 'detail') void openDetail(row.monthlyId)
  else if (key === 'perf') openPerfDrawer(row.employeeId)
}

const allSealed = computed(() =>
  BASE_PAYROLL_MONTHLY_GRID.length > 0 && BASE_PAYROLL_MONTHLY_GRID.every((r) => r.status === 3),
)

const warningsCount = computed(() =>
  BASE_PAYROLL_MONTHLIES.rows.filter((r) => r.attUnconfirmed).length,
)

const perfWarningsCount = computed(() =>
  BASE_PAYROLL_PERF_SNAPSHOT.employees.filter((e) => e.hasWarning).length,
)

const {
  page, pageSize, colFilters, sort, filterEpoch,
  visibleCols, conflictCols, facetLoader, seedLabels, reload, resetAll,
} = useServerTableFilter<BasePayrollMonthlyGridRow>({
  cols: () => monthlyCols.value,
  total: () => BASE_PAYROLL_MONTHLY_GRID.length,
  topFilterKey: () => `${props.baseId}|${filterValues.groupId}|${filterValues.year}|${filterValues.month}`,
  immediate: false,
  loadPage: async (q) => {
    if (!props.baseId || !selectedGroupId.value) {
      resetBasePayrollPerfSnapshot()
      return
    }
    await Promise.all([
      loadBasePayrollMonthlies(props.baseId, {
        groupId: selectedGroupId.value,
        year: String(year.value),
        month: String(month.value),
      }),
      loadBasePayrollMonthlyGrid(props.baseId, selectedGroupId.value, year.value, month.value, q.colFilters, q.sort),
      loadBasePayrollPerfSnapshot(props.baseId, selectedGroupId.value, year.value, month.value),
      loadBasePayrollMonthlyStats(props.baseId, selectedGroupId.value, year.value, month.value),
    ])
  },
  loadFacets: (colKey, kw, active) => queryBasePayrollMonthlyGridFacets(props.baseId, colKey, kw, active, {
    groupId: selectedGroupId.value,
    year: year.value,
    month: month.value,
  }),
})

seedLabels('status', [['1', '待计算'], ['2', '已计算'], ['3', '已确认锁定']] as const)

async function reloadAll(): Promise<void> {
  await reload()
}

async function initGroups(): Promise<void> {
  if (!props.baseId) return
  await loadBasePayrollGroupOptions(props.baseId)
  const firstGroup = BASE_PAYROLL_GROUP_OPTS[0]
  if (firstGroup && !BASE_PAYROLL_GROUP_OPTS.some((g) => g.id === filterValues.groupId)) {
    filterValues.groupId = firstGroup.id
  } else if (!firstGroup) {
    filterValues.groupId = ''
    BASE_PAYROLL_MONTHLIES.rows.splice(0, BASE_PAYROLL_MONTHLIES.rows.length)
    BASE_PAYROLL_MONTHLIES.total = 0
    BASE_PAYROLL_MONTHLY_GRID.splice(0, BASE_PAYROLL_MONTHLY_GRID.length)
  }
  await reloadAll()
}

function resetMonthlyFilters(): void {
  filterValues.groupId = BASE_PAYROLL_GROUP_OPTS[0]?.id ?? ''
  filterValues.year = String(now.getFullYear())
  filterValues.month = String(now.getMonth() + 1)
  resetAll()
}

watch(() => props.baseId, () => {
  filterValues.groupId = ''
  confirmSealOpen.value = false
  unsealOpen.value = false
  detailOpen.value = false
  detail.value = null
  perfDrawerOpen.value = false
  selectedPerfEmpId.value = ''
  void initGroups()
}, { immediate: true })

function requireGroup(): string | null {
  if (!selectedGroupId.value) {
    toast('当前未选中基地薪资组', 'err')
    return null
  }
  return selectedGroupId.value
}

async function runCalculate(): Promise<void> {
  const gid = requireGroup()
  if (!gid) return
  busy.value = true
  try {
    const box: { val: { affectedCount: number; warnings: string[] } | null } = { val: null }
    const ok = await submitWithToast(async () => {
      box.val = await calculateBasePayrollMonthlies(props.baseId, gid, year.value, month.value)
    }, '月度算薪完成')
    if (ok && box.val && box.val.warnings.length > 0) {
      toast(`算薪完成（${String(box.val.affectedCount)} 人），提示 ${String(box.val.warnings.length)} 条注意事项`, 'ok')
    }
  } finally {
    busy.value = false
  }
}

async function runSeal(): Promise<void> {
  const gid = requireGroup()
  if (!gid) return
  busy.value = true
  try {
    const ok = await submitWithToast(
      () => confirmBasePayrollMonthlies(props.baseId, gid, year.value, month.value),
      '月度计薪已封账锁定',
    )
    if (ok) confirmSealOpen.value = false
  } finally {
    busy.value = false
  }
}

async function runUnseal(): Promise<void> {
  const gid = requireGroup()
  if (!gid) return
  if (BASE_PAYROLL_MONTHLY_STATS.slipSent && (!unsealForm.reason.trim() || !unsealForm.notifyAck)) {
    toast('当月工资条已发送给员工，请填写反封账理由并确认已在内部群通知', 'err')
    return
  }
  busy.value = true
  try {
    const ok = await submitWithToast(
      () => cancelConfirmBasePayrollMonthlies(
        props.baseId, gid, year.value, month.value, unsealForm.reason.trim(), unsealForm.notifyAck,
      ),
      '月度计薪已反封账',
    )
    if (ok) unsealOpen.value = false
  } finally {
    busy.value = false
  }
}

async function onDownloadTemplate(): Promise<void> {
  const gid = requireGroup()
  if (!gid) return
  busy.value = true
  try {
    await submitWithToast(
      () => downloadBaseMonthlyTemplate(props.baseId, gid, year.value, month.value),
      '月度手填项导入模板已下载',
    )
  } finally {
    busy.value = false
  }
}

function triggerImport(): void {
  if (!requireGroup()) return
  fileInput.value?.click()
}

async function onFileSelected(ev: Event): Promise<void> {
  const gid = requireGroup()
  const input = ev.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!gid || !file) return
  busy.value = true
  try {
    const box: { val: { importedCount: number } | null } = { val: null }
    const ok = await submitWithToast(async () => {
      box.val = await importBasePayrollMonthlyValues(props.baseId, gid, year.value, month.value, file)
    }, '导入完成')
    if (ok && box.val) {
      toast(`成功更新 ${String(box.val.importedCount)} 条员工手填项`, 'ok')
    }
  } finally {
    busy.value = false
  }
}

async function onExport(): Promise<void> {
  const gid = requireGroup()
  if (!gid) return
  busy.value = true
  try {
    await submitWithToast(
      () => exportBasePayrollMonthlies(props.baseId, gid, year.value, month.value),
      '月度计薪单已导出',
    )
  } finally {
    busy.value = false
  }
}

async function onExportReconcile(): Promise<void> {
  const gid = requireGroup()
  if (!gid) return
  busy.value = true
  try {
    await submitWithToast(
      () => exportBasePayrollPerfReconcile(props.baseId, gid, year.value, month.value),
      '项目绩效核对快照已导出',
    )
  } finally {
    busy.value = false
  }
}

async function openDetail(monthlyId: string): Promise<void> {
  busy.value = true
  try {
    await readWithToast(async () => {
      const d = await fetchBasePayrollMonthlyDetail(props.baseId, monthlyId)
      detail.value = d
      for (const key of Object.keys(manualInputs)) {
        delete manualInputs[key]
      }
      for (const col of d.columns) {
        if (col.editable) {
          manualInputs[col.itemId] = col.amount
        }
      }
      detailOpen.value = true
    }, '读取计薪单失败')
  } finally {
    busy.value = false
  }
}

async function saveColumn(col: BasePayrollMonthlyColumn): Promise<void> {
  if (!detail.value || !col.editable || detail.value.status === 3) return
  const nextVal = Number(manualInputs[col.itemId] ?? col.amount)
  if (!Number.isFinite(nextVal)) {
    toast('请输入有效数字金额', 'err')
    return
  }
  const currentMonthlyId = detail.value.id
  busy.value = true
  try {
    const box: { val: BasePayrollMonthlyDetail | null } = { val: null }
    const ok = await submitWithToast(async () => {
      box.val = await editBasePayrollMonthlyValue(props.baseId, currentMonthlyId, col.itemId, nextVal)
    }, `已保存「${col.itemName}」并重算实发`)
    if (ok && box.val) {
      detail.value = box.val
      for (const c of box.val.columns) {
        if (c.editable) manualInputs[c.itemId] = c.amount
      }
      await reloadAll()
    }
  } finally {
    busy.value = false
  }
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => {
  if (!selectedGroupId.value) return null
  return {
    cols: visibleCols.value,
    colFilters: colFilters.value,
    conflictCols: conflictCols.value,
    facetLoader,
    onUpdateColFilters: (next) => { colFilters.value = next },
    onClearAll: resetMonthlyFilters,
  }
}))

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    { id: 'bo-pm-calc', label: '执行算薪', icon: Calculator, primary: true, disabled: busy.value || !selectedGroupId.value || allSealed.value, onClick: () => { void runCalculate() } },
  ]
  if (BASE_PAYROLL_MONTHLY_GRID.length > 0 && !allSealed.value) {
    items.push({ id: 'bo-pm-seal', label: '封账锁定', icon: CheckCircle2, disabled: busy.value, onClick: () => { confirmSealOpen.value = true } })
  }
  if (BASE_PAYROLL_MONTHLY_GRID.length > 0 && allSealed.value) {
    items.push({ id: 'bo-pm-unseal', label: '反封账', icon: Unlock, disabled: busy.value, onClick: () => { unsealOpen.value = true } })
  }
  items.push(
    { id: 'bo-pm-export', label: '导出计薪单', icon: Download, disabled: busy.value || !selectedGroupId.value, onClick: () => { void onExport() } },
    { id: 'bo-pm-reconcile', label: '导出绩效核对表', icon: Download, disabled: busy.value || !selectedGroupId.value || !BASE_PAYROLL_PERF_SNAPSHOT.snapshotExists, onClick: () => { void onExportReconcile() } },
    { id: 'bo-pm-tpl', label: '下载手填模板', icon: FileSpreadsheet, disabled: busy.value || !selectedGroupId.value, onClick: () => { void onDownloadTemplate() } },
    { id: 'bo-pm-import', label: '导入个税/补贴/扣款', icon: Upload, disabled: busy.value || !selectedGroupId.value || allSealed.value, onClick: triggerImport },
  )
  return items
}))
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <input
      ref="fileInput"
      type="file"
      accept=".xlsx,.xls"
      class="hidden"
      @change="onFileSelected"
    >

    <div class="flex flex-wrap items-center justify-between gap-2 rounded-[10px] border border-line bg-panel px-4 py-3">
      <div class="flex flex-wrap items-center gap-2">
        <span
          v-if="allSealed"
          class="inline-flex items-center gap-1 rounded-full bg-emerald-50 px-2.5 py-1 text-[11.5px] font-medium text-emerald-700"
        >
          <Lock class="h-3.5 w-3.5" />本期已封账锁定
          <template v-if="BASE_PAYROLL_PERF_SNAPSHOT.sealVersion > 0">
            · v{{ BASE_PAYROLL_PERF_SNAPSHOT.sealVersion }}
          </template>
        </span>
        <span
          v-if="perfWarningsCount > 0"
          class="inline-flex items-center gap-1 rounded-full bg-rose-50 px-2.5 py-1 text-[11.5px] font-medium text-rose-700"
        >
          <AlertTriangle class="h-3.5 w-3.5" />{{ perfWarningsCount }} 人存在缺规则/未量结按 0 计提示
        </span>
        <span
          v-if="warningsCount > 0"
          class="inline-flex items-center gap-1 rounded-full bg-amber-50 px-2.5 py-1 text-[11.5px] font-medium text-amber-700"
        >
          有 {{ warningsCount }} 人考勤月报待确认
        </span>
        <span
          v-if="!allSealed && perfWarningsCount === 0 && warningsCount === 0"
          class="text-[12px] text-ink-3"
        >
          算薪口径：仅依据本基地已封账考勤月报快照与本基地个人定薪计算
        </span>
      </div>

      <div
        v-if="!hasTopbarActions"
        class="flex flex-wrap items-center gap-2"
      >
        <button
          type="button"
          class="btn"
          :disabled="busy || !selectedGroupId"
          @click="onDownloadTemplate"
        >
          <FileSpreadsheet class="h-3.5 w-3.5" />下载手填模板
        </button>
        <button
          type="button"
          class="btn"
          :disabled="busy || !selectedGroupId || allSealed"
          @click="triggerImport"
        >
          <Upload class="h-3.5 w-3.5" />导入个税/补贴/扣款
        </button>
        <button
          type="button"
          class="btn"
          :disabled="busy || !selectedGroupId || !BASE_PAYROLL_PERF_SNAPSHOT.snapshotExists"
          @click="onExportReconcile"
        >
          <Download class="h-3.5 w-3.5" />导出绩效核对表
        </button>
        <button
          type="button"
          class="btn"
          :disabled="busy || !selectedGroupId"
          @click="onExport"
        >
          <Download class="h-3.5 w-3.5" />导出计薪单
        </button>
        <button
          type="button"
          class="btn primary"
          :disabled="busy || !selectedGroupId || allSealed"
          @click="runCalculate"
        >
          <Calculator class="h-3.5 w-3.5" />执行算薪
        </button>
        <button
          v-if="BASE_PAYROLL_MONTHLY_GRID.length > 0 && !allSealed"
          type="button"
          class="btn"
          :disabled="busy"
          @click="confirmSealOpen = true"
        >
          <CheckCircle2 class="h-3.5 w-3.5" />封账锁定
        </button>
        <button
          v-if="BASE_PAYROLL_MONTHLY_GRID.length > 0 && allSealed"
          type="button"
          class="btn"
          :disabled="busy"
          @click="unsealOpen = true"
        >
          <Unlock class="h-3.5 w-3.5" />反封账
        </button>
      </div>
      <div
        v-else
        class="flex flex-wrap items-center gap-2"
      >
        <OaSelect
          v-model="filterValues.groupId"
          class="w-[190px]"
          size="sm"
          placeholder="选择基地薪资组"
          :options="groupOptions"
        />
        <OaSelect
          v-model="filterValues.year"
          class="w-[96px]"
          size="sm"
          placeholder="年份"
          :options="yearOptions"
        />
        <OaSelect
          v-model="filterValues.month"
          class="w-[82px]"
          size="sm"
          placeholder="月份"
          :options="monthOptions"
        />
      </div>
    </div>

    <div
      v-if="!allSealed && BASE_PAYROLL_PERF_SNAPSHOT.snapshotExists && BASE_PAYROLL_PERF_SNAPSHOT.basisChanged"
      class="flex flex-wrap items-center justify-between gap-3 rounded-[10px] border border-rose-300 bg-rose-50 px-4 py-3 text-[12.5px] text-rose-900"
    >
      <div class="space-y-1">
        <div class="flex items-center gap-1.5 font-semibold text-rose-800">
          <AlertTriangle class="h-4 w-4 text-rose-600" />
          计算依据已变更，建议重算
        </div>
        <ul class="list-disc space-y-0.5 pl-5 text-[11.5px] text-rose-700">
          <li
            v-for="(reason, idx) in BASE_PAYROLL_PERF_SNAPSHOT.basisChangeReasons"
            :key="idx"
          >
            {{ reason }}
          </li>
        </ul>
      </div>
      <div class="flex flex-wrap items-center gap-2">
        <button
          type="button"
          class="btn primary"
          :disabled="busy"
          @click="runCalculate"
        >
          <RefreshCw class="h-3.5 w-3.5" />立即重算
        </button>
        <button
          v-if="BASE_PAYROLL_MONTHLY_GRID.length > 0"
          type="button"
          class="btn"
          :disabled="busy"
          @click="confirmSealOpen = true"
        >
          <CheckCircle2 class="h-3.5 w-3.5" />直接按原结果封账
        </button>
      </div>
    </div>

    <div class="rounded-[10px] border border-line bg-surface-2/40 px-4 py-2 text-[12px] text-ink-2">
      算薪口径：仅依据本基地已封账考勤月报快照与本基地个人定薪计算；不关联总部社保/公积金，个税/补贴/扣款由手填或 Excel 导入并在重算时保留，<strong>基地项目绩效</strong>为只读项（点击金额可查看逐日产量、量结版本与规则依据）。
    </div>

    <div
      v-if="!selectedGroupId"
      class="rounded-[10px] border border-line bg-panel px-4 py-10 text-center text-[13px] text-ink-3"
    >
      当前基地暂无绑定薪资规则的纯基地考勤组
    </div>

    <ListPane
      v-else
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :hide-top-bar="hasFilterRail"
      :cols="visibleCols"
      :rows="BASE_PAYROLL_MONTHLY_GRID"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: BasePayrollMonthlyGridRow) => r.monthlyId"
      :cap="false"
      empty-text="本月暂无算薪记录；基地考勤组完成月报封账后可执行算薪。"
      @reset="resetMonthlyFilters"
      @act="onMonthlyAct"
    >
      <template #top-left>
        <OaSelect
          v-model="filterValues.groupId"
          class="w-[210px]"
          size="md"
          placeholder="选择基地薪资组"
          :options="groupOptions"
        />
        <OaSelect
          v-model="filterValues.year"
          class="w-[106px]"
          size="md"
          placeholder="年份"
          :options="yearOptions"
        />
        <OaSelect
          v-model="filterValues.month"
          class="w-[92px]"
          size="md"
          placeholder="月份"
          :options="monthOptions"
        />
      </template>
      <template #cell-basePerf="{ row }">
        <button
          type="button"
          class="inline-flex items-center gap-1.5 rounded px-1.5 py-0.5 text-right tabular-nums transition-colors hover:bg-surface-2"
          @click="openPerfDrawer(row.employeeId)"
        >
          <span
            v-if="perfEmpMap.get(row.employeeId)?.hasWarning"
            class="rounded bg-rose-100 px-1.5 py-0.5 text-[10.5px] font-medium text-rose-700"
          >异常</span>
          <span class="font-medium text-accent underline decoration-dotted underline-offset-2">
            {{ money(perfAmountOf(row)) }}
          </span>
        </button>
      </template>
    </ListPane>

    <ConfirmBox
      v-if="confirmSealOpen"
      title="封账锁定本月基地算薪？"
      consequence="封账后本期算薪明细、个税与手填津贴扣款将锁定不可直接改动，且可作为工资条与发薪批次回执基线。"
      ok-text="确认封账"
      ok-variant="primary"
      :busy="busy"
      @close="confirmSealOpen = false"
      @ok="runSeal"
    />

    <BasePayrollMonthlyDrawers
      v-model:unseal-open="unsealOpen"
      v-model:detail-open="detailOpen"
      v-model:perf-drawer-open="perfDrawerOpen"
      :busy="busy"
      :unseal-form="unsealForm"
      :detail="detail"
      :manual-inputs="manualInputs"
      :selected-perf-employee="selectedPerfEmployee"
      @update:unseal-reason="unsealForm.reason = $event"
      @update:unseal-notify-ack="unsealForm.notifyAck = $event"
      @update:manual-input="(id, val) => { manualInputs[id] = val }"
      @confirm-unseal="runUnseal"
      @save-column="saveColumn"
      @open-perf="openPerfDrawer"
    />
  </div>
</template>
