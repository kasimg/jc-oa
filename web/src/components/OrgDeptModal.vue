<script setup lang="ts">
// 部门新增/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 字段面照 DepartmentSaveRequest 全量: 名称/编码/类型/简称/职能/描述/备注/虚拟组织/负责人/启用日期/排序;
// 旧 code 键已摘除, 只传 serialNo。
// 校验两层 (2026-11-14 表单校验补齐刀③): 必填/最短长度前端先拦 (字段旁红字 + 聚焦首错);
// 编码重复、换父成环等查库/业务规则仍由后端原句上屏。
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
  ORG_ORG_TYPES, deptParentOptions, ensureOrgBoot, findDept, saveDepartment, type OrgDeptForm,
} from '@/data/org'
import { isReqLen } from '@/biz/validators'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 打开时的编辑对象 id; 空串 = 新增 */
  editId?: string
  /** 新增模式预置的上级部门 id (编辑模式以部门自身 parentId 为准) */
  parentId?: string
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
/** 字段级红字闸 (2026-11-14): 存错字段键, 空串 = 通过; 照 AssetFormModal 先例 */
const formErr = shallowRef('')
const nameInp = shallowRef<HTMLInputElement | null>(null)
const secBasicOpen = ref(true)
const secDescOpen = ref(true)
const secMetaOpen = ref(true)
const modalVal = useModalValidationContext()

const EMPTY_FORM: OrgDeptForm = {
  id: '',
  parentId: '',
  name: '',
  serialNo: '',
  category: 2,
  shortName: '',
  ability: '',
  description: '',
  remark: '',
  isVirtual: false,
  openDate: '',
  leaderName: '',
  branchLeaderName: '',
  sort: 0,
}
const form = reactive<OrgDeptForm>({ ...EMPTY_FORM })
const { isDirty } = useFormDirty(form, open)

// 类型缺省取字典的 isDefault 项 (后端字典 = 部门), 字典未到手时回落 typeKey 2
const defaultCategory = computed<number>(() => ORG_ORG_TYPES.find((t) => t.isDefault)?.typeKey ?? 2)

// 上级候选: 编辑时把自身整支排除 (防挂到自己下级, ORG-1006 的前端预筛); OaSelect 选项带空值槽 (根节点)
const parentOptions = computed(() => [
  { v: '', t: '（根节点 · 顶层）' },
  ...deptParentOptions(props.editId ? findDept(props.editId) : null).map((o) => ({ v: o.id, t: o.label })),
])

// 组织类型换装 OaSelect (2026-11-05 全仓统一刀): 数字 typeKey 桥接 = String 入 / Number 出, 词面照原
const categorySelectOpts = ORG_ORG_TYPES.map((t) => ({ v: String(t.typeKey), t: t.name }))
function onCategory(v: string): void {
  form.category = Number(v)
}

watch([open, () => props.editId, () => props.parentId], ([isOpen]) => {
  if (!isOpen) return
  formErr.value = ''
  modalVal?.clearFirstError()
  secBasicOpen.value = true
  secDescOpen.value = true
  secMetaOpen.value = true
  void ensureOrgBoot()
  const node = props.editId ? findDept(props.editId) : null
  if (node) {
    Object.assign(form, {
      id: node.id,
      parentId: node.parentId,
      name: node.name,
      serialNo: node.serialNo,
      category: node.category || defaultCategory.value,
      shortName: node.shortName,
      ability: node.ability,
      description: node.description,
      remark: node.remark,
      isVirtual: node.isVirtual,
      openDate: node.openDate || todayText(),
      leaderName: node.leaderName,
      branchLeaderName: node.branchLeaderName,
      sort: node.sort,
    })
  } else {
    Object.assign(form, {
      ...EMPTY_FORM,
      parentId: props.parentId ?? '',
      category: defaultCategory.value,
      openDate: todayText(),
    })
  }
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  // 必填 + 最短长度闸 (2026-11-14 表单校验补齐): 与后端 @NotBlank + @Size(2,100) 同源;
  // 超长由输入框 maxlength 拦, 不在此重复判。唯一/成环等业务规则仍由后端裁决走 toast。
  formErr.value = isReqLen(form.name, 2) ? '' : 'name'
  if (formErr.value) {
    secBasicOpen.value = true
    await modalVal?.focusFirstError()
    nextTick(() => nameInp.value?.focus())
    return
  }
  modalVal?.clearFirstError()
  busy.value = true
  const okMsg = form.id ? '部门已保存' : '部门已新建'
  if (await submitWithToast(() => saveDepartment({ ...form }), okMsg)) {
    emit('saved')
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
    :title="form.id ? '编辑部门' : '新增部门'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard
      v-model:expanded="secBasicOpen"
      title="基本资料"
      :error-count="formErr === 'name' ? 1 : 0"
    >
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          label="部门名称"
          required
          span="full"
          :error="formErr === 'name' ? '必填，至少 2 个字' : ''"
        >
          <input
            ref="nameInp"
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="100"
            placeholder="如 技术部"
          >
        </OaFormField>
        <OaFormField label="上级部门">
          <OaSelect
            v-model="form.parentId"
            class="w-full"
            size="md"
            :disabled="!form.id && !!parentId"
            :options="parentOptions"
          />
        </OaFormField>
        <OaFormField label="组织类型">
          <OaSelect
            class="w-full"
            size="md"
            :options="categorySelectOpts"
            :model-value="String(form.category)"
            @update:model-value="onCategory"
          />
        </OaFormField>
        <OaFormField label="组织编码">
          <input
            v-model="form.serialNo"
            class="inp h-9 w-full text-[13px]"
            maxlength="30"
            placeholder="可留空，如 TECH"
          >
        </OaFormField>
        <OaFormField label="组织简称">
          <input
            v-model="form.shortName"
            class="inp h-9 w-full text-[13px]"
            maxlength="15"
            placeholder="2~15 字，可留空"
          >
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secDescOpen"
      title="职能与说明"
    >
      <div class="space-y-3">
        <OaFormField label="组织职能">
          <OaTextarea
            v-model="form.ability"
            maxlength="500"
            placeholder="这个组织负责什么，最多 500 字"
          />
        </OaFormField>
        <OaFormField label="组织描述">
          <OaTextarea
            v-model="form.description"
            maxlength="500"
            placeholder="补充说明，最多 500 字"
          />
        </OaFormField>
        <OaFormField label="备注">
          <input
            v-model="form.remark"
            class="inp h-9 w-full text-[13px]"
            maxlength="200"
            placeholder="最多 200 字，可留空"
          >
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secMetaOpen"
      title="负责人与排序"
    >
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField label="负责人">
          <input
            v-model="form.leaderName"
            class="inp h-9 w-full text-[13px]"
            maxlength="50"
            placeholder="姓名文本"
          >
        </OaFormField>
        <OaFormField label="分管领导">
          <input
            v-model="form.branchLeaderName"
            class="inp h-9 w-full text-[13px]"
            maxlength="50"
            placeholder="姓名文本"
          >
        </OaFormField>
        <OaFormField label="启用日期">
          <OaDateField
            v-model="form.openDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField label="排序值">
          <input
            v-model.number="form.sort"
            class="inp h-9 w-full text-[13px]"
            type="number"
          >
        </OaFormField>
        <div class="col-span-full">
          <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink-2">
            <input
              v-model="form.isVirtual"
              type="checkbox"
              class="h-4 w-4 accent-accent"
            >
            虚拟组织（如项目组/临时协作组）
          </label>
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
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
