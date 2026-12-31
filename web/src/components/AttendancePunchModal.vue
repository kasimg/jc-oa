<script setup lang="ts">
// 模拟补录打卡弹窗 — 一期唯一打卡来源 (硬件/WiFi/定位/拍照卡复刻排除)
// 照 coding-write-modal 收口: 成功弹回执、失败弹后端原句 (同刻重复卡 ATT-1020 / 班段越界 ATT-1051);
// punchedAt 留空 = 服务端当前时刻; stageNo 班段 1~3 (多段班消费, 单段班恒 1, 默认 1)。
// 打卡时刻走 OaDateTimeField: v-model 即线上形 (step=1 秒精度透传), T 形互转收进控件单源,
// 本地不再串形规整 (时间控件全局迁移刀吸收原 normalizePunchAt)。
import { computed, reactive, ref, watch } from 'vue'
import { Plus, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateTimeField from '@/components/OaDateTimeField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  ATT_EMPLOYEES, PUNCH_TYPES, loadAttendanceEmployees, recordAttendancePunch,
} from '@/data/attendance'
import {
  attendancePunchTypeOpts as punchTypeOpts, attendanceStageNoOpts as stageNoOpts,
} from '@/data/filters/attendance'
import { numOrNull } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时预填的员工 id (从列表「补卡」进入时带入); 空 = 未预填 */
  presetEmployeeId?: string
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive({ employeeId: '', punchType: PUNCH_TYPES.on as number | null, punchedAt: '', stageNo: 1 as number | null })
const { isDirty } = useFormDirty(form, open)

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 员工候选吃台账全量, 头部留原空值槽「（请选择）」;
// 类型/班段是数字 code, String 入 / numOrNull 出桥接 (❌ 清空落 null, 不冒充码值 0)
const employeeOpts = computed(() => [
  { v: '', t: '（请选择）' },
  ...ATT_EMPLOYEES.map((e) => ({ v: e.id, t: e.name })),
])
function onPunchType(v: string): void { form.punchType = numOrNull(v) }
function onStageNo(v: string): void { form.stageNo = numOrNull(v) }

watch(() => props.presetEmployeeId, (id) => {
  form.employeeId = id ?? ''
}, { immediate: true })

// 打开即重拉员工台账 (别处办完入职切来补卡, 下拉即时见新; 失败静默, 旧名单仍在)
watch(open, (isOpen) => {
  if (isOpen) void loadAttendanceEmployees().catch(() => {})
})

/** 打卡时刻 v-model 已是线上形 (控件单源规整), 空串交服务端取当下 */
async function submit(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const payload = {
    employeeId: form.employeeId,
    punchType: form.punchType,
    punchedAt: form.punchedAt,
    stageNo: form.stageNo,
  }
  if (await submitWithToast(() => recordAttendancePunch(payload), '打卡已补录')) {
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
    title="模拟补录打卡"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField
          label="打卡员工"
          required
        >
          <OaSelect
            v-model="form.employeeId"
            class="w-full"
            size="md"
            :options="employeeOpts"
          />
        </OaFormField>
        <OaFormField
          label="打卡类型"
          required
        >
          <OaSelect
            class="w-full"
            size="md"
            :options="punchTypeOpts"
            :model-value="String(form.punchType ?? '')"
            @update:model-value="onPunchType"
          />
        </OaFormField>
        <OaFormField
          label="班段"
          required
        >
          <OaSelect
            class="w-full"
            size="md"
            :options="stageNoOpts"
            :model-value="String(form.stageNo ?? '')"
            @update:model-value="onStageNo"
          />
        </OaFormField>
        <OaFormField label="打卡时刻">
          <OaDateTimeField
            v-model="form.punchedAt"
            class="h-9 w-full text-[13px]"
            step="1"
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
          @click="submit"
        >
          <Plus class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '补录打卡' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
