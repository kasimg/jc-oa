<script setup lang="ts">
// 撤回结算申请确认: 抽屉页脚整批一枚, 落回草稿并解锁明细
import ConfirmBox from '@/components/ConfirmBox.vue'
import type { SettleApply } from '@/data/settles'

defineProps<{ rows: SettleApply[] | null, busy: boolean }>()
defineEmits<{ close: [], ok: [] }>()
</script>

<template>
  <ConfirmBox
    v-if="rows"
    title="撤回结算申请"
    ok-text="撤回"
    cancel-text="取消"
    :busy="busy"
    @close="$emit('close')"
    @ok="$emit('ok')"
  >
    <div class="mt-1 text-[12.5px] text-ink-3">
      {{ rows[0]?.id }} · {{ rows[0]?.supplierName || rows[0]?.sup }}
      <template v-if="rows.length > 1">
        （{{ rows.length }} 家）
      </template>
    </div>
    <div class="mt-4 rounded-[10px] bg-info-soft px-4 py-3 text-[13px] leading-[1.7] text-ink-2">
      撤回后落回<b class="text-ink">草稿</b>并解锁明细，可修改后重新提交。
    </div>
  </ConfirmBox>
</template>
