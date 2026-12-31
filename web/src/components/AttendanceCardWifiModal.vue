<script setup lang="ts">
// 打卡 WiFi 新增/编辑弹窗 — 照 coding-write-modal 钦定壳 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 字段面照 AttendanceCardWifiSaveRequest 必填链: ssid/mac; 同 MAC 重复 ATT-1055 原句上屏。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  CARD_POINT_OPTIONS, fetchCardPointOptions,
  saveAttendanceCardWifi, type AttendanceCardWifiForm, type AttendanceCardWifiRow,
} from '@/data/attendanceconfig'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 编辑目标行 (null = 新增); 打开时回填表单 */
  editRow?: AttendanceCardWifiRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)
const EMPTY: AttendanceCardWifiForm = { id: '', ssid: '', mac: '', cardPointId: '' }
const form = reactive<AttendanceCardWifiForm>({ ...EMPTY })
const { isDirty } = useFormDirty(form, open)

watch(() => [open.value, props.editRow?.id] as const, ([isOpen, editId]) => {
  if (!isOpen) return
  void fetchCardPointOptions() // 所属打卡点下拉候选 (打开即拉, D4②)
  const row = props.editRow
  if (editId && row) {
    Object.assign(form, { id: row.id, ssid: row.ssid, mac: row.mac, cardPointId: row.cardPointId })
  } else {
    Object.assign(form, { ...EMPTY })
  }
}, { immediate: true })

/** 所属打卡点候选 (V297 WiFi 挂点: 空值槽「未挂点」= 仅门户台账, 不参与 App WiFi 判定) */
const pointOpts = computed(() => [
  { v: '', t: '未挂点' },
  ...CARD_POINT_OPTIONS.map((p) => ({ v: p.id, t: p.name })),
])

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '打卡 WiFi 已保存' : '打卡 WiFi 已新增'
  if (await submitWithToast(() => saveAttendanceCardWifi({ ...form }), okMsg)) {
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
    :title="form.id ? '编辑打卡 WiFi' : '新建打卡 WiFi'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3">
        <OaFormField
          label="WiFi 名称（SSID）"
          required
        >
          <input
            v-model="form.ssid"
            class="inp h-9 w-full text-[13px]"
            maxlength="64"
            placeholder="如 JC-Office-5G"
          >
        </OaFormField>
        <OaFormField
          label="MAC 地址"
          required
        >
          <input
            v-model="form.mac"
            class="inp h-9 w-full text-[13px]"
            maxlength="32"
            placeholder="如 AC-84-C6-7C-1D-2E"
          >
        </OaFormField>
        <OaFormField
          label="所属打卡点"
          hint="挂点后 App 所连 WiFi 命中即算该点在场；未挂点仅门户台账。"
        >
          <OaSelect
            v-model="form.cardPointId"
            class="w-full"
            size="md"
            :options="pointOpts"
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
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
