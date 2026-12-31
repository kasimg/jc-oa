<script setup lang="ts">
// 职级通道新增弹窗 — 原站通道无编辑口, 只有新增/删除; is_group 是「建议开启分组」提示位, 服务端不拦。
// 校验 (2026-11-14 表单校验补齐刀③): 名称必填前端先拦 (字段旁红字 + 聚焦), 照后端 @NotBlank 同源。
import { nextTick, reactive, ref, shallowRef, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { saveJobChannel } from '@/data/org'
import { isReqLen } from '@/biz/validators'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive({ name: '', isGroup: true })
const { isDirty } = useFormDirty(form, open)
/** 字段级红字闸: 存错字段键, 空串 = 通过; 照 OrgDeptModal 先例 */
const formErr = shallowRef('')
const nameInp = shallowRef<HTMLInputElement | null>(null)

watch(open, (isOpen) => {
  if (!isOpen) return
  formErr.value = ''
  form.name = ''
  form.isGroup = true
})

async function save(): Promise<void> {
  if (busy.value) return
  // 必填闸: 与后端 @NotBlank 同源; 超长由输入框 maxlength(50) 拦, 不在此重复判
  formErr.value = isReqLen(form.name) ? '' : 'name'
  if (formErr.value) {
    nextTick(() => nameInp.value?.focus())
    return
  }
  busy.value = true
  if (await submitWithToast(
    () => saveJobChannel(form.name, form.isGroup),
    '职级通道已新建',
  )) {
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
    title="新增职级通道"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3">
        <OaFormField
          label="通道名称"
          required
          :error="formErr === 'name' ? '必填' : ''"
        >
          <input
            ref="nameInp"
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
            maxlength="50"
            placeholder="如 技术通道"
          >
        </OaFormField>
        <label class="flex cursor-pointer items-center gap-2 text-[12.5px] text-ink">
          <input
            v-model="form.isGroup"
            class="h-4 w-4 accent-accent"
            type="checkbox"
          >
          该通道需要分组（通道内再分小组）
        </label>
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
