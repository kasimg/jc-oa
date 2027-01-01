<script setup lang="ts">
// 基地门户「考勤看板」端到端视图（ADR 0031 / 03 号工单）：
// - 顶栏通过 #bp-topbar-page-actions 提供「上班打卡 / 下班打卡」与「批量录入」
// - 左侧 BasePortalFilterRail 支持切换「日历看板 / 打卡明细」与通用 <input type="month">（不限时间范围）
// - 日历看板：月度 KPI、6 色月度大日历（无格内产量行）、每日堆叠柱图（Top 5 折叠图例 + 展开 + 单项高亮）、
//   纯图形悬浮环形饼图（超 5 项尾部归并为「其他任务（N 项）」）、周汇总
// - 打卡明细：复用 BasePortalGrid（纯底色无胶囊、底部合计尾行）
// - 四入口（顶栏批量录入、日历单元格/堆叠柱条点击、下班打卡、打卡明细修改）共用 UnifiedEntryModal
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { CalendarDays, ChevronDown, ChevronUp, Clock, ListChecks, Plus } from 'lucide-vue-next'
import BasePortalFilterRail from '../../components/BasePortalFilterRail.vue'
import BasePortalGrid from '../../components/BasePortalGrid.vue'
import { activeBaseId } from '../../context'
import { loadPortalTasks } from '../tasks/tasksApi'
import type { BasePortalTaskRow } from '../tasks/tasksModel'
import {
  batchSaveDailyEntries,
  fetchAttendanceBoard,
  submitWebClockIn,
} from './attendanceBoardApi'
import {
  ATTENDANCE_STATUS_META,
  ENTRY_APPROVAL_LABELS,
  WEEKDAY_SHORT,
  buildPunchDetailColumns,
  buildPunchDetailRows,
  buildUnifiedEntryModalState,
  computeMonthlyKpi,
  computeTaskLegendAndSeries,
  computeWeeklySummaries,
  formatPunchTimestamp,
  getMonthCalendarCells,
  isValidMonthStr,
  type AttendanceBoardViewMode,
  type AttendanceDayRecord,
  type PunchDetailRow,
  type TaskLegendItem,
  type UnifiedEntryDraftLine,
  type UnifiedEntryModalState,
  type UnifiedEntrySource,
} from './attendanceBoardModel'
import UnifiedEntryModal from './UnifiedEntryModal.vue'
import OaDateField from '@/components/OaDateField.vue'
import { toast } from '@/stores/toast'

function currentMonthStr(): string {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  return `${y}-${m}`
}

function todayDateStr(): string {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  const d = String(now.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

const viewMode = ref<AttendanceBoardViewMode>('calendar')
const selectedMonth = ref<string>(currentMonthStr())
const days = ref<AttendanceDayRecord[]>([])
const claimedTasks = ref<BasePortalTaskRow[]>([])
const todayClockInAt = ref<string | null>(null)
const todayClockOutAt = ref<string | null>(null)
const loading = ref(false)
const loadError = ref('')
const clockBusy = ref(false)

// 堆叠柱图图例折叠展开 & 单项高亮
const legendExpanded = ref(false)
const highlightedTaskId = ref<string>('')
const hoveredSlice = ref<TaskLegendItem | null>(null)

// 三合一统一录入弹窗状态
const modalOpen = ref(false)
const modalState = ref<UnifiedEntryModalState | null>(null)
const modalBusy = ref(false)
const modalError = ref('')

const detailColumns = buildPunchDetailColumns()

const kpi = computed(() => computeMonthlyKpi(days.value))
const calendarCells = computed(() => getMonthCalendarCells(selectedMonth.value, days.value))
const chartData = computed(() => computeTaskLegendAndSeries(days.value))
const weeklySummaries = computed(() => computeWeeklySummaries(days.value))
const detailRows = computed(() => buildPunchDetailRows(days.value))

const displayedLegend = computed(() =>
  legendExpanded.value ? chartData.value.allLegend : chartData.value.top5Legend,
)

const taskColorMap = computed(() => {
  const map = new Map<string, string>()
  for (const item of chartData.value.allLegend) {
    map.set(item.taskId, item.color)
  }
  return map
})

const maxDayHours = computed(() => {
  const maxVal = days.value.reduce((acc, d) => Math.max(acc, d.totalHours), 0)
  return Math.max(8, Math.ceil(maxVal))
})

// 纯图形 SVG 环形饼图扇区计算（周长 r=60 => C = 376.99）
const DONUT_RADIUS = 58
const DONUT_CIRCUMFERENCE = 2 * Math.PI * DONUT_RADIUS
const donutSegments = computed(() => {
  const total = chartData.value.totalHours
  if (total <= 0) return []
  let offset = 0
  return chartData.value.donutSlices.map((slice) => {
    const ratio = slice.totalHours / total
    const len = ratio * DONUT_CIRCUMFERENCE
    const seg = {
      slice,
      dashArray: `${len} ${DONUT_CIRCUMFERENCE - len}`,
      dashOffset: -offset,
    }
    offset += len
    return seg
  })
})

function toggleHighlightTask(taskId: string): void {
  highlightedTaskId.value = highlightedTaskId.value === taskId ? '' : taskId
}

async function loadData(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId) {
    days.value = []
    claimedTasks.value = []
    loadError.value = '请先在顶栏选择所属基地'
    return
  }
  if (!isValidMonthStr(selectedMonth.value)) {
    loadError.value = '请选择有效的月份（YYYY-MM）'
    return
  }
  loading.value = true
  loadError.value = ''
  try {
    const [board, tasks] = await Promise.all([
      fetchAttendanceBoard(baseId, selectedMonth.value),
      loadPortalTasks(baseId, { scope: 'claimed' }).catch(() => [] as BasePortalTaskRow[]),
    ])
    days.value = board.days
    todayClockInAt.value = board.todayClockInAt
    todayClockOutAt.value = board.todayClockOutAt
    claimedTasks.value = tasks
  } catch (err) {
    loadError.value = err instanceof Error ? err.message : '加载考勤看板失败'
    days.value = []
  } finally {
    loading.value = false
  }
}

function openEntryModal(
  source: UnifiedEntrySource,
  targetDate: string,
  dayRecord?: AttendanceDayRecord | null,
): void {
  modalError.value = ''
  modalState.value = buildUnifiedEntryModalState({
    source,
    targetDate,
    dayRecord: dayRecord ?? days.value.find((d) => d.date === targetDate) ?? null,
    tasks: claimedTasks.value,
  })
  modalOpen.value = true
}

function onModalDateChange(nextDate: string): void {
  if (!modalState.value || modalState.value.dateLocked) return
  const matched = days.value.find((d) => d.date === nextDate) ?? null
  modalState.value = buildUnifiedEntryModalState({
    source: 'batch',
    targetDate: nextDate,
    dayRecord: matched,
    tasks: claimedTasks.value,
  })
}

async function onClockIn(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId || clockBusy.value) return
  clockBusy.value = true
  try {
    const res = await submitWebClockIn({
      baseId,
      action: 'in',
      entryDate: todayDateStr(),
    })
    todayClockInAt.value = res.clockInAt
    toast(`上班打卡成功：${formatPunchTimestamp(res.clockInAt)}`)
    await loadData()
  } catch (err) {
    loadError.value = err instanceof Error ? err.message : '上班打卡失败'
  } finally {
    clockBusy.value = false
  }
}

async function onClockOut(): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId || clockBusy.value) return
  clockBusy.value = true
  try {
    const today = todayDateStr()
    const res = await submitWebClockIn({
      baseId,
      action: 'out',
      entryDate: today,
    })
    todayClockOutAt.value = res.clockOutAt
    toast(`下班打卡成功：${formatPunchTimestamp(res.clockOutAt)}`)
    await loadData()
    // 下班打卡完成后自动打开三合一统一录入弹窗（锁死当日日期与范围）
    openEntryModal('clock_out', today)
  } catch (err) {
    loadError.value = err instanceof Error ? err.message : '下班打卡失败'
  } finally {
    clockBusy.value = false
  }
}

async function onModalSubmit(payload: {
  entryDate: string
  lines: UnifiedEntryDraftLine[]
}): Promise<void> {
  const baseId = activeBaseId.value
  if (!baseId || !modalState.value || modalBusy.value) return
  modalBusy.value = true
  modalError.value = ''
  try {
    const res = await batchSaveDailyEntries({
      baseId,
      entryDate: payload.entryDate,
      source: modalState.value.source,
      lines: payload.lines,
    })
    modalOpen.value = false
    toast(`已保存 ${res.savedCount} 条记录（合计 ${res.totalHours}h）`)
    await loadData()
  } catch (err) {
    modalError.value = err instanceof Error ? err.message : '保存工时与产量失败'
  } finally {
    modalBusy.value = false
  }
}

function onDetailCellClick(payload: { row: PunchDetailRow }): void {
  openEntryModal('detail', payload.row.date, payload.row.rawDay)
}

function onGlobalRefresh(): void {
  void loadData()
}

watch([activeBaseId, selectedMonth], () => {
  void loadData()
})

onMounted(() => {
  void loadData()
  window.addEventListener('base-portal:refresh', onGlobalRefresh)
})

onUnmounted(() => {
  window.removeEventListener('base-portal:refresh', onGlobalRefresh)
})
</script>

<template>
  <div class="flex h-full min-w-0 flex-1 overflow-hidden">
    <!-- 顶栏页面动作槽：上班/下班打卡 + 批量录入 -->
    <Teleport to="#bp-topbar-page-actions">
      <button
        type="button"
        :disabled="clockBusy || !activeBaseId"
        class="flex h-8 items-center gap-1 rounded-lg border border-up/40 bg-up-soft px-2.5 text-[12px] font-medium text-up hover:bg-up/15 disabled:opacity-50"
        @click="onClockIn"
      >
        <Clock class="h-3.5 w-3.5" />
        <span>上班打卡</span>
      </button>
      <button
        type="button"
        :disabled="clockBusy || !activeBaseId"
        class="flex h-8 items-center gap-1 rounded-lg border border-warn/40 bg-warn-soft px-2.5 text-[12px] font-medium text-warn hover:bg-warn/15 disabled:opacity-50"
        @click="onClockOut"
      >
        <Clock class="h-3.5 w-3.5" />
        <span>下班打卡</span>
      </button>
      <button
        type="button"
        :disabled="!activeBaseId"
        class="flex h-8 items-center gap-1 rounded-lg bg-accent px-3 text-[12px] font-semibold text-on-accent hover:bg-accent/90 disabled:opacity-50"
        @click="openEntryModal('batch', todayDateStr())"
      >
        <Plus class="h-3.5 w-3.5" />
        <span>批量录入</span>
      </button>
    </Teleport>

    <!-- 左侧 FilterRail：视图切换（日历看板 / 打卡明细）+ 通用月份选择器（不限时间范围） -->
    <BasePortalFilterRail
      title="考勤筛选"
      :active-count="highlightedTaskId ? 1 : 0"
      @clear="highlightedTaskId = ''"
    >
      <div class="flex flex-col gap-4 p-3 text-[12px]">
        <div>
          <div class="mb-1.5 text-[11px] font-semibold text-ink-3">
            视图切换
          </div>
          <div class="flex flex-col gap-1">
            <button
              type="button"
              class="flex items-center gap-2 rounded-lg px-2.5 py-1.5 text-left transition-colors"
              :class="
                viewMode === 'calendar'
                  ? 'bg-accent-soft font-semibold text-accent'
                  : 'text-ink-2 hover:bg-panel-2'
              "
              @click="viewMode = 'calendar'"
            >
              <CalendarDays class="h-3.5 w-3.5" />
              <span>日历看板</span>
            </button>
            <button
              type="button"
              class="flex items-center gap-2 rounded-lg px-2.5 py-1.5 text-left transition-colors"
              :class="
                viewMode === 'detail'
                  ? 'bg-accent-soft font-semibold text-accent'
                  : 'text-ink-2 hover:bg-panel-2'
              "
              @click="viewMode = 'detail'"
            >
              <ListChecks class="h-3.5 w-3.5" />
              <span>打卡明细</span>
            </button>
          </div>
        </div>

        <div class="border-t border-line pt-3">
          <label
            for="bp-att-month"
            class="mb-1.5 block text-[11px] font-semibold text-ink-3"
          >
            通用月份（不限范围）
          </label>
          <OaDateField
            id="bp-att-month"
            v-model="selectedMonth"
            kind="month"
            class="h-9 w-full"
          />
        </div>

        <div class="border-t border-line pt-3">
          <div class="mb-1.5 text-[11px] font-semibold text-ink-3">
            今日打卡快照
          </div>
          <div class="space-y-1 rounded-lg bg-panel-2/70 p-2 text-[11px] text-ink-2">
            <div>
              上班：<span class="font-mono text-ink">{{ formatPunchTimestamp(todayClockInAt) }}</span>
            </div>
            <div>
              下班：<span class="font-mono text-ink">{{ formatPunchTimestamp(todayClockOutAt) }}</span>
            </div>
          </div>
        </div>

        <div class="border-t border-line pt-3">
          <div class="mb-1.5 text-[11px] font-semibold text-ink-3">
            6 色状态图例
          </div>
          <div class="grid grid-cols-2 gap-1.5 text-[11px] text-ink-2">
            <div
              v-for="(meta, key) in ATTENDANCE_STATUS_META"
              :key="key"
              class="flex items-center gap-1.5"
            >
              <span
                class="h-2.5 w-2.5 shrink-0 rounded-sm"
                :style="{
                  backgroundColor: meta.bg,
                  border: `1.5px ${meta.dashed ? 'dashed' : 'solid'} ${meta.border}`,
                }"
              />
              <span>{{ meta.label }}</span>
            </div>
          </div>
        </div>
      </div>
    </BasePortalFilterRail>

    <!-- 右侧主内容区 -->
    <section class="flex min-w-0 flex-1 flex-col overflow-y-auto p-4">
      <div
        v-if="loadError"
        class="mb-3 rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12.5px] text-down"
      >
        {{ loadError }}
      </div>

      <!-- 视图 A：日历看板 -->
      <template v-if="viewMode === 'calendar'">
        <!-- 4 张月度 KPI 卡片 -->
        <div class="mb-3 grid grid-cols-2 gap-3 lg:grid-cols-4">
          <div class="rounded-xl border border-line bg-bg px-4 py-3">
            <div class="text-[11.5px] text-ink-3">
              本月出勤天数
            </div>
            <div class="mt-1 font-mono text-[22px] font-bold text-ink">
              {{ kpi.attendedDays }}
              <span class="text-[12px] font-normal text-ink-3">/ {{ kpi.workDays }} 工作日</span>
            </div>
            <div class="mt-0.5 text-[11px] text-ink-3">
              放休 {{ kpi.restDays }} 天 · 日均 {{ kpi.avgHours }} 小时
            </div>
          </div>
          <div class="rounded-xl border border-line bg-bg px-4 py-3">
            <div class="text-[11.5px] text-ink-3">
              本月累计工时
            </div>
            <div class="mt-1 font-mono text-[22px] font-bold text-accent">
              {{ kpi.totalHours }}
              <span class="text-[12px] font-normal text-ink-3">h</span>
            </div>
            <div class="mt-0.5 text-[11px] text-ink-3">
              按任务填报自动汇总（0.5h 步长）
            </div>
          </div>
          <div class="rounded-xl border border-line bg-bg px-4 py-3">
            <div class="text-[11.5px] text-ink-3">
              异常天数
            </div>
            <div class="mt-1 font-mono text-[22px] font-bold text-down">
              {{ kpi.missDays + kpi.lateDays + kpi.absentDays }}
              <span class="text-[12px] font-normal text-ink-3">天</span>
            </div>
            <div class="mt-0.5 text-[11px] text-ink-3">
              迟到 {{ kpi.lateDays }} · 缺卡 {{ kpi.missDays }} · 旷工 {{ kpi.absentDays }}
            </div>
          </div>
          <div class="rounded-xl border border-line bg-bg px-4 py-3">
            <div class="text-[11.5px] text-ink-3">
              审批进度
            </div>
            <div class="mt-1 font-mono text-[22px] font-bold text-up">
              {{ kpi.approvedCount }}
              <span class="text-[12px] font-normal text-ink-3">已通过</span>
            </div>
            <div class="mt-0.5 text-[11px] text-ink-3">
              待审 {{ kpi.pendingCount }} · 驳回 {{ kpi.rejectedCount }}
            </div>
          </div>
        </div>

        <!-- 6 色月度大日历（无格内产量行，点击单元格打开统一录入弹窗） -->
        <div class="mb-3 rounded-xl border border-line bg-bg p-3.5">
          <div class="mb-2.5 flex items-center justify-between">
            <h3 class="text-[13.5px] font-bold text-ink">
              {{ selectedMonth }} 月度考勤大日历
            </h3>
            <span class="text-[11px] text-ink-3">点击任意日期格打开统一录入弹窗（格内不展示产量行）</span>
          </div>

          <div class="grid grid-cols-7 gap-1.5 text-center text-[11.5px] font-semibold text-ink-3">
            <div
              v-for="wd in WEEKDAY_SHORT"
              :key="wd"
              class="py-1"
            >
              {{ wd }}
            </div>
          </div>

          <div class="mt-1 grid grid-cols-7 gap-1.5">
            <template
              v-for="cell in calendarCells"
              :key="cell.key"
            >
              <div
                v-if="cell.isBlank"
                class="min-h-[70px] rounded-lg bg-panel-2/35"
              />
              <button
                v-else
                type="button"
                class="flex min-h-[70px] flex-col justify-between rounded-lg p-2 text-left transition-all hover:shadow-card"
                :style="
                  cell.day
                    ? {
                      backgroundColor: ATTENDANCE_STATUS_META[cell.day.status].bg,
                      border: `1.5px ${ATTENDANCE_STATUS_META[cell.day.status].dashed ? 'dashed' : 'solid'} ${ATTENDANCE_STATUS_META[cell.day.status].border}`,
                    }
                    : {
                      backgroundColor: '#fafafa',
                      border: '1px solid var(--color-line)',
                    }
                "
                @click="openEntryModal('calendar', cell.dateStr, cell.day)"
              >
                <div class="flex w-full items-center justify-between">
                  <span
                    class="font-mono text-[12px] font-bold"
                    :class="cell.day?.isToday ? 'text-accent underline' : 'text-ink'"
                  >
                    {{ cell.dayNum }}
                  </span>
                  <span
                    v-if="cell.day"
                    class="text-[10px] font-semibold"
                    :style="{ color: ATTENDANCE_STATUS_META[cell.day.status].text }"
                  >
                    {{ ATTENDANCE_STATUS_META[cell.day.status].label }}
                  </span>
                </div>
                <div
                  v-if="cell.day && cell.day.totalHours > 0"
                  class="font-mono text-[11.5px] font-semibold text-ink"
                >
                  {{ cell.day.totalHours }} h
                </div>
                <div
                  v-else
                  class="text-[10.5px] text-ink-3"
                >
                  {{ cell.day?.isRest ? '休息' : '点击补录' }}
                </div>
              </button>
            </template>
          </div>
        </div>

        <!-- 每日出勤堆叠柱图 + 纯图形悬浮环形饼图 -->
        <div class="mb-3 grid grid-cols-1 gap-3 xl:grid-cols-3">
          <!-- 每日堆叠柱图（Top 5 折叠图例 + 展开 + 单项高亮） -->
          <div class="rounded-xl border border-line bg-bg p-3.5 xl:col-span-2">
            <div class="mb-2 flex flex-wrap items-center justify-between gap-2">
              <h3 class="text-[13.5px] font-bold text-ink">
                每日出勤工时堆叠柱图
              </h3>
              <div class="flex flex-wrap items-center gap-1.5">
                <button
                  v-for="item in displayedLegend"
                  :key="item.taskId"
                  type="button"
                  class="flex items-center gap-1 rounded border px-1.5 py-0.5 text-[11px] transition-opacity"
                  :class="
                    highlightedTaskId && highlightedTaskId !== item.taskId
                      ? 'border-line opacity-40'
                      : highlightedTaskId === item.taskId
                        ? 'border-accent bg-accent-soft font-semibold text-accent'
                        : 'border-line bg-bg text-ink-2 hover:bg-panel-2'
                  "
                  @click="toggleHighlightTask(item.taskId)"
                >
                  <span
                    class="h-2 w-2 rounded-sm"
                    :style="{ backgroundColor: item.color }"
                  />
                  <span class="max-w-[96px] truncate">{{ item.label }}</span>
                </button>
                <button
                  v-if="chartData.overflowLegend.length > 0"
                  type="button"
                  class="inline-flex items-center gap-0.5 rounded border border-line bg-panel-2 px-1.5 py-0.5 text-[11px] text-ink-2 hover:text-ink"
                  @click="legendExpanded = !legendExpanded"
                >
                  <span>{{ legendExpanded ? '收起' : `+${chartData.overflowLegend.length}` }}</span>
                  <ChevronUp
                    v-if="legendExpanded"
                    class="h-3 w-3"
                  />
                  <ChevronDown
                    v-else
                    class="h-3 w-3"
                  />
                </button>
              </div>
            </div>

            <div
              v-if="days.length === 0"
              class="flex h-[180px] items-center justify-center text-[12px] text-ink-3"
            >
              暂无月度工时记录
            </div>
            <div
              v-else
              class="flex h-[180px] items-end gap-1 overflow-x-auto border-b border-line pb-1 pt-4"
            >
              <button
                v-for="d in days"
                :key="d.date"
                type="button"
                class="group flex h-full min-w-[20px] flex-1 flex-col items-center justify-end gap-0.5"
                :title="`${d.date}（${ATTENDANCE_STATUS_META[d.status].label}）：${d.totalHours}h · ${ENTRY_APPROVAL_LABELS[d.approvalStatus]}`"
                @click="openEntryModal('calendar', d.date, d)"
              >
                <div class="flex w-full max-w-[18px] flex-col-reverse overflow-hidden rounded-t">
                  <div
                    v-for="seg in d.segments"
                    :key="`${d.date}-${seg.taskId}`"
                    class="w-full transition-opacity"
                    :style="{
                      height: `${Math.max(4, (seg.hours / maxDayHours) * 140)}px`,
                      backgroundColor: taskColorMap.get(seg.taskId) ?? '#0b6fa8',
                      opacity: highlightedTaskId && highlightedTaskId !== seg.taskId ? 0.22 : 1,
                    }"
                  />
                </div>
                <span class="font-mono text-[9.5px] text-ink-3 group-hover:text-accent">
                  {{ d.date.slice(8, 10) }}
                </span>
              </button>
            </div>
          </div>

          <!-- 纯图形悬浮环形饼图（无外部静态文案，超 5 项合并为「其他任务（N 项）」） -->
          <div class="flex flex-col rounded-xl border border-line bg-bg p-3.5">
            <h3 class="mb-2 text-[13.5px] font-bold text-ink">
              任务工时占比
            </h3>
            <div class="relative flex flex-1 flex-col items-center justify-center">
              <div
                v-if="chartData.totalHours <= 0"
                class="py-10 text-[12px] text-ink-3"
              >
                暂无任务工时数据
              </div>
              <svg
                v-else
                viewBox="0 0 160 160"
                class="h-[168px] w-[168px]"
                aria-label="任务工时环形饼图"
              >
                <g transform="rotate(-90 80 80)">
                  <circle
                    v-for="item in donutSegments"
                    :key="item.slice.taskId"
                    cx="80"
                    cy="80"
                    :r="DONUT_RADIUS"
                    fill="none"
                    :stroke="item.slice.color"
                    stroke-width="22"
                    :stroke-dasharray="item.dashArray"
                    :stroke-dashoffset="item.dashOffset"
                    class="cursor-pointer transition-opacity"
                    :opacity="
                      highlightedTaskId && highlightedTaskId !== item.slice.taskId && !item.slice.isOther
                        ? 0.3
                        : 1
                    "
                    @mouseenter="hoveredSlice = item.slice"
                    @mouseleave="hoveredSlice = null"
                  />
                </g>
                <text
                  x="80"
                  y="76"
                  text-anchor="middle"
                  class="fill-ink font-mono text-[16px] font-bold"
                >
                  {{ hoveredSlice ? `${hoveredSlice.totalHours}h` : `${chartData.totalHours}h` }}
                </text>
                <text
                  x="80"
                  y="94"
                  text-anchor="middle"
                  class="fill-ink-3 text-[10px]"
                >
                  {{ hoveredSlice ? hoveredSlice.label : '悬浮查看明细' }}
                </text>
              </svg>
              <div
                v-if="hoveredSlice?.isOther && hoveredSlice.mergedDetail"
                class="mt-1 rounded bg-panel-2 px-2 py-1 text-center text-[10.5px] text-ink-2"
              >
                包含：{{ hoveredSlice.mergedDetail }}
              </div>
            </div>
          </div>
        </div>

        <!-- 周汇总 -->
        <div class="rounded-xl border border-line bg-bg p-3.5">
          <h3 class="mb-2 text-[13.5px] font-bold text-ink">
            周汇总
          </h3>
          <div class="grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-5">
            <div
              v-for="w in weeklySummaries"
              :key="w.weekIndex"
              class="rounded-lg border border-line bg-panel-2/40 px-3 py-2 text-[12px]"
            >
              <div class="flex items-center justify-between font-semibold text-ink">
                <span>{{ w.label }}</span>
                <span class="font-mono text-accent">{{ w.totalHours }} h</span>
              </div>
              <div class="mt-0.5 font-mono text-[10.5px] text-ink-3">
                {{ w.startDate.slice(5) }} ~ {{ w.endDate.slice(5) }}
              </div>
              <div class="mt-1 text-[11px] text-ink-2">
                出勤 {{ w.attendedDays }}/{{ w.workDays }} 天 · 异常 {{ w.issueDays }} 天
              </div>
            </div>
          </div>
        </div>
      </template>

      <!-- 视图 B：打卡明细公共网格（纯底色无胶囊、底部合计尾行） -->
      <div
        v-else
        class="flex min-h-0 flex-1 flex-col"
      >
        <div class="mb-2 flex items-center justify-between">
          <h3 class="text-[13.5px] font-bold text-ink">
            {{ selectedMonth }} 打卡明细
          </h3>
          <span class="text-[11.5px] text-ink-3">点击任意行打开统一录入弹窗（审批通过锁定只读，驳回可重提）</span>
        </div>
        <BasePortalGrid
          :columns="detailColumns"
          :rows="detailRows"
          :row-key="(r) => r.date"
          :show-footer="true"
          :loading="loading"
          empty-text="本月暂无打卡明细记录"
          @cell-click="onDetailCellClick"
        />
      </div>
    </section>

    <!-- 三合一统一录入弹窗（四入口共用） -->
    <UnifiedEntryModal
      :open="modalOpen"
      :state="modalState"
      :busy="modalBusy"
      :submit-error="modalError"
      @close="modalOpen = false"
      @date-change="onModalDateChange"
      @submit="onModalSubmit"
    />
  </div>
</template>
