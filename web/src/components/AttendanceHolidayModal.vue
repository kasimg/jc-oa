<script setup lang="ts">
// 全局节假日新增/编辑弹窗 — 照 coding-write-modal 钦定壳 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 字段面照 AttendanceHolidaySaveRequest: 日期(行内唯一 ATT-1056)/类型 1休 2班/名称选填。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  HOLIDAY_TYPES, HOLIDAY_TYPE_OPTIONS, saveAttendanceHoliday,
  type AttendanceHolidayForm, type AttendanceHolidayRow,
} from '@/data/attendanceconfig'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 编辑目标行 (null = 新增); 打开时回填表单 */
  editRow?: AttendanceHolidayRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)
const EMPTY: AttendanceHolidayForm = { id: '', holidayDate: '', dayType: HOLIDAY_TYPES.off, name: '' }
const form = reactive<AttendanceHolidayForm>({ ...EMPTY })
const { isDirty } = useFormDirty(form, open)

/** 类型单选 (OaChoiceField 值域 string; 表单仍存数字码, 提交值不变) */
const dayTypeOpts = HOLIDAY_TYPE_OPTIONS.map((t) => ({ v: String(t.code), t: t.label }))
const dayTypeModel = computed<string>({
  get: () => String(form.dayType),
  set: (v) => { form.dayType = Number(v) },
})

watch(() => [open.value, props.editRow?.id] as const, ([isOpen, editId]) => {
  if (!isOpen) return
  const row = props.editRow
  if (editId && row) {
    Object.assign(form, { id: row.id, holidayDate: row.holidayDate, dayType: row.dayType, name: row.name })
  } else {
    Object.assign(form, { ...EMPTY })
  }
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '节假日已保存' : '节假日已新增'
  if (await submitWithToast(() => saveAttendanceHoliday({ ...form }), okMsg)) {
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
    :title="form.id ? '编辑节假日' : '新建节假日'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3">
        <OaFormField
          label="日期"
          required
        >
          <OaDateField
            v-model="form.holidayDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField
          label="类型"
          required
        >
          <OaChoiceField
            v-model="dayTypeModel"
            type="radio"
            layout="row"
            name="holiday-type"
            :options="dayTypeOpts"
          />
        </OaFormField>
        <OaFormField label="名称">
          <input
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="50"
            placeholder="如 国庆节（选填）"
          >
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
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
