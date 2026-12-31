<script setup lang="ts">
// 职务合并弹窗 — 源职务 = 当前行, 目标职务从其余行下拉选。
// 后端语义: 目标保留, 源对外消失 (逻辑删); 不迁移任何外部引用。
import { computed, ref, watch } from 'vue'
import { Merge, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { ORG_JOB_POSITIONS, mergeJobPositions, type OrgJobPositionRow } from '@/data/org'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 源职务行; null = 未选 */
  srcRow?: OrgJobPositionRow | null
}>()
const emit = defineEmits<{ merged: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)
const destId = ref('')
const { isDirty } = useFormDirty(() => ({ destId: destId.value }), open)

const destOptions = computed(() => ORG_JOB_POSITIONS.filter((r) => r.id !== props.srcRow?.id))

// 目标职务换装 OaSelect (2026-11-05 全仓统一刀): 原 <option value=""> 非 disabled = 空值槽,
// 词面「请选择目标职务」照原 (保存钮 !destId 判据不动); 候选打字搜索可筛
const destSelectOpts = computed(() => [
  { v: '', t: '请选择目标职务' },
  ...destOptions.value.map((o) => ({ v: o.id, t: `${o.name}${o.serialNo ? `（${o.serialNo}）` : ''}` })),
])

watch(open, (isOpen) => {
  if (isOpen) destId.value = ''
})

async function save(): Promise<void> {
  const src = props.srcRow
  if (!src || busy.value) return
  busy.value = true
  if (await submitWithToast(() => mergeJobPositions(src.id, destId.value), `职务「${src.name}」已并入目标职务`)) {
    emit('merged')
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
    title="合并职务"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="rounded-[10px] border border-warn/30 bg-warn-soft px-3.5 py-2.5 text-[12.5px] leading-[1.8] text-ink-2">
      源职务「{{ srcRow?.name || '—' }}」<strong class="text-down">将被删除</strong>，目标职务保留；此操作不可撤销。
    </div>
    <OaModalCard>
      <div class="space-y-3">
        <OaFormField label="源职务">
          <input
            class="inp h-9 w-full text-[13px]"
            :value="srcRow ? `${srcRow.name}${srcRow.serialNo ? `（${srcRow.serialNo}）` : ''}` : '—'"
            disabled
          >
        </OaFormField>
        <OaFormField
          label="目标职务"
          required
        >
          <OaSelect
            v-model="destId"
            class="w-full"
            size="md"
            :options="destSelectOpts"
          />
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
          class="btn danger"
          :disabled="busy || !destId"
          @click="save"
        >
          <Merge class="h-3.5 w-3.5" /> {{ busy ? '合并中…' : '确认合并' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
