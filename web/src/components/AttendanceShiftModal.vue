<script setup lang="ts">
// 班次新增/编辑弹窗 — 照 coding-write-modal 钦定壳 (Drawer + data 只抛异常 + submitWithToast 收口)
// 字段面照 AttendanceShiftSaveRequest (V220 企微式「上班区间+午休」): 名称/类型 + 上下班时间 +
// 午休起止 (工作班必配, 上午=上班起→午休起/下午=午休止→下班止 纯派生) + 可打卡时段
// (缺省 04:00~03:59, card_end ≤ card_start = 次日语义) + 迟到宽限 + 班次色 + 设为默认。
// 选「休息班」时整块时刻段收起 (排班日不出勤语义, 不传任何时刻); 时刻 HH:mm 闸 (ATT-1003)/
// 名称唯一 (ATT-1045)/午休越界 (ATT-1005) 以后端闸为准, 前端只做必填与宽限值域薄预检 (data 层)。
// 上下午时长实时预览走 biz/shift-minutes (与后端 OaShiftMinutesUtils 同口径)。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTimeField from '@/components/OaTimeField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { shiftSplitMinutes } from '@/biz/shift-minutes'
import {
  SHIFT_TYPES, SHIFT_TYPE_OPTIONS, saveAttendanceShift,
  type AttendanceShiftForm, type AttendanceShiftRow,
} from '@/data/attendanceconfig'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 编辑目标行 (null = 新增); 打开时回填表单 */
  editRow?: AttendanceShiftRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)

const EMPTY: AttendanceShiftForm = {
  id: '', name: '', shiftType: SHIFT_TYPES.work,
  workStart: '09:00', workEnd: '18:00', restStart: '12:00', restEnd: '13:30',
  cardStart: '04:00', cardEnd: '03:59', graceMinutes: 0, color: '', isDefault: false,
}
const form = reactive<AttendanceShiftForm>({ ...EMPTY })
const { isDirty } = useFormDirty(form, open)

/** 班次类型单选 (OaChoiceField 值域 string; 表单仍存数字码, 提交值不变) */
const shiftTypeOpts = SHIFT_TYPE_OPTIONS.map((t) => ({ v: String(t.code), t: t.label }))
const shiftTypeModel = computed<string>({
  get: () => String(form.shiftType),
  set: (v) => { form.shiftType = Number(v) },
})

watch(() => [open.value, props.editRow?.id] as const, ([isOpen, editId]) => {
  if (!isOpen) return
  const row = props.editRow
  if (editId && row) {
    Object.assign(form, {
      id: row.id,
      name: row.name,
      shiftType: row.shiftType,
      workStart: row.workStart, workEnd: row.workEnd,
      restStart: row.restStart, restEnd: row.restEnd,
      cardStart: row.cardStart || EMPTY.cardStart,
      cardEnd: row.cardEnd || EMPTY.cardEnd,
      graceMinutes: row.graceMinutes,
      color: row.color,
      isDefault: row.isDefault,
    })
  } else {
    Object.assign(form, { ...EMPTY })
  }
}, { immediate: true })

// 上下午时长实时预览 (时刻齐且合法才出; 与后端折算同口径, 一位小数)
const splitText = computed(() => {
  if (form.shiftType !== SHIFT_TYPES.work) return ''
  const split = shiftSplitMinutes(form.workStart, form.workEnd, form.restStart, form.restEnd)
  if (!split) return ''
  const h = (m: number): string => String(Number((m / 60).toFixed(1)))
  return `上午 ${h(split.am)} 小时 · 午休 ${h(split.rest)} 小时 · 下午 ${h(split.pm)} 小时，全天 ${h(split.am + split.pm)} 小时`
})

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '班次已保存' : '班次已新建'
  if (await submitWithToast(() => saveAttendanceShift({ ...form }), okMsg)) {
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
    :title="form.id ? '编辑班次' : '新建班次'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="space-y-3">
      <OaModalCard title="基础信息">
        <div class="space-y-3.5">
          <OaFormField
            label="班次名称"
            required
          >
            <input
              v-model="form.name"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
              placeholder="如 行政班（做五休二）"
            >
          </OaFormField>
          <OaFormField
            label="班次类型"
            required
          >
            <OaChoiceField
              v-model="shiftTypeModel"
              type="radio"
              layout="row"
              name="shift-type"
              :options="shiftTypeOpts"
            />
          </OaFormField>
          <div class="grid grid-cols-2 gap-3">
            <OaFormField label="班次色">
              <input
                v-model="form.color"
                class="inp h-9 w-full text-[13px]"
                maxlength="20"
                placeholder="如 teal（排班视图标色用）"
              >
            </OaFormField>
            <label class="mt-6 flex cursor-pointer items-center gap-2 text-[13px] text-ink">
              <input
                v-model="form.isDefault"
                type="checkbox"
                class="h-4 w-4 accent-accent"
              >
              设为默认班次
            </label>
          </div>
        </div>
      </OaModalCard>

      <OaModalCard title="时段与宽限">
        <div class="space-y-3.5">
          <!-- 时刻段: 休息班整块收起 -->
          <template v-if="form.shiftType === SHIFT_TYPES.work">
            <div class="grid grid-cols-2 gap-3">
              <OaFormField
                label="上班时间"
                required
              >
                <OaTimeField
                  v-model="form.workStart"
                  class="h-9 w-full text-[13px]"
                />
              </OaFormField>
              <OaFormField
                label="下班时间"
                required
              >
                <OaTimeField
                  v-model="form.workEnd"
                  class="h-9 w-full text-[13px]"
                />
              </OaFormField>
            </div>
            <div class="grid grid-cols-2 gap-3">
              <OaFormField
                label="午休开始"
                required
              >
                <OaTimeField
                  v-model="form.restStart"
                  class="h-9 w-full text-[13px]"
                />
              </OaFormField>
              <OaFormField
                label="午休结束"
                required
              >
                <OaTimeField
                  v-model="form.restEnd"
                  class="h-9 w-full text-[13px]"
                />
              </OaFormField>
            </div>
            <p
              v-if="splitText"
              class="rounded-lg bg-panel-2 px-3 py-2 text-[12px] text-ink-2"
            >
              {{ splitText }}
            </p>
          </template>

          <div class="grid grid-cols-2 gap-3">
            <OaFormField label="可打卡开始">
              <OaTimeField
                v-model="form.cardStart"
                class="h-9 w-full text-[13px]"
              />
            </OaFormField>
            <OaFormField label="可打卡结束">
              <OaTimeField
                v-model="form.cardEnd"
                class="h-9 w-full text-[13px]"
              />
            </OaFormField>
          </div>
          <OaFormField label="迟到宽限（分钟）">
            <input
              v-model.number="form.graceMinutes"
              class="inp h-9 w-full text-[13px]"
              type="number"
              min="0"
              max="120"
            >
          </OaFormField>
        </div>
      </OaModalCard>
    </div>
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
