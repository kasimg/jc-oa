<script setup lang="ts">
// 转正弹窗 (1 试用 → 2 正式) — 照 coding-write-modal 钦定模板
// 日期留空 = 当天转正 (后端 FormalizeRequest 口径); 提前/延后转正放行, 格式非法等拒因吃后端原句。
// P2 审批发起: 勾「提交审批」走 formal-apply (建待确认转正单 + 审批单, 员工保持试用,
// 回执「已发起转正审批」); 不勾直办 formalize (1→2, 回执「已办理转正」)。
// 审批人候选 = personSource 账号域 PERSON_ACCOUNTS (绑定且启用的在册真人), 读取失败显式提示。
import { computed, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { formalApplyForEmployee, formalizeEmployee } from '@/data/personnel'
import { BOOT_ERRORS } from '@/data/helpers'
import { loadPersonCandidates, PERSON_ACCOUNTS } from '@/data/personSource'
import { accountPersonOption } from '@/biz/people'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 目标员工行 (花名册行与试用提醒行都可传, 只读 id/姓名/状态文案) */
  row: { id: string; empName: string; workStatusText: string } | null
}>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const formalDate = ref('')
const note = ref('')
const withApproval = ref(false)
const approvers = ref<string[]>([])
const { isDirty } = useFormDirty(
  () => ({
    formalDate: formalDate.value,
    note: note.value,
    withApproval: withApproval.value,
    approvers: [...approvers.value],
  }),
  open,
)

// 审批人候选 = personSource 账号域 (绑定且启用的在册真人, 2026-11-07 收紧; 值仍 = sys_user id)
const userOptions = computed(() => PERSON_ACCOUNTS.map(accountPersonOption))

watch(() => props.row, () => {
  formalDate.value = ''
  note.value = ''
  withApproval.value = false
  approvers.value = []
}, { immediate: true })

watch(open, (v) => {
  // 候选每次打开都重拉 (sysadmin 新建账号即时可见; 失败文案已在 data 层落 BOOT_ERRORS[personCandidates])
  if (v) void loadPersonCandidates().catch(() => {})
})

async function submit(): Promise<void> {
  const row = props.row
  if (!row || busy.value) return
  busy.value = true
  const act = withApproval.value
    ? () => formalApplyForEmployee(row.id, formalDate.value, note.value, approvers.value)
    : () => formalizeEmployee(row.id, formalDate.value, note.value)
  if (await submitWithToast(act, withApproval.value ? '已发起转正审批' : '已办理转正')) {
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
    title="办理转正"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      员工「{{ row?.empName }}」当前状态「{{ row?.workStatusText }}」。
    </template>
    <OaModalCard>
      <div class="space-y-3.5">
        <OaFormField label="转正日期">
          <OaDateField
            v-model="formalDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField label="转正备注">
          <input
            v-model="note"
            class="inp h-9 w-full text-[13px]"
            placeholder="选填，留痕到转正记录"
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
          <Check class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : (withApproval ? '提交审批' : '确认转正') }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
