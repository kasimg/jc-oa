<script setup lang="ts">
// 点结核对弹窗 (刀A-2; coding-write-modal 钦定壳): 盲点结的升级形态 —— 确认即整月锁定,
// 锁前核对全员×日矩阵 + Σ量/超量 (按当前保底现算 = 点结时刻语义) + 每人「考勤出勤 vs 填报
// 天数」对账列 (考勤月报未落档 = 显式警示, 不折 0)。已点结月打开 = 重结 (覆盖重算, 历次快照留痕)。
// 数据 = GET /base/settle-recon (leader 闸在服务端); 确认调既有点结端点, 反馈走 submitWithToast。
import { computed, shallowRef, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { fetchBaseSettleRecon, settleBaseTask, type BaseReconRow, type BaseReconShell } from '@/data/base'
import { attendDiffText, cellMapOf, cellDisplayQty, matrixDays, reconOverTotal } from '@/biz/baseFill'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  taskId: string
  /** 点结月份 yyyy-MM (开启方给定: 总览页 = 筛选区间起始月, 月结页签 = 所点行的月份) */
  ym: string
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const loading = shallowRef(false)
const loadErr = shallowRef('')
const shell = shallowRef<BaseReconShell | null>(null)

/** 竞态守卫 (list-guard): 任务/月份快速切换时晚到响应丢弃 */
const reloadSeq = reqSeq()

async function reload(): Promise<void> {
  if (loading.value) return
  loading.value = true
  loadErr.value = ''
  const my = reloadSeq.next()
  try {
    const next = await fetchBaseSettleRecon(props.taskId, props.ym)
    if (reloadSeq.isLatest(my)) shell.value = next
  } catch (e) {
    if (reloadSeq.isLatest(my)) {
      shell.value = null
      loadErr.value = e instanceof Error && e.message ? e.message : '读取点结对账失败'
    }
  }
  loading.value = false
}

watch(open, (v) => {
  if (v) void reload()
})

const rows = computed(() => shell.value?.rows ?? [])
/** 日列 = 对账月份逐日 (服务端只回有量的日子, 矩阵列按全月铺) */
const days = computed(() => matrixDays(`${shell.value?.ym ?? ''}-01`, monthEndOf(shell.value?.ym ?? '')))

function monthEndOf(ym: string): string {
  if (!/^\d{4}-\d{2}$/.test(ym)) return ''
  const last = new Date(Number(ym.slice(0, 4)), Number(ym.slice(5, 7)), 0).getDate()
  return `${ym}-${String(last).padStart(2, '0')}`
}

const page = shallowRef(1)
const pageSize = shallowRef(20)

const cols = computed<OaCol<BaseReconRow>[]>(() => [
  { key: 'empName', title: '成员', width: 'w-[110px]', strong: true },
  {
    key: 'attend',
    title: '考勤对账',
    width: 'w-[170px]',
    text: (r) => attendDiffText(r.attendDays, r.filledDays),
  },
  { key: 'totalQty', title: '当月Σ量', num: true, width: 'w-[90px]' },
  { key: 'overQty', title: '超量', num: true, width: 'w-[90px]' },
  ...days.value.map<OaCol<BaseReconRow>>((d) => ({
    key: d,
    title: String(Number(d.slice(8, 10))),
    num: true,
    width: 'w-[42px]',
    text: (r) => cellDisplayQty(cellMapOf(r.dailies).get(d)),
  })),
])

const totalQtySum = computed(() =>
  rows.value.reduce((sum, r) => sum + (Number(r.totalQty) || 0), 0))
const overTotal = computed(() => reconOverTotal(rows.value))

// ──── 确认点结/重结 (失败信封原句上屏, 成功回执 + 关窗 + 父层刷新) ────
const busy = shallowRef(false)

async function confirmSettle(): Promise<void> {
  if (busy.value || !shell.value) return
  busy.value = true
  const label = shell.value.settled ? `${shell.value.ym} 已重结` : `${shell.value.ym} 已点结`
  if (await submitWithToast(() => settleBaseTask(props.taskId, shell.value?.ym ?? ''), label)) {
    open.value = false
    emit('saved')
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="lg"
    :title="shell?.settled ? `重结 ${shell.ym}` : `点结 ${ym}`"
    @close="open = false"
  >
    <template #subtitle>
      确认即当月量定稿 (各人超量值按当前保底 {{ shell?.floorQty || 0 }}/日现算冻结, 该月日报禁改);
      同月重结 = 覆盖重算, 历次快照留痕
    </template>

    <div
      v-if="loading"
      class="py-10 text-center text-[13px] text-ink-3"
    >
      对账读取中…
    </div>
    <div
      v-else-if="loadErr"
      class="py-10 text-center text-[13px] text-down"
    >
      {{ loadErr }}
    </div>
    <template v-else-if="shell">
      <div class="mt-4 mb-2 text-[12.5px] text-ink-2">
        <span class="font-semibold text-ink">{{ shell.task.title || `任务 ${props.taskId}` }}</span>
        · {{ shell.ym }}
        <span
          v-if="shell.settled"
          class="badge up ml-2"
        >已点结 (重结 = 覆盖重算)</span>
      </div>
      <OaTable
        v-model:page="page"
        v-model:page-size="pageSize"
        :cap="false"
        :cols="cols"
        :rows="rows"
        :row-key="(r: BaseReconRow) => r.empId"
        min-width="min-w-[1500px]"
        empty-text="该任务当月没有在册成员"
      >
        <template #cell-attend="{ row }">
          <span
            v-if="row.attendDays == null"
            class="badge warn"
          >考勤未落档</span>
          <span
            v-else
            class="text-ink-2"
          >{{ attendDiffText(row.attendDays, row.filledDays) }}</span>
        </template>
        <template #foot>
          <tr>
            <td class="font-semibold text-ink">
              合计
            </td>
            <td />
            <td class="num font-semibold text-ink">
              {{ totalQtySum }}
            </td>
            <td class="num font-semibold text-ink">
              {{ overTotal }}
            </td>
            <td :colspan="days.length" />
          </tr>
        </template>
      </OaTable>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy || !shell"
          @click="confirmSettle"
        >
          <Check class="h-3.5 w-3.5" /> {{ busy ? '点结中…' : shell?.settled ? '确认重结' : '确认点结' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
