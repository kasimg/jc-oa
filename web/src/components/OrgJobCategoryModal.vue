<script setup lang="ts">
// 岗位类别新增/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// editRow 空 = 新增 (parentId 由父层按钮预置, 空 = 根类别); 编码唯一 (ORG-1014) 与换父防环 (ORG-1015)
// 的后端原句经 data 层折 Error 上屏; 上级候选编辑时排除自身整支 (前端预筛, 后端仍兜底)。
// 校验 (2026-11-14 表单校验补齐刀③): 类别名称必填前端先拦 (字段旁红字 + 聚焦), 照后端 @NotBlank 同源;
// 业务规则 (唯一/防环) 仍由后端裁决。
// 契约 (2026-11-15 修): 请求体按 JobCategorySaveRequest 包 groups[], id 非空 = 编辑该行 (后端已补 update 路径)。
import { computed, nextTick, reactive, ref, shallowRef, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { categoryParentOptions, findCategory, saveJobCategory, type OrgJobCategoryForm, type OrgJobCategoryNode } from '@/data/org'
import { isReqLen } from '@/biz/validators'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行; null = 新增 */
  editRow?: OrgJobCategoryNode | null
  /** 新增模式预置的父类别 id (编辑模式以类别自身 parentId 为准) */
  parentId?: string
}>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive<OrgJobCategoryForm>({
  id: '', parentId: '', name: '', code: '', description: '', sort: 0,
})
const { isDirty } = useFormDirty(form, open)
/** 字段级红字闸: 存错字段键, 空串 = 通过; 照 OrgDeptModal 先例 */
const formErr = shallowRef('')
const nameInp = shallowRef<HTMLInputElement | null>(null)

const parentOptions = computed(() =>
  categoryParentOptions(props.editRow ? findCategory(props.editRow.id) : null))

// 上级类别换装 OaSelect (2026-11-05 全仓统一刀): 原 <option value=""> 非 disabled = 空值槽,
// 词面「（根类别 · 顶层）」照原, 模型仍是 string 直接 v-model
const parentSelectOpts = computed(() => [
  { v: '', t: '（根类别 · 顶层）' },
  ...parentOptions.value.map((o) => ({ v: o.id, t: o.label })),
])

// editRow 与 parentId 一并监听: 连续两次「新增子类别」挂点不同时 editRow 恒为 null, 只监听它会留着上一次的父
watch(() => [props.editRow, props.parentId] as const, () => {
  const node = props.editRow
  if (node) {
    Object.assign(form, {
      id: node.id, parentId: node.parentId, name: node.name, code: node.code,
      description: node.description, sort: node.sort,
    })
  } else {
    Object.assign(form, {
      id: '', parentId: props.parentId ?? '', name: '', code: '', description: '', sort: 0,
    })
  }
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  // 必填闸: 与后端 @NotBlank 同源 (无 min, 最短 1 字); 超长由输入框 maxlength(100) 拦, 不在此重复判
  formErr.value = isReqLen(form.name) ? '' : 'name'
  if (formErr.value) {
    nextTick(() => nameInp.value?.focus())
    return
  }
  busy.value = true
  const okMsg = form.id ? '岗位类别已保存' : '岗位类别已新建'
  if (await submitWithToast(() => saveJobCategory({ ...form }), okMsg)) {
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    :title="form.id ? '编辑岗位类别' : '新增岗位类别'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">类别名称<span class="text-down">*</span></label>
        <input
          ref="nameInp"
          v-model="form.name"
          class="inp h-9 w-full text-[13px]"
          maxlength="100"
          placeholder="如 技术类"
        >
        <p
          v-if="formErr === 'name'"
          class="mt-1 text-[12px] text-down"
        >
          必填
        </p>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">类别编码<span class="text-down">*</span></label>
        <input
          v-model="form.code"
          class="inp h-9 w-full text-[13px]"
          maxlength="30"
          placeholder="如 TECH"
          :disabled="!!form.id"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">上级类别</label>
        <OaSelect
          v-model="form.parentId"
          class="w-full"
          size="md"
          :options="parentSelectOpts"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">描述</label>
        <input
          v-model="form.description"
          class="inp h-9 w-full text-[13px]"
          maxlength="500"
          placeholder="可留空"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">排序值</label>
        <input
          v-model.number="form.sort"
          class="inp h-9 w-full text-[13px]"
          type="number"
        >
      </div>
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
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
