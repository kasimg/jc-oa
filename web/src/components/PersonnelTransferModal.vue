<script setup lang="ts">
// 发起异动弹窗 (在职 1/2 → 调岗/晋升/降级变更单) — 照 coding-write-modal 钦定模板
// 字段面照 TransferApplyRequest 实有键; 新部门/新岗位至少给一个 (前端薄预检 + 后端 PER-1041 同闸)。
// 「提交后立即生效」缺省勾选: 不勾则单据挂起 —— 详情端点已回 pendingTransferId,
// 员工详情抽屉里有「确认调岗生效」再确认入口 (PersonnelEmployeeDrawer)。
import { computed, reactive, ref, watch } from 'vue'
import { Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { deptParentOptions, ensureOrgBoot, loadOrgPositionOptions, ORG_POSITION_OPTIONS } from '@/data/org'
import {
  TRANSFER_TYPE_OPTIONS, applyTransfer, type PersonnelRow,
} from '@/data/personnel'
import { BOOT_ERRORS } from '@/data/helpers'
import { loadPersonCandidates, PERSON_ACCOUNTS } from '@/data/personSource'
import { accountPersonOption } from '@/biz/people'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 目标员工行 (当前页列表行回传) */
  row: PersonnelRow | null
}>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const confirmNow = ref(true)
const withApproval = ref(false)
const approvers = ref<string[]>([])
const form = reactive({
  taskType: 1 as number | null,
  newDepartmentId: '',
  newPositionId: '',
  effectiveDate: '',
  changeReason: '',
})
const { isDirty } = useFormDirty(() => ({
  ...form,
  confirmNow: confirmNow.value,
  withApproval: withApproval.value,
  approvers: approvers.value,
}), open)

void ensureOrgBoot()
// 岗位候选换水 (数据源单源刀): 弹窗打开即拉, 静默兜底 (D4②)
void loadOrgPositionOptions().catch(() => undefined)
// 新部门/新岗位下拉选项 (OaSelect): 空值槽 = （不变）; 值=id/标签=名称
const deptOptions = computed(() => [
  { v: '', t: '（不变）' },
  ...deptParentOptions().map((o) => ({ v: o.id, t: o.label })),
])
const positionOptions = computed(() => [
  { v: '', t: '（不变）' },
  ...ORG_POSITION_OPTIONS.map((p) => ({ v: p.id, t: p.name })),
])
// 审批人候选 = personSource 账号域 (绑定且启用的在册真人, 2026-11-07 收紧; 值仍 = sys_user id)
const userOptions = computed(() => PERSON_ACCOUNTS.map(accountPersonOption))

// 下拉换装 OaSelect (2026-11-05 统一刀): 数字 code 桥接 String 入 / Number 出; 模型可空 (number|null),
// null 走 numToV 显示空词面照原 select 空白 (原 select 本无空值 option, 不加空值槽)
const numToV = (n: number | null): string => (n === null ? '' : String(n))
const taskTypeOpts = TRANSFER_TYPE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
function onTaskType(v: string): void { form.taskType = Number(v) }

watch(() => props.row, (row) => {
  Object.assign(form, {
    taskType: 1,
    newDepartmentId: row?.departmentId ?? '',
    newPositionId: row?.positionId ?? '',
    effectiveDate: todayText(),
    changeReason: '',
  })
  confirmNow.value = true
  withApproval.value = false
  approvers.value = []
  // 候选每次打开都重拉 (sysadmin 新建账号即时可见; 失败文案已在 data 层落 BOOT_ERRORS[personCandidates])
  void loadPersonCandidates().catch(() => {})
}, { immediate: true })

watch(withApproval, (v) => {
  if (v) confirmNow.value = false
})

async function submit(): Promise<void> {
  const row = props.row
  if (!row || busy.value) return
  busy.value = true
  const okMsg = withApproval.value ? '已发起异动审批，单据挂待生效'
    : confirmNow.value ? '异动已生效' : '异动单已发起，挂待生效'
  if (await submitWithToast(() => applyTransfer({
    employeeId: row.id, ...form,
    submitApproval: withApproval.value || undefined,
    approverUserIds: withApproval.value ? approvers.value : undefined,
  }, confirmNow.value), okMsg)) {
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
    title="发起异动"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      为员工「{{ row?.empName }}」变更任职部门或岗位；当前 {{ row?.departmentName || '未分配' }} /
      {{ row?.positionName || '未分配' }}。
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <div class="rounded-[10px] border border-line p-3">
          <label class="flex items-center gap-2 text-[12.5px] font-semibold text-ink">
            <input
              v-model="withApproval"
              type="checkbox"
              class="h-4 w-4 accent-accent"
            >
            提交审批
          </label>
          <OaFormField
            v-if="withApproval"
            class="mt-2.5"
            label="审批人（顺序单签）"
          >
            <MultiSelect
              v-model="approvers"
              class="w-full"
              :options="userOptions"
              placeholder="打字搜索审批人，可多选"
              empty-text="审批人候选读取失败时可手动输入用户 id"
            />
            <p
              v-if="BOOT_ERRORS.personCandidates"
              class="mt-1 text-[11.5px] text-warn"
            >
              {{ BOOT_ERRORS.personCandidates }}
            </p>
          </OaFormField>
        </div>
        <OaFormField
          label="异动类型"
          required
        >
          <OaSelect
            :model-value="numToV(form.taskType)"
            class="w-full"
            size="md"
            :options="taskTypeOpts"
            placeholder=""
            @update:model-value="onTaskType"
          />
        </OaFormField>
        <div class="grid grid-cols-2 gap-3">
          <OaFormField label="新部门">
            <OaSelect
              v-model="form.newDepartmentId"
              class="w-full"
              size="md"
              :options="deptOptions"
            />
          </OaFormField>
          <OaFormField label="新岗位">
            <OaSelect
              v-model="form.newPositionId"
              class="w-full"
              size="md"
              :options="positionOptions"
            />
          </OaFormField>
        </div>
        <p
          v-if="form.newDepartmentId === row?.departmentId && form.newPositionId === row?.positionId"
          class="text-[11.5px] text-warn"
        >
          部门与岗位都和现在一样，异动没有可变更项，服务端会以「至少指定新部门或新岗位之一」拒绝
        </p>
        <OaFormField
          label="生效日期"
          required
        >
          <OaDateField
            v-model="form.effectiveDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField label="异动原因">
          <input
            v-model="form.changeReason"
            class="inp h-9 w-full text-[13px]"
            maxlength="200"
            placeholder="可留空"
          >
        </OaFormField>
        <label
          class="flex items-center gap-2 text-[12.5px] text-ink-2"
          :class="withApproval ? 'cursor-not-allowed opacity-50' : 'cursor-pointer'"
        >
          <input
            v-model="confirmNow"
            type="checkbox"
            class="h-4 w-4 accent-accent"
            :disabled="withApproval"
          >
          提交后立即确认生效（不勾选则单据挂「待生效」；提交审批时恒挂待生效）
        </label>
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
          <Send class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : '提交异动' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
