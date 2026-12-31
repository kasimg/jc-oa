<script setup lang="ts">
// 部门回收站抽屉 — 只读列表 (GET /api/org/department/closed), 还原动作由父层弹窗承接。
// 停用是整棵子树连带, 所以回收站里会出现同一批停用的多个节点; 还原只能逐个来 (原站无整树恢复)。
import { ref, shallowRef, watch } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { ORG_CLOSED_DEPTS, loadClosedDepartments, type ClosedDeptRow } from '@/data/org'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  /** 外部写动作计数: 还原后父层 +1, 抽屉开着时重拉列表 */
  refreshTick?: number
}>()
const emit = defineEmits<{ restore: [row: ClosedDeptRow] }>()
const open = defineModel<boolean>('open', { default: false })
const loading = ref(false)
const loadError = ref('')
const reloadSeq = reqSeq()

// ──── 回收站表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 原无分页迁后带统一分页
// (批2 详情子表先例), 每次打开回第一页; 原自绘轻量表随壳统一 .tbl 形态 (批5 board 先例);
// 「还原」btn xs → 壳标准行钮 btn sm (行钮统一微差点名); 空态走外置分支照原保留 ────
const closedPage = shallowRef(1)
const closedPageSize = shallowRef(20)
watch(open, (o) => { if (o) closedPage.value = 1 })
const closedCols: OaCol<ClosedDeptRow>[] = [
  { key: 'name', title: '名称', strong: true, text: (r) => r.name },
  { key: 'serialNo', title: '编码', tdClass: 'text-ink-2', text: (r) => r.serialNo || '—' },
  { key: 'categoryName', title: '类型', tdClass: 'text-ink-2', text: (r) => r.categoryName || '—' },
  { key: 'closeDate', title: '停用日期', tdClass: 'text-ink-2', text: (r) => r.closeDate || '—' },
  { key: 'closeReason', title: '停用原因', tdClass: 'text-ink-2 max-w-[180px] truncate', tip: (r) => r.closeReason || '', text: (r) => r.closeReason || '—' },
  { key: 'hrName', title: '操作人', tdClass: 'text-ink-2', text: (r) => r.hrName || '—' },
  { key: 'supName', title: '原上级', tdClass: 'text-ink-3 max-w-[200px] truncate', tip: (r) => r.fullSupDepartmentName || '', text: (r) => r.fullSupDepartmentName || '（顶级）' },
  { key: 'op', title: '操作', width: 'w-[70px]', type: 'actions', acts: () => [{ k: 'restore', t: '还原', icon: 'undo' }] },
]

function onClosedAct(r: ClosedDeptRow, k: string): void {
  if (k === 'restore') emit('restore', r)
}

async function reload(): Promise<void> {
  const my = reloadSeq.next()
  loading.value = true
  loadError.value = ''
  try {
    await loadClosedDepartments()
  } catch (e) {
    if (!reloadSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    loadError.value = e instanceof Error ? e.message : '读取回收站失败'
  }
  if (reloadSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
}

watch([open, () => props.refreshTick], ([isOpen]) => {
  if (isOpen) void reload()
})
</script>

<template>
  <Drawer
    :open="open"
    size="lg"
    module="hr"
    title="部门回收站"
    @close="open = false"
  >
    <div class="space-y-2.5">
      <div
        v-if="loadError"
        class="mb-3 rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12.5px] text-down"
        role="alert"
      >
        回收站加载失败：{{ loadError }}
      </div>
      <div class="mb-2 flex items-center justify-between text-[12px] text-ink-3">
        <span>共 {{ ORG_CLOSED_DEPTS.length }} 个已停用节点</span>
        <button
          class="btn xs"
          type="button"
          :disabled="loading"
          @click="reload"
        >
          {{ loading ? '刷新中…' : '刷新' }}
        </button>
      </div>
      <p
        v-if="!loading && !ORG_CLOSED_DEPTS.length"
        class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
      >
        回收站是空的：停用部门后会出现在这里
      </p>
      <OaTable
        v-else
        v-model:page="closedPage"
        v-model:page-size="closedPageSize"
        :cap="false"
        :cols="closedCols"
        :rows="ORG_CLOSED_DEPTS"
        :row-key="(r: ClosedDeptRow) => r.id"
        @act="onClosedAct"
      />
    </div>
  </Drawer>
</template>
