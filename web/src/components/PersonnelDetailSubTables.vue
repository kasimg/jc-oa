<script setup lang="ts">
// 员工详情四类同构子表 (教育经历/工作经历/紧急联系人/家庭成员) — 自 views/personneldetail 整块抽出,
// 纯展示搬移: handler 全留父页, 增/编/删事件上抛 (父页 openSubAdd/openSubEdit/askDelete 接线)。
import { shallowRef } from 'vue'
import { Plus } from 'lucide-vue-next'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import {
  type ContactRow, type EducationRow, type EmployeeFullDetail, type SubRowKind, type WorkExpRow,
} from '@/data/personnelDetail'

defineProps<{ detail: EmployeeFullDetail }>()

// ──── 列表列配置 (OaTable 统一壳, 列表控件统一刀2批2: 四类同构子表前端切片带统一分页;
// 行钮编辑蓝/删除红, 增/编/删事件仍上抛父页) ────

function rowIdOf(r: { id: string }): string {
  return r.id
}

const eduPage = shallowRef(1)
const eduSize = shallowRef(20)
const workPage = shallowRef(1)
const workSize = shallowRef(20)
const emgPage = shallowRef(1)
const emgSize = shallowRef(20)
const famPage = shallowRef(1)
const famSize = shallowRef(20)

type PersonRow = EducationRow | WorkExpRow | ContactRow

/** 每类子表一份列配置 + 一个 act 分派 (kind 定死, 编辑/删除上抛带 kind 与整行) */
function personActs(editK: string, delK: string) {
  return (): OaRowAct[] => [
    { k: editK, t: '编辑', icon: 'pencil' },
    { k: delK, t: '删除', icon: 'trash', danger: true },
  ]
}

function dupText(r: WorkExpRow): string {
  return r.workDesc || '—'
}

const eduCols: OaCol<EducationRow>[] = [
  { key: 'school', title: '毕业院校', strong: true },
  { key: 'educationText', title: '学历', text: (r) => r.educationText || '—' },
  { key: 'degreeText', title: '学位', text: (r) => r.degreeText || '—' },
  { key: 'enrollmentDate', title: '入学', text: (r) => r.enrollmentDate || '—' },
  { key: 'graduationDate', title: '毕业', text: (r) => r.graduationDate || '—' },
  { key: 'major', title: '专业', text: (r) => r.major || '—' },
  { key: 'op', title: '操作', type: 'actions', acts: personActs('edu-edit', 'edu-del') },
]

const workCols: OaCol<WorkExpRow>[] = [
  { key: 'companyName', title: '前公司', strong: true },
  { key: 'departmentName', title: '部门', text: (r) => r.departmentName || '—' },
  { key: 'positionName', title: '职位', text: (r) => r.positionName || '—' },
  { key: 'startDate', title: '开始', text: (r) => r.startDate || '—' },
  { key: 'endDate', title: '结束', text: (r) => r.endDate || '—' },
  { key: 'workDesc', title: '描述', text: dupText, tdClass: 'max-w-[220px] truncate', tip: dupText },
  { key: 'op', title: '操作', type: 'actions', acts: personActs('work-edit', 'work-del') },
]

function primaryText(r: ContactRow): string {
  if (r.isPrimary === true) return '是'
  if (r.isPrimary === false) return '否'
  return '—'
}

const contactCols: OaCol<ContactRow>[] = [
  { key: 'name', title: '姓名', strong: true },
  { key: 'relationshipText', title: '关系', text: (r) => r.relationshipText || '—' },
  { key: 'mobile', title: '电话', text: (r) => r.mobile || '—' },
  { key: 'isPrimary', title: '主要联系人', text: primaryText },
  { key: 'address', title: '住址', text: (r) => r.address || '—', tdClass: 'max-w-[200px] truncate', tip: (r) => r.address },
  { key: 'op', title: '操作', type: 'actions', acts: personActs('emg-edit', 'emg-del') },
]

const familyCols: OaCol<ContactRow>[] = [
  { key: 'name', title: '姓名', strong: true },
  { key: 'relationshipText', title: '关系', text: (r) => r.relationshipText || '—' },
  { key: 'birthdayMonth', title: '出生年月', text: (r) => r.birthdayMonth || '—' },
  { key: 'company', title: '工作单位', text: (r) => r.company || '—' },
  { key: 'jobTitle', title: '任职职位', text: (r) => r.jobTitle || '—' },
  { key: 'mobile', title: '电话', text: (r) => r.mobile || '—' },
  { key: 'address', title: '住址', text: (r) => r.address || '—', tdClass: 'max-w-[200px] truncate', tip: (r) => r.address },
  { key: 'op', title: '操作', type: 'actions', acts: personActs('fam-edit', 'fam-del') },
]

function onAct(kind: SubRowKind): (row: PersonRow, key: string) => void {
  return (row, key) => {
    if (key.endsWith('-edit')) emit('edit', kind, row)
    else emit('del', kind, row)
  }
}

const emit = defineEmits<{
  add: [kind: SubRowKind]
  edit: [kind: SubRowKind, row: EducationRow | WorkExpRow | ContactRow]
  del: [kind: SubRowKind, row: EducationRow | WorkExpRow | ContactRow]
}>()
</script>

<template>
  <!-- 四卡头 (刀5: ToolRow 退役换 div 壳, h3 独行 + 加钮右对齐原样; 四签同构) -->
  <!-- 教育经历 -->
  <section class="card p-4">
    <h3 class="text-[13px] font-bold text-ink">
      教育经历
    </h3>
    <div class="mb-2 flex flex-wrap items-center justify-end gap-2">
      <button
        class="btn xs"
        @click="emit('add', 'education')"
      >
        <Plus class="mr-0.5 h-3 w-3" />添加教育经历
      </button>
    </div>
    <OaTable
      v-model:page="eduPage"
      v-model:page-size="eduSize"
      :cols="eduCols"
      :rows="detail.educations"
      :row-key="rowIdOf"
      empty-text="暂无教育经历"
      @act="onAct('education')"
    />
  </section>

  <!-- 工作经历 -->
  <section class="card p-4">
    <h3 class="text-[13px] font-bold text-ink">
      工作经历
    </h3>
    <div class="mb-2 flex flex-wrap items-center justify-end gap-2">
      <button
        class="btn xs"
        @click="emit('add', 'work')"
      >
        <Plus class="mr-0.5 h-3 w-3" />添加工作经历
      </button>
    </div>
    <OaTable
      v-model:page="workPage"
      v-model:page-size="workSize"
      :cols="workCols"
      :rows="detail.workExps"
      :row-key="rowIdOf"
      empty-text="暂无工作经历"
      @act="onAct('work')"
    />
  </section>

  <!-- 紧急联系人 -->
  <section class="card p-4">
    <h3 class="text-[13px] font-bold text-ink">
      紧急联系人
    </h3>
    <div class="mb-2 flex flex-wrap items-center justify-end gap-2">
      <button
        class="btn xs"
        @click="emit('add', 'emergency')"
      >
        <Plus class="mr-0.5 h-3 w-3" />添加紧急联系人
      </button>
    </div>
    <OaTable
      v-model:page="emgPage"
      v-model:page-size="emgSize"
      :cols="contactCols"
      :rows="detail.emergencies"
      :row-key="rowIdOf"
      empty-text="暂无紧急联系人"
      @act="onAct('emergency')"
    />
  </section>

  <!-- 家庭成员 -->
  <section class="card p-4">
    <h3 class="text-[13px] font-bold text-ink">
      家庭成员
    </h3>
    <div class="mb-2 flex flex-wrap items-center justify-end gap-2">
      <button
        class="btn xs"
        @click="emit('add', 'family')"
      >
        <Plus class="mr-0.5 h-3 w-3" />添加家庭成员
      </button>
    </div>
    <OaTable
      v-model:page="famPage"
      v-model:page-size="famSize"
      :cols="familyCols"
      :rows="detail.families"
      :row-key="rowIdOf"
      empty-text="暂无家庭成员信息"
      @act="onAct('family')"
    />
  </section>
</template>
