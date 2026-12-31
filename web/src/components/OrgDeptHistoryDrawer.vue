<script setup lang="ts">
// 部门变更记录抽屉 — GET /api/org/department/history?departmentId=
// 行 = content 中文一句 + addDt 毫秒时间戳; 时间一律走 utils/format 的 nowStr 单源, 组件内不散建格式化。
import { ref, watch } from 'vue'
import Drawer from '@/components/Drawer.vue'
import { ORG_DEPT_HISTORY, loadDeptHistory } from '@/data/org'
import { nowStr } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  /** 当前查看的部门 id (空 = 未选中) */
  departmentId?: string
  /** 部门名 (抽屉标题副文案) */
  departmentName?: string
  /** 外部写动作计数: 写成功后 +1, 抽屉开着时重拉 */
  refreshTick?: number
}>()
const open = defineModel<boolean>('open', { default: false })
const loading = ref(false)
const loadError = ref('')
const reloadSeq = reqSeq()

async function reload(): Promise<void> {
  const my = reloadSeq.next()
  loading.value = true
  loadError.value = ''
  try {
    await loadDeptHistory(props.departmentId ?? '')
  } catch (e) {
    if (!reloadSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    loadError.value = e instanceof Error ? e.message : '读取变更记录失败'
  }
  if (reloadSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
}

watch([open, () => props.departmentId, () => props.refreshTick], ([isOpen]) => {
  if (isOpen) void reload()
})

/** 毫秒时间戳 → 本地 'YYYY-MM-DD HH:mm:ss' (单源 nowStr) */
function timeText(ms: number | null): string {
  return ms === null ? '—' : nowStr(new Date(ms))
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="hr"
    title="变更记录"
    @close="open = false"
  >
    <template
      v-if="departmentName"
      #subtitle
    >
      {{ departmentName }}
    </template>
    <div class="space-y-2.5">
      <div
        v-if="loadError"
        class="mb-3 rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12.5px] text-down"
        role="alert"
      >
        变更记录加载失败：{{ loadError }}
      </div>
      <!-- 刀5: 手写「共 N 条，时间倒序」计数删 (计数归 pager 语义; 本抽屉是时间线卡列表非表格、
           无分页条, 条数不再展示); 下方列表按 addDt 时间倒序渲染 (接口返回序) -->
      <div class="mb-3 flex items-center justify-end">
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
        v-if="!loading && !ORG_DEPT_HISTORY.length"
        class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
      >
        该部门还没有变更记录
      </p>
      <ol
        v-else
        class="space-y-3"
      >
        <li
          v-for="(row, i) in ORG_DEPT_HISTORY"
          :key="`${row.addDt ?? 0}-${i}`"
          class="relative rounded-[10px] border border-line bg-panel-2/60 px-4 py-3 pl-6"
        >
          <span class="absolute left-3 top-[17px] h-1.5 w-1.5 rounded-full bg-accent" />
          <div class="text-[13px] leading-[1.7] text-ink">
            {{ row.content || '—' }}
          </div>
          <div
            v-if="row.remark"
            class="mt-1 text-[12px] text-ink-3"
          >
            {{ row.remark }}
          </div>
          <div class="mt-1 text-[11.5px] text-ink-3">
            {{ timeText(row.addDt) }}
          </div>
        </li>
      </ol>
    </div>
  </Drawer>
</template>
