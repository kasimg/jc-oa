<script setup lang="ts">
// 日级调整理由弹窗 (刀 E; 抄 coding-write-modal 钦定壳): 状态格 select 选值后先落目标值再补
// 理由 (ATT-1097 理由必填由后端闸, 前端不预校验重复规则); 取消 = 格静默回原值 (resolve),
// 失败 submitWithToast 原句上屏弹窗不关可重试。员工/日期/目标值由矩阵格带入不可改。
import { shallowRef, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { setAttendanceDayAdjust } from '@/data/attendanceMatrix'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  employeeId: string
  employeeName: string
  date: string
  /** 目标值文案 (下拉已选项, 展示位) */
  valueText: string
  /** 目标值码 (ADJUST_VALUES; 发请求用) */
  valueCode: number
}>()
const emit = defineEmits<{ saved: []; cancel: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = shallowRef(false)
const reason = shallowRef('')
const { isDirty } = useFormDirty(() => ({ reason: reason.value }), open)

watch(open, (isOpen) => {
  if (isOpen) reason.value = ''
})

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  if (await submitWithToast(
    () => setAttendanceDayAdjust(props.employeeId, props.date, props.valueCode, reason.value),
    '已调整考勤状态',
  )) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}

/** 取消 = 不调整, 格静默回原值 (cancel 由面板 resolve, 不染红) */
function cancel(): void {
  emit('cancel')
  open.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="`调整考勤状态 — ${employeeName} ${date}`"
    :dirty="isDirty"
    :busy="busy"
    @close="cancel"
  >
    <OaModalCard>
      <div class="space-y-3">
        <OaFormField label="调整为">
          <div class="text-[13px] font-medium text-ink">
            {{ valueText }}
          </div>
        </OaFormField>
        <OaFormField
          label="调整理由"
          required
          hint="调整留痕并自动重算该日；请假类不在调整值域内（涉假期余额变动随审批单生效）。"
        >
          <input
            v-model="reason"
            class="inp h-9 w-full text-[13px]"
            placeholder="如：入职当日录入延迟，全天在岗"
          >
        </OaFormField>
      </div>
    </OaModalCard>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="cancel"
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
