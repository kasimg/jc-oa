<script setup lang="ts">
// 职级分组新增弹窗 — 分组必须挂在某个通道下; 同通道内名称唯一 (ORG-1017 原句上屏)。
// 校验 (2026-11-14 表单校验补齐刀③): 名称必填前端先拦 (字段旁红字 + 聚焦), 照后端 @NotBlank 同源;
// 所属通道 (@NotBlank) 不另加闸 —— 保存钮已有 :disabled="!form.supChannelId", 空值到不了提交。
import { computed, nextTick, reactive, ref, shallowRef, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { ORG_JOB_CHANNELS, saveJobGroup } from '@/data/org'
import { isReqLen } from '@/biz/validators'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时预设的通道 (从通道行「新增分组」进来) */
  presetChannelId?: string
}>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive({ name: '', supChannelId: '' })
const { isDirty } = useFormDirty(form, open)
/** 字段级红字闸: 存错字段键, 空串 = 通过; 照 OrgDeptModal 先例 */
const formErr = shallowRef('')
const nameInp = shallowRef<HTMLInputElement | null>(null)

// 所属通道换装 OaSelect (2026-11-05 全仓统一刀): 原 <option value="" disabled> 是「未选」占位
// 而非可选空值, 故不加空值槽改 placeholder; 保存钮 !supChannelId 判据不动
const channelSelectOpts = computed(() => ORG_JOB_CHANNELS.map((c) => ({ v: c.id, t: c.name })))

watch(open, (isOpen) => {
  if (!isOpen) return
  form.name = ''
  form.supChannelId = props.presetChannelId || ORG_JOB_CHANNELS[0]?.id || ''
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
    () => saveJobGroup(form.name, form.supChannelId),
    '职级分组已新建',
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
    title="新增职级分组"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">所属通道<span class="text-down">*</span></label>
        <OaSelect
          v-model="form.supChannelId"
          class="w-full"
          size="md"
          :options="channelSelectOpts"
          placeholder="请选择通道"
        />
        <p
          v-if="!ORG_JOB_CHANNELS.length"
          class="mt-1 text-[11.5px] text-warn"
        >
          还没有通道
        </p>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">分组名称<span class="text-down">*</span></label>
        <input
          ref="nameInp"
          v-model="form.name"
          class="inp h-9 w-full text-[13px]"
          maxlength="50"
          placeholder="如 研发组"
        >
        <p
          v-if="formErr === 'name'"
          class="mt-1 text-[12px] text-down"
        >
          必填
        </p>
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
          :disabled="busy || !form.supChannelId"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
