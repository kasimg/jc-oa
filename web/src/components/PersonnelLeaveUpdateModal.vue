<script setup lang="ts">
// 调整离职信息弹窗 (待确认离职单, 形态照目标站 p21 行内「调整离职信息」)
// 只改类型/原因/日期/备注四字段 (id = 离职单 id), 不触状态机; 提交走 POST /leave/update。
import { ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  LEAVE_REASON_OPTIONS, LEAVE_TYPE_OPTIONS, updateLeaveSlip,
} from '@/data/personnel'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 待离职行 (只读单据字段: leaveSlipId/leaveType/leaveReason/leaveReasonDesc/leaveDate/remark) */
  row: {
    empName: string
    leaveSlipId: string
    leaveType: number | null
    leaveReason: number | null
    leaveReasonDesc: string
    leaveDate: string
    remark: string
  } | null
}>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const leaveType = ref<number | null>(1)
const leaveReason = ref<number | null>(null)
const leaveReasonDesc = ref('')
const leaveDate = ref('')
const remark = ref('')
const { isDirty } = useFormDirty(() => ({
  leaveType: leaveType.value,
  leaveReason: leaveReason.value,
  leaveReasonDesc: leaveReasonDesc.value,
  leaveDate: leaveDate.value,
  remark: remark.value,
}), open)

// 下拉换装 OaSelect (2026-11-05 统一刀): 数字 code 桥接 String 入 / Number 出; 模型可空 (number|null),
// null 走 numToV 显示空词面 (类型原 select 无空值选项不加空值槽, 原因原 disabled 空选项改 placeholder 承担)
const numToV = (n: number | null): string => (n === null ? '' : String(n))
const leaveTypeOpts = LEAVE_TYPE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
const leaveReasonOpts = [
  { v: '', t: '（不记类别）' }, // 刀⑤ D36: 原因类别选填, 空 = 清空类别
  ...LEAVE_REASON_OPTIONS.map((o) => ({ v: String(o.code), t: o.label })),
]
function onLeaveType(v: string): void { leaveType.value = Number(v) }
function onLeaveReason(v: string): void { leaveReason.value = v === '' ? null : Number(v) }

watch(() => [props.row, open.value] as const, () => {
  if (!open.value || !props.row) return
  leaveType.value = props.row.leaveType ?? 1
  leaveReason.value = props.row.leaveReason
  leaveReasonDesc.value = props.row.leaveReasonDesc
  leaveDate.value = props.row.leaveDate
  remark.value = props.row.remark
}, { immediate: true })

async function submit(): Promise<void> {
  const row = props.row
  if (!row || busy.value) return
  if (leaveType.value === null) {
    throw new Error('离职类型为必填')
  }
  if (!leaveDate.value) {
    throw new Error('离职日期为必填')
  }
  busy.value = true
  if (await submitWithToast(() => updateLeaveSlip({
    slipId: row.leaveSlipId,
    leaveType: leaveType.value as number,
    leaveReason: leaveReason.value,
    leaveReasonDesc: leaveReasonDesc.value,
    leaveDate: leaveDate.value,
    remark: remark.value,
  }), '已调整离职信息')) {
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
    title="调整离职信息"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      员工「{{ row?.empName }}」的待确认离职单。
    </template>
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">离职类型</label>
        <OaSelect
          :model-value="numToV(leaveType)"
          class="w-full"
          size="md"
          :options="leaveTypeOpts"
          placeholder=""
          @update:model-value="onLeaveType"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">离职原因</label>
        <!-- 原 disabled 空选项只当初始占位, 改 placeholder 承担, 不加空值槽 -->
        <OaSelect
          :model-value="numToV(leaveReason)"
          class="w-full"
          size="md"
          :options="leaveReasonOpts"
          placeholder="请选择"
          @update:model-value="onLeaveReason"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">原因说明</label>
        <input
          v-model="leaveReasonDesc"
          class="inp h-9 w-full text-[13px]"
          placeholder="选填"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">离职日期（最后工作日）</label>
        <OaDateField
          v-model="leaveDate"
          class="h-9 w-full text-[13px]"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">离职备注</label>
        <input
          v-model="remark"
          class="inp h-9 w-full text-[13px]"
          placeholder="选填"
        >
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
          <Save class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
