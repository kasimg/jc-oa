<script setup lang="ts">
// 职务新增弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 职务是扁平字典: 仅名称必填, 编号/描述/胜任能力可空; 重名不拦 (去重走合并), 业务规则仍由后端裁决。
// 校验 (2026-11-14 表单校验补齐刀③): 名称必填前端先拦 (字段旁红字 + 聚焦), 照后端 @NotBlank 同源。
import { nextTick, reactive, ref, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { addJobPosition, type OrgJobPositionForm } from '@/data/org'
import { isReqLen } from '@/biz/validators'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive<OrgJobPositionForm>({ name: '', serialNo: '', description: '', competence: '' })
const { isDirty } = useFormDirty(form, open)
/** 字段级红字闸: 存错字段键, 空串 = 通过; 照 OrgDeptModal 先例 */
const formErr = shallowRef('')
const nameInp = shallowRef<HTMLInputElement | null>(null)

function reset(): void {
  Object.assign(form, { name: '', serialNo: '', description: '', competence: '' })
  formErr.value = ''
}

function close(): void {
  reset()
  open.value = false
}

async function save(): Promise<void> {
  if (busy.value) return
  // 必填闸: 与后端 @NotBlank 同源; 超长由输入框 maxlength(100) 拦, 不在此重复判
  formErr.value = isReqLen(form.name) ? '' : 'name'
  if (formErr.value) {
    nextTick(() => nameInp.value?.focus())
    return
  }
  busy.value = true
  if (await submitWithToast(() => addJobPosition({ ...form }), '职务已新建')) {
    close()
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    title="新增职务"
    :dirty="isDirty"
    :busy="busy"
    @close="close"
  >
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">职务名称<span class="text-down">*</span></label>
        <input
          ref="nameInp"
          v-model="form.name"
          class="inp h-9 w-full text-[13px]"
          maxlength="100"
          placeholder="如 前端工程师"
        >
        <p
          v-if="formErr === 'name'"
          class="mt-1 text-[12px] text-down"
        >
          必填
        </p>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">职务编号</label>
        <input
          v-model="form.serialNo"
          class="inp h-9 w-full text-[13px]"
          maxlength="50"
          placeholder="可留空"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">职务描述</label>
        <OaTextarea
          v-model="form.description"
          maxlength="500"
          placeholder="一句话说清这个职务做什么，可留空"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">胜任能力</label>
        <OaTextarea
          v-model="form.competence"
          maxlength="500"
          placeholder="岗位胜任力要求，可留空"
        />
      </div>
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="close"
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
