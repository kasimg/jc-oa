<script setup lang="ts">
// 月报人事改判 / 整组解封 弹窗 — 照 coding-write-modal 钦定壳 (工资考勤全链刀② G8 留痕动作; V292 整组封账改):
//   mode=adjust: 未封账月改一列计数 (可改列单源 ADJUST_FIELD_OPTIONS) + 理由必填 → POST /monthly/adjust;
//   mode=unseal: 考勤组×月整组解封, 理由必填 → POST /monthly/unseal (组维度; 不清确认状态, 已结算折钱不回滚)。
// 写反馈唯一出口 submitWithToast; 拒因 (新 ATT 前置码 / ATT-1085 列不可改 / ATT-1086 理由缺 / ATT-1087 值非法) 原句上屏。
import { computed, reactive, shallowRef, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { type AttendanceMonthlyQuery, type AttendanceMonthlyRow } from '@/data/attendance'
import { ADJUST_FIELD_DEFAULT, adjustAttendanceMonthly, unsealAttendanceGroupMonth } from '@/data/attendanceMonthly'
import { attendanceMonthlyFieldOpts as fieldSelectOpts } from '@/data/filters/attendance'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 目标月报行 (改判必填; 解封组维度不用) */
  row?: AttendanceMonthlyRow | null
  /** 动作: 改判 / 整组解封 */
  mode: 'adjust' | 'unseal'
  /** 写后重拉用的当前筛选 */
  query: AttendanceMonthlyQuery
  /** 解封目标: 考勤组×月 (mode=unseal) */
  groupId?: string
  groupName?: string
  year?: string
  month?: string
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = shallowRef(false)
const form = reactive({ field: ADJUST_FIELD_DEFAULT, value: 0, remark: '' })
const { isDirty } = useFormDirty(form, open)

const isAdjust = computed(() => props.mode === 'adjust')
const title = computed(() => (isAdjust.value ? '人事改判' : '解封本月考勤'))
const who = computed(() => {
  if (!isAdjust.value) {
    return `${props.groupName || props.groupId || '考勤组'} · ${props.year || ''}-${String(props.month || '').padStart(2, '0')}`
  }
  return props.row ? `${props.row.employeeName || props.row.employeeId} · ${props.row.statYear}-${String(props.row.statMonth).padStart(2, '0')}` : ''
})

// 改判列下拉换装 OaSelect (2026-11-05 全仓统一刀): code 本就是 string 键, v-model 原表达式直用 (选项在 data/filters)

/** 当前列现值 (改判前对照) */
const currentValue = computed(() => {
  const r = props.row
  if (!r) return 0
  const v = (r as unknown as Record<string, unknown>)[form.field]
  return typeof v === 'number' ? v : Number(v ?? 0)
})

watch(() => [open.value, props.row?.id, props.mode] as const, ([isOpen]) => {
  if (!isOpen) return
  Object.assign(form, { field: ADJUST_FIELD_DEFAULT, value: currentValue.value, remark: '' })
}, { immediate: true })

watch(() => form.field, () => {
  form.value = currentValue.value
})

async function save(): Promise<void> {
  if (busy.value) return
  if (isAdjust.value && !props.row) return
  if (!isAdjust.value && (!props.groupId || !props.year || !props.month || !form.remark.trim())) return
  busy.value = true
  const act = isAdjust.value
    ? () => adjustAttendanceMonthly({
      employeeId: props.row?.employeeId ?? '',
      year: String(props.row?.statYear ?? ''),
      month: String(props.row?.statMonth ?? ''),
      field: form.field, value: Number(form.value), remark: form.remark,
    }, props.query)
    : () => unsealAttendanceGroupMonth({
      groupId: props.groupId ?? '', year: props.year ?? '', month: props.month ?? '', remark: form.remark,
    }, props.query)
  if (await submitWithToast(act, isAdjust.value ? '月报已改判' : '本月考勤已解封')) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}

/** 解封理由必填 (字段级闸; 解封动作影响全组, 不许空理由提交) */
const unsealBlocked = computed(() => !isAdjust.value && !form.remark.trim())
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="title"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      {{ who }} —— {{ isAdjust ? '改一列计数并留痕（旧值/新值/理由），已封账的月报不可直接改' : '整组解封后可重算与补录；解封不清各人确认状态，已结算的调休折钱不回滚' }}
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <div
          v-if="isAdjust"
          class="grid grid-cols-2 gap-3"
        >
          <OaFormField
            label="改判列"
            required
          >
            <OaSelect
              v-model="form.field"
              class="w-full"
              size="md"
              :options="fieldSelectOpts"
            />
          </OaFormField>
          <OaFormField
            label="新值"
            required
          >
            <input
              v-model.number="form.value"
              class="inp h-9 w-full text-[13px]"
              type="number"
              min="0"
              :step="form.field === 'attendDays' ? '0.001' : '1'"
              :placeholder="`现值 ${currentValue}`"
            >
          </OaFormField>
        </div>
        <OaFormField
          label="理由"
          required
        >
          <OaTextarea
            v-model="form.remark"
            maxlength="200"
            :placeholder="isAdjust ? '如：9 月 12 日迟到系系统时钟误差，经核实免计' : '如：补录 9 月 12 日漏卡后重算'"
          />
        </OaFormField>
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
          :disabled="busy || unsealBlocked"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : (isAdjust ? '确认改判' : '确认解封') }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
