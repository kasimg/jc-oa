<script setup lang="ts">
// 岗位变更记录抽屉 — GET /api/org/position/history?id= (参数名 id, 行 = content + addDt 毫秒)
// 创建/改名/停用启用/汇报关系/职级范围/合并等写动作都会留一条中文一句;
// 时间一律走 utils/format 的 timeText 单源, 组件内不散建格式化。
import { ref, watch } from 'vue'
import Drawer from '@/components/Drawer.vue'
import { ORG_POSITION_HISTORY, loadPositionHistory, type OrgPositionRow } from '@/data/org'
import { timeText } from '@/utils/format'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  /** 当前岗位行; null = 未选 */
  row?: OrgPositionRow | null
}>()
const open = defineModel<boolean>('open', { default: false })
const loading = ref(false)
const loadError = ref('')
const reloadSeq = reqSeq()

async function reload(): Promise<void> {
  const id = props.row?.id ?? ''
  const my = reloadSeq.next()
  loading.value = true
  loadError.value = ''
  try {
    await loadPositionHistory(id)
  } catch (e) {
    if (!reloadSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    loadError.value = e instanceof Error ? e.message : '读取岗位变更记录失败'
  }
  if (reloadSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
}

watch([open, () => props.row?.id], ([isOpen]) => {
  if (isOpen) void reload()
})
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    module="hr"
    title="岗位变更记录"
    @close="open = false"
  >
    <template
      v-if="row?.name"
      #subtitle
    >
      {{ row.name }}
    </template>
    <div class="space-y-2.5">
      <div
        v-if="loadError"
        class="mb-3 rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12.5px] text-down"
        role="alert"
      >
        变更记录加载失败：{{ loadError }}
        <button
          class="btn xs ml-2"
          type="button"
          @click="reload"
        >
          重试
        </button>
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
        v-if="!loading && !ORG_POSITION_HISTORY.length"
        class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
      >
        该岗位还没有变更记录
      </p>
      <ol
        v-else
        class="space-y-3"
      >
        <li
          v-for="(r, i) in ORG_POSITION_HISTORY"
          :key="`${r.addDt ?? 0}-${i}`"
          class="relative rounded-[10px] border border-line bg-panel-2/60 px-4 py-3 pl-6"
        >
          <span class="absolute left-3 top-[17px] h-1.5 w-1.5 rounded-full bg-accent" />
          <div class="text-[13px] leading-[1.7] text-ink">
            {{ r.content || '—' }}
          </div>
          <div
            v-if="r.remark"
            class="mt-1 text-[12px] text-ink-3"
          >
            {{ r.remark }}
          </div>
          <div class="mt-1 text-[11.5px] text-ink-3">
            {{ timeText(r.addDt) }}
          </div>
        </li>
      </ol>
    </div>
  </Drawer>
</template>
