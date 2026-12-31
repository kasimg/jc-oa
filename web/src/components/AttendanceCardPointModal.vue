<script setup lang="ts">
// 打卡地点新增/编辑弹窗 — 照 coding-write-modal 钦定壳 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 字段面照 AttendanceCardPointSaveRequest 必填链: name/address_name/card_range/longitude/latitude;
// 地点重名 ATT-1053 以后端原句为准, 前端只做必填与范围薄预检 (data 层)。
import { reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  saveAttendanceCardPoint, type AttendanceCardPointForm, type AttendanceCardPointRow,
} from '@/data/attendanceconfig'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 编辑目标行 (null = 新增); 打开时回填表单 */
  editRow?: AttendanceCardPointRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)
const EMPTY: AttendanceCardPointForm = { id: '', name: '', addressName: '', cardRangeM: 300, longitude: '', latitude: '', workPlaceId: '' }
const form = reactive<AttendanceCardPointForm>({ ...EMPTY })
const { isDirty } = useFormDirty(form, open)

watch(() => [open.value, props.editRow?.id] as const, ([isOpen, editId]) => {
  if (!isOpen) return
  const row = props.editRow
  if (editId && row) {
    Object.assign(form, {
      id: row.id,
      name: row.name,
      addressName: row.addressName,
      cardRangeM: row.cardRangeM,
      longitude: row.longitude,
      latitude: row.latitude,
      workPlaceId: row.workPlaceId,
    })
  } else {
    Object.assign(form, { ...EMPTY })
  }
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '打卡地点已保存' : '打卡地点已新增'
  if (await submitWithToast(() => saveAttendanceCardPoint({ ...form }), okMsg)) {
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
    :title="form.id ? '编辑打卡地点' : '新建打卡地点'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3">
        <OaFormField
          label="地点名称"
          required
        >
          <input
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="100"
            placeholder="如 嘉创大厦 A 座前台"
          >
        </OaFormField>
        <OaFormField
          label="详细地址"
          required
        >
          <input
            v-model="form.addressName"
            class="inp h-9 w-full text-[13px]"
            maxlength="200"
            placeholder="如 北京市朝阳区望京街 10 号院 3 层"
          >
        </OaFormField>
        <OaFormField
          label="有效范围（米）"
          required
        >
          <input
            v-model.number="form.cardRangeM"
            class="inp h-9 w-full text-[13px]"
            type="number"
            min="1"
          >
        </OaFormField>
        <div class="grid grid-cols-2 gap-3">
          <OaFormField
            label="经度"
            required
          >
            <input
              v-model="form.longitude"
              class="inp h-9 w-full text-[13px]"
              maxlength="12"
              placeholder="如 116.397428"
            >
          </OaFormField>
          <OaFormField
            label="纬度"
            required
          >
            <input
              v-model="form.latitude"
              class="inp h-9 w-full text-[13px]"
              maxlength="12"
              placeholder="如 39.909230"
            >
          </OaFormField>
        </div>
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
