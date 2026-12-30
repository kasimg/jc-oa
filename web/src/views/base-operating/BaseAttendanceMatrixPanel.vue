<script setup lang="ts">
// 基地考勤·调班与改判矩阵面板（清爽日历色块风）:
// - 单行工具条（月份步进器 + 考勤组 + 纯前端「仅看异常人员」快筛 + 刷新）+ 图例条
// - 左侧冻结单列合并姓名、考勤组、封账状态与异常/改判计数；31 天紧凑色块横滚
// - 点格打开「单日考勤处置」统一右侧抽屉：改判（带理由）、单日调班与完整留痕时间轴
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { RefreshCw, Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import MonthStepper from '@/components/MonthStepper.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import {
  isDailyAnomaly,
  matrixCellClass,
  toneSwatchBg,
  toneSwatchBorder,
} from '@/data/baseAttMatrixStyle'
import type { AttendanceMatrixDayCell, AttendanceMatrixRow } from '@/data/attendanceMatrix'
import { ATTENDANCE_GROUP_TYPES, isWeekend, weekdayCharOf } from '@/data/attendanceconfig'
import { ADJUST_VALUE_OPTIONS, ADJUST_VALUES } from '@/data/attendanceVocab'
import {
  BASE_GROUPS, BASE_MATRIX, BASE_SHIFTS,
  fetchBaseAttAdjustLogs, loadBaseAttGroups, loadBaseAttMatrix,
  loadBaseAttShifts, setBaseAttDayAdjust, setBaseAttDayShift,
  type BaseAttAdjustLogRow,
} from '@/data/baseOperatingAttendance'
import { todayText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'
import { readWithToast, submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{ baseId: string; canWrite: boolean }>()

const today = todayText()
const anchorMonth = shallowRef(today.slice(0, 7))
const groupId = shallowRef('')
const onlyAnomaly = shallowRef(false)
const busy = shallowRef(false)
const drawerOpen = shallowRef(false)

const year = computed(() => anchorMonth.value.slice(0, 4))
const month = computed(() => String(Number(anchorMonth.value.slice(5, 7))))
const queryState = computed(() => ({ year: year.value, month: month.value, groupId: groupId.value }))

const groupOpts = computed(() =>
  BASE_GROUPS.rows.map((g) => ({ v: g.id, t: `${g.name}（${g.memberCount} 人）` })))

const shiftOpts = computed(() => [
  { v: '', t: '清空班次（休息）' },
  ...BASE_SHIFTS.map((s) => ({ v: s.id, t: `${s.name}${s.span ? `（${s.span}）` : ''}` })),
])

async function loadMatrixOnly(): Promise<void> {
  if (!props.baseId) return
  await readWithToast(
    () => loadBaseAttMatrix(props.baseId, queryState.value),
    '读取基地考勤矩阵失败，请重试',
  )
}

async function reload(): Promise<void> {
  if (!props.baseId || busy.value) return
  busy.value = true
  await readWithToast(async () => {
    await Promise.all([
      loadBaseAttGroups(props.baseId, { page: 1, size: 100 }),
      loadBaseAttShifts(props.baseId),
      loadBaseAttMatrix(props.baseId, queryState.value),
    ])
  }, '读取基地考勤矩阵失败，请重试')
  busy.value = false
}

watch(() => props.baseId, () => {
  drawerOpen.value = false
  void reload()
}, { immediate: true })

watch([anchorMonth, groupId], () => {
  if (!props.baseId) return
  void loadMatrixOnly()
})

const dayKeys = computed(() => {
  const first = BASE_MATRIX[0]
  if (first?.days.length) return first.days.map((d) => d.date)
  const y = Number(year.value) || Number(today.slice(0, 4))
  const m = Number(month.value) || 1
  const count = new Date(y, m, 0).getDate()
  return Array.from({ length: count }, (_, i) => `${y}-${String(m).padStart(2, '0')}-${String(i + 1).padStart(2, '0')}`)
})

interface EnrichedMatrixRow {
  raw: AttendanceMatrixRow
  cellMap: Map<string, AttendanceMatrixDayCell>
  anomalyCount: number
  adjustCount: number
}

const enrichedRows = computed<EnrichedMatrixRow[]>(() => BASE_MATRIX.map((r) => {
  const cellMap = new Map<string, AttendanceMatrixDayCell>()
  let anomalyCount = 0
  let adjustCount = 0
  for (const c of r.days) {
    cellMap.set(c.date, c)
    if (isDailyAnomaly(c.status, c.adjustValue)) anomalyCount++
    if (c.adjustValue != null) adjustCount++
  }
  return { raw: r, cellMap, anomalyCount, adjustCount }
}))

const anomalyEmpCount = computed(() =>
  enrichedRows.value.filter((r) => r.anomalyCount > 0).length)

const visibleRows = computed(() =>
  onlyAnomaly.value ? enrichedRows.value.filter((r) => r.anomalyCount > 0) : enrichedRows.value)

const gridStyle = computed(() => ({
  gridTemplateColumns: `168px repeat(${dayKeys.value.length}, 62px)`,
}))

function cellDisplayText(cell: AttendanceMatrixDayCell | undefined): string {
  if (!cell) return '—'
  if (cell.adjustValue != null) return cell.adjustValueText || String(cell.adjustValue)
  return cell.statusText || '—'
}

function cellTip(row: AttendanceMatrixRow, date: string, cell: AttendanceMatrixDayCell | undefined): string {
  const st = cellDisplayText(cell)
  const sh = cell?.shiftName ? ` · ${cell.shiftName}` : ''
  const adj = cell?.adjustValue != null ? '（已改判）' : ''
  const lock = row.locked ? ' · 已封账' : ''
  return `${row.empName} · ${date} · ${st}${sh}${adj}${lock}`
}

// ──── 统一「单日考勤处置」右侧抽屉 ────
const drawerBusy = shallowRef(false)
const activeCtx = ref<{ row: AttendanceMatrixRow; date: string; cell: AttendanceMatrixDayCell | null } | null>(null)
const form = reactive({
  adjustValue: ADJUST_VALUES.exemptNormal as number,
  reason: '',
  shiftId: '',
})
const logs = ref<BaseAttAdjustLogRow[]>([])
const logsLoading = shallowRef(false)
const logsErr = shallowRef('')
const logsSeq = reqSeq()

const { isDirty, capture } = useFormDirty(form, drawerOpen)
useResetOnOpen(drawerOpen, () => {
  const ctx = activeCtx.value
  Object.assign(form, {
    adjustValue: ctx?.cell?.adjustValue ?? ADJUST_VALUES.exemptNormal,
    reason: '',
    shiftId: ctx?.cell?.shiftId ?? '',
  })
})

const canEditActive = computed(() =>
  props.canWrite && activeCtx.value != null && !activeCtx.value.row.locked)

const showShiftSection = computed(() => {
  const ctx = activeCtx.value
  if (!ctx) return false
  return ctx.row.attendanceType === ATTENDANCE_GROUP_TYPES.scheduled || Boolean(ctx.cell?.shiftId)
})

function syncActiveCellFromMatrix(): void {
  const ctx = activeCtx.value
  if (!ctx) return
  const freshRow = BASE_MATRIX.find((r) => r.employeeId === ctx.row.employeeId && r.groupId === ctx.row.groupId)
  if (!freshRow) return
  const freshCell = freshRow.days.find((d) => d.date === ctx.date) ?? null
  activeCtx.value = { row: freshRow, date: ctx.date, cell: freshCell }
}

async function loadActiveLogs(employeeId: string, date: string): Promise<void> {
  const my = logsSeq.next()
  logsLoading.value = true
  logsErr.value = ''
  logs.value = []
  try {
    const rows = await fetchBaseAttAdjustLogs(props.baseId, employeeId, date)
    if (logsSeq.isLatest(my)) logs.value = rows
  } catch (e) {
    if (logsSeq.isLatest(my)) {
      logsErr.value = e instanceof Error && e.message ? e.message : '读取留痕失败'
    }
  } finally {
    if (logsSeq.isLatest(my)) logsLoading.value = false
  }
}

function openCellDrawer(row: AttendanceMatrixRow, date: string, cell: AttendanceMatrixDayCell | undefined): void {
  activeCtx.value = { row, date, cell: cell ?? null }
  drawerOpen.value = true
  void loadActiveLogs(row.employeeId, date)
}

async function submitAdjust(): Promise<void> {
  const ctx = activeCtx.value
  if (!ctx || !canEditActive.value || drawerBusy.value) return
  const reason = form.reason.trim()
  if (!reason) {
    toast('请填写改判理由', 'warn')
    return
  }
  drawerBusy.value = true
  const ok = await submitWithToast(
    () => setBaseAttDayAdjust(
      props.baseId,
      ctx.row.employeeId,
      ctx.date,
      form.adjustValue,
      reason,
      queryState.value,
    ),
    '改判已保存',
  )
  drawerBusy.value = false
  if (ok) {
    form.reason = ''
    syncActiveCellFromMatrix()
    capture()
    void loadActiveLogs(ctx.row.employeeId, ctx.date)
  }
}

async function submitShift(): Promise<void> {
  const ctx = activeCtx.value
  if (!ctx || !canEditActive.value || drawerBusy.value) return
  drawerBusy.value = true
  const ok = await submitWithToast(
    () => setBaseAttDayShift(props.baseId, ctx.row.employeeId, ctx.date, form.shiftId, queryState.value),
    '单日调班已保存',
  )
  drawerBusy.value = false
  if (ok) {
    syncActiveCellFromMatrix()
    capture()
  }
}
</script>

<template>
  <section class="flex min-h-0 flex-1 flex-col gap-3">
    <div class="card flex min-h-0 flex-1 flex-col overflow-hidden">
      <!-- 单行工具条 -->
      <div class="flex flex-wrap items-center gap-2 border-b border-line bg-bg px-3.5 py-2.5">
        <MonthStepper v-model="anchorMonth" />

        <OaSelect
          v-model="groupId"
          class="iw-l"
          size="md"
          placeholder="全部基地考勤组"
          :options="groupOpts"
        />

        <label class="ml-1 inline-flex cursor-pointer items-center gap-1.5 rounded-[8px] border border-line bg-page/70 px-2.5 py-1.5 text-[12.5px] text-ink-2 transition-colors hover:border-line-2">
          <input
            v-model="onlyAnomaly"
            type="checkbox"
            class="h-3.5 w-3.5 accent-accent"
          >
          <span>仅看异常人员</span>
          <span class="rounded-full bg-down-soft px-1.5 py-0.5 text-[11px] font-semibold leading-none text-down tabular-nums">
            {{ anomalyEmpCount }}
          </span>
        </label>

        <button
          type="button"
          class="btn ghost ml-auto"
          :disabled="busy"
          @click="reload"
        >
          <RefreshCw
            class="h-3.5 w-3.5"
            :class="{ 'animate-spin': busy }"
          />刷新
        </button>
      </div>

      <!-- 图例条 -->
      <div class="flex flex-wrap items-center justify-between gap-2 border-b border-line bg-page/60 px-3.5 py-1.5 text-[11.5px] text-ink-3">
        <div class="flex flex-wrap items-center gap-3">
          <span class="inline-flex items-center gap-1.5">
            <i
              class="h-2.5 w-2.5 rounded-[3px] border"
              :style="{ background: toneSwatchBg('up'), borderColor: toneSwatchBorder('up') }"
            />正常
          </span>
          <span class="inline-flex items-center gap-1.5">
            <i
              class="h-2.5 w-2.5 rounded-[3px] border"
              :style="{ background: toneSwatchBg('warn'), borderColor: toneSwatchBorder('warn') }"
            />迟到 / 早退 / 请假
          </span>
          <span class="inline-flex items-center gap-1.5">
            <i
              class="h-2.5 w-2.5 rounded-[3px] border"
              :style="{ background: toneSwatchBg('down'), borderColor: toneSwatchBorder('down') }"
            />缺卡 / 旷工
          </span>
          <span class="inline-flex items-center gap-1.5">
            <i
              class="h-2.5 w-2.5 rounded-[3px] border"
              :style="{ background: toneSwatchBg('info'), borderColor: toneSwatchBorder('info') }"
            />已改判
          </span>
          <span class="inline-flex items-center gap-1">
            <i class="inline-block h-0 w-0 border-l-[6px] border-t-[6px] border-l-transparent border-t-warn" />
            右上角标 = 有改判留痕
          </span>
        </div>
        <span>点击任意格子可改判、调班或查看留痕</span>
      </div>

      <!-- 空态 -->
      <div
        v-if="!visibleRows.length"
        class="p-6"
      >
        <p class="rounded-[10px] border border-dashed border-line px-4 py-12 text-center text-[13px] text-ink-3">
          {{ onlyAnomaly ? '当前筛选下没有异常考勤人员' : '该基地选定月份暂无考勤矩阵数据' }}
        </p>
      </div>

      <!-- 人×日 CSS Grid 矩阵（冻结左列 + 横向滚动） -->
      <div
        v-else
        class="min-h-0 flex-1 overflow-auto"
      >
        <div class="w-max min-w-full">
          <!-- 表头 -->
          <div
            class="oa-mx-head sticky top-0 grid border-b border-line bg-panel-2 text-[11px] font-semibold text-ink-3"
            :style="gridStyle"
          >
            <div class="oa-mx-sticky-th sticky left-0 flex items-center bg-panel-2 px-3 py-2 text-ink-2 shadow-[inset_-1px_0_0_var(--color-line-2)]">
              员工 / 考勤组
            </div>
            <div
              v-for="d in dayKeys"
              :key="d"
              class="flex flex-col items-center justify-center border-r border-line/50 py-1.5 leading-tight"
              :class="d === today ? 'bg-accent-soft text-accent' : (isWeekend(d) ? 'bg-line/40 text-ink-2' : '')"
            >
              <span class="tabular-nums">{{ Number(d.slice(8, 10)) }}</span>
              <span class="text-[10.5px] font-normal opacity-80">{{ weekdayCharOf(d) }}</span>
            </div>
          </div>

          <!-- 数据行 -->
          <div
            v-for="item in visibleRows"
            :key="`${item.raw.employeeId}-${item.raw.groupId}`"
            class="grid border-b border-line last:border-b-0 hover:bg-accent-soft/20"
            :style="gridStyle"
          >
            <div class="oa-mx-sticky-td sticky left-0 flex flex-col justify-center bg-bg px-3 py-2 shadow-[inset_-1px_0_0_var(--color-line-2)]">
              <div class="flex items-center gap-1.5">
                <span class="truncate text-[12.5px] font-bold text-ink">{{ item.raw.empName }}</span>
                <span
                  v-if="item.raw.locked"
                  class="shrink-0 rounded bg-panel-2 px-1.5 py-0.5 text-[10.5px] font-semibold text-ink-3"
                >已封账</span>
              </div>
              <div class="mt-0.5 truncate text-[11px] text-ink-3">
                {{ item.raw.groupName || '未分配组' }}
              </div>
              <div
                v-if="item.anomalyCount > 0 || item.adjustCount > 0"
                class="mt-1 flex flex-wrap gap-1 text-[10.5px] font-semibold"
              >
                <span
                  v-if="item.anomalyCount > 0"
                  class="rounded bg-down-soft px-1.5 py-0.5 text-down tabular-nums"
                >异常 {{ item.anomalyCount }}</span>
                <span
                  v-if="item.adjustCount > 0"
                  class="rounded bg-info-soft px-1.5 py-0.5 text-info tabular-nums"
                >改判 {{ item.adjustCount }}</span>
              </div>
            </div>

            <div
              v-for="d in dayKeys"
              :key="d"
              class="border-r border-line/40 p-[3px]"
              :class="d === today ? 'bg-accent-soft/45' : (isWeekend(d) ? 'bg-panel-2/40' : '')"
            >
              <button
                v-oa-tip="cellTip(item.raw, d, item.cellMap.get(d))"
                type="button"
                class="relative flex h-[44px] w-full flex-col items-center justify-center gap-0.5 rounded-[7px] px-1 transition-all"
                :class="[
                  matrixCellClass(item.cellMap.get(d)?.status ?? null, item.cellMap.get(d)?.adjustValue ?? null),
                  item.raw.locked ? 'cursor-pointer opacity-70 hover:opacity-100' : 'cursor-pointer hover:ring-1 hover:ring-accent',
                  activeCtx?.row.employeeId === item.raw.employeeId && activeCtx?.date === d && drawerOpen ? 'ring-2 ring-accent' : '',
                ]"
                @click="openCellDrawer(item.raw, d, item.cellMap.get(d))"
              >
                <i
                  v-if="item.cellMap.get(d)?.adjustValue != null"
                  class="absolute right-[3px] top-[3px] h-0 w-0 border-l-[6px] border-t-[6px] border-l-transparent border-t-warn"
                />
                <span class="max-w-full truncate text-[11px] font-bold leading-tight">
                  {{ cellDisplayText(item.cellMap.get(d)) }}
                </span>
                <span class="max-w-full truncate text-[10.5px] leading-tight opacity-70">
                  {{ item.cellMap.get(d)?.shiftName || '—' }}
                </span>
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 统一「单日考勤处置」右侧抽屉 -->
    <Drawer
      :open="drawerOpen"
      size="sm"
      title="单日考勤处置"
      :dirty="isDirty"
      :busy="drawerBusy"
      @close="drawerOpen = false"
    >
      <div
        v-if="activeCtx"
        class="space-y-5"
      >
        <div class="rounded-[10px] border border-line bg-panel-2 p-3.5 text-[13px] text-ink-2">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div>
              <strong class="text-ink">{{ activeCtx.row.empName }}</strong>
              <span class="ml-2 text-[12px] text-ink-3">{{ activeCtx.row.groupName || '未分配组' }}</span>
            </div>
            <span
              v-if="activeCtx.row.locked"
              class="badge mute"
            >已封账 · 只读</span>
            <span
              v-else-if="!canWrite"
              class="badge mute"
            >仅查看</span>
          </div>
          <div class="mt-1.5 flex flex-wrap items-center gap-3 text-[12px]">
            <span>日期：<span class="font-mono font-semibold text-ink">{{ activeCtx.date }}</span></span>
            <span>当前状态：<strong class="text-ink">{{ cellDisplayText(activeCtx.cell ?? undefined) }}</strong></span>
            <span>班次：<strong class="text-ink">{{ activeCtx.cell?.shiftName || '休' }}</strong></span>
          </div>
        </div>

        <!-- 1. 考勤改判 -->
        <div class="space-y-2.5 border-b border-line pb-5">
          <div class="text-[13px] font-semibold text-ink">
            考勤改判
          </div>
          <div class="grid grid-cols-2 gap-2">
            <button
              v-for="opt in ADJUST_VALUE_OPTIONS"
              :key="opt.code"
              type="button"
              class="flex h-9 items-center justify-center rounded-[8px] border text-[12.5px] font-semibold transition-colors"
              :class="form.adjustValue === opt.code
                ? 'border-accent bg-accent-soft text-accent'
                : 'border-line-2 bg-bg text-ink-2 hover:border-accent/40 hover:text-ink'"
              :disabled="!canEditActive"
              @click="form.adjustValue = opt.code"
            >
              {{ opt.label }}
            </button>
          </div>
          <div>
            <label class="mb-1.5 block text-[12px] font-semibold text-ink">
              改判理由 <span class="text-down">*</span>
            </label>
            <OaTextarea
              v-model="form.reason"
              :rows="3"
              :disabled="!canEditActive"
              placeholder="请填写基地现场出差、外勤或特情免计说明（写入留痕不可抹除）"
            />
          </div>
          <div
            v-if="canEditActive"
            class="flex justify-end"
          >
            <button
              type="button"
              class="btn primary"
              :disabled="drawerBusy"
              @click="submitAdjust"
            >
              <Save class="h-3.5 w-3.5" />确认改判
            </button>
          </div>
        </div>

        <!-- 2. 单日调班 -->
        <div
          v-if="showShiftSection"
          class="space-y-2.5 border-b border-line pb-5"
        >
          <div class="text-[13px] font-semibold text-ink">
            单日调班
          </div>
          <div class="flex items-center gap-2">
            <OaSelect
              v-model="form.shiftId"
              class="flex-1"
              size="md"
              :disabled="!canEditActive"
              :options="shiftOpts"
            />
            <button
              v-if="canEditActive"
              type="button"
              class="btn"
              :disabled="drawerBusy"
              @click="submitShift"
            >
              保存调班
            </button>
          </div>
        </div>

        <!-- 3. 完整改判留痕 -->
        <div class="space-y-2.5">
          <div class="text-[13px] font-semibold text-ink">
            改判留痕
          </div>
          <div
            v-if="logsLoading"
            class="text-[12px] text-ink-3"
          >
            留痕加载中…
          </div>
          <div
            v-else-if="logsErr"
            class="text-[12px] text-down"
          >
            {{ logsErr }}
          </div>
          <div
            v-else-if="!logs.length"
            class="rounded-[8px] border border-dashed border-line px-3 py-5 text-center text-[12px] text-ink-3"
          >
            暂无改判记录
          </div>
          <div
            v-else
            class="tl"
          >
            <div
              v-for="(lg, idx) in logs"
              :key="lg.id"
              class="tl-item"
              :class="idx === 0 ? 'cur' : 'ok'"
            >
              <div class="tl-t">
                {{ lg.adjustValueText }}
                <span class="ml-1.5 text-[11.5px] font-normal text-ink-3">{{ lg.sourceText }}</span>
              </div>
              <div class="tl-m">
                {{ lg.createdAt }}{{ lg.derivedStatusText ? ` · 原状态：${lg.derivedStatusText}` : '' }}
              </div>
              <div
                v-if="lg.reason"
                class="mt-1 text-[12.5px] text-ink-2"
              >
                {{ lg.reason }}
              </div>
            </div>
          </div>
        </div>
      </div>

      <template #footer>
        <div class="flex justify-end">
          <button
            type="button"
            class="btn"
            :disabled="drawerBusy"
            @click="drawerOpen = false"
          >
            <X class="h-3.5 w-3.5" />关闭
          </button>
        </div>
      </template>
    </Drawer>
  </section>
</template>

<style scoped>
.oa-mx-head {
  z-index: 2;
}
.oa-mx-sticky-th {
  z-index: 3;
}
.oa-mx-sticky-td {
  z-index: 1;
}
</style>
