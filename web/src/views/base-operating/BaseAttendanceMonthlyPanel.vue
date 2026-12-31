<script setup lang="ts">
// 基地考勤·月报、人事代确认、行级改判、整组封账/解封与历史导出面板 (V453 ticket 02):
// 全量走 /api/base-operating/attendance/*，所有调用必传 baseId；
// 整组封账不结算调休折现、持久化 base_id 冻结历史归属，解封必填理由，人事代确认记录操作人。
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { Download, Lock, RefreshCw, Save, Unlock, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import BaseAttendanceMonthlyScopeBar from './BaseAttendanceMonthlyScopeBar.vue'
import BaseAttendanceMonthlyDetailDrawer from './BaseAttendanceMonthlyDetailDrawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  CONFIRM_STATES, confirmBadge, countMinutesText, hasMonthlyException,
} from '@/data/attendance'
import {
  confirmStatusLabel,
  queryBaseAttMonthlyFacets,
  sealedLabel,
} from '@/data/attendanceHeaderFilter'
import {
  ADJUST_FIELD_DEFAULT, AttendanceGroupRecalcConfirmedError, minutesText,
} from '@/data/attendanceMonthly'
import {
  countMinutesTip, LATE_EARLY_COUNT_TIP,
  LEAVE_MINUTES_TIP, leaveBreakdownText,
} from '@/data/attendanceMonthlyView'
import {
  BASE_GROUPS, BASE_MONTHLIES, adjustBaseAttMonthly, confirmBaseAttMonthly,
  exportBaseAttMonthlyXlsx, fetchBaseAttMonthlyDetail, loadBaseAttGroups,
  loadBaseAttMonthlies, recalcBaseAttMonthly, recalcBaseAttMonthlyGroup,
  sealBaseAttGroupMonth, unsealBaseAttGroupMonth,
  type BaseAttMonthlyDetail, type BaseAttMonthlyRow,
} from '@/data/baseOperatingAttendance'
import { attendanceMonthOpts, attendanceMonthlyFieldOpts } from '@/data/filters/attendance'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'
import { todayText, yearCandidates } from '@/utils/format'

const props = defineProps<{ baseId: string; canWrite: boolean }>()

const today = todayText()
const filters = reactive({
  year: today.slice(0, 4),
  month: String(Number(today.slice(5, 7))),
  groupId: '',
  hasException: '',
})
const exportBusy = shallowRef(false)

const yearOpts = yearCandidates(today.slice(0, 4)).map((y) => ({ v: y, t: `${y} 年` }))
const groupOpts = computed(() =>
  BASE_GROUPS.rows.map((g) => ({ v: g.id, t: `${g.name}（${g.memberCount} 人）` })))

const hasSelectedGroupYm = computed(() =>
  Boolean(filters.groupId && filters.year && filters.month))
const groupAllSealed = computed(() =>
  hasSelectedGroupYm.value && BASE_MONTHLIES.rows.length > 0 && BASE_MONTHLIES.rows.every((r) => r.sealed))

function toggleHasException(): void {
  filters.hasException = filters.hasException === 'true' ? '' : 'true'
}

watch(() => props.baseId, (baseId, oldBaseId) => {
  if (oldBaseId !== undefined && baseId !== oldBaseId) {
    filters.groupId = ''
    sealOpen.value = false
    recalcAckOpen.value = false
  }
  if (baseId) void loadBaseAttGroups(baseId, { page: 1, size: 100 }).catch(() => {})
}, { immediate: true })

function onReset(): void {
  filters.hasException = ''
}

// ──── 组重算（含 ATT-1115 已确认预检） ────
const recalcAckOpen = shallowRef(false)
const recalcGroupBusy = shallowRef(false)

async function onRecalcGroup(ackConfirmed = false): Promise<void> {
  if (!hasSelectedGroupYm.value) {
    toast('请选择考勤组、年份与月份', 'warn')
    return
  }
  if (recalcGroupBusy.value) return
  recalcGroupBusy.value = true
  const probe = { hitAck: false }
  const ok = await submitWithToast(async () => {
    try {
      await recalcBaseAttMonthlyGroup(
        props.baseId,
        filters.groupId,
        filters.year,
        filters.month,
        false,
        ackConfirmed,
        queryState.value,
      )
    } catch (e) {
      if (e instanceof AttendanceGroupRecalcConfirmedError) {
        probe.hitAck = true
        recalcAckOpen.value = true
        return
      }
      throw e
    }
  }, ackConfirmed ? '已重算当前基地考勤组' : '')
  recalcGroupBusy.value = false
  if (ok && !probe.hitAck && !ackConfirmed) toast('已重算当前基地考勤组', 'ok')
  if (ackConfirmed && ok) recalcAckOpen.value = false
}

// ──── 整组封账 / 解封 ────
const sealOpen = shallowRef(false)
const sealBusy = shallowRef(false)

async function confirmSealGroup(): Promise<void> {
  if (sealBusy.value || !hasSelectedGroupYm.value) return
  sealBusy.value = true
  const ok = await submitWithToast(
    () => sealBaseAttGroupMonth(props.baseId, filters.groupId, filters.year, filters.month, queryState.value),
    '整组月报已封账',
  )
  sealBusy.value = false
  if (ok) sealOpen.value = false
}

const unsealOpen = shallowRef(false)
const unsealBusy = shallowRef(false)
const unsealForm = reactive({ remark: '' })
const { isDirty: unsealDirty } = useFormDirty(unsealForm, unsealOpen)
useResetOnOpen(unsealOpen, () => {
  unsealForm.remark = ''
})

function openUnseal(): void {
  if (!hasSelectedGroupYm.value) {
    toast('请选择考勤组、年份与月份', 'warn')
    return
  }
  unsealOpen.value = true
}

async function submitUnseal(): Promise<void> {
  if (unsealBusy.value) return
  if (!unsealForm.remark.trim()) {
    toast('解封须填写理由', 'warn')
    return
  }
  unsealBusy.value = true
  const ok = await submitWithToast(
    () => unsealBaseAttGroupMonth(props.baseId, filters.groupId, filters.year, filters.month, unsealForm.remark, queryState.value),
    '整组月报已解封',
  )
  unsealBusy.value = false
  if (ok) unsealOpen.value = false
}

// ──── 单人确认 / 改判 / 重算 / 明细 ────
const confirmTarget = ref<BaseAttMonthlyRow | null>(null)
const confirmBusy = shallowRef(false)

async function submitProxyConfirm(): Promise<void> {
  const row = confirmTarget.value
  if (!row || confirmBusy.value) return
  confirmBusy.value = true
  const ok = await submitWithToast(
    () => confirmBaseAttMonthly(props.baseId, row.employeeId, String(row.statYear), String(row.statMonth), queryState.value),
    `已代确认 ${row.employeeName} 月报`,
  )
  confirmBusy.value = false
  if (ok) confirmTarget.value = null
}

const adjustOpen = shallowRef(false)
const adjustBusy = shallowRef(false)
const adjustTarget = ref<BaseAttMonthlyRow | null>(null)
const adjustForm = reactive({ field: ADJUST_FIELD_DEFAULT, value: 0, remark: '' })
const { isDirty: adjustDirty } = useFormDirty(adjustForm, adjustOpen)
useResetOnOpen(adjustOpen, () => {
  const row = adjustTarget.value
  adjustForm.field = ADJUST_FIELD_DEFAULT
  adjustForm.value = row ? Number((row as unknown as Record<string, unknown>)[ADJUST_FIELD_DEFAULT] ?? 0) : 0
  adjustForm.remark = ''
})

function openAdjust(row: BaseAttMonthlyRow): void {
  adjustTarget.value = row
  adjustOpen.value = true
}

function onAdjustFieldChange(nextField: string): void {
  adjustForm.field = nextField
  if (adjustTarget.value) {
    adjustForm.value = Number((adjustTarget.value as unknown as Record<string, unknown>)[nextField] ?? 0)
  }
}

async function submitAdjust(): Promise<void> {
  const row = adjustTarget.value
  if (!row || adjustBusy.value) return
  if (!adjustForm.remark.trim()) {
    toast('改判须填写理由', 'warn')
    return
  }
  adjustBusy.value = true
  const ok = await submitWithToast(
    () => adjustBaseAttMonthly(
      props.baseId,
      {
        employeeId: row.employeeId,
        year: String(row.statYear),
        month: String(row.statMonth),
        field: adjustForm.field,
        value: Number(adjustForm.value),
        remark: adjustForm.remark,
      },
      queryState.value,
    ),
    '月报改判已保存',
  )
  adjustBusy.value = false
  if (ok) adjustOpen.value = false
}

const detailOpen = shallowRef(false)
const detailBusy = shallowRef(false)
const detail = ref<BaseAttMonthlyDetail | null>(null)

async function openDetail(row: BaseAttMonthlyRow): Promise<void> {
  detailOpen.value = true
  detailBusy.value = true
  detail.value = null
  await readWithToast(async () => {
    detail.value = await fetchBaseAttMonthlyDetail(
      props.baseId,
      row.employeeId,
      String(row.statYear),
      String(row.statMonth),
    )
  }, '读取单人月明细失败，请重试')
  detailBusy.value = false
}

async function onExport(): Promise<void> {
  if (exportBusy.value) return
  exportBusy.value = true
  await submitWithToast(
    () => exportBaseAttMonthlyXlsx(props.baseId, queryState.value),
    '月报 Excel 已导出',
  )
  exportBusy.value = false
}

async function onRowAct(row: BaseAttMonthlyRow, key: string): Promise<void> {
  if (key === 'detail') {
    await openDetail(row)
  } else if (key === 'recalc') {
    await submitWithToast(
      () => recalcBaseAttMonthly(props.baseId, { employeeId: row.employeeId, year: String(row.statYear), month: String(row.statMonth) }, queryState.value),
      `已重算 ${row.employeeName} 月报`,
    )
  } else if (key === 'confirm') {
    confirmTarget.value = row
  } else if (key === 'adjust') {
    openAdjust(row)
  }
}

const cols = computed<OaCol<BaseAttMonthlyRow>[]>(() => [
  { key: 'employeeName', title: '姓名', strong: true, frozen: true, width: 'w-28', filterType: 'enum', filterValue: (r) => r.employeeId },
  { key: 'statYm', title: '年月', width: 'w-24', filterType: 'month', text: (r) => `${r.statYear}-${String(r.statMonth).padStart(2, '0')}` },
  { key: 'shouldDays', title: '应出勤', num: true, filterType: 'num', width: 'w-20' },
  { key: 'attendDays', title: '实出勤', num: true, filterType: 'num', width: 'w-20' },
  {
    key: 'late',
    title: '迟到',
    num: true,
    filterType: 'num',
    filterValue: (r) => r.lateCount,
    thTip: LATE_EARLY_COUNT_TIP,
    text: (r) => countMinutesText(r.lateCount, r.lateMinutes),
    tip: (r) => countMinutesTip(r.lateCount, r.lateMinutes),
  },
  {
    key: 'early',
    title: '早退',
    num: true,
    filterType: 'num',
    filterValue: (r) => r.earlyCount,
    thTip: LATE_EARLY_COUNT_TIP,
    text: (r) => countMinutesText(r.earlyCount, r.earlyMinutes),
    tip: (r) => countMinutesTip(r.earlyCount, r.earlyMinutes),
  },
  { key: 'missCardCount', title: '缺卡', num: true, filterType: 'num', width: 'w-16' },
  { key: 'absentDays', title: '旷工', num: true, filterType: 'num', width: 'w-16' },
  {
    key: 'leaveMinutes',
    title: '请假',
    num: true,
    filterType: 'num',
    thTip: LEAVE_MINUTES_TIP,
    text: (r) => minutesText(r.leaveMinutes),
    tip: (r) => leaveBreakdownText(r.leaveBreakdown),
  },
  {
    key: 'overtimeMinutes',
    title: '加班',
    num: true,
    filterType: 'num',
    text: (r) => minutesText(r.overtimeMinutes),
    tip: (r) => (r.overtimePayMinutes ? `计薪折算 ${r.overtimePayMinutes} 分` : ''),
  },
  {
    key: 'confirmStatus',
    title: '确认状态',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => String(r.confirmStatus),
    filterLabel: confirmStatusLabel,
    tone: (r) => confirmBadge(r.confirmStatus),
    text: (r) => r.confirmStatusText,
    tip: (r) => (r.confirmedByName ? `确认人：${r.confirmedByName}${r.confirmedAt ? `（${r.confirmedAt}）` : ''}` : ''),
  },
  {
    key: 'confirmedByName',
    title: '确认人',
    filterType: 'enum',
    filterValue: (r) => r.confirmedBy,
    text: (r) => r.confirmedByName || '—',
    tip: (r) => (r.confirmedAt ? `确认时间：${r.confirmedAt}` : ''),
  },
  {
    key: 'sealed',
    title: '封账状态',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => String(Boolean(r.sealed)),
    filterLabel: sealedLabel,
    tone: (r) => (r.sealed ? 'teal' : 'mute'),
    text: (r) => (r.sealed ? '已封账' : '未封账'),
  },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: (r) => [
      { k: 'detail', t: '明细', icon: 'eye' as const },
      ...(props.canWrite
        ? [
            { k: 'recalc', t: '重算', icon: 'refresh' as const, disabled: r.sealed },
            {
              k: 'confirm',
              t: '代确认',
              icon: 'check' as const,
              disabled: r.sealed || r.confirmStatus === CONFIRM_STATES.confirmed,
            },
            { k: 'adjust', t: '改判', icon: 'pencil' as const, disabled: r.sealed },
          ]
        : []),
    ],
  },
])

const monthlyFilter = useServerTableFilter<BaseAttMonthlyRow>({
  cols: () => cols.value,
  total: () => BASE_MONTHLIES.total,
  topFilterKey: () => [props.baseId, filters.year, filters.month, filters.groupId, filters.hasException],
  immediate: true,
  loadPage: async (q) => {
    if (!props.baseId) return
    await loadBaseAttMonthlies(props.baseId, {
      year: filters.year,
      month: filters.month,
      groupId: filters.groupId,
      hasException: filters.hasException,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    monthlyFilter.seedLabels(
      'employeeName',
      BASE_MONTHLIES.rows
        .filter((r) => r.employeeId && r.employeeName)
        .map((r) => [r.employeeId, r.employeeName] as const),
    )
    monthlyFilter.seedLabels(
      'confirmedByName',
      BASE_MONTHLIES.rows
        .filter((r) => r.confirmedBy && r.confirmedByName)
        .map((r) => [r.confirmedBy, r.confirmedByName] as const),
    )
  },
  loadFacets: (colKey, kw, activeFilters) => {
    if (!props.baseId) return Promise.resolve({ items: [], totalDistinct: 0, truncated: false })
    return queryBaseAttMonthlyFacets(props.baseId, filters, colKey, kw, activeFilters)
  },
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取基地考勤月报失败，请重试', 'err')
  },
})

const queryState = computed(() => ({
  year: filters.year,
  month: filters.month,
  groupId: filters.groupId,
  hasException: filters.hasException,
  page: monthlyFilter.page.value,
  size: monthlyFilter.pageSize.value,
  colFilters: monthlyFilter.colFilters.value,
  sort: monthlyFilter.sort.value,
}))

async function reload(): Promise<void> {
  if (!props.baseId) return
  await Promise.all([
    loadBaseAttGroups(props.baseId, { page: 1, size: 100 }).catch(() => {}),
    monthlyFilter.reload(),
  ])
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  scopes: [
    { key: '', label: '全部' },
    { key: 'true', label: '仅看异常' },
  ],
  activeScope: filters.hasException,
  onSelectScope: (k) => { filters.hasException = k },
  cols: monthlyFilter.visibleCols.value,
  colFilters: monthlyFilter.colFilters.value,
  conflictCols: monthlyFilter.conflictCols.value,
  facetLoader: monthlyFilter.facetLoader,
  onUpdateColFilters: (next) => { monthlyFilter.colFilters.value = next },
  onClearAll: () => {
    onReset()
    monthlyFilter.resetAll()
  },
})))

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = []
  if (props.canWrite) {
    items.push({
      id: 'bo-att-monthly-recalc',
      label: '重算当前组',
      icon: RefreshCw,
      disabled: recalcGroupBusy.value || !hasSelectedGroupYm.value,
      onClick: () => { void onRecalcGroup(false) },
    })
    if (!groupAllSealed.value) {
      items.push({
        id: 'bo-att-monthly-seal',
        label: '整组封账',
        icon: Lock,
        primary: true,
        disabled: !hasSelectedGroupYm.value || !BASE_MONTHLIES.rows.length,
        onClick: () => { sealOpen.value = true },
      })
    } else {
      items.push({
        id: 'bo-att-monthly-unseal',
        label: '整组解封',
        icon: Unlock,
        onClick: openUnseal,
      })
    }
  }
  items.push({
    id: 'bo-att-monthly-export',
    label: '导出 Excel',
    icon: Download,
    disabled: exportBusy.value || !filters.year || !filters.month,
    onClick: () => { void onExport() },
  })
  items.push({
    id: 'bo-att-monthly-reload',
    label: '刷新',
    icon: RefreshCw,
    secondary: true,
    disabled: monthlyFilter.loading.value,
    onClick: () => { void reload() },
  })
  return items
}))
</script>

<template>
  <section class="flex min-h-0 flex-1 flex-col gap-3">
    <BaseAttendanceMonthlyScopeBar
      v-if="hasFilterRail"
      :year="filters.year"
      :month="filters.month"
      :group-id="filters.groupId"
      :year-opts="yearOpts"
      :month-opts="attendanceMonthOpts"
      :group-opts="groupOpts"
      :fallback-year="today.slice(0, 4)"
      :fallback-month="String(Number(today.slice(5, 7)))"
      @update:year="filters.year = $event"
      @update:month="filters.month = $event"
      @update:group-id="filters.groupId = $event"
    />
    <ListPane
      v-model:page="monthlyFilter.page.value"
      v-model:page-size="monthlyFilter.pageSize.value"
      v-model:col-filters="monthlyFilter.colFilters.value"
      v-model:sort="monthlyFilter.sort.value"
      header-filter
      :hide-top-bar="hasFilterRail"
      :cols="monthlyFilter.visibleCols.value"
      :rows="BASE_MONTHLIES.rows"
      :total="BASE_MONTHLIES.total"
      :row-key="(r: BaseAttMonthlyRow) => r.id || `${r.employeeId}-${r.statYear}-${r.statMonth}`"
      :row-class="(r: BaseAttMonthlyRow) => (hasMonthlyException(r) ? 'bg-warn-soft/30' : '')"
      :conflict-cols="monthlyFilter.conflictCols.value"
      :facet-loader="monthlyFilter.facetLoader"
      :filter-epoch="monthlyFilter.filterEpoch.value"
      :has-extra-active="filters.hasException === 'true'"
      min-width="min-w-[1280px]"
      empty-text="该基地选定条件下暂无考勤月报"
      @reset="onReset"
      @act="onRowAct"
    >
      <template
        v-if="!hasFilterRail"
        #top-left
      >
        <BaseAttendanceMonthlyScopeBar
          :year="filters.year"
          :month="filters.month"
          :group-id="filters.groupId"
          :year-opts="yearOpts"
          :month-opts="attendanceMonthOpts"
          :group-opts="groupOpts"
          :fallback-year="today.slice(0, 4)"
          :fallback-month="String(Number(today.slice(5, 7)))"
          @update:year="filters.year = $event"
          @update:month="filters.month = $event"
          @update:group-id="filters.groupId = $event"
        >
          <button
            type="button"
            class="btn sm"
            :class="filters.hasException === 'true' ? 'primary' : ''"
            @click="toggleHasException"
          >
            仅看异常
          </button>
        </BaseAttendanceMonthlyScopeBar>
      </template>

      <template
        v-if="!hasTopbarActions"
        #top-right
      >
        <div class="flex flex-wrap items-center gap-2">
          <button
            v-if="canWrite"
            type="button"
            class="btn"
            :disabled="recalcGroupBusy || !hasSelectedGroupYm"
            @click="onRecalcGroup(false)"
          >
            <RefreshCw class="h-3.5 w-3.5" />重算当前组
          </button>
          <button
            v-if="canWrite && !groupAllSealed"
            type="button"
            class="btn btn-primary"
            :disabled="!hasSelectedGroupYm || !BASE_MONTHLIES.rows.length"
            @click="sealOpen = true"
          >
            <Lock class="h-3.5 w-3.5" />整组封账
          </button>
          <button
            v-if="canWrite && groupAllSealed"
            type="button"
            class="btn btn-danger"
            @click="openUnseal"
          >
            <Unlock class="h-3.5 w-3.5" />整组解封
          </button>
          <button
            type="button"
            class="btn"
            :disabled="exportBusy || !filters.year || !filters.month"
            @click="onExport"
          >
            <Download class="h-3.5 w-3.5" />导出 Excel
          </button>
          <button
            type="button"
            class="btn"
            :disabled="monthlyFilter.loading.value"
            @click="reload"
          >
            <RefreshCw
              class="h-3.5 w-3.5"
              :class="{ 'animate-spin': monthlyFilter.loading.value }"
            />刷新
          </button>
        </div>
      </template>
    </ListPane>

    <ConfirmBox
      v-if="recalcAckOpen"
      title="组内存在已确认月报"
      consequence="当前基地考勤组存在已确认人员，重算会将相关成员确认态退回未确认。"
      ok-text="继续重算"
      ok-variant="primary"
      :busy="recalcGroupBusy"
      @close="recalcAckOpen = false"
      @ok="onRecalcGroup(true)"
    />

    <ConfirmBox
      v-if="sealOpen"
      title="确认整组封账"
      consequence="基地考勤封账不自动结算调休折现，仅冻结该基地考勤组本月全员考勤快照与基地归属（base_id）。"
      ok-text="确认封账"
      ok-variant="primary"
      :busy="sealBusy"
      @close="sealOpen = false"
      @ok="confirmSealGroup"
    />

    <ConfirmBox
      v-if="confirmTarget"
      title="人事代确认月报"
      :consequence="`确认代员工「${confirmTarget?.employeeName ?? ''}」确认 ${confirmTarget?.statYear ?? ''}-${confirmTarget?.statMonth ?? ''} 考勤月报？系统将记录当前操作人为确认人。`"
      ok-text="确认代办"
      ok-variant="primary"
      :busy="confirmBusy"
      @close="confirmTarget = null"
      @ok="submitProxyConfirm"
    />

    <Drawer
      :open="unsealOpen"
      size="sm"
      title="整组解封月报"
      :dirty="unsealDirty"
      :busy="unsealBusy"
      @close="unsealOpen = false"
    >
      <OaModalCard tone="accent">
        <p class="text-[12.5px] text-ink-2">
          解封后该基地考勤组本月恢复可重算与改判（计薪已封账组将由服务端拦截）。
        </p>
      </OaModalCard>
      <OaModalCard>
        <OaFormField
          label="解封理由"
          required
        >
          <OaTextarea
            v-model="unsealForm.remark"
            :rows="3"
            placeholder="请填写解封原因（写入审计留痕）"
          />
        </OaFormField>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="btn"
            :disabled="unsealBusy"
            @click="unsealOpen = false"
          >
            <X class="h-3.5 w-3.5" />取消
          </button>
          <button
            type="button"
            class="btn btn-danger"
            :disabled="unsealBusy"
            @click="submitUnseal"
          >
            <Unlock class="h-3.5 w-3.5" />确认解封
          </button>
        </div>
      </template>
    </Drawer>

    <Drawer
      :open="adjustOpen"
      size="sm"
      title="月报人事改判"
      :dirty="adjustDirty"
      :busy="adjustBusy"
      @close="adjustOpen = false"
    >
      <OaModalCard tone="accent">
        <div class="text-[13px] text-ink-2">
          员工：<strong class="text-ink">{{ adjustTarget?.employeeName }}</strong>
          · {{ adjustTarget?.statYear }}-{{ String(adjustTarget?.statMonth ?? '').padStart(2, '0') }}
        </div>
      </OaModalCard>
      <OaModalCard>
        <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
          <OaFormField label="改判字段">
            <OaSelect
              class="w-full"
              :model-value="adjustForm.field"
              :options="attendanceMonthlyFieldOpts"
              @update:model-value="onAdjustFieldChange"
            />
          </OaFormField>
          <OaFormField label="新数值">
            <input
              v-model.number="adjustForm.value"
              type="number"
              step="0.5"
              min="0"
              class="inp w-full"
            >
          </OaFormField>
          <OaFormField
            label="改判理由"
            required
            span="full"
          >
            <OaTextarea
              v-model="adjustForm.remark"
              :rows="3"
              placeholder="请填写月报改判依据"
            />
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            type="button"
            class="btn"
            :disabled="adjustBusy"
            @click="adjustOpen = false"
          >
            <X class="h-3.5 w-3.5" />取消
          </button>
          <button
            type="button"
            class="btn btn-primary"
            :disabled="adjustBusy"
            @click="submitAdjust"
          >
            <Save class="h-3.5 w-3.5" />保存改判
          </button>
        </div>
      </template>
    </Drawer>

    <BaseAttendanceMonthlyDetailDrawer
      :open="detailOpen"
      :busy="detailBusy"
      :detail="detail"
      @close="detailOpen = false"
    />
  </section>
</template>
