<script setup lang="ts">
// 员工新增/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 新增 = 企微人事「添加在职员工」单页表单: 个人信息 + 任职信息 + 四段多行明细 (教育/工作/紧急联系人/家庭成员);
// 编辑 = 基本字段回填 (明细行在详情页增删改, 避免本弹窗过长)。
// 状态列不随 save 变 (后端口径); 姓名/工号/枚举等拒因以后端 PER-1xxx 原句为准。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import PersonnelEmployeeDraftCards, { type ContactDraft, type DraftKind, type EducationDraft, type WorkExpDraft } from '@/components/PersonnelEmployeeDraftCards.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { deptParentOptions, ensureOrgBoot, loadOrgPositionOptions, ORG_POSITION_OPTIONS } from '@/data/org'
import {
  PROBATION_OPTIONS, SEX_OPTIONS, WORK_TYPE_OPTIONS,
  saveEmployee,
  type EmployeeAgeOverrides, type PersonnelEmployeeForm, type PersonnelRow,
} from '@/data/personnel'
import {
  saveEducation, saveEmergency, saveFamily, saveWorkExp,
  type EmployeeAges,
} from '@/data/personnelDetail'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 (当前页列表行回传); null = 新增 */
  editRow?: PersonnelRow | null
  /** 编辑回填的企业字段 (full-detail 才有; 花名册行没有) */
  editAccount?: string
  editSeatNo?: string
  /** 编辑回填的工龄/司龄 (full-detail ages; 仅编辑态用) */
  editAges?: EmployeeAges | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const EMPTY_FORM: PersonnelEmployeeForm = {
  id: '',
  empNo: '',
  empName: '',
  sex: null,
  mobile: '',
  email: '',
  departmentId: '',
  positionId: '',
  hireDate: '',
  probationMonths: null,
  remark: '',
  account: '',
  seatNo: '',
  workType: null,
}

const form = reactive<PersonnelEmployeeForm>({ ...EMPTY_FORM })

// ──── 编辑态 工龄/司龄 (keep = 未动不传; auto = 恢复自动传空串; manual = 手改值) ────
type AgeMode = 'keep' | 'auto' | 'manual'
const ageState = reactive({
  workAge: '',
  serviceAge: '',
  workAgeMode: 'keep' as AgeMode,
  serviceAgeMode: 'keep' as AgeMode,
})

// ──── 多行明细草稿 (新增时随主档一起保存) ────

const educations = reactive<EducationDraft[]>([])
const workExps = reactive<WorkExpDraft[]>([])
const emergencies = reactive<ContactDraft[]>([])
const families = reactive<ContactDraft[]>([])
const { isDirty } = useFormDirty(
  () => ({
    ...form,
    educations: [...educations],
    workExps: [...workExps],
    emergencies: [...emergencies],
    families: [...families],
    workAge: ageState.workAge,
    serviceAge: ageState.serviceAge,
    workAgeMode: ageState.workAgeMode,
    serviceAgeMode: ageState.serviceAgeMode,
  }),
  open,
)

const creating = computed(() => !form.id)
const drawerSize = computed(() => (creating.value ? 'lg' : 'sm') as 'lg' | 'sm')

// 部门候选复用 org 树扁平表; 岗位下拉吃 org 候选单源 (数据源单源刀; 打开即拉静默兜底, D4② 不写 length 守卫)
void ensureOrgBoot()
void loadOrgPositionOptions().catch(() => undefined)
// 部门/岗位下拉选项 (OaSelect): 空值槽 = （未分配）; 值=id/标签=名称
const deptOptions = computed(() => [
  { v: '', t: '（未分配）' },
  ...deptParentOptions().map((o) => ({ v: o.id, t: o.label })),
])

// 其余下拉换装 OaSelect (2026-11-05 全仓统一刀): OaSelect 值域 string, 数字枚举桥接 = String 入 / Number 出;
// 「未选」原 value=null, 用空值槽 v:'' 桥接 (numToV 反向回显), 保存/必填判据 null 语义不变
const numToV = (n: number | null): string => (n === null ? '' : String(n))
const sexOpts = [{ v: '', t: '（请选择）' }, ...SEX_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))]
const workTypeOpts = [{ v: '', t: '（未设置）' }, ...WORK_TYPE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))]
const probationOpts = [
  { v: '', t: '（未定）' },
  ...PROBATION_OPTIONS.map((n) => ({ v: String(n), t: n === 0 ? '0（无试用期）' : `${n} 个月` })),
]
function onSex(v: string): void { form.sex = v === '' ? null : Number(v) }
function onWorkType(v: string): void { form.workType = v === '' ? null : Number(v) }
function onProbationMonths(v: string): void { form.probationMonths = v === '' ? null : Number(v) }

// 岗位候选: 选了部门只看该部门的岗位; 现值岗位不在部门下时退回全集, 防编辑回填后下拉把现值洗掉
const positionOptions = computed(() => {
  const scoped = ORG_POSITION_OPTIONS.filter((p) => p.departmentId === form.departmentId)
  const keep = ORG_POSITION_OPTIONS.find((p) => p.id === form.positionId)
  const body = keep && keep.departmentId !== form.departmentId ? ORG_POSITION_OPTIONS : scoped
  return [{ v: '', t: '（未分配）' }, ...body.map((p) => ({ v: p.id, t: p.name }))]
})

function resetForm(): void {
  Object.assign(form, EMPTY_FORM)
  Object.assign(ageState, {
    workAge: '', serviceAge: '', workAgeMode: 'keep', serviceAgeMode: 'keep',
  })
  educations.splice(0, educations.length)
  workExps.splice(0, workExps.length)
  emergencies.splice(0, emergencies.length)
  families.splice(0, families.length)
}

watch([() => props.editRow, open], ([row, isOpen]) => {
  if (!isOpen) return
  resetForm()
  if (!row) return
  Object.assign(form, {
    id: row.id,
    empNo: row.empNo,
    empName: row.empName,
    sex: row.sex,
    mobile: row.mobile,
    email: row.email,
    departmentId: row.departmentId,
    positionId: row.positionId,
    hireDate: row.hireDate,
    probationMonths: row.probationMonths,
    remark: row.remark,
    account: props.editAccount ?? '',
    seatNo: props.editSeatNo ?? '',
    workType: row.workType,
  })
  if (props.editAges) {
    ageState.workAge = props.editAges.workAge
    ageState.serviceAge = props.editAges.serviceAge
  }
}, { immediate: true })

// ──── 工龄/司龄手改 (编辑态) ────

function onAgeInput(field: 'workAge' | 'serviceAge'): void {
  if (field === 'workAge') ageState.workAgeMode = 'manual'
  else ageState.serviceAgeMode = 'manual'
}

function restoreAge(field: 'workAge' | 'serviceAge'): void {
  if (field === 'workAge') {
    ageState.workAge = props.editAges?.workAgeAuto ?? ''
    ageState.workAgeMode = 'auto'
  } else {
    ageState.serviceAge = props.editAges?.serviceAgeAuto ?? ''
    ageState.serviceAgeMode = 'auto'
  }
}

function showRestore(field: 'workAge' | 'serviceAge'): boolean {
  if (field === 'workAge') {
    return ageState.workAgeMode === 'manual'
      || (ageState.workAgeMode === 'keep' && Boolean(props.editAges?.workAgeManual))
  }
  return ageState.serviceAgeMode === 'manual'
    || (ageState.serviceAgeMode === 'keep' && Boolean(props.editAges?.serviceAgeManual))
}

function ageOverrides(): EmployeeAgeOverrides {
  const out: EmployeeAgeOverrides = {}
  if (ageState.workAgeMode !== 'keep') {
    out.workAge = ageState.workAgeMode === 'auto' ? '' : ageState.workAge.trim()
  }
  if (ageState.serviceAgeMode !== 'keep') {
    out.serviceAge = ageState.serviceAgeMode === 'auto' ? '' : ageState.serviceAge.trim()
  }
  return out
}

function onAddDraft(kind: DraftKind): void {
  if (kind === 'education') educations.push({ school: '', education: null, enrollmentDate: '', graduationDate: '', major: '', degree: null })
  else if (kind === 'workExp') workExps.push({ companyName: '', departmentName: '', positionName: '', startDate: '', endDate: '', workDesc: '' })
  else if (kind === 'emergency') emergencies.push({ name: '', relationship: null, mobile: '', address: '' })
  else families.push({ name: '', relationship: null, mobile: '', address: '' })
}

function onUpdateDraftSelect(
  kind: 'education' | 'emergency' | 'family',
  index: number,
  field: 'education' | 'degree' | 'relationship',
  value: number | null,
): void {
  if (kind === 'education') {
    const row = educations[index]
    if (!row) return
    if (field === 'education') row.education = value
    else if (field === 'degree') row.degree = value
    return
  }
  const list = kind === 'emergency' ? emergencies : families
  const row = list[index]
  if (row && field === 'relationship') row.relationship = value
}

function onRemoveDraft(kind: DraftKind, idx: number): void {
  if (kind === 'education') educations.splice(idx, 1)
  else if (kind === 'workExp') workExps.splice(idx, 1)
  else if (kind === 'emergency') emergencies.splice(idx, 1)
  else families.splice(idx, 1)
}

function blankEducation(row: EducationDraft): boolean {
  return !row.school && !row.major && !row.enrollmentDate && !row.graduationDate
    && row.education === null && row.degree === null
}
function blankWorkExp(row: WorkExpDraft): boolean {
  return !row.companyName && !row.departmentName && !row.positionName && !row.startDate
    && !row.endDate && !row.workDesc
}
function blankContact(row: ContactDraft): boolean {
  return !row.name && !row.mobile && !row.address && row.relationship === null
}

// 保存前先做必填预检, 避免主档已落库后才发现明细缺字段
function checkDrafts(): void {
  for (const row of educations) {
    if (!blankEducation(row) && !row.school.trim()) throw new Error('教育经历：院校名称为必填')
  }
  for (const row of workExps) {
    if (!blankWorkExp(row) && !row.companyName.trim()) throw new Error('工作经历：公司名称为必填')
  }
  for (const row of emergencies) {
    if (!blankContact(row) && !row.name.trim()) throw new Error('紧急联系人：姓名为必填')
  }
  for (const row of families) {
    if (!blankContact(row) && !row.name.trim()) throw new Error('家庭成员：姓名为必填')
  }
}

async function persistDrafts(employeeId: string): Promise<void> {
  for (const row of educations) {
    if (blankEducation(row)) continue
    await saveEducation({
      employeeId,
      school: row.school,
      education: row.education,
      enrollmentDate: row.enrollmentDate,
      graduationDate: row.graduationDate,
      major: row.major,
      degree: row.degree,
    })
  }
  for (const row of workExps) {
    if (blankWorkExp(row)) continue
    await saveWorkExp({
      employeeId,
      companyName: row.companyName,
      departmentName: row.departmentName,
      positionName: row.positionName,
      startDate: row.startDate,
      endDate: row.endDate,
      workDesc: row.workDesc,
    })
  }
  for (const row of emergencies) {
    if (blankContact(row)) continue
    await saveEmergency({
      employeeId, name: row.name, relationship: row.relationship,
      mobile: row.mobile, address: row.address,
    })
  }
  for (const row of families) {
    if (blankContact(row)) continue
    await saveFamily({
      employeeId, name: row.name, relationship: row.relationship,
      mobile: row.mobile, address: row.address,
    })
  }
}

async function save(keepOpen = false): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '员工信息已保存' : '员工已建档'
  const ok = await submitWithToast(async () => {
    checkDrafts()
    const employeeId = await saveEmployee({ ...form }, creating.value ? {} : ageOverrides())
    if (creating.value && employeeId) {
      await persistDrafts(employeeId)
    }
  }, okMsg)
  busy.value = false
  if (!ok) return
  emit('saved')
  if (keepOpen) resetForm()
  else open.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    :size="drawerSize"
    module="hr"
    :title="creating ? '添加在职员工' : '编辑员工'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="space-y-3">
      <!-- 个人信息 -->
      <OaModalCard
        title="个人信息"
        :palette-index="0"
      >
        <div class="grid grid-cols-2 gap-3">
          <OaFormField
            label="姓名"
            required
          >
            <input
              v-model="form.empName"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
              placeholder="如 张三"
            >
          </OaFormField>
          <OaFormField
            label="性别"
            required
          >
            <OaSelect
              :model-value="numToV(form.sex)"
              class="w-full"
              size="md"
              :options="sexOpts"
              @update:model-value="onSex"
            />
          </OaFormField>
          <OaFormField label="手机号">
            <input
              v-model="form.mobile"
              class="inp h-9 w-full text-[13px]"
              maxlength="20"
            >
          </OaFormField>
          <OaFormField label="邮箱">
            <input
              v-model="form.email"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
            >
          </OaFormField>
          <OaFormField label="帐号">
            <input
              v-model="form.account"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
              placeholder="登录/企微账号，可留空"
            >
          </OaFormField>
          <OaFormField label="座位号">
            <input
              v-model="form.seatNo"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
            >
          </OaFormField>
        </div>
      </OaModalCard>

      <!-- 任职信息 -->
      <OaModalCard
        title="任职信息"
        :palette-index="1"
      >
        <div class="grid grid-cols-2 gap-3">
          <OaFormField label="工号">
            <input
              v-model="form.empNo"
              class="inp h-9 w-full text-[13px]"
              maxlength="30"
              placeholder="可留空；未删员工内唯一"
            >
          </OaFormField>
          <OaFormField label="用工性质">
            <OaSelect
              :model-value="numToV(form.workType)"
              class="w-full"
              size="md"
              :options="workTypeOpts"
              @update:model-value="onWorkType"
            />
          </OaFormField>
          <OaFormField label="部门">
            <OaSelect
              v-model="form.departmentId"
              class="w-full"
              size="md"
              :options="deptOptions"
            />
          </OaFormField>
          <OaFormField label="岗位">
            <OaSelect
              v-model="form.positionId"
              class="w-full"
              size="md"
              :options="positionOptions"
            />
          </OaFormField>
          <OaFormField label="拟入职日期">
            <OaDateField
              v-model="form.hireDate"
              class="h-9 w-full text-[13px]"
            />
          </OaFormField>
          <OaFormField label="试用期月数">
            <OaSelect
              :model-value="numToV(form.probationMonths)"
              class="w-full"
              size="md"
              :options="probationOpts"
              @update:model-value="onProbationMonths"
            />
          </OaFormField>
          <template v-if="!creating">
            <div>
              <div class="mb-1.5 flex items-center justify-between">
                <label class="block text-[12.5px] font-semibold text-ink">工龄</label>
                <button
                  v-if="showRestore('serviceAge')"
                  class="btn ghost xs"
                  type="button"
                  @click="restoreAge('serviceAge')"
                >
                  恢复自动
                </button>
              </div>
              <input
                v-model="ageState.serviceAge"
                class="inp h-9 w-full text-[13px]"
                maxlength="50"
                placeholder="自动计算"
                @input="onAgeInput('serviceAge')"
              >
            </div>
            <div>
              <div class="mb-1.5 flex items-center justify-between">
                <label class="block text-[12.5px] font-semibold text-ink">司龄</label>
                <button
                  v-if="showRestore('workAge')"
                  class="btn ghost xs"
                  type="button"
                  @click="restoreAge('workAge')"
                >
                  恢复自动
                </button>
              </div>
              <input
                v-model="ageState.workAge"
                class="inp h-9 w-full text-[13px]"
                maxlength="50"
                placeholder="自动计算"
                @input="onAgeInput('workAge')"
              >
            </div>
          </template>
        </div>
      </OaModalCard>

      <PersonnelEmployeeDraftCards
        v-if="creating"
        :educations="educations"
        :work-exps="workExps"
        :emergencies="emergencies"
        :families="families"
        @add="onAddDraft"
        @remove="onRemoveDraft"
        @update-select="onUpdateDraftSelect"
      />

      <OaModalCard
        title="备注"
        :palette-index="creating ? 6 : 2"
      >
        <OaFormField label="备注">
          <OaTextarea
            v-model="form.remark"
            maxlength="500"
          />
        </OaFormField>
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
          v-if="creating"
          class="btn"
          :disabled="busy"
          @click="save(true)"
        >
          <Save class="h-3.5 w-3.5" /> 保存并继续添加
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save()"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
