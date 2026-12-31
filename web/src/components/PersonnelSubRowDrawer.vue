<script setup lang="ts">
// 员工子行新增/编辑抽屉 — 详情页四类明细 (教育/工作/紧急联系人/家庭成员) 共用一只,
// kind 区分字段面与落库函数; data 层 save* 只抛异常 + submitWithToast 收口, 照 coding-write-modal 钦定模板。
// 必填预检 (院校/公司/姓名) 在 act 内 throw → err toast 原地留住; 编辑 = 全量整行更新 (后端 save 口径)。
import { reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  DEGREE_OPTIONS, RELATIONSHIP_OPTIONS, SUB_ROW_LABELS,
  saveEducation, saveEmergency, saveFamily, saveWorkExp,
  type ContactRow, type EducationRow, type SubRowKind, type WorkExpRow,
} from '@/data/personnelDetail'
import { EDUCATION_OPTIONS } from '@/data/personnelRoster'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  kind: SubRowKind
  employeeId: string
  /** 编辑对象; null = 新增 */
  row?: EducationRow | WorkExpRow | ContactRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const form = reactive({
  school: '',
  education: null as number | null,
  degree: null as number | null,
  enrollmentDate: '',
  graduationDate: '',
  major: '',
  companyName: '',
  departmentName: '',
  positionName: '',
  startDate: '',
  endDate: '',
  workDesc: '',
  name: '',
  relationship: null as number | null,
  mobile: '',
  address: '',
  birthdayMonth: '',
  company: '',
  jobTitle: '',
  isPrimary: null as boolean | null,
})
const { isDirty } = useFormDirty(form, open)

// 三个下拉换装 OaSelect (2026-11-05 全仓统一刀): code 是数字 → String 入 / Number 出桥接;
// null「（未设置）」借空串哨兵走 OaSelect 空值槽 (词面照原 option), 回传 '' 还原 null
const educationSelectOpts = [
  { v: '', t: '（未设置）' },
  ...EDUCATION_OPTIONS.map((e) => ({ v: String(e.code), t: e.label })),
]
const degreeSelectOpts = [
  { v: '', t: '（未设置）' },
  ...DEGREE_OPTIONS.map((d) => ({ v: String(d.code), t: d.label })),
]
const relationshipSelectOpts = [
  { v: '', t: '（未设置）' },
  ...RELATIONSHIP_OPTIONS.map((r) => ({ v: String(r.code), t: r.label })),
]
const primarySelectOpts = [
  { v: '', t: '（未设置）' },
  { v: 'true', t: '是' },
  { v: 'false', t: '否' },
]
function onEducation(v: string): void { form.education = v === '' ? null : Number(v) }
function onDegree(v: string): void { form.degree = v === '' ? null : Number(v) }
function onRelationship(v: string): void { form.relationship = v === '' ? null : Number(v) }
function onPrimary(v: string): void { form.isPrimary = v === '' ? null : v === 'true' }

watch([() => props.row, open], ([row, isOpen]) => {
  if (!isOpen) return
  Object.assign(form, {
    school: '', education: null, degree: null, enrollmentDate: '', graduationDate: '', major: '',
    companyName: '', departmentName: '', positionName: '', startDate: '', endDate: '', workDesc: '',
    name: '', relationship: null, mobile: '', address: '',
    birthdayMonth: '', company: '', jobTitle: '', isPrimary: null,
  })
  if (!row) return
  if (props.kind === 'education') {
    const r = row as EducationRow
    Object.assign(form, {
      school: r.school, education: r.education, degree: r.degree,
      enrollmentDate: r.enrollmentDate, graduationDate: r.graduationDate, major: r.major,
    })
  } else if (props.kind === 'work') {
    const r = row as WorkExpRow
    Object.assign(form, {
      companyName: r.companyName, departmentName: r.departmentName, positionName: r.positionName,
      startDate: r.startDate, endDate: r.endDate, workDesc: r.workDesc,
    })
  } else {
    const r = row as ContactRow
    Object.assign(form, {
      name: r.name, relationship: r.relationship, mobile: r.mobile, address: r.address,
      birthdayMonth: r.birthdayMonth, company: r.company, jobTitle: r.jobTitle,
      isPrimary: r.isPrimary,
    })
  }
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const label = SUB_ROW_LABELS[props.kind]
  const okMsg = props.row ? `${label}已保存` : `${label}已添加`
  const ok = await submitWithToast(async () => {
    if (props.kind === 'education') {
      if (!form.school.trim()) throw new Error('院校名称为必填')
      await saveEducation({
        employeeId: props.employeeId, id: props.row?.id, school: form.school,
        education: form.education, enrollmentDate: form.enrollmentDate,
        graduationDate: form.graduationDate, major: form.major, degree: form.degree,
      })
    } else if (props.kind === 'work') {
      if (!form.companyName.trim()) throw new Error('公司名称为必填')
      await saveWorkExp({
        employeeId: props.employeeId, id: props.row?.id, companyName: form.companyName,
        departmentName: form.departmentName, positionName: form.positionName,
        startDate: form.startDate, endDate: form.endDate, workDesc: form.workDesc,
      })
    } else if (props.kind === 'emergency') {
      if (!form.name.trim()) throw new Error('姓名为必填')
      await saveEmergency({
        employeeId: props.employeeId, id: props.row?.id, name: form.name,
        relationship: form.relationship, mobile: form.mobile, address: form.address,
        isPrimary: form.isPrimary,
      })
    } else {
      if (!form.name.trim()) throw new Error('姓名为必填')
      await saveFamily({
        employeeId: props.employeeId, id: props.row?.id, name: form.name,
        relationship: form.relationship, mobile: form.mobile, address: form.address,
        birthdayMonth: form.birthdayMonth, company: form.company, jobTitle: form.jobTitle,
      })
    }
  }, okMsg)
  busy.value = false
  if (!ok) return
  emit('saved')
  open.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="hr"
    :title="(props.row ? '编辑' : '添加') + SUB_ROW_LABELS[props.kind]"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3.5">
        <!-- 教育经历 -->
        <template v-if="props.kind === 'education'">
          <OaFormField
            label="毕业院校"
            required
          >
            <input
              v-model="form.school"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
              placeholder="如 浙江大学"
            >
          </OaFormField>
          <div class="grid grid-cols-2 gap-3">
            <OaFormField label="学历">
              <OaSelect
                class="w-full"
                size="md"
                :options="educationSelectOpts"
                :model-value="String(form.education ?? '')"
                @update:model-value="onEducation"
              />
            </OaFormField>
            <OaFormField label="学位">
              <OaSelect
                class="w-full"
                size="md"
                :options="degreeSelectOpts"
                :model-value="String(form.degree ?? '')"
                @update:model-value="onDegree"
              />
            </OaFormField>
            <OaFormField label="入学时间">
              <OaDateField
                v-model="form.enrollmentDate"
                class="h-9 w-full text-[13px]"
              />
            </OaFormField>
            <OaFormField label="毕业时间">
              <OaDateField
                v-model="form.graduationDate"
                class="h-9 w-full text-[13px]"
              />
            </OaFormField>
          </div>
          <OaFormField label="专业">
            <input
              v-model="form.major"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
            >
          </OaFormField>
        </template>

        <!-- 工作经历 -->
        <template v-else-if="props.kind === 'work'">
          <OaFormField
            label="前公司"
            required
          >
            <input
              v-model="form.companyName"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
            >
          </OaFormField>
          <div class="grid grid-cols-2 gap-3">
            <OaFormField label="前公司部门">
              <input
                v-model="form.departmentName"
                class="inp h-9 w-full text-[13px]"
                maxlength="100"
              >
            </OaFormField>
            <OaFormField label="前公司职位">
              <input
                v-model="form.positionName"
                class="inp h-9 w-full text-[13px]"
                maxlength="100"
              >
            </OaFormField>
            <OaFormField label="开始日期">
              <OaDateField
                v-model="form.startDate"
                class="h-9 w-full text-[13px]"
              />
            </OaFormField>
            <OaFormField label="结束日期">
              <OaDateField
                v-model="form.endDate"
                class="h-9 w-full text-[13px]"
              />
            </OaFormField>
          </div>
          <OaFormField label="工作描述">
            <OaTextarea
              v-model="form.workDesc"
              maxlength="500"
            />
          </OaFormField>
        </template>

        <!-- 紧急联系人 / 家庭成员 (字段同形, 落库键不同: contactName / memberName 由 data 层折) -->
        <template v-else>
          <OaFormField
            label="姓名"
            required
          >
            <input
              v-model="form.name"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
            >
          </OaFormField>
          <OaFormField label="与本人关系">
            <OaSelect
              class="w-full"
              size="md"
              :options="relationshipSelectOpts"
              :model-value="String(form.relationship ?? '')"
              @update:model-value="onRelationship"
            />
          </OaFormField>
          <OaFormField label="联系电话">
            <input
              v-model="form.mobile"
              class="inp h-9 w-full text-[13px]"
              maxlength="20"
            >
          </OaFormField>
          <OaFormField
            v-if="props.kind === 'family'"
            label="出生年月"
          >
            <OaDateField
              v-model="form.birthdayMonth"
              kind="month"
              class="h-9 w-full text-[13px]"
            />
          </OaFormField>
          <OaFormField
            v-if="props.kind === 'family'"
            label="工作单位"
          >
            <input
              v-model="form.company"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
            >
          </OaFormField>
          <OaFormField
            v-if="props.kind === 'family'"
            label="任职职位"
          >
            <input
              v-model="form.jobTitle"
              class="inp h-9 w-full text-[13px]"
              maxlength="100"
            >
          </OaFormField>
          <OaFormField
            v-if="props.kind === 'emergency'"
            label="是否主要联系人"
          >
            <OaSelect
              class="w-full"
              size="md"
              :options="primarySelectOpts"
              :model-value="form.isPrimary === null ? '' : String(form.isPrimary)"
              @update:model-value="onPrimary"
            />
          </OaFormField>
          <OaFormField label="住址">
            <input
              v-model="form.address"
              class="inp h-9 w-full text-[13px]"
              maxlength="200"
            >
          </OaFormField>
        </template>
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
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
