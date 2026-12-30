<script setup lang="ts">
// 发起异动弹窗 (在职 1/2 → 任职部门/岗位变更单) — 照 coding-write-modal 钦定模板
// 字段面照 LeaveApplyRequest 实有键; 申请日期由服务端记当天, 表单不传。
// 离职日期允许未来 (后端口径: 挂「待离职」等日期到达, 到日再走列表「确认离职」);
// 离职日未到就确认等拒因 (PER-1023/1026) 全部吃后端原句, 前端不预写口径。
import { reactive, ref, watch } from 'vue'
import { Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  LEAVE_REASON_OPTIONS, PASSIVE_LEAVE_TYPE_OPTIONS, applyLeave, type PersonnelRow,
} from '@/data/personnel'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 目标员工行 (当前页列表行回传) */
  row: PersonnelRow | null
}>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive({
  leaveType: null as number | null,
  leaveReason: null as number | null,
  leaveReasonDesc: '',
  leaveDate: '',
  remark: '',
})
const { isDirty } = useFormDirty(form, open)

// 下拉换装 OaSelect (2026-11-05 统一刀): 数字 code 桥接 String 入 / Number 出; 模型可空 (number|null),
// 空值槽 {v:'',t:'（请选择）'} 照原 null 选项词面, 桥接侧 '' ↔ null 互转
const numToV = (n: number | null): string => (n === null ? '' : String(n))
const leaveTypeOpts = [{ v: '', t: '（请选择）' }, ...PASSIVE_LEAVE_TYPE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))]
const leaveReasonOpts = [{ v: '', t: '（请选择）' }, ...LEAVE_REASON_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))]
function onLeaveType(v: string): void { form.leaveType = v === '' ? null : Number(v) }
function onLeaveReason(v: string): void { form.leaveReason = v === '' ? null : Number(v) }

watch(() => props.row, () => {
  Object.assign(form, { leaveType: null, leaveReason: null, leaveReasonDesc: '', leaveDate: '', remark: '' })
}, { immediate: true })

async function submit(): Promise<void> {
  const row = props.row
  if (!row || busy.value) return
  busy.value = true
  const okMsg = '离职单已提交，员工挂「待离职」'
  if (await submitWithToast(() => applyLeave({ employeeId: row.id, ...form }), okMsg)) {
    emit('done')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    title="办理离职"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      为员工「{{ row?.empName }}」发起离职单。
    </template>
    <div class="mt-4 space-y-3.5">
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">离职类型<span class="text-down">*</span></label>
          <OaSelect
            :model-value="numToV(form.leaveType)"
            class="w-full"
            size="md"
            :options="leaveTypeOpts"
            @update:model-value="onLeaveType"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">离职原因<span class="text-down">*</span></label>
          <OaSelect
            :model-value="numToV(form.leaveReason)"
            class="w-full"
            size="md"
            :options="leaveReasonOpts"
            @update:model-value="onLeaveReason"
          />
        </div>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">原因说明</label>
        <input
          v-model="form.leaveReasonDesc"
          class="inp h-9 w-full text-[13px]"
          maxlength="200"
          placeholder="可留空"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">最后工作日<span class="text-down">*</span></label>
        <OaDateField
          v-model="form.leaveDate"
          class="h-9 w-full text-[13px]"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">备注</label>
        <OaTextarea
          v-model="form.remark"
          maxlength="500"
        />
      </div>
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
          @click="submit"
        >
          <Send class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '提交离职单' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
