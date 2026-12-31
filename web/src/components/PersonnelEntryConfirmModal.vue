<script setup lang="ts">
// 办理入职弹窗 (待入职池行内确认入职, 形态照目标站 p09 岗位信息段, Q7「中等」口径)
// 岗位信息段: 部门/岗位/职级/工作地点/用工性质 (预填建档值, 传了才写回主档) + 入职日期/试用期;
// 提交审批: 直调审批域 apply (form_type=1 录用), 员工保持待入职, 审批通过后回池确认收口。
// 批量确认入职不走本弹窗 (保持 ConfirmBox 快捷路径)。
import { computed, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { confirmEntry, WORK_TYPE_OPTIONS } from '@/data/personnel'
import { applyHireApproval } from '@/data/personnelIntent'
import { deptParentOptions, ensureOrgBoot, jobLevelOptions, loadOrgPositionOptions, ORG_POSITION_OPTIONS, ORG_WORK_PLACES } from '@/data/org'
import { BOOT_ERRORS } from '@/data/helpers'
import { loadPersonCandidates, PERSON_ACCOUNTS } from '@/data/personSource'
import { accountPersonOption } from '@/biz/people'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 待入职行 (只读建档值: id/姓名/预计入职日/试用期/部门/岗位/用工性质) */
  row: {
    id: string
    empName: string
    hireDate: string
    probationMonths: number | null
    departmentId: string
    positionId: string
    workType: number | null
  } | null
}>()
const emit = defineEmits<{ done: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const hireDate = ref('')
const probationMonths = ref(1)
const departmentId = ref('')
const positionId = ref('')
const jobLevelId = ref('')
const workPlaceId = ref('')
const workType = ref<number | null>(0)
const withApproval = ref(false)
const approvers = ref<string[]>([])
const { isDirty } = useFormDirty(
  () => ({
    hireDate: hireDate.value,
    probationMonths: probationMonths.value,
    departmentId: departmentId.value,
    positionId: positionId.value,
    jobLevelId: jobLevelId.value,
    workPlaceId: workPlaceId.value,
    workType: workType.value,
    withApproval: withApproval.value,
    approvers: [...approvers.value],
  }),
  open,
)

void ensureOrgBoot()
// 岗位候选换水 (数据源单源刀): 弹窗打开即拉, 静默兜底 (D4②)
void loadOrgPositionOptions().catch(() => undefined)
// 部门/岗位下拉选项 (OaSelect): 空值槽 = 保持待入职登记; 值=id/标签=名称
const deptOptions = computed(() => [
  { v: '', t: '保持待入职登记' },
  ...deptParentOptions().map((o) => ({ v: o.id, t: o.label })),
])
const positionOptions = computed(() => [
  { v: '', t: '保持待入职登记' },
  ...ORG_POSITION_OPTIONS.map((p) => ({ v: p.id, t: p.name })),
])
const levelOptions = computed(() => jobLevelOptions())
const placeOptions = computed(() => ORG_WORK_PLACES.map((p) => ({ id: p.id, label: p.name })))
// 审批人候选 = personSource 账号域 (绑定且启用的在册真人, 2026-11-07 收紧; 值仍 = sys_user id)
const userOptions = computed(() => PERSON_ACCOUNTS.map(accountPersonOption))

const PROBATION_CHOICES = [0, 1, 2, 3, 4, 5, 6]

// 其余下拉换装 OaSelect (2026-11-05 全仓统一刀): 试用期/用工性质数字桥接 String 入 / Number 出;
// 职级/工作地点「不指定」原 value='' 即判据 (submit 直传空串), 照抄空值槽词面
const numToV = (n: number | null): string => (n === null ? '' : String(n))
const probationOpts = PROBATION_CHOICES.map((m) => ({ v: String(m), t: m === 0 ? '无试用期（直接正式）' : `${m} 个月` }))
const levelSelectOpts = computed(() => [{ v: '', t: '不指定' }, ...levelOptions.value.map((o) => ({ v: o.id, t: o.label }))])
const placeSelectOpts = computed(() => [{ v: '', t: '不指定' }, ...placeOptions.value.map((o) => ({ v: o.id, t: o.label }))])
const workTypeOpts = WORK_TYPE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
function onProbationMonths(v: string): void { probationMonths.value = Number(v) }
function onWorkType(v: string): void { workType.value = Number(v) }

watch(() => props.row, (row) => {
  hireDate.value = row?.hireDate || todayText()
  probationMonths.value = row?.probationMonths ?? 1
  departmentId.value = row?.departmentId ?? ''
  positionId.value = row?.positionId ?? ''
  jobLevelId.value = ''
  workPlaceId.value = ''
  workType.value = row?.workType ?? 0
  withApproval.value = false
  approvers.value = []
  // 候选每次打开都重拉 (sysadmin 新建账号即时可见; 失败文案已在 data 层落 BOOT_ERRORS[personCandidates])
  void loadPersonCandidates().catch(() => {})
}, { immediate: true })

async function submit(): Promise<void> {
  const row = props.row
  if (!row || busy.value) return
  busy.value = true
  const act = withApproval.value
    ? () => applyHireApproval(row.empName, hireDate.value, approvers.value)
    : () => confirmEntry(row.id, hireDate.value, probationMonths.value, {
      departmentId: departmentId.value,
      positionId: positionId.value,
      jobLevelId: jobLevelId.value,
      workPlaceId: workPlaceId.value,
      workType: workType.value,
    })
  if (await submitWithToast(act, withApproval.value ? '已发起录用审批' : '已确认入职')) {
    emit('done')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="hr"
    title="办理入职"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      员工「{{ row?.empName }}」当前「待入职」。
    </template>
    <div class="space-y-3">
      <OaModalCard
        title="入职与岗位信息"
        :palette-index="0"
      >
        <div class="grid grid-cols-1 gap-3.5 md:grid-cols-2">
          <OaFormField
            label="入职日期"
            required
          >
            <OaDateField
              v-model="hireDate"
              class="h-9 w-full text-[13px]"
            />
          </OaFormField>
          <OaFormField
            label="试用期(月)"
            required
          >
            <OaSelect
              :model-value="numToV(probationMonths)"
              class="w-full"
              size="md"
              :options="probationOpts"
              @update:model-value="onProbationMonths"
            />
          </OaFormField>
          <OaFormField label="部门">
            <OaSelect
              v-model="departmentId"
              class="w-full"
              size="md"
              :options="deptOptions"
            />
          </OaFormField>
          <OaFormField label="岗位">
            <OaSelect
              v-model="positionId"
              class="w-full"
              size="md"
              :options="positionOptions"
            />
          </OaFormField>
          <OaFormField label="职级">
            <OaSelect
              v-model="jobLevelId"
              class="w-full"
              size="md"
              :options="levelSelectOpts"
            />
          </OaFormField>
          <OaFormField label="工作地点">
            <OaSelect
              v-model="workPlaceId"
              class="w-full"
              size="md"
              :options="placeSelectOpts"
            />
          </OaFormField>
          <OaFormField label="用工性质">
            <OaSelect
              :model-value="numToV(workType)"
              class="w-full"
              size="md"
              :options="workTypeOpts"
              placeholder=""
              @update:model-value="onWorkType"
            />
          </OaFormField>
        </div>
      </OaModalCard>
      <OaModalCard
        title="审批设置"
        :palette-index="1"
      >
        <div class="space-y-3">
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
      </OaModalCard>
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
          <Check class="h-3.5 w-3.5" /> {{ busy ? '提交中…' : (withApproval ? '提交审批' : '确认入职') }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
