<script setup lang="ts">
// 基地经营任务核对工作台 · 右侧「单日核对处置栏」
// - 内嵌于工作台右侧（不叠第二层 Drawer），保存后保持打开便于连续处理差异
// - 一处完成：修改日报产量 + 修改留痕、单日调班、一步改考勤（选状态 + 填理由直调）
// - 顶部提供「上一处 / 下一处差异」快捷跳转
import { computed, reactive, ref, shallowRef, watch } from 'vue'
import { AlertTriangle, Check, ChevronLeft, ChevronRight, History, X } from 'lucide-vue-next'
import OaSelect from '@/components/OaSelect.vue'
import { ADJUST_VALUE_OPTIONS, ADJUST_VALUES } from '@/data/attendanceVocab'
import { ATTENDANCE_GROUP_TYPES, loadShiftOptions, SHIFT_OPTIONS } from '@/data/attendanceconfig'
import { setAttendanceDayAdjust, setAttendanceDayShift } from '@/data/attendanceMatrix'
import {
  fetchOperatingTaskDailyLogs,
  saveOperatingTaskDaily,
  type OpDailyLogRow,
  type OpReconDayCell,
  type OpReconMember,
  type OperatingTaskRecon,
} from '@/data/baseOperatingTasks'
import { submitWithToast, toast } from '@/stores/toast'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  taskId: string
  recon: OperatingTaskRecon
  member: OpReconMember
  cell: OpReconDayCell
  diffIndex: number
  diffCount: number
}>()

const emit = defineEmits<{
  close: []
  saved: []
  navDiff: [dir: -1 | 1]
}>()

const qtyInput = shallowRef('')
const dailyBusy = shallowRef(false)
const logsLoading = shallowRef(false)
const dailyLogs = ref<OpDailyLogRow[]>([])
const logsSeq = reqSeq()

const shiftId = shallowRef('')
const shiftBusy = shallowRef(false)

const adjForm = reactive({
  code: ADJUST_VALUES.exemptNormal as number,
  reason: '',
})
const adjBusy = shallowRef(false)

const canEditDaily = computed(() => props.recon.canProxyEdit && !props.cell.dailyLocked)
const canEditShift = computed(() =>
  props.recon.canEditSchedule && props.member.attendanceType === ATTENDANCE_GROUP_TYPES.scheduled && !props.member.attendanceLocked)
const canEditAdj = computed(() =>
  props.recon.canEditAdjust && !props.member.attendanceLocked)

const shiftOpts = computed(() => [
  { v: '', t: '清空班次（休息）' },
  ...SHIFT_OPTIONS.map((s) => ({ v: s.id, t: `${s.name}${s.span ? `（${s.span}）` : ''}` })),
])

async function loadLogs(): Promise<void> {
  const my = logsSeq.next()
  logsLoading.value = true
  try {
    const rows = await fetchOperatingTaskDailyLogs(props.taskId, props.member.empId, props.cell.date)
    if (logsSeq.isLatest(my)) dailyLogs.value = rows
  } catch {
    if (logsSeq.isLatest(my)) dailyLogs.value = []
  } finally {
    if (logsSeq.isLatest(my)) logsLoading.value = false
  }
}

watch(
  () => `${props.taskId}|${props.member.empId}|${props.cell.date}`,
  () => {
    qtyInput.value = props.cell.qty ?? ''
    shiftId.value = props.cell.shiftId || ''
    adjForm.code = props.cell.adjustValue ?? ADJUST_VALUES.exemptNormal
    adjForm.reason = ''
    void loadShiftOptions().catch(() => undefined)
    void loadLogs()
  },
  { immediate: true },
)

watch(() => props.cell.qty, (val) => {
  if (!dailyBusy.value) qtyInput.value = val ?? ''
})

watch(() => props.cell.shiftId, (val) => {
  if (!shiftBusy.value) shiftId.value = val || ''
})

async function saveDaily(): Promise<void> {
  if (dailyBusy.value || !canEditDaily.value) return
  const qty = Number(qtyInput.value)
  if (!Number.isFinite(qty) || qty < 0) {
    toast('请输入有效的非负完成量', 'warn')
    return
  }
  dailyBusy.value = true
  const ok = await submitWithToast(
    () => saveOperatingTaskDaily({
      taskId: props.taskId,
      empId: props.member.empId,
      reportDate: props.cell.date,
      qty,
    }),
    '已保存日报',
  )
  dailyBusy.value = false
  if (ok) {
    await loadLogs()
    emit('saved')
  }
}

async function saveShift(): Promise<void> {
  if (shiftBusy.value || !canEditShift.value) return
  shiftBusy.value = true
  const ok = await submitWithToast(
    () => setAttendanceDayShift(props.member.empId, props.cell.date, shiftId.value),
    shiftId.value ? '排班已保存' : '已设为休',
  )
  shiftBusy.value = false
  if (ok) emit('saved')
}

async function saveAdjust(): Promise<void> {
  if (adjBusy.value || !canEditAdj.value) return
  if (!adjForm.reason.trim()) {
    toast('请填写调整理由', 'warn')
    return
  }
  adjBusy.value = true
  const ok = await submitWithToast(
    () => setAttendanceDayAdjust(props.member.empId, props.cell.date, adjForm.code, adjForm.reason.trim()),
    '已调整考勤状态',
  )
  adjBusy.value = false
  if (ok) {
    adjForm.reason = ''
    emit('saved')
  }
}
</script>

<template>
  <aside class="flex w-[340px] shrink-0 flex-col border-l border-line bg-bg">
    <!-- 顶部标题 + 差异快速跳转 -->
    <div class="flex items-center justify-between gap-2 border-b border-line bg-page/70 px-3.5 py-2.5">
      <div class="min-w-0">
        <div class="truncate text-[13px] font-bold text-ink">
          {{ member.empName }} · <span class="font-mono font-semibold text-ink-2">{{ cell.date }}</span>
        </div>
        <div class="mt-0.5 truncate text-[11px] text-ink-3">
          {{ member.attendanceGroupName || '未分配考勤组' }}
          <span
            v-if="member.attendanceLocked"
            class="text-up"
          >· 已封账</span>
        </div>
      </div>
      <button
        type="button"
        class="grid h-7 w-7 shrink-0 place-items-center rounded-[7px] text-ink-3 transition-colors hover:bg-panel-2 hover:text-ink"
        aria-label="关闭处置栏"
        @click="emit('close')"
      >
        <X class="h-4 w-4" />
      </button>
    </div>

    <!-- 上一处 / 下一处差异 -->
    <div
      v-if="diffCount > 0"
      class="flex items-center justify-between gap-2 border-b border-line bg-warn-soft/50 px-3.5 py-1.5 text-[11.5px]"
    >
      <span class="font-medium text-warn tabular-nums">
        {{ diffIndex >= 0 ? `当前差异 ${diffIndex + 1} / ${diffCount}` : `当月共 ${diffCount} 处差异` }}
      </span>
      <div class="flex items-center gap-1">
        <button
          type="button"
          class="inline-flex h-6 items-center gap-0.5 rounded-[6px] border border-warn/30 bg-bg px-1.5 text-[11px] font-semibold text-warn transition-colors hover:bg-warn-soft"
          @click="emit('navDiff', -1)"
        >
          <ChevronLeft class="h-3 w-3" />上一处
        </button>
        <button
          type="button"
          class="inline-flex h-6 items-center gap-0.5 rounded-[6px] border border-warn/30 bg-bg px-1.5 text-[11px] font-semibold text-warn transition-colors hover:bg-warn-soft"
          @click="emit('navDiff', 1)"
        >
          下一处<ChevronRight class="h-3 w-3" />
        </button>
      </div>
    </div>

    <!-- 主体内容 -->
    <div class="min-h-0 flex-1 space-y-4 overflow-y-auto p-3.5">
      <div
        v-if="cell.highlight"
        class="flex items-start gap-2 rounded-[9px] border border-warn/30 bg-warn-soft px-3 py-2 text-[12px] leading-snug text-warn"
      >
        <AlertTriangle class="mt-0.5 h-3.5 w-3.5 shrink-0" />
        <div>
          <div class="font-semibold">
            {{ cell.discrepancyText }}
          </div>
          <div class="mt-0.5 opacity-90">
            考勤：{{ cell.adjustValueText || cell.attStatusText }}{{ cell.shiftName ? ` · ${cell.shiftName}` : '' }}
          </div>
        </div>
      </div>

      <!-- 1. 当日完成量 -->
      <div class="space-y-2 border-b border-line pb-4">
        <div class="flex items-center justify-between">
          <span class="text-[12.5px] font-semibold text-ink">当日完成量</span>
          <span
            v-if="cell.dailyLocked"
            class="badge mute"
          >已量结锁定</span>
        </div>
        <div class="flex items-center gap-2">
          <input
            v-model="qtyInput"
            type="number"
            min="0"
            step="0.01"
            class="inp h-9 flex-1 font-mono text-[13px] tabular-nums"
            placeholder="输入当日产量"
            :disabled="!canEditDaily || dailyBusy"
          >
          <button
            v-if="canEditDaily"
            type="button"
            class="btn primary"
            :disabled="dailyBusy"
            @click="saveDaily"
          >
            <Check class="h-3.5 w-3.5" />{{ dailyBusy ? '保存中…' : '保存' }}
          </button>
        </div>
      </div>

      <!-- 2. 单日调班 -->
      <div
        v-if="canEditShift"
        class="space-y-2 border-b border-line pb-4"
      >
        <div class="flex items-center justify-between">
          <span class="text-[12.5px] font-semibold text-ink">单日调班</span>
          <span class="text-[11px] text-ink-3">现：{{ cell.shiftName || '休' }}</span>
        </div>
        <div class="flex items-center gap-2">
          <OaSelect
            v-model="shiftId"
            class="flex-1"
            size="md"
            :options="shiftOpts"
          />
          <button
            type="button"
            class="btn"
            :disabled="shiftBusy"
            @click="saveShift"
          >
            {{ shiftBusy ? '保存中…' : '调班' }}
          </button>
        </div>
      </div>

      <!-- 3. 一步改考勤（选状态 + 填理由直调） -->
      <div
        v-if="canEditAdj"
        class="space-y-2 border-b border-line pb-4"
      >
        <div class="flex items-center justify-between">
          <span class="text-[12.5px] font-semibold text-ink">一步改考勤</span>
          <span class="text-[11px] text-ink-3">现：{{ cell.adjustValueText || cell.attStatusText || '—' }}</span>
        </div>
        <div class="grid grid-cols-2 gap-1.5">
          <button
            v-for="opt in ADJUST_VALUE_OPTIONS"
            :key="opt.code"
            type="button"
            class="flex h-8 items-center justify-center rounded-[7px] border text-[12px] font-semibold transition-colors"
            :class="adjForm.code === opt.code
              ? 'border-accent bg-accent-soft text-accent'
              : 'border-line-2 bg-bg text-ink-2 hover:border-accent/40 hover:text-ink'"
            @click="adjForm.code = opt.code"
          >
            {{ opt.label }}
          </button>
        </div>
        <input
          v-model="adjForm.reason"
          class="inp h-8 w-full text-[12.5px]"
          placeholder="填写调整理由（必填，写入留痕）"
        >
        <div class="flex justify-end">
          <button
            type="button"
            class="btn"
            :disabled="adjBusy"
            @click="saveAdjust"
          >
            {{ adjBusy ? '提交中…' : '确认改考勤' }}
          </button>
        </div>
      </div>

      <!-- 4. 日报修改留痕 -->
      <div class="space-y-2">
        <div class="flex items-center gap-1.5 text-[12.5px] font-semibold text-ink">
          <History class="h-3.5 w-3.5 text-ink-3" />日报修改留痕
        </div>
        <div
          v-if="logsLoading"
          class="text-[12px] text-ink-3"
        >
          加载中…
        </div>
        <div
          v-else-if="!dailyLogs.length"
          class="rounded-[8px] border border-dashed border-line px-3 py-4 text-center text-[12px] text-ink-3"
        >
          暂无修改记录
        </div>
        <div
          v-else
          class="tl"
        >
          <div
            v-for="(lg, idx) in dailyLogs"
            :key="lg.id"
            class="tl-item"
            :class="idx === 0 ? 'cur' : 'ok'"
          >
            <div class="tl-t font-mono text-[12.5px] tabular-nums">
              {{ lg.oldQty == null ? '首次填报' : `${lg.oldQty} →` }} {{ lg.newQty }}
            </div>
            <div class="tl-m">
              {{ lg.createdAt }} · {{ lg.operatorName }}（{{ lg.selfFlag ? '自填' : '代改' }}）
            </div>
          </div>
        </div>
      </div>
    </div>
  </aside>
</template>
