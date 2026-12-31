<script setup lang="ts">
// 假期余额手动调整弹窗 — 照 coding-write-modal 钦定壳 (抄 AttendanceBalanceModal 骨架)
// 四动作 (1 发放 / 2 扣减 / 3 设为指定值 / 4 清零, 配给刀②): 扣减只填正数、后端折负;
// 设值填目标余额 (目标−现余额折发放/扣减, 零差后端拒); 清零天数禁用 (后端忽略 days);
// 超余扣减拒 ATT-1071 原句「假期余额不足: 当前剩余 X」上屏。假种只出额度假种 (hasBalance)。
// 原因必填 (配给刀②, 后端 @NotBlank 同闸)。
// 2026-12-25: 员工选择由单选改多选, 走批量调整端点 (同一事务, 任一员工失败整批回滚)。
import { computed, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  ADJUST_ACTIONS, ATT_LEAVE_TYPES, adjustLeaveBalances,
  balanceLeaveTypeOptions, loadLeaveTypes, type BalanceAdjustBatchInput,
} from '@/data/leave'
import { attendanceAdjustActionOpts as actionSelectOpts } from '@/data/filters/attendance'
import { ATT_EMPLOYEES, loadAttendanceEmployees, onDuty } from '@/data/attendance'
import { attendancePersonOption } from '@/biz/people'
import { submitWithToast } from '@/stores/toast'
import { numOrNull, todayText } from '@/utils/format'

const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)
const attempted = ref(false)
const form = reactive<BalanceAdjustBatchInput>({
  employeeIds: [],
  leaveType: 0,
  statYear: todayText().slice(0, 4),
  action: ADJUST_ACTIONS.grant,
  days: 1,
  remark: '',
})
const { isDirty } = useFormDirty(form, open)

// 员工选择挂 MultiSelect 多选 (2026-12-25 改动: 多选员工批量调整);
// 候选只列在职 (2026-11-05 刀, 与分配弹窗同口径)
const employeeOptions = computed(() =>
  ATT_EMPLOYEES.filter((e) => onDuty(e.workStatus)).map(attendancePersonOption))
const typeOptions = computed(() => balanceLeaveTypeOptions())
const clearing = computed(() => form.action === ADJUST_ACTIONS.clear)
const setting = computed(() => form.action === ADJUST_ACTIONS.set)
const remarkError = computed(() => (attempted.value && !form.remark.trim() ? '请填写调整原因' : ''))

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 假种/动作数字 code String 入 / numOrNull 出桥接
// (❌ 清空落 null, 不冒充码值 0), 词面照原 option, 无空值槽 (缺省即首项/发放); 动作选项在 data/filters
const leaveTypeSelectOpts = computed(() => typeOptions.value.map((t) => ({ v: String(t.code), t: t.label })))
function onLeaveType(v: string): void { form.leaveType = numOrNull(v) }
function onAction(v: string): void { form.action = numOrNull(v) }

watch(open, (isOpen) => {
  if (!isOpen) return
  attempted.value = false
  // 字典缺位时补拉一次 (静默: 失败落 5 年假 / 6 调休假兜底码表, 不打断调整动作);
  // 员工台账打开即重拉 (别处办完入职切来调整, 候选即时见新; 失败静默, 旧名单仍在)
  if (!ATT_LEAVE_TYPES.length) void loadLeaveTypes().catch(() => {})
  void loadAttendanceEmployees().catch(() => {})
  Object.assign(form, {
    employeeIds: [],
    leaveType: typeOptions.value[0]?.code ?? 0,
    statYear: todayText().slice(0, 4),
    action: ADJUST_ACTIONS.grant,
    days: 1,
    remark: '',
  })
})

async function save(): Promise<void> {
  if (busy.value) return
  attempted.value = true
  if (remarkError.value) return
  busy.value = true
  const okMsg = `已为 ${form.employeeIds.length} 名员工调整假期余额`
  if (await submitWithToast(() => adjustLeaveBalances({ ...form }), okMsg)) {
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
    title="手动调整余额"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3">
        <OaFormField
          label="员工"
          required
        >
          <MultiSelect
            v-model="form.employeeIds"
            class="w-full"
            placeholder="搜索员工，可多选"
            empty-text="在册员工台账还没拉到"
            :options="employeeOptions"
          />
        </OaFormField>
        <div class="grid grid-cols-2 gap-3">
          <OaFormField
            label="假期类型"
            required
          >
            <OaSelect
              class="w-full"
              size="md"
              :options="leaveTypeSelectOpts"
              :model-value="String(form.leaveType ?? '')"
              @update:model-value="onLeaveType"
            />
          </OaFormField>
          <OaFormField
            label="年度"
            required
          >
            <input
              v-model="form.statYear"
              class="inp h-9 w-full text-[13px]"
              type="number"
              placeholder="如 2026"
            >
          </OaFormField>
        </div>
        <div class="grid grid-cols-2 gap-3">
          <OaFormField
            label="动作"
            required
          >
            <OaSelect
              class="w-full"
              size="md"
              :options="actionSelectOpts"
              :model-value="String(form.action ?? '')"
              @update:model-value="onAction"
            />
          </OaFormField>
          <OaFormField
            :label="setting ? '目标余额（天）' : '天数'"
            :required="!clearing"
          >
            <input
              v-model.number="form.days"
              class="inp h-9 w-full text-[13px]"
              type="number"
              min="0.5"
              step="0.5"
              :disabled="clearing"
              :title="setting ? '目标−现余额自动折发放/扣减' : ''"
            >
          </OaFormField>
        </div>
        <OaFormField
          label="调整原因"
          required
          :error="remarkError"
        >
          <OaTextarea
            v-model="form.remark"
            maxlength="200"
            placeholder="必填，写清调整缘由（如社保权益单核算），最多 200 字"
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
          <Check class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '确认调整' }}
        </button>
      </div>
    </template>
    <template
      v-if="remarkError"
      #footer-hint
    >
      <span class="text-down">{{ remarkError }}</span>
    </template>
  </Drawer>
</template>
