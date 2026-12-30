<script setup lang="ts">
// 员工新增/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 新增 = 企微人事「添加在职员工」单页表单: 个人信息 + 任职信息 + 四段多行明细 (教育/工作/紧急联系人/家庭成员);
// 编辑 = 基本字段回填 (明细行在详情页增删改, 避免本弹窗过长)。
// 状态列不随 save 变 (后端口径); 姓名/工号/枚举等拒因以后端 PER-1xxx 原句为准。
import { computed, reactive, ref, watch } from 'vue'
import { Plus, Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { deptParentOptions, ensureOrgBoot, loadOrgPositionOptions, ORG_POSITION_OPTIONS } from '@/data/org'
import {
  PROBATION_OPTIONS, SEX_OPTIONS, WORK_TYPE_OPTIONS,
  saveEmployee,
  type EmployeeAgeOverrides, type PersonnelEmployeeForm, type PersonnelRow,
} from '@/data/personnel'
import {
  DEGREE_OPTIONS, RELATIONSHIP_OPTIONS, saveEducation, saveEmergency, saveFamily, saveWorkExp,
  type EmployeeAges,
} from '@/data/personnelDetail'
import { EDUCATION_OPTIONS } from '@/data/personnelRoster'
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

interface EducationDraft {
  school: string
  education: number | null
  enrollmentDate: string
  graduationDate: string
  major: string
  degree: number | null
}
interface WorkExpDraft {
  companyName: string
  departmentName: string
  positionName: string
  startDate: string
  endDate: string
  workDesc: string
}
interface ContactDraft {
  name: string
  relationship: number | null
  mobile: string
  address: string
}

const emptyEducation = (): EducationDraft => ({
  school: '', education: null, enrollmentDate: '', graduationDate: '', major: '', degree: null,
})
const emptyWorkExp = (): WorkExpDraft => ({
  companyName: '', departmentName: '', positionName: '', startDate: '', endDate: '', workDesc: '',
})
const emptyContact = (): ContactDraft => ({ name: '', relationship: null, mobile: '', address: '' })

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
const educationOpts = [{ v: '', t: '学历' }, ...EDUCATION_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))]
const degreeOpts = [{ v: '', t: '学位' }, ...DEGREE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))]
const relationshipOpts = [{ v: '', t: '与本人关系' }, ...RELATIONSHIP_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))]
function onSex(v: string): void { form.sex = v === '' ? null : Number(v) }
function onWorkType(v: string): void { form.workType = v === '' ? null : Number(v) }
function onProbationMonths(v: string): void { form.probationMonths = v === '' ? null : Number(v) }
function onEducation(row: EducationDraft, v: string): void { row.education = v === '' ? null : Number(v) }
function onDegree(row: EducationDraft, v: string): void { row.degree = v === '' ? null : Number(v) }
function onRelationship(row: ContactDraft, v: string): void { row.relationship = v === '' ? null : Number(v) }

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

// ──── 多行明细增删 (草稿数组) ────

function addEducation(): void {
  educations.push(emptyEducation())
}
function addWorkExp(): void {
  workExps.push(emptyWorkExp())
}
function addEmergency(): void {
  emergencies.push(emptyContact())
}
function addFamily(): void {
  families.push(emptyContact())
}
function removeAt<T>(rows: T[], index: number): void {
  rows.splice(index, 1)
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
    :title="creating ? '添加在职员工' : '编辑员工'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-5">
      <!-- 个人信息 -->
      <section>
        <h3 class="mb-2 text-[13px] font-bold text-ink">
          个人信息
        </h3>
        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">姓名<span class="text-down">*</span></label>
            <input
              v-model="form.empName"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
              placeholder="如 张三"
            >
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">性别<span class="text-down">*</span></label>
            <OaSelect
              :model-value="numToV(form.sex)"
              class="w-full"
              size="md"
              :options="sexOpts"
              @update:model-value="onSex"
            />
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">手机号</label>
            <input
              v-model="form.mobile"
              class="inp h-9 w-full text-[13px]"
              maxlength="20"
            >
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">邮箱</label>
            <input
              v-model="form.email"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
            >
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">帐号</label>
            <input
              v-model="form.account"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
              placeholder="登录/企微账号，可留空"
            >
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">座位号</label>
            <input
              v-model="form.seatNo"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
            >
          </div>
        </div>
      </section>

      <!-- 任职信息 -->
      <section>
        <h3 class="mb-2 text-[13px] font-bold text-ink">
          任职信息
        </h3>
        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">工号</label>
            <input
              v-model="form.empNo"
              class="inp h-9 w-full text-[13px]"
              maxlength="30"
              placeholder="可留空；未删员工内唯一"
            >
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">用工性质</label>
            <OaSelect
              :model-value="numToV(form.workType)"
              class="w-full"
              size="md"
              :options="workTypeOpts"
              @update:model-value="onWorkType"
            />
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">部门</label>
            <OaSelect
              v-model="form.departmentId"
              class="w-full"
              size="md"
              :options="deptOptions"
            />
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">岗位</label>
            <OaSelect
              v-model="form.positionId"
              class="w-full"
              size="md"
              :options="positionOptions"
            />
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">拟入职日期</label>
            <OaDateField
              v-model="form.hireDate"
              class="h-9 w-full text-[13px]"
            />
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">试用期月数</label>
            <OaSelect
              :model-value="numToV(form.probationMonths)"
              class="w-full"
              size="md"
              :options="probationOpts"
              @update:model-value="onProbationMonths"
            />
          </div>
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
      </section>

      <!-- 四段头 (刀5: ToolRow 退役换 div 壳照 InitModal 弹窗先例, 段头/钮/词面原样; 四段同构) -->
      <!-- 教育经历 -->
      <section v-if="creating">
        <h3 class="text-[13px] font-bold text-ink">
          教育经历
        </h3>
        <div class="mb-2 flex flex-wrap items-center justify-end gap-2">
          <button
            class="btn xs"
            type="button"
            @click="addEducation"
          >
            <Plus class="mr-0.5 h-3 w-3" />添加教育经历
          </button>
        </div>
        <div
          v-for="(row, idx) in educations"
          :key="`edu-${idx}`"
          class="mb-2 grid grid-cols-3 gap-2 rounded-[10px] border border-line/70 p-3"
        >
          <div class="col-span-3 flex items-center gap-2">
            <span class="mr-auto text-[11.5px] text-ink-3">第 {{ idx + 1 }} 段</span>
            <button
              class="icon-btn"
              type="button"
              @click="removeAt(educations, idx)"
            >
              <X class="h-3.5 w-3.5" />
            </button>
          </div>
          <input
            v-model="row.school"
            class="inp h-9 text-[13px]"
            placeholder="毕业院校"
          >
          <OaSelect
            :model-value="numToV(row.education)"
            size="md"
            :options="educationOpts"
            @update:model-value="(v) => onEducation(row, v)"
          />
          <OaSelect
            :model-value="numToV(row.degree)"
            size="md"
            :options="degreeOpts"
            @update:model-value="(v) => onDegree(row, v)"
          />
          <OaDateField
            v-model="row.enrollmentDate"
            class="h-9 text-[13px]"
            title="入学时间"
          />
          <OaDateField
            v-model="row.graduationDate"
            class="h-9 text-[13px]"
            title="毕业时间"
          />
          <input
            v-model="row.major"
            class="inp h-9 text-[13px]"
            placeholder="专业"
          >
        </div>
      </section>

      <!-- 工作经历 -->
      <section v-if="creating">
        <h3 class="text-[13px] font-bold text-ink">
          工作经历
        </h3>
        <div class="mb-2 flex flex-wrap items-center justify-end gap-2">
          <button
            class="btn xs"
            type="button"
            @click="addWorkExp"
          >
            <Plus class="mr-0.5 h-3 w-3" />添加工作经历
          </button>
        </div>
        <div
          v-for="(row, idx) in workExps"
          :key="`work-${idx}`"
          class="mb-2 grid grid-cols-3 gap-2 rounded-[10px] border border-line/70 p-3"
        >
          <div class="col-span-3 flex items-center gap-2">
            <span class="mr-auto text-[11.5px] text-ink-3">第 {{ idx + 1 }} 段</span>
            <button
              class="icon-btn"
              type="button"
              @click="removeAt(workExps, idx)"
            >
              <X class="h-3.5 w-3.5" />
            </button>
          </div>
          <input
            v-model="row.companyName"
            class="inp h-9 text-[13px]"
            placeholder="前公司"
          >
          <input
            v-model="row.departmentName"
            class="inp h-9 text-[13px]"
            placeholder="前公司部门"
          >
          <input
            v-model="row.positionName"
            class="inp h-9 text-[13px]"
            placeholder="前公司职位"
          >
          <OaDateField
            v-model="row.startDate"
            class="h-9 text-[13px]"
            title="开始日期"
          />
          <OaDateField
            v-model="row.endDate"
            class="h-9 text-[13px]"
            title="结束日期"
          />
          <input
            v-model="row.workDesc"
            class="inp h-9 text-[13px]"
            placeholder="工作描述"
          >
        </div>
      </section>

      <!-- 紧急联系人 -->
      <section v-if="creating">
        <h3 class="text-[13px] font-bold text-ink">
          紧急联系人
        </h3>
        <div class="mb-2 flex flex-wrap items-center justify-end gap-2">
          <button
            class="btn xs"
            type="button"
            @click="addEmergency"
          >
            <Plus class="mr-0.5 h-3 w-3" />添加紧急联系人
          </button>
        </div>
        <div
          v-for="(row, idx) in emergencies"
          :key="`emg-${idx}`"
          class="mb-2 grid grid-cols-2 gap-2 rounded-[10px] border border-line/70 p-3"
        >
          <div class="col-span-2 flex items-center gap-2">
            <span class="mr-auto text-[11.5px] text-ink-3">第 {{ idx + 1 }} 条</span>
            <button
              class="icon-btn"
              type="button"
              @click="removeAt(emergencies, idx)"
            >
              <X class="h-3.5 w-3.5" />
            </button>
          </div>
          <input
            v-model="row.name"
            class="inp h-9 text-[13px]"
            placeholder="联系人姓名"
          >
          <OaSelect
            :model-value="numToV(row.relationship)"
            size="md"
            :options="relationshipOpts"
            @update:model-value="(v) => onRelationship(row, v)"
          />
          <input
            v-model="row.mobile"
            class="inp h-9 text-[13px]"
            placeholder="联系电话"
          >
          <input
            v-model="row.address"
            class="inp h-9 text-[13px]"
            placeholder="住址"
          >
        </div>
      </section>

      <!-- 家庭成员 -->
      <section v-if="creating">
        <h3 class="text-[13px] font-bold text-ink">
          家庭成员
        </h3>
        <div class="mb-2 flex flex-wrap items-center justify-end gap-2">
          <button
            class="btn xs"
            type="button"
            @click="addFamily"
          >
            <Plus class="mr-0.5 h-3 w-3" />添加家庭成员
          </button>
        </div>
        <div
          v-for="(row, idx) in families"
          :key="`fam-${idx}`"
          class="mb-2 grid grid-cols-2 gap-2 rounded-[10px] border border-line/70 p-3"
        >
          <div class="col-span-2 flex items-center gap-2">
            <span class="mr-auto text-[11.5px] text-ink-3">第 {{ idx + 1 }} 位</span>
            <button
              class="icon-btn"
              type="button"
              @click="removeAt(families, idx)"
            >
              <X class="h-3.5 w-3.5" />
            </button>
          </div>
          <input
            v-model="row.name"
            class="inp h-9 text-[13px]"
            placeholder="成员姓名"
          >
          <OaSelect
            :model-value="numToV(row.relationship)"
            size="md"
            :options="relationshipOpts"
            @update:model-value="(v) => onRelationship(row, v)"
          />
          <input
            v-model="row.mobile"
            class="inp h-9 text-[13px]"
            placeholder="联系电话"
          >
          <input
            v-model="row.address"
            class="inp h-9 text-[13px]"
            placeholder="住址"
          >
        </div>
      </section>

      <section>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">备注</label>
        <OaTextarea
          v-model="form.remark"
          maxlength="500"
        />
      </section>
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
