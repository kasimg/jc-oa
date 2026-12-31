<script setup lang="ts">
// 岗位新增/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 字段面照原站 job_title/info 行全集: 名称必填, 编号/别名/类别/部门/职责/学历/任职要求/三标记/
// 三档职级/汇报关系文本/备注/启用日期; 保存前由 data 层走 valid-exist-name 查重
// (编辑态排除自身), 重名与编号重复 (ORG-1022) 等拒因全部原句上屏。
// 结构化的汇报关系与多选职级范围在列表的专用抽屉里维护, 本弹窗只带文本快照字段。
// 对应系统角色 (2026-11-04): 编辑态内嵌角色下拉, 保存链在岗位本体后追加 savePositionRole;
// 仅写闸 org.position.role 可见可选 (与列表行按钮同词), 字段未改动则不触碰既有映射。
import { computed, nextTick, reactive, ref, shallowRef, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useModalValidationContext } from '@/composables/useModalForm'
import {
  categoryFlatOptions, deptParentOptions, jobLevelOptions, savePosition, savePositionRole,
  type OrgPositionForm, type OrgPositionRow,
} from '@/data/org'
import { ensureSysadmin, SYS_ROLES } from '@/data/sysadmin'
import { isReqLen } from '@/biz/validators'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'
import { PT } from '@/permPoints'

const props = defineProps<{
  /** 打开时的编辑对象行; null = 新增 */
  editRow?: OrgPositionRow | null
  /** 新增模式预置的所属部门 id (编辑模式以行自身 departmentId 为准) */
  presetDepartmentId?: string
}>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ saved: [] }>()
const busy = ref(false)
/** 字段级红字闸 (2026-11-14): 存错字段键, 空串 = 通过; 照 OrgDeptModal 先例 */
const formErr = shallowRef('')
const nameInp = shallowRef<HTMLInputElement | null>(null)
const secBasicOpen = ref(true)
const secDutyOpen = ref(true)
const secAttrOpen = ref(true)
const secRoleOpen = ref(true)
const secLevelOpen = ref(true)
const secReportOpen = ref(true)
const modalVal = useModalValidationContext()
/** 岗位联动角色选项 (通用单选下拉 OaSelect): 空值槽 = 显式清空映射, 其余 值=角色码/标签=角色名 */
const roleOptions = computed(() => [
  { v: '', t: '清空映射（不联动）' },
  ...SYS_ROLES.map((r) => ({ v: r.code, t: r.name })),
])

function emptyForm(): OrgPositionForm {
  return {
    id: '', name: '', jobTitleNumber: '', alias: '', jobTitleGroupId: '', departmentId: '',
    duty: '', educationRequirement: '', jobTitleRequirement: '',
    isManagement: false, isKeyRole: false, isDeveloper: false,
    defaultJobLevelId: '', jobLevelTopId: '', jobLevelFloorId: '',
    parentJobTitleText: '', childrenJobTitleText: '', remark: '', openDate: todayText(),
  }
}
const form = reactive<OrgPositionForm>(emptyForm())

// computed: 类别/部门/职级在弹窗开着时被别的写动作改过也即时可见
const categoryOptions = computed(() => categoryFlatOptions())
const departmentOptions = computed(() => deptParentOptions())
const levelOptions = computed(() => jobLevelOptions())

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 模型仍是 string, 原 <option value=""> 非 disabled
// = 空值槽语义, 头部保留 {v:'',t:原词面} (未归类/未挂组织/未设), 值域不动
const categorySelectOpts = computed(() => [
  { v: '', t: '（未归类）' },
  ...categoryOptions.value.map((o) => ({ v: o.id, t: o.label })),
])
const departmentSelectOpts = computed(() => [
  { v: '', t: '（未挂组织）' },
  ...departmentOptions.value.map((o) => ({ v: o.id, t: o.label })),
])
const levelSelectOpts = computed(() => [
  { v: '', t: '未设' },
  ...levelOptions.value.map((o) => ({ v: o.id, t: o.label })),
])

// 对应系统角色: 打开时按 postRoleName 反查 roleKey 回显; 未改动不触碰映射, 显式清空才发 null
const auth = useAuthStore()
const canMaintainPostRole = computed(() => auth.hasPoint(PT['org.position.role']))
const roleKey = shallowRef('')
let roleKeyAtOpen = ''
const { isDirty, refill } = useFormDirty(() => ({ ...form, roleKey: roleKey.value }), open)
function syncRoleEcho(row: OrgPositionRow): void {
  void ensureSysadmin().then(() => {
    if (props.editRow?.id !== row.id) return
    refill(() => {
      roleKey.value = SYS_ROLES.find((r) => r.name === row.postRoleName)?.code ?? ''
      roleKeyAtOpen = roleKey.value
    })
  })
}

watch([() => props.editRow, () => props.presetDepartmentId, open], ([row]) => {
  formErr.value = ''
  modalVal?.clearFirstError()
  secBasicOpen.value = true
  secDutyOpen.value = true
  secAttrOpen.value = true
  secRoleOpen.value = true
  secLevelOpen.value = true
  secReportOpen.value = true
  roleKey.value = ''
  roleKeyAtOpen = ''
  if (row) {
    syncRoleEcho(row)
    Object.assign(form, {
      id: row.id,
      name: row.name,
      jobTitleNumber: row.jobTitleNumber,
      alias: row.alias,
      jobTitleGroupId: row.jobTitleGroupId,
      departmentId: row.departmentId,
      duty: row.duty,
      educationRequirement: row.educationRequirement,
      jobTitleRequirement: row.jobTitleRequirement,
      isManagement: row.isManagement,
      isKeyRole: row.isKeyRole,
      isDeveloper: row.isDeveloper,
      defaultJobLevelId: row.defaultJobLevelId,
      jobLevelTopId: row.jobLevelTopId,
      jobLevelFloorId: row.jobLevelFloorId,
      parentJobTitleText: row.parentJobTitleText,
      childrenJobTitleText: row.childrenJobTitleText,
      remark: row.remark,
      openDate: row.openDate || todayText(),
    })
  } else {
    Object.assign(form, emptyForm(), { departmentId: props.presetDepartmentId ?? '' })
  }
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  // 必填闸 (2026-11-14 表单校验补齐): 与后端 PositionSaveRequest name @NotBlank 同源;
  // 超长由 maxlength 拦; 重名/编号重复等查库规则仍由后端原句上屏。
  formErr.value = isReqLen(form.name) ? '' : 'name'
  if (formErr.value) {
    secBasicOpen.value = true
    await modalVal?.focusFirstError()
    nextTick(() => nameInp.value?.focus())
    return
  }
  modalVal?.clearFirstError()
  busy.value = true
  const okMsg = form.id ? '岗位已保存' : '岗位已新建'
  const row = props.editRow
  const roleChanged = canMaintainPostRole.value && !!row && roleKey.value !== roleKeyAtOpen
  if (await submitWithToast(async () => {
    await savePosition({ ...form })
    if (roleChanged) await savePositionRole(row.id, roleKey.value || null)
  }, okMsg)) {
    open.value = false
    emit('saved')
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="hr"
    :title="form.id ? '编辑岗位' : '新增岗位'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard
      v-model:expanded="secBasicOpen"
      title="基本信息"
      :error-count="formErr === 'name' ? 1 : 0"
    >
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          label="岗位名称"
          required
          span="full"
          :error="formErr === 'name' ? '必填' : ''"
        >
          <input
            ref="nameInp"
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="100"
            placeholder="如 后端开发工程师"
          >
        </OaFormField>
        <OaFormField label="岗位编号">
          <input
            v-model="form.jobTitleNumber"
            class="inp h-9 w-full text-[13px]"
            maxlength="30"
            placeholder="如 BE-DEV"
          >
        </OaFormField>
        <OaFormField label="岗位别名">
          <input
            v-model="form.alias"
            class="inp h-9 w-full text-[13px]"
            maxlength="100"
            placeholder="可留空"
          >
        </OaFormField>
        <OaFormField label="岗位类别">
          <OaSelect
            v-model="form.jobTitleGroupId"
            class="w-full"
            size="md"
            :options="categorySelectOpts"
          />
        </OaFormField>
        <OaFormField label="所属部门">
          <OaSelect
            v-model="form.departmentId"
            class="w-full"
            size="md"
            :disabled="!form.id && !!presetDepartmentId"
            :options="departmentSelectOpts"
          />
        </OaFormField>
        <OaFormField label="启用日期">
          <OaDateField
            v-model="form.openDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secDutyOpen"
      title="职责与要求"
    >
      <div class="space-y-3">
        <OaFormField label="岗位职责">
          <OaTextarea
            v-model="form.duty"
            maxlength="500"
            placeholder="一句话说清这个岗位负责什么"
          />
        </OaFormField>
        <OaFormField label="学历要求">
          <input
            v-model="form.educationRequirement"
            class="inp h-9 w-full text-[13px]"
            maxlength="200"
            placeholder="如 本科及以上，可留空"
          >
        </OaFormField>
        <OaFormField label="任职要求">
          <OaTextarea
            v-model="form.jobTitleRequirement"
            maxlength="1000"
            placeholder="经验、技能、证书等要求，可留空"
          />
        </OaFormField>
        <OaFormField label="备注">
          <OaTextarea
            v-model="form.remark"
            maxlength="500"
            placeholder="可留空"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secAttrOpen"
      title="岗位属性"
    >
      <div class="flex flex-wrap gap-5">
        <label class="flex items-center gap-2 text-[12.5px] text-ink-2">
          <input
            v-model="form.isManagement"
            type="checkbox"
            class="h-4 w-4 accent-accent"
          >
          管理岗
        </label>
        <label class="flex items-center gap-2 text-[12.5px] text-ink-2">
          <input
            v-model="form.isKeyRole"
            type="checkbox"
            class="h-4 w-4 accent-accent"
          >
          关键岗
        </label>
        <label class="flex items-center gap-2 text-[12.5px] text-ink-2">
          <input
            v-model="form.isDeveloper"
            type="checkbox"
            class="h-4 w-4 accent-accent"
          >
          研发岗
        </label>
      </div>
    </OaModalCard>

    <OaModalCard
      v-if="canMaintainPostRole"
      v-model:expanded="secRoleOpen"
      title="对应系统角色"
    >
      <OaFormField
        label="岗位联动角色"
        :hint="form.id ? '绑定账号、花名册编辑、异动确认时按此岗位自动为员工账号赋予对应角色。' : '岗位保存后可设置对应角色。'"
      >
        <OaSelect
          v-model="roleKey"
          class="w-full"
          size="md"
          :disabled="!form.id"
          :options="roleOptions"
          placeholder="打字搜索角色"
        />
      </OaFormField>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secLevelOpen"
      title="职级范围"
    >
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-3">
        <OaFormField label="默认职级">
          <OaSelect
            v-model="form.defaultJobLevelId"
            class="w-full"
            size="md"
            :options="levelSelectOpts"
          />
        </OaFormField>
        <OaFormField label="最高职级">
          <OaSelect
            v-model="form.jobLevelTopId"
            class="w-full"
            size="md"
            :options="levelSelectOpts"
          />
        </OaFormField>
        <OaFormField label="最低职级">
          <OaSelect
            v-model="form.jobLevelFloorId"
            class="w-full"
            size="md"
            :options="levelSelectOpts"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secReportOpen"
      title="汇报关系文本"
    >
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField label="上级岗位（文本）">
          <input
            v-model="form.parentJobTitleText"
            class="inp h-9 w-full text-[13px]"
            maxlength="1000"
            placeholder="可留空"
          >
        </OaFormField>
        <OaFormField label="下级岗位（文本）">
          <input
            v-model="form.childrenJobTitleText"
            class="inp h-9 w-full text-[13px]"
            maxlength="1000"
            placeholder="可留空"
          >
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
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
