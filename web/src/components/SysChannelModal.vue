<script setup lang="ts">
// 新增推送渠道弹窗 — 对照 docs/shots/ref-system-new-channel.png
// 渠道名称必填+查重; 类型4选默认 Webhook; 初始状态默认停用 (原站文案: 配好之后再打开)
// 写路径统一走 data/system 的 createChannel: mock 轨本地 push, 接后端轨 await /api/system/channelCreate
import { nextTick, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { CHANNEL_TYPES, createChannel } from '@/data/system'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const form = reactive({ name: '', type: 'Webhook', note: '', enabled: false })
const err = ref('')
const saving = ref(false)
const nameInp = ref<HTMLInputElement | null>(null)
const { isDirty } = useFormDirty(form, () => props.open)

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 类型词面即值直接吃常量; 初始状态布尔档
// String 入 / 'true' 判等出桥接 (OaSelect 值域 string, 词面照原 option)
const typeSelectOpts = [...CHANNEL_TYPES]
const enabledSelectOpts = [
  { v: 'false', t: '停用' },
  { v: 'true', t: '启用' },
]
function onEnabled(v: string): void { form.enabled = v === 'true' }

watch(() => props.open, (o) => {
  if (o) {
    Object.assign(form, { name: '', type: 'Webhook', note: '', enabled: false })
    err.value = ''
  }
})

async function save(): Promise<void> {
  if (saving.value) return
  err.value = ''
  // 必填前置: 行内红字保留 + 一句 toast err + 聚焦首错 (T2 样板; 数据层「渠道名称必填」兜底同文)
  if (!form.name.trim()) {
    err.value = '请填写：渠道名称'
    toast(err.value, 'err')
    nextTick(() => nameInp.value?.focus())
    return
  }
  saving.value = true
  try {
    await createChannel({
      name: form.name,
      type: form.type,
      note: form.note,
      enabled: form.enabled,
    })
    toast('推送渠道已创建')
    emit('saved')
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
    toast(err.value, 'err')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    title="新增推送渠道"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <div class="mt-5 grid grid-cols-2 gap-4">
      <div>
        <label class="text-[12.5px] font-semibold text-ink-2">渠道名称 <span class="text-down">*</span></label>
        <input
          ref="nameInp"
          v-model="form.name"
          class="inp mt-1.5 h-9 w-full text-[13px]"
          placeholder="如 钉钉"
        >
      </div>
      <div>
        <label class="text-[12.5px] font-semibold text-ink-2">类型 <span class="text-down">*</span></label>
        <OaSelect
          v-model="form.type"
          class="w-full"
          size="md"
          :options="typeSelectOpts"
        />
      </div>
    </div>
    <div class="mt-4">
      <label class="text-[12.5px] font-semibold text-ink-2">用途说明</label>
      <input
        v-model="form.note"
        class="inp mt-1.5 h-9 w-full text-[13px]"
        placeholder="如 验收/结算通知"
      >
    </div>
    <div class="mt-4">
      <label class="text-[12.5px] font-semibold text-ink-2">初始状态</label>
      <OaSelect
        class="iw-m"
        size="md"
        :options="enabledSelectOpts"
        :model-value="String(form.enabled)"
        @update:model-value="onEnabled"
      />
    </div>
    <div
      v-if="err"
      class="mt-3 text-[12.5px] font-semibold text-down"
    >
      {{ err }}
    </div>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="saving"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> {{ saving ? '提交中…' : '确定' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
