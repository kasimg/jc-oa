<script setup lang="ts">
// 登记修复确认 (2026-10-22 自 views/assets/index.vue 拆出, A6 巨页腾位): 维修记录页签受限写入口
// —— 2026-10-20 受限维修闭环 (同事务落修复流转 + 在修记录置已完成), 权限闸 asset.repairClose。
// 拆出同批收编 submitWithToast 门面 (toast-t5 基线 -1): 失败弹服务端原句 (AST-0026/403), 成功回执同句。
import { ref } from 'vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import { assetNameByCode, repairCloseAsset, type AssetRepairRow } from '@/data/assets'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const repairFor = ref<AssetRepairRow | null>(null)
const busy = ref(false)

/** 维修页签行钮入口 (expose 给父层: ask(row) 开窗) */
function ask(row: AssetRepairRow): void {
  repairFor.value = row
  open.value = true
}
defineExpose({ ask })

async function confirmRepair(): Promise<void> {
  if (busy.value || !repairFor.value) return
  const code = repairFor.value.assetCode
  busy.value = true
  if (await submitWithToast(() => repairCloseAsset(code), `已登记修复「${assetNameByCode(code)}」`)) {
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <ConfirmBox
    v-if="open && repairFor"
    title="登记修复"
    ok-text="确认修复"
    cancel-text="取消"
    @close="open = false"
    @ok="confirmRepair"
  >
    <p class="mt-2 text-[12.5px] leading-[1.7] text-ink-2">
      要把 <b class="font-mono">{{ repairFor.assetCode }}</b>「{{ assetNameByCode(repairFor.assetCode) }}」登记为已修复吗？将落一条「修复」流转（资产回「闲置」），并把这件资产在修的维修记录全部置为「已完成」。
    </p>
  </ConfirmBox>
</template>
