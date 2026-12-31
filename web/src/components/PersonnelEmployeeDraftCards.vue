<script lang="ts">
export interface EducationDraft {
  school: string
  education: number | null
  enrollmentDate: string
  graduationDate: string
  major: string
  degree: number | null
}

export interface WorkExpDraft {
  companyName: string
  departmentName: string
  positionName: string
  startDate: string
  endDate: string
  workDesc: string
}

export interface ContactDraft {
  name: string
  relationship: number | null
  mobile: string
  address: string
}
</script>

<script setup lang="ts">
import { Plus, X } from 'lucide-vue-next'
import OaDateField from '@/components/OaDateField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { DEGREE_OPTIONS, RELATIONSHIP_OPTIONS } from '@/data/personnelDetail'
import { EDUCATION_OPTIONS } from '@/data/personnelRoster'

export type DraftKind = 'education' | 'workExp' | 'emergency' | 'family'

defineProps<{
  educations: EducationDraft[]
  workExps: WorkExpDraft[]
  emergencies: ContactDraft[]
  families: ContactDraft[]
}>()

const emit = defineEmits<{
  add: [kind: DraftKind]
  remove: [kind: DraftKind, index: number]
  updateSelect: [kind: 'education' | 'emergency' | 'family', index: number, field: 'education' | 'degree' | 'relationship', value: number | null]
}>()

const numToV = (n: number | null): string => (n === null ? '' : String(n))
const educationOpts = [{ v: '', t: '学历' }, ...EDUCATION_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))]
const degreeOpts = [{ v: '', t: '学位' }, ...DEGREE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))]
const relationshipOpts = [{ v: '', t: '与本人关系' }, ...RELATIONSHIP_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))]

function onEducation(idx: number, v: string): void { emit('updateSelect', 'education', idx, 'education', v === '' ? null : Number(v)) }
function onDegree(idx: number, v: string): void { emit('updateSelect', 'education', idx, 'degree', v === '' ? null : Number(v)) }
function onRelationship(kind: 'emergency' | 'family', idx: number, v: string): void { emit('updateSelect', kind, idx, 'relationship', v === '' ? null : Number(v)) }

function addEducation(): void { emit('add', 'education') }
function addWorkExp(): void { emit('add', 'workExp') }
function addEmergency(): void { emit('add', 'emergency') }
function addFamily(): void { emit('add', 'family') }
function removeAt(kind: DraftKind, idx: number): void { emit('remove', kind, idx) }
</script>

<template>
  <!-- 教育经历 -->
  <OaModalCard
    title="教育经历"
    :palette-index="2"
  >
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
          @click="removeAt('education', idx)"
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
        @update:model-value="(v) => onEducation(idx, v)"
      />
      <OaSelect
        :model-value="numToV(row.degree)"
        size="md"
        :options="degreeOpts"
        @update:model-value="(v) => onDegree(idx, v)"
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
  </OaModalCard>

  <!-- 工作经历 -->
  <OaModalCard
    title="工作经历"
    :palette-index="3"
  >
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
          @click="removeAt('workExp', idx)"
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
  </OaModalCard>

  <!-- 紧急联系人 -->
  <OaModalCard
    title="紧急联系人"
    :palette-index="4"
  >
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
          @click="removeAt('emergency', idx)"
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
        @update:model-value="(v) => onRelationship('emergency', idx, v)"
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
  </OaModalCard>

  <!-- 家庭成员 -->
  <OaModalCard
    title="家庭成员"
    :palette-index="5"
  >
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
          @click="removeAt('family', idx)"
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
        @update:model-value="(v) => onRelationship('family', idx, v)"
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
  </OaModalCard>
</template>
