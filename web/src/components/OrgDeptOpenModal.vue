<script setup lang="ts">
// 部门还原弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 后端要求 name 与停用前一致: 这里预填且锁死输入, 避免用户改了名再被拒; 启用日期必填默认今天。
import { computed, reactive, ref, watch } from 'vue'
import { RotateCcw, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { openDepartment, type ClosedDeptRow } from '@/data/org'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 回收站行; null = 弹窗未就绪 */
  row?: ClosedDeptRow | null
}>()
const emit = defineEmits<{ restored: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const form = reactive({ openDate: todayText() })
const { isDirty } = useFormDirty(form, open)

/** 停用信息一句话 (含可空原因), 避免模板里拼接产生多余空格 */
const closeSummary = computed<string>(() => {
  const row = props.row
  if (!row) return ''
  const reason = row.closeReason ? `，原因「${row.closeReason}」` : ''
  return `停用日期 ${row.closeDate || '—'}${reason}；原上级 ${row.fullSupDepartmentName || '（顶级）'}。`
})

watch(open, (isOpen) => {
  if (isOpen) form.openDate = todayText()
})

async function save(): Promise<void> {
  const row = props.row
  if (!row || busy.value) return
  busy.value = true
  if (await submitWithToast(
    () => openDepartment(row.id, row.name, form.openDate),
    '部门已还原',
  )) {
    emit('restored')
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
    title="还原部门"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <OaModalCard>
      <div class="space-y-3">
        <OaFormField label="组织名称">
          <input
            :value="row?.name ?? ''"
            class="inp h-9 w-full text-[13px]"
            readonly
          >
        </OaFormField>
        <OaFormField
          label="启用日期"
          required
        >
          <OaDateField
            v-model="form.openDate"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
      </div>
    </OaModalCard>
    <OaModalCard
      tone="accent"
      body-class="px-3.5 py-2.5 text-[12px] leading-[1.7] text-ink-2"
    >
      {{ closeSummary }}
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
          :disabled="busy || !row"
          @click="save"
        >
          <RotateCcw class="h-3.5 w-3.5" /> {{ busy ? '还原中…' : '确认还原' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
