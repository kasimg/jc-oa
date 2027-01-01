<script setup lang="ts">
// 基地排班管理面板（清爽日历色块风）:
// - 31 天一屏全览 CSS Grid（零横向滚动），单行等高短名，右侧汇总排班天数
// - 默认点格弹就地轻浮层秒设班/休；工具栏「连续刷班」画笔模式可单击连刷
// - 周期计划收进工具栏「周期计划（N）」打开的右侧抽屉（BaseAttendancePlanDrawer），月历独占主视口
import { computed, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { CalendarRange, Paintbrush, X } from 'lucide-vue-next'
import MonthStepper from '@/components/MonthStepper.vue'
import OaSelect from '@/components/OaSelect.vue'
import BaseAttendancePlanDrawer from './BaseAttendancePlanDrawer.vue'
import {
  resolveShiftTone,
  shiftChipClass,
  shiftShortLabel,
  toneSwatchBg,
  toneSwatchBorder,
  type ChipTone,
} from '@/data/baseAttMatrixStyle'
import type { AttendanceMemberRow } from '@/data/attendance'
import { ATTENDANCE_GROUP_TYPES, isWeekend, monthDaysOf, weekdayCharOf } from '@/data/attendanceconfig'
import { type AttendanceSchedLeaveRow, type AttendanceSchedRow } from '@/data/attendanceSchedule'
import {
  BASE_GROUPS, BASE_PLANS, BASE_SCHEDULE_LEAVES, BASE_SCHEDULES, BASE_SHIFTS,
  fetchBaseAttGroupDetail, loadBaseAttGroups, loadBaseAttPlans,
  loadBaseAttSchedules, loadBaseAttShifts, setBaseAttSchedule,
} from '@/data/baseOperatingAttendance'
import { todayText } from '@/utils/format'
import { readWithToast, submitWithToast } from '@/stores/toast'

const props = defineProps<{ baseId: string; canWrite: boolean }>()

const today = todayText()
const anchorMonth = shallowRef(today.slice(0, 7))
const monthDays = computed(() => monthDaysOf(anchorMonth.value))
const groupFilter = shallowRef('')
const members = ref<AttendanceMemberRow[]>([])
const plansDrawerOpen = shallowRef(false)
interface PopTarget {
  employeeId: string
  employeeName: string
  workDate: string
  shiftId: string
  left: number
  top: number
}
const popTarget = ref<PopTarget | null>(null)
const popEl = ref<HTMLElement | null>(null)

function closePopover(): void {
  popTarget.value = null
}

const scheduledGroups = computed(() =>
  BASE_GROUPS.rows.filter((g) => g.attendanceType === ATTENDANCE_GROUP_TYPES.scheduled))
const groupOpts = computed(() => scheduledGroups.value.map((g) => ({ v: g.id, t: `${g.name}（${g.memberCount} 人）` })))
const activeGroupName = computed(() =>
  scheduledGroups.value.find((g) => g.id === groupFilter.value)?.name ?? '')

const shiftMetaMap = computed(() => {
  const m = new Map<string, { name: string; short: string; span: string; tone: ChipTone; chipCls: string }>()
  BASE_SHIFTS.forEach((s, i) => {
    const tone = resolveShiftTone(s.color, i)
    m.set(s.id, {
      name: s.name,
      short: shiftShortLabel(s.name),
      span: s.span,
      tone,
      chipCls: shiftChipClass(tone),
    })
  })
  return m
})

const legendShifts = computed(() => BASE_SHIFTS.map((s, i) => {
  const tone = resolveShiftTone(s.color, i)
  return {
    id: s.id,
    name: s.name,
    short: shiftShortLabel(s.name),
    span: s.span,
    swatchStyle: {
      background: toneSwatchBg(tone),
      borderColor: toneSwatchBorder(tone),
    },
  }
}))

const schedMap = computed(() => {
  const m = new Map<string, AttendanceSchedRow>()
  for (const r of BASE_SCHEDULES) m.set(`${r.employeeId}|${r.workDate}`, r)
  return m
})

const leaveMap = computed(() => {
  const m = new Map<string, AttendanceSchedLeaveRow>()
  for (const r of BASE_SCHEDULE_LEAVES) {
    for (const d of monthDays.value) {
      if (r.startDate <= d && r.endDate >= d) {
        const key = `${r.employeeId}|${d}`
        if (!m.has(key)) m.set(key, r)
      }
    }
  }
  return m
})

interface SchedCellEntry {
  date: string
  row: AttendanceSchedRow | null
  leave: AttendanceSchedLeaveRow | null
  label: string
  chipCls: string
  tip: string
  shiftId: string
}

interface SchedGridRow {
  employeeId: string
  employeeName: string
  workDays: number
  cells: SchedCellEntry[]
}

const grid = computed<SchedGridRow[]>(() => members.value.map((m) => {
  let workDays = 0
  const cells: SchedCellEntry[] = monthDays.value.map((d) => {
    const key = `${m.employeeId}|${d}`
    const row = schedMap.value.get(key) ?? null
    const leave = leaveMap.value.get(key) ?? null
    if (row) workDays++
    if (leave) {
      return {
        date: d,
        row,
        leave,
        label: shiftShortLabel(leave.leaveTypeText),
        chipCls: 'bg-warn-soft text-warn',
        tip: `${m.employeeName} · ${d} · ${leave.leaveTypeText}（已批请假）`,
        shiftId: row?.shiftId ?? '',
      }
    }
    if (row) {
      const meta = shiftMetaMap.value.get(row.shiftId)
      return {
        date: d,
        row,
        leave: null,
        label: meta?.short ?? shiftShortLabel(row.shiftName),
        chipCls: meta?.chipCls ?? 'bg-accent-soft text-accent',
        tip: `${m.employeeName} · ${d} · ${row.shiftName}${meta?.span ? `（${meta.span}）` : ''}`,
        shiftId: row.shiftId,
      }
    }
    return {
      date: d,
      row: null,
      leave: null,
      label: '—',
      chipCls: 'bg-transparent text-ink-3/60 hover:bg-panel-2 hover:text-ink-2',
      tip: `${m.employeeName} · ${d} · 未排班（点击设班）`,
      shiftId: '',
    }
  })
  return {
    employeeId: m.employeeId,
    employeeName: m.employeeName,
    workDays,
    cells,
  }
}))

const gridStyle = computed(() => ({
  gridTemplateColumns: `88px repeat(${monthDays.value.length}, minmax(0, 1fr)) 54px`,
}))

function dayBgClass(d: string): string {
  if (d === today) return 'bg-accent-soft/70'
  if (isWeekend(d)) return 'bg-panel-2/60'
  return ''
}

function scheduleQuery(): { from: string; to: string; groupId: string } {
  return {
    from: monthDays.value[0] ?? today,
    to: monthDays.value[monthDays.value.length - 1] ?? today,
    groupId: groupFilter.value,
  }
}

async function reloadAll(): Promise<void> {
  if (!props.baseId) return
  await readWithToast(async () => {
    await Promise.all([
      loadBaseAttGroups(props.baseId, { page: 1, size: 100 }),
      loadBaseAttShifts(props.baseId),
    ])
    if (!scheduledGroups.value.some((g) => g.id === groupFilter.value)) {
      groupFilter.value = scheduledGroups.value[0]?.id ?? ''
    }
    const q = scheduleQuery()
    await Promise.all([
      loadBaseAttSchedules(props.baseId, q),
      loadBaseAttPlans(props.baseId, groupFilter.value),
      groupFilter.value
        ? fetchBaseAttGroupDetail(props.baseId, groupFilter.value).then((d) => { members.value = d.members })
        : Promise.resolve().then(() => { members.value = [] }),
    ])
  }, '读取基地排班失败，请重试')
}

watch(() => props.baseId, () => {
  closePopover()
  void reloadAll()
}, { immediate: true })

watch([anchorMonth, groupFilter], () => {
  closePopover()
  if (!props.baseId) return
  const q = scheduleQuery()
  void readWithToast(async () => {
    await Promise.all([
      loadBaseAttSchedules(props.baseId, q),
      loadBaseAttPlans(props.baseId, groupFilter.value),
      groupFilter.value
        ? fetchBaseAttGroupDetail(props.baseId, groupFilter.value).then((d) => { members.value = d.members })
        : Promise.resolve().then(() => { members.value = [] }),
    ])
  }, '读取基地排班失败，请重试')
})

// ──── 连续刷班画笔模式（默认关闭） ────
const brushOn = shallowRef(false)
const brushShiftId = shallowRef('')
const cellBusy = shallowRef(false)

watch(legendShifts, (list) => {
  if (brushOn.value && brushShiftId.value && !list.some((s) => s.id === brushShiftId.value)) {
    brushShiftId.value = list[0]?.id ?? ''
  }
})

function toggleBrush(): void {
  if (!props.canWrite) return
  closePopover()
  brushOn.value = !brushOn.value
  if (brushOn.value && !brushShiftId.value && legendShifts.value.length) {
    brushShiftId.value = legendShifts.value[0]?.id ?? ''
  }
}

async function applyCellShift(employeeId: string, workDate: string, shiftId: string): Promise<boolean> {
  if (cellBusy.value || !props.canWrite) return false
  cellBusy.value = true
  const okMsg = shiftId ? '排班已保存' : '已清空排班'
  const ok = await submitWithToast(
    () => setBaseAttSchedule(props.baseId, employeeId, workDate, shiftId, scheduleQuery()),
    okMsg,
  )
  cellBusy.value = false
  return ok
}

// ──── 就地轻浮层设班/清班 ────
function onDocClick(e: MouseEvent): void {
  if (!popTarget.value) return
  const target = e.target as Node
  if (popEl.value?.contains(target)) return
  closePopover()
}

function onDocKey(e: KeyboardEvent): void {
  if (e.key === 'Escape' && popTarget.value) closePopover()
}

watch(popTarget, (val) => {
  if (val) {
    document.addEventListener('click', onDocClick)
    document.addEventListener('keydown', onDocKey)
  } else {
    document.removeEventListener('click', onDocClick)
    document.removeEventListener('keydown', onDocKey)
  }
})

onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick)
  document.removeEventListener('keydown', onDocKey)
})

function onCellClick(e: MouseEvent, row: SchedGridRow, cell: SchedCellEntry): void {
  if (!props.canWrite) return
  if (brushOn.value) {
    if (cell.shiftId === brushShiftId.value) return
    void applyCellShift(row.employeeId, cell.date, brushShiftId.value)
    return
  }
  const el = e.currentTarget as HTMLElement
  const rect = el.getBoundingClientRect()
  const popW = 264
  const popH = 210
  const left = Math.min(window.innerWidth - popW - 12, Math.max(12, rect.left))
  const top = rect.bottom + popH > window.innerHeight
    ? Math.max(12, rect.top - popH - 6)
    : rect.bottom + 6
  popTarget.value = {
    employeeId: row.employeeId,
    employeeName: row.employeeName,
    workDate: cell.date,
    shiftId: cell.shiftId,
    left,
    top,
  }
}

async function pickPopShift(shiftId: string): Promise<void> {
  const ctx = popTarget.value
  if (!ctx) return
  if (await applyCellShift(ctx.employeeId, ctx.workDate, shiftId)) {
    closePopover()
  }
}
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <section class="card flex min-h-0 flex-1 flex-col overflow-hidden">
      <!-- 顶部单行工具栏 -->
      <div class="flex flex-wrap items-center gap-2 border-b border-line bg-bg px-3.5 py-2.5">
        <MonthStepper v-model="anchorMonth" />

        <OaSelect
          v-model="groupFilter"
          class="iw-l"
          size="md"
          :placeholder="scheduledGroups.length ? '请选择排班制考勤组…' : '暂无排班制考勤组'"
          :options="groupOpts"
        />

        <button
          v-if="canWrite && scheduledGroups.length"
          type="button"
          class="btn"
          :class="brushOn ? 'border-accent/40 bg-accent-soft text-accent' : ''"
          @click="toggleBrush"
        >
          <Paintbrush class="h-3.5 w-3.5" />
          {{ brushOn ? '结束刷班' : '连续刷班' }}
        </button>

        <div class="ml-auto flex flex-wrap items-center gap-2">
          <button
            v-if="scheduledGroups.length"
            type="button"
            class="btn ghost"
            @click="plansDrawerOpen = true"
          >
            <CalendarRange class="h-3.5 w-3.5" />
            周期计划
            <span class="rounded-full bg-accent-soft px-1.5 py-0.5 text-[11px] font-semibold leading-none text-accent tabular-nums">
              {{ BASE_PLANS.length }}
            </span>
          </button>
        </div>
      </div>

      <!-- 连续刷班画笔调色盘 -->
      <div
        v-if="brushOn && canWrite"
        class="flex flex-wrap items-center gap-2 border-b border-accent/20 bg-accent-soft/60 px-3.5 py-2 text-[12px]"
      >
        <span class="font-semibold text-accent">画笔模式：选中班次后单击格子直接写入</span>
        <button
          v-for="s in legendShifts"
          :key="s.id"
          type="button"
          class="inline-flex h-7 items-center gap-1.5 rounded-[7px] border px-2.5 text-[12px] font-semibold transition-all"
          :class="brushShiftId === s.id ? 'border-accent bg-bg text-accent shadow-card ring-2 ring-accent/20' : 'border-line bg-bg/80 text-ink-2 hover:border-accent/40'"
          @click="brushShiftId = s.id"
        >
          <i
            class="h-2.5 w-2.5 rounded-[3px] border"
            :style="s.swatchStyle"
          />
          {{ s.name }}
        </button>
        <button
          type="button"
          class="inline-flex h-7 items-center gap-1.5 rounded-[7px] border px-2.5 text-[12px] font-semibold transition-all"
          :class="brushShiftId === '' ? 'border-accent bg-bg text-accent shadow-card ring-2 ring-accent/20' : 'border-line bg-bg/80 text-ink-2 hover:border-accent/40'"
          @click="brushShiftId = ''"
        >
          <i class="h-2.5 w-2.5 rounded-[3px] border border-line-2 bg-panel-2" />
          清空（未排班）
        </button>
      </div>

      <!-- 图例条 -->
      <div class="flex flex-wrap items-center justify-between gap-2 border-b border-line bg-page/60 px-3.5 py-1.5 text-[11.5px] text-ink-3">
        <div class="flex flex-wrap items-center gap-3">
          <span
            v-for="s in legendShifts"
            :key="s.id"
            class="inline-flex items-center gap-1.5"
          >
            <i
              class="h-2.5 w-2.5 rounded-[3px] border"
              :style="s.swatchStyle"
            />
            <span class="font-medium text-ink-2">{{ s.name }}</span>
            <span
              v-if="s.span"
              class="text-ink-3"
            >{{ s.span }}</span>
          </span>
          <span class="inline-flex items-center gap-1.5">
            <i class="h-2.5 w-2.5 rounded-[3px] border border-warn/60 bg-warn-soft" />
            <span>已批请假</span>
          </span>
          <span class="inline-flex items-center gap-1.5">
            <i class="h-2.5 w-2.5 rounded-[3px] border border-line-2 bg-panel-2" />
            <span>未排班</span>
          </span>
        </div>
        <span>{{ canWrite ? (brushOn ? '画笔已开启，单击即刷' : '点击任意格子就地设班') : '只读模式' }}</span>
      </div>

      <!-- 空态 -->
      <div
        v-if="!scheduledGroups.length || !members.length"
        class="p-6"
      >
        <p class="rounded-[10px] border border-dashed border-line px-4 py-12 text-center text-[13px] text-ink-3">
          {{ !scheduledGroups.length ? '当前基地暂无排班制考勤组' : '该排班组暂无成员' }}
        </p>
      </div>

      <!-- 31 天一屏 CSS Grid 矩阵（无横滚、单行等高色块） -->
      <div
        v-else
        class="min-h-0 flex-1 overflow-y-auto"
      >
        <div
          class="oa-sched-head sticky top-0 grid items-stretch border-b border-line bg-panel-2 text-[11px] font-semibold text-ink-3"
          :style="gridStyle"
        >
          <div class="flex items-center pl-3 text-ink-2">
            员工
          </div>
          <div
            v-for="d in monthDays"
            :key="d"
            class="flex flex-col items-center justify-center py-1.5 leading-tight"
            :class="d === today ? 'bg-accent-soft text-accent' : (isWeekend(d) ? 'bg-line/40 text-ink-2' : '')"
          >
            <span class="tabular-nums">{{ Number(d.slice(8)) }}</span>
            <span class="text-[10.5px] font-normal opacity-80">{{ weekdayCharOf(d) }}</span>
          </div>
          <div class="flex items-center justify-center border-l border-line text-ink-2">
            排班天
          </div>
        </div>

        <div
          v-for="row in grid"
          :key="row.employeeId"
          class="grid items-center border-b border-line last:border-b-0 hover:bg-accent-soft/25"
          :style="gridStyle"
        >
          <div
            v-oa-tip="row.employeeName"
            class="truncate pl-3 pr-1.5 text-[12.5px] font-semibold text-ink"
          >
            {{ row.employeeName }}
          </div>
          <div
            v-for="cell in row.cells"
            :key="cell.date"
            class="p-[2px]"
            :class="dayBgClass(cell.date)"
          >
            <button
              v-oa-tip="cell.tip"
              type="button"
              class="flex h-[28px] w-full items-center justify-center rounded-[6px] text-[10.5px] font-semibold leading-none transition-all"
              :class="[
                cell.chipCls,
                canWrite ? 'cursor-pointer hover:ring-1 hover:ring-accent/50' : 'cursor-default',
                popTarget?.employeeId === row.employeeId && popTarget?.workDate === cell.date ? 'ring-2 ring-accent' : '',
              ]"
              :aria-disabled="cellBusy || !canWrite"
              @click.stop="onCellClick($event, row, cell)"
            >
              <span class="truncate">{{ cell.label }}</span>
            </button>
          </div>
          <div class="flex h-full items-center justify-center border-l border-line bg-page/50 font-mono text-[11.5px] font-semibold text-ink-2 tabular-nums">
            {{ row.workDays }} 天
          </div>
        </div>
      </div>
    </section>

    <!-- 就地轻浮层设班（点外/Esc 关闭，避免大抽屉频繁开关） -->
    <Teleport to="body">
      <div
        v-if="popTarget"
        ref="popEl"
        class="oa-sched-pop fixed w-[264px] rounded-[11px] border border-line-2 bg-panel p-3 shadow-overlay"
        :style="{ left: `${popTarget.left}px`, top: `${popTarget.top}px` }"
      >
        <div class="mb-2.5 flex items-center justify-between">
          <div class="truncate text-[12.5px] font-bold text-ink">
            {{ popTarget.employeeName }} · <span class="font-mono font-semibold text-ink-2">{{ popTarget.workDate }}</span>
          </div>
          <button
            type="button"
            class="grid h-6 w-6 place-items-center rounded-[6px] text-ink-3 hover:bg-panel-2 hover:text-ink"
            aria-label="关闭"
            @click="closePopover"
          >
            <X class="h-3.5 w-3.5" />
          </button>
        </div>
        <div class="grid grid-cols-2 gap-1.5">
          <button
            v-for="s in legendShifts"
            :key="s.id"
            type="button"
            class="flex items-center justify-between gap-1 rounded-[8px] border px-2.5 py-1.5 text-left text-[12px] font-semibold transition-colors"
            :class="popTarget.shiftId === s.id
              ? 'border-accent bg-accent-soft text-accent'
              : 'border-line bg-bg text-ink hover:border-accent/50 hover:bg-accent-soft/40'"
            :disabled="cellBusy"
            @click="pickPopShift(s.id)"
          >
            <span class="truncate">{{ s.name }}</span>
            <span class="shrink-0 font-mono text-[10.5px] font-normal text-ink-3">{{ s.span ? s.span.slice(0, 5) : '' }}</span>
          </button>
          <button
            type="button"
            class="col-span-2 flex items-center justify-center gap-1 rounded-[8px] border px-2.5 py-1.5 text-[12px] font-semibold transition-colors"
            :class="popTarget.shiftId === ''
              ? 'border-accent bg-accent-soft text-accent'
              : 'border-line bg-panel-2/60 text-ink-2 hover:border-line-2 hover:text-ink'"
            :disabled="cellBusy"
            @click="pickPopShift('')"
          >
            清空（未排班）
          </button>
        </div>
      </div>
    </Teleport>

    <BaseAttendancePlanDrawer
      v-model:open="plansDrawerOpen"
      :base-id="baseId"
      :group-id="groupFilter"
      :group-name="activeGroupName"
      :group-opts="groupOpts"
      :can-write="canWrite"
      :schedule-query="scheduleQuery"
      :shift-meta-map="shiftMetaMap"
    />
  </div>
</template>

<style scoped>
.oa-sched-head {
  z-index: 1;
}
.oa-sched-pop {
  z-index: 50;
}
</style>
