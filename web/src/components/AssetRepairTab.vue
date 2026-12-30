<script setup lang="ts">
// 维修记录页签 — 自 views/assets/index.vue 抽出 (巨页续拆 2026-11-01):
// 送修日倒序, 资产名按 assetName 对台账现查不落副本; 无新增/编辑/删除按钮 —— 常规写入口 =
// 维修申请单钩子落账 (AB6), 手工闭环 = 受限「登记修复」。登记修复 emit 回父页开弹窗
// (repair → AssetRepairCloseModal), 弹窗状态留父。
// 2026-11-18 刀4: 签级卡头「维修申请」退役 —— 钮迁 /assets 页头 #tab-actions (v-if=维修签)
// 直调父页 repairApplyOpen (ApprovalApplyModal 预选维修型), 面板不再 emit apply。
import { computed, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import {
  REPAIR_STATES,
  repairsNewestFirst,
  assetName,
  type AssetRepairRow,
} from '@/data/assets'
import { money } from '@/utils/format'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const emit = defineEmits<{ repair: [r: AssetRepairRow] }>()

const auth = useAuthStore()
const canRepair = computed(() => auth.hasPoint(PT['asset.repairClose'])) // 登记修复钮 (暂仅 admin, V71 授权先只 admin)

const repairKw = shallowRef('')
const repairPage = shallowRef(1)
const repairPageSize = shallowRef(20)

const repairRows = computed(() => {
  const kw = repairKw.value.trim()
  return repairsNewestFirst().filter((r) =>
    !kw || `${r.assetCode} ${assetName(r.assetCode)} ${r.vendor} ${r.note} ${r.srcInst}`.includes(kw))
})

// —— 列表 (OaTable 刀3批3): 行「登记修复」收编 actions (仅维修中行 + asset.repairClose 点, 词面/判据原样) ——
function onRepairAct(r: AssetRepairRow, k: string): void {
  if (k === 'repair') emit('repair', r)
}

const NC = 'text-[12.5px]'
const repairCols: OaCol<AssetRepairRow>[] = [
  { key: 'assetCode', title: '编号', filterType: 'text', tdClass: NC },
  { key: 'name', title: '资产', filterType: 'text', filterValue: (r) => assetName(r.assetCode), text: (r) => assetName(r.assetCode), tdClass: NC },
  { key: 'sentOn', title: '送修日', filterType: 'date', tdClass: `${NC} whitespace-nowrap` },
  { key: 'vendor', title: '维修商', filterType: 'enum', filterValue: (r) => r.vendor || '', tdClass: NC },
  { key: 'fee', title: '费用（元）', num: true, filterType: 'num', filterValue: (r) => r.fee, sortValue: (r) => r.fee, text: (r) => (r.fee == null ? '—' : money(r.fee)) },
  { key: 'state', title: '状态', type: 'badge', filterType: 'enum', text: (r) => r.state, tone: (r) => `plain ${r.state === REPAIR_STATES.repairing ? 'warn' : 'mute'}` },
  { key: 'doneOn', title: '完成日', filterType: 'date', filterValue: (r) => r.doneOn || '', tdClass: `${NC} whitespace-nowrap` },
  { key: 'note', title: '备注', filterType: 'text', filterValue: (r) => r.note || '', tdClass: `${NC} max-w-[200px] truncate text-ink-2`, tip: (r) => r.note },
  { key: 'srcInst', title: '来源单', filterType: 'text', filterValue: (r) => r.srcInst || '', tdClass: NC },
  { key: 'op', title: '操作', width: 'w-[104px]', type: 'actions', acts: (r) => (canRepair.value && r.state === REPAIR_STATES.repairing ? [{ k: 'repair', t: '登记修复', icon: 'wrench' }] : []) },
]
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:search="repairKw"
      v-model:page="repairPage"
      v-model:page-size="repairPageSize"
      header-filter
      search-enabled
      search-placeholder="搜索资产编号 / 名称 / 维修商…"
      :cols="repairCols"
      :rows="repairRows"
      :row-key="(r: AssetRepairRow) => r.id"
      empty-text="还没有维修记录 —— 送修经维修申请单审批后在这里落账"
      @reset="repairKw = ''"
      @act="onRepairAct"
    >
      <template #cell-vendor="{ row }">
        <span v-if="row.vendor">{{ row.vendor }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
      <template #cell-doneOn="{ row }">
        <span v-if="row.doneOn">{{ row.doneOn }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
      <template #cell-srcInst="{ row }">
        <span
          v-if="row.srcInst"
          class="font-mono text-[11.5px]"
        >{{ row.srcInst }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
    </ListPane>
  </div>
</template>
