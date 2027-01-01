<script setup lang="ts">
// 设班/选休弹窗 (V148 刀4; V149 词面: 休与班次同级可选) — 照 coding-write-modal 钦定壳
// (Drawer + data 只抛异常 + submitWithToast 收口)。员工与日期由排班表格子带入不可改;
// 下拉首项「休」= 该日不排班 (存储口径仍是删排班行, 「无行=休」建表钉死, 显式休行备案不做)。
// 组闸拒因 ATT-1077 (考勤组 X 非排班班制) / 未挂组 ATT-1033 一律后端原句上屏。
// 刀 E (2026-11-12): adjustGate = 人×日矩阵换班入口 (走 day-shift/set, 带封账/已确认月闸
// ATT-1082), 缺省 false = 排班配置页原通道 (schedule/set) 行为不变。
import { computed, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { loadShiftOptions, SHIFT_OPTIONS } from '@/data/attendanceconfig'
import { setAttendanceSchedule } from '@/data/attendanceSchedule'
import { setAttendanceDayShift } from '@/data/attendanceMatrix'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  employeeId: string
  employeeName: string
  workDate: string
  /** 该格现班次 id (空串 = 未排) */
  shiftId?: string
  /** 矩阵换班通道 (day-shift/set, 封账闸同款); 缺省 = 排班配置页原通道 */
  adjustGate?: boolean
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)
const picked = ref('')
const { isDirty } = useFormDirty(() => picked.value, open)

watch([open, () => props.shiftId] as const, ([isOpen]) => {
  if (isOpen) picked.value = props.shiftId ?? ''
}, { immediate: true })

// 班次候选换水 (数据源单源刀): 弹窗打开即拉, 静默兜底 (D4②)
void loadShiftOptions().catch(() => undefined)
const pickedShift = computed(() => SHIFT_OPTIONS.find((s) => s.id === picked.value))

// 班次下拉换装 OaSelect (2026-11-05 全仓统一刀): 头部 v:'' 空值槽 = 原「休（该日不排班）」, 词面照旧
const shiftSelectOpts = computed(() => [
  { v: '', t: '清空（未排班）' },
  ...SHIFT_OPTIONS.map((s) => ({ v: s.id, t: `${s.name}${s.span ? `（${s.span}）` : ''}` })),
])

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = picked.value ? '排班已保存' : '已清空排班'
  const act = props.adjustGate
    ? () => setAttendanceDayShift(props.employeeId, props.workDate, picked.value)
    : () => setAttendanceSchedule({
        employeeId: props.employeeId,
        startDate: props.workDate,
        shiftId: picked.value || undefined,
      })
  if (await submitWithToast(act, okMsg)) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="`设班 — ${employeeName} ${workDate}`"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField label="班次 / 清空">
          <OaSelect
            v-model="picked"
            class="w-full"
            size="md"
            :options="shiftSelectOpts"
          />
        </OaFormField>
        <p
          v-if="pickedShift"
          class="text-[11.5px] text-ink-3"
        >
          可打卡时段 {{ pickedShift.cardStart || '—' }} ~ {{ pickedShift.cardEnd || '—' }}；工时 {{ pickedShift.workHours }} 小时。
        </p>
      </div>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
