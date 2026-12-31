<script setup lang="ts">
// 待付款记录备注弹窗 — 对照 docs/shots/sync/sync-ref-settle-bill-remark.png 与 diff-R05 §2.21
// 仅财务可编辑、内部角色可见；确定写 payNote + 追加 payNoteLogs
import { ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import type { SettleBill } from '@/data/settles'

const props = defineProps<{ bill: SettleBill | null }>()
const emit = defineEmits<{ close: []; save: [note: string] }>()

const note = ref('')
watch(() => props.bill, (b) => { note.value = b?.payNote ?? '' }, { immediate: true })
const { isDirty } = useFormDirty(() => ({ note: note.value }), () => !!props.bill)
</script>

<template>
  <Drawer
    :open="!!bill"
    size="sm"
    title="待付款记录备注"
    :dirty="isDirty"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ bill?.id }}
    </template>

    <div class="space-y-3">
      <OaModalCard>
        <OaFormField label="备注">
          <OaTextarea
            v-model="note"
            placeholder="填写网银打款备注，如批次安排、到账时间等"
          />
        </OaFormField>
      </OaModalCard>

      <OaModalCard
        v-if="bill?.payNoteLogs.length"
        title="备注变更留痕"
      >
        <div class="pt-0.5">
          <div
            v-for="(l, i) in bill.payNoteLogs"
            :key="i"
            class="relative min-h-[22px] pl-[26px]"
            :class="i < bill.payNoteLogs.length - 1 ? 'pb-[16px]' : ''"
          >
            <span
              v-if="i < bill.payNoteLogs.length - 1"
              class="absolute bottom-[-3px] left-[5px] top-[19px] w-[2px] rounded-[1px] bg-line"
            />
            <span class="absolute left-0 top-[5px] h-3 w-3 rounded-full border-2 border-up bg-panel" />
            <div class="text-[13px] font-semibold text-ink">
              {{ l.from }} → {{ l.to }}
            </div>
            <div class="mt-px text-[12px] text-ink-3">
              {{ l.who }} · {{ l.at }}
            </div>
          </div>
        </div>
      </OaModalCard>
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
          @click="emit('save', note)"
        >
          <Check class="h-3.5 w-3.5" /> 确定
        </button>
      </div>
    </template>
  </Drawer>
</template>
