<script setup lang="ts">
// 发起离职弹窗 (离职管理页头动作, 形态照目标站 p20「发起离职」) — 选在职员工 + 离职单四字段
// 员工候选只取在职 (workStatus=1,2); 提交走 applyLeave (1/2 → 3 挂「待离职」, 未来离职日放行)。
import { computed, onMounted, ref, watch } from 'vue'
import { Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  applyLeave, fetchActiveEmployeeOptions, PASSIVE_LEAVE_TYPE_OPTIONS, LEAVE_REASON_OPTIONS,
  type EmployeeOption,
} from '@/data/personnel'
import { BOOT_ERRORS } from '@/data/helpers'
import { loadPersonCandidates, PERSON_ACCOUNTS } from '@/data/personSource'
import { accountPersonOption } from '@/biz/people'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const employees = ref<EmployeeOption[]>([])
const employeeId = ref('')
/** 员工单选挂 OaSelect: 空值槽照原占位词面, 其余 值=id/标签=姓名 (H6: 映射走 computed) */
const employeeSelectOptions = computed(() => [
  { v: '', t: '请选择在职员工' },
  ...employees.value.map((e) => ({ v: e.id, t: e.name })),
])
const leaveType = ref<number | null>(2)
const leaveReason = ref<number | null>(null)
const leaveReasonDesc = ref('')
const leaveDate = ref('')
const remark = ref('')
const withApproval = ref(false)
const approvers = ref<string[]>([])
const { isDirty } = useFormDirty(
  () => ({
    employeeId: employeeId.value,
    leaveType: leaveType.value,
    leaveReason: leaveReason.value,
    leaveReasonDesc: leaveReasonDesc.value,
    leaveDate: leaveDate.value,
    remark: remark.value,
    withApproval: withApproval.value,
    approvers: [...approvers.value],
  }),
  open,
)

// 审批人候选 = personSource 账号域 (绑定且启用的在册真人, 2026-11-07 收紧; 值仍 = sys_user id)
const userOptions = computed(() => PERSON_ACCOUNTS.map(accountPersonOption))

// 下拉换装 OaSelect (2026-11-05 统一刀): 数字 code 桥接 String 入 / Number 出; 模型可空 (number|null),
// null 走 numToV 显示空词面照原 select 空白 (原 select 本无空值 option, 不加空值槽)
const numToV = (n: number | null): string => (n === null ? '' : String(n))
const leaveTypeOpts = PASSIVE_LEAVE_TYPE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
const leaveReasonOpts = LEAVE_REASON_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
function onLeaveType(v: string): void { leaveType.value = Number(v) }
function onLeaveReason(v: string): void { leaveReason.value = Number(v) }

watch(open, (v) => {
  if (!v) return
  employeeId.value = ''
  leaveType.value = 2
  leaveReason.value = null
  leaveReasonDesc.value = ''
  leaveDate.value = todayText()
  remark.value = ''
  withApproval.value = false
  approvers.value = []
  void loadEmployees()
  // 审批人候选每次打开都重拉 (sysadmin 新建账号即时可见; 失败文案已在 data 层落 BOOT_ERRORS[personCandidates])
  void loadPersonCandidates().catch(() => {})
})

onMounted(() => {
  if (open.value) void loadEmployees()
})

async function loadEmployees(): Promise<void> {
  // 换水失败文案已落 BOOT_ERRORS[personCandidates] (makeBoot 兜底不 reject), 员工下拉段
  // 行内展示同一段 (照下方审批人候选段同款); 兜防御 catch —— 打开即拉两处不再裸奔 rejection
  try {
    employees.value = await fetchActiveEmployeeOptions()
  } catch { /* 展示交给模板 BOOT_ERRORS 行 */ }
}

async function submit(): Promise<void> {
  if (busy.value) return
  if (!employeeId.value) {
    throw new Error('请选择员工')
  }
  busy.value = true
  if (await submitWithToast(() => applyLeave({
    employeeId: employeeId.value,
    leaveType: leaveType.value,
    leaveReason: leaveReason.value,
    leaveReasonDesc: leaveReasonDesc.value,
    leaveDate: leaveDate.value,
    remark: remark.value,
    submitApproval: withApproval.value || undefined,
    approverUserIds: withApproval.value ? approvers.value : undefined,
  }), withApproval.value ? '已发起离职审批' : '已发起离职')) {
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
    module="hr"
    title="发起离职"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField label="员工">
          <OaSelect
            v-model="employeeId"
            class="w-full"
            size="md"
            :options="employeeSelectOptions"
          />
          <p
            v-if="BOOT_ERRORS.personCandidates"
            class="mt-1 text-[11.5px] text-warn"
          >
            {{ BOOT_ERRORS.personCandidates }}
          </p>
        </OaFormField>
        <OaFormField label="离职类型">
          <OaSelect
            :model-value="numToV(leaveType)"
            class="w-full"
            size="md"
            :options="leaveTypeOpts"
            placeholder=""
            @update:model-value="onLeaveType"
          />
        </OaFormField>
        <OaFormField label="离职原因">
          <OaSelect
            :model-value="numToV(leaveReason)"
            class="w-full"
            size="md"
            :options="leaveReasonOpts"
            placeholder="请选择"
            @update:model-value="onLeaveReason"
          />
        </OaFormField>
        <OaFormField label="原因说明">
          <input
            v-model="leaveReasonDesc"
            class="inp h-9 w-full text-[13px]"
            placeholder="选填"
          >
        </OaFormField>
        <OaFormField label="离职日期（最后工作日）">
          <OaDateField
            v-model="leaveDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField label="离职备注">
          <input
            v-model="remark"
            class="inp h-9 w-full text-[13px]"
            placeholder="选填"
          >
        </OaFormField>
        <div class="rounded-[10px] border border-line p-3">
          <label class="flex items-center gap-2 text-[12.5px] font-semibold text-ink">
            <input
              v-model="withApproval"
              type="checkbox"
              class="h-4 w-4 accent-accent"
            >
            提交审批
          </label>
          <div
            v-if="withApproval"
            class="mt-2.5"
          >
            <OaFormField label="审批人（顺序单签）">
              <MultiSelect
                v-model="approvers"
                class="w-full"
                :options="userOptions"
                placeholder="打字搜索审批人，可多选"
                empty-text="审批人候选读取失败时可手动输入用户 id"
              />
            </OaFormField>
            <p
              v-if="BOOT_ERRORS.personCandidates"
              class="mt-1 text-[11.5px] text-warn"
            >
              {{ BOOT_ERRORS.personCandidates }}
            </p>
          </div>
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
          @click="submit"
        >
          <Send class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '发起离职' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
