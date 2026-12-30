<script setup lang="ts">
// 导入批次页签 (2026-10-14 自 views/bank/index.vue 抽出, A4 巨页拆分): 上传 → 确认落表/剔除, 自包含。
// 2026-11-18 刀4: ListPane 化 —— 手拼搜索进筛选签 (值袋桥接, 过滤 computed 零改动), 手写「共 N 条」
// 计数删 (归分页条单源), 卡头标题删 (页签 label 单源); 卡头「上传银行流水」经 defineExpose 把手进
// /bank 页头 #tab-actions (label>hidden input 形态照搬, 上传逻辑留本面板不经 emit)。
import { computed, ref, shallowRef } from 'vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { BANK_ACCOUNTS, IMPORT_BATCHES, addBatch, settleBatch, type ImportBatch } from '@/data/banks'
import { RECON_STATES } from '@/biz/state-texts.gen';
import { submitWithToast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

// P2 按钮闸 (刀5-F3): 上传=batch-add、确认落表/剔除=settleBatch(/bank/batch-settle), 同挂 bank.import
const auth = useAuthStore()

async function upload(ev: Event): Promise<void> {
  const input = ev.target as HTMLInputElement
  const f = input.files?.[0]
  if (!f) return
  const acct = BANK_ACCOUNTS.find((a) => f.name.includes(a.bank.slice(0, 2)))?.name ?? '嘉创工商银行'
  await submitWithToast(() => addBatch(acct, f.name, Math.max(1, Math.floor(f.size / 400))), '导入批次已登记')
  input.value = ''
}
/** 面板动作把手 (卡头退役, 刀4): 「上传银行流水」label 钮住 /bank 页头 #tab-actions, 隐藏 input 的
 * @change 事件对象原样转进本上传函数 (upload 逻辑留本面板直调不经 emit) */
export interface BankBatchHandle { upload(ev: Event): Promise<void> }
defineExpose<BankBatchHandle>({ upload })
async function confirmBatch(b: ImportBatch, state: '已落表' | '已剔除'): Promise<void> {
  await submitWithToast(() => settleBatch(b.id, state), `批次${state}`)
}

const batchQ = ref('')
const baseBatches = computed(() => {
  const k = batchQ.value.trim()
  return IMPORT_BATCHES.filter((b) => !k || (b.file + b.account).includes(k))
})
const batPage = shallowRef(1)
const batPageSize = shallowRef(20)

// —— 列表 (ADR 0018 表头合并排序筛选): 行「确认落表/剔除」收编 actions ——
function onBatchAct(b: ImportBatch, k: string): void {
  if (k === 'land') void confirmBatch(b, '已落表')
  else if (k === 'drop') void confirmBatch(b, '已剔除')
}

const batchCols: OaCol<ImportBatch>[] = [
  { key: 'id', title: '批次号', filterType: 'text', tdClass: 'font-mono text-[12.5px]' },
  { key: 'account', title: '对公账户', filterType: 'enum', tdClass: 'text-[12.5px]' },
  { key: 'file', title: '来源文件', filterType: 'text', tdClass: 'text-[12.5px]' },
  { key: 'rows', title: '行数', num: true, filterType: 'num', filterValue: (b) => b.rows, sortValue: (b) => b.rows },
  { key: 'state', title: '状态', type: 'badge', filterType: 'enum', text: (b) => b.state, tone: (b) => (b.state === RECON_STATES.pending ? 'warn' : b.state === RECON_STATES.landed ? 'teal' : 'plain') },
  { key: 'at', title: '导入时间', filterType: 'date', tdClass: 'text-[12.5px] text-ink-3' },
  { key: 'op', title: '操作', width: 'w-[170px]', type: 'actions', acts: (b) => (b.state === RECON_STATES.pending && auth.hasPoint(PT['bank.import']) ? [{ k: 'land', t: '确认落表', icon: 'check', primary: true }, { k: 'drop', t: '剔除', icon: 'trash', danger: true }] : []) },
]

const {
  colFilters,
  sort,
  filteredRows: filteredBatches,
  conflictCols,
  facetLoader,
  hasActiveColFilters,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseBatches.value, () => batchCols, {
  topFilterKey: () => [batchQ.value, IMPORT_BATCHES.length],
})

const hasAnyFilter = computed(() => hasActiveColFilters.value || batchQ.value.trim() !== '')

function clearBatchFilter(): void {
  batchQ.value = ''
  clearColFilters()
}
</script>
<template>
  <!-- 一卡两段 (ADR 0018 表头合并排序筛选): 搜索筛选签 + 表格同卡 -->
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:search="batchQ"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="batPage"
      v-model:page-size="batPageSize"
      header-filter
      search-enabled
      search-placeholder="搜索来源文件 / 对公账户…"
      :cols="batchCols"
      :rows="filteredBatches"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(b: ImportBatch) => b.id"
      empty-text="还没有导入批次"
      @act="onBatchAct"
      @reset="clearBatchFilter"
    >
      <template #empty>
        <div class="text-[13px] font-semibold text-ink">
          还没有导入批次
        </div>
        <p class="mt-1 text-[12px] text-ink-3">
          财务上传银行原始导出文件后，会在这里生成一个待确认批次
        </p>
        <button
          v-if="hasAnyFilter"
          type="button"
          class="btn warn mt-2.5"
          @click="clearBatchFilter"
        >
          清空全部筛选
        </button>
      </template>
    </ListPane>
  </div>
</template>
