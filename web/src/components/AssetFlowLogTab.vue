<script setup lang="ts">
// 流转记录页签 — 自 views/assets/index.vue 抽出 (巨页续拆 2026-11-01):
// 时间倒序, 同日按登记序倒排 (原站 ZC-002 领用排在 ZC-001 前); 自包含搜索/排序/分页,
// 零 props 零 emits。资产名按 assetName 对台账现查不落副本 (data 层单源)。
// 2026-11-18 刀4: ListPane 化 —— 手拼搜索进筛选签 (值袋桥接, 过滤 computed 零改动),
// 手写「共 N 条」计数删 (计数归分页条单源)。
import { computed, ref, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { ASSET_LOGS, assetName, type AssetLog } from '@/data/assets'

const logQ = ref('')
const logPage = shallowRef(1)
const logPageSize = shallowRef(20)

const logRows = computed(() => {
  const k = logQ.value.trim()
  if (!k) return ASSET_LOGS
  return ASSET_LOGS.filter((l) => `${l.assetId}${assetName(l.assetId)}${l.who}${l.note}${l.kind}`.includes(k))
})

const defaultCompare = (a: AssetLog, b: AssetLog): number =>
  b.at.localeCompare(a.at) || b.id.localeCompare(a.id)

const NC = 'text-[12.5px]'
const logCols: OaCol<AssetLog>[] = [
  { key: 'at', title: '时间', filterType: 'date', tdClass: `${NC} whitespace-nowrap` },
  { key: 'assetId', title: '编号', filterType: 'text', tdClass: NC },
  { key: 'name', title: '资产', filterType: 'text', filterValue: (l) => assetName(l.assetId), text: (l) => assetName(l.assetId), tdClass: NC },
  { key: 'kind', title: '动作', filterType: 'enum', tdClass: NC },
  { key: 'who', title: '相关人', filterType: 'multi', filterValue: (l) => l.who || '', tdClass: NC },
  { key: 'note', title: '备注', filterType: 'text', filterValue: (l) => l.note || '', tdClass: `${NC} max-w-[200px] truncate text-ink-2`, tip: (l) => l.note },
  { key: 'by', title: '登记人', filterType: 'enum', filterValue: (l) => l.by || '', tdClass: NC },
]
</script>
<template>
  <!-- 一卡两段 (ListPane 表头合并排序筛选) -->
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:search="logQ"
      v-model:page="logPage"
      v-model:page-size="logPageSize"
      header-filter
      search-enabled
      search-placeholder="搜索编号 / 资产 / 相关人 / 备注…"
      :cols="logCols"
      :rows="logRows"
      :default-compare="defaultCompare"
      :row-key="(l: AssetLog) => l.id"
      empty-text="没有符合条件的流转记录"
      @reset="logQ = ''"
    />
  </div>
</template>
