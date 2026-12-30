<script setup lang="ts">
// 供应商未开通账号 (提交硬前置): 单钮提示框, 列出全部缺账号供应商
import { computed } from 'vue'
import { AlertTriangle } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import { supName, type SettleApply } from '@/data/settles'

const props = defineProps<{ rows: SettleApply[] | null }>()
const emit = defineEmits<{ close: [] }>()
const names = computed(() => [...new Set(
  (props.rows ?? []).map((r) => r.supplierName || supName(r.sup) || r.sup),
)])
</script>

<template>
  <ConfirmBox
    v-if="rows"
    title="供应商未开通账号"
    ok-text="知道了"
    cancel-text=""
    ok-variant="plain"
    @ok="emit('close')"
  >
    <div class="mt-4 flex items-start gap-2.5 rounded-[10px] border border-warn/30 bg-warn-soft px-4 py-3 text-[13px] leading-[1.7] text-warn">
      <AlertTriangle class="mt-[3px] h-[16px] w-[16px] shrink-0" />
      <div>结算确认、上传盖章件与发票都需要供应商本人操作，得先有账号。 「{{ names.join('」「') }}」尚未开通账号。</div>
    </div>
  </ConfirmBox>
</template>
