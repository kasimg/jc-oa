<script setup lang="ts">
// 付款时机参数维护弹窗 — 对照 docs/shots/sync/sync-ref-system-paytiming.png
// 阈值下线后仅剩「期望完成日」可配; 保存写 data/system 的 PAY_TIMING (纯 mock 单源)
import { nextTick, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { PAY_TIMING, savePayTiming } from '@/data/system'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const day = ref(PAY_TIMING.expectedDay)
const err = ref('')
const { isDirty } = useFormDirty(() => ({ day: day.value }), () => props.open)
const dayInp = ref<HTMLInputElement | null>(null)

watch(() => props.open, (o) => {
  if (o) {
    day.value = PAY_TIMING.expectedDay
    err.value = ''
  }
})

async function save(): Promise<void> {
  err.value = ''
  // 必填前置: 行内红字保留 + 一句 toast err + 聚焦 (T2 样板; 1~31 整数判定仍在数据层 settleParamsNext 单源)
  if (String(day.value).trim() === '') {
    err.value = '请填写：期望完成日'
    toast(err.value, 'err')
    nextTick(() => dayInp.value?.focus())
    return
  }
  try {
    await savePayTiming(Number(day.value))
    toast('付款时机已保存')
    emit('saved')
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
    toast(err.value, 'err')
  }
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    title="维护付款时机参数"
    :dirty="isDirty"
    @close="emit('close')"
  >
    <div class="mt-5">
      <label class="text-[12.5px] font-semibold text-ink-2">期望完成日 <span class="text-down">*</span></label>
      <input
        ref="dayInp"
        v-model="day"
        type="number"
        min="1"
        max="31"
        class="inp mt-1.5 h-9 w-full text-[13px]"
      >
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
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> 确定
        </button>
      </div>
    </template>
  </Drawer>
</template>
