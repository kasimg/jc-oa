<script setup lang="ts">
// 月度量结页签 (V233 去金额化): 各月量结 (点结人/合计超量值 + 人明细) + 负责人点结/重结。
// 点结 = 当月量定稿落表锁定 (该月日报禁改, 薪酬闸依据); 同月重结 = 覆盖重算;
// 已有更晚结算的早期月后端拒 BASE-1029; 每次点结/重结留痕进任务详情概览的量结留痕。
// 刀A-2 (2026-11-12): 只有月份框的盲点结退役 —— 点结/重结一律走 BaseSettleReconModal
// 定稿核对 (全员×日矩阵 + Σ量/超量 + 考勤对账列), 数据 = settle-recon 端点。
import { ref, watch, shallowRef } from 'vue'
import BaseSettleReconModal from '@/components/BaseSettleReconModal.vue'
import { type BaseSettleRow, type BaseTaskDetail } from '@/data/base'
import { monthText } from '@/utils/format'

const props = defineProps<{
  taskId: string
  canMember: boolean
}>()
const emit = defineEmits<{ changed: [] }>()

/** 结算行从父层 detail 壳取 (点结后父层 reload 刷新) —— 改为本地拉, 支持独立刷新 */
const settles = ref<BaseSettleRow[]>([])
const loading = shallowRef(false)

async function reload(): Promise<void> {
  if (loading.value) return
  loading.value = true
  // 复用任务详情壳的 settles 段 (单端点多用途; 免第五支读端点)
  const { fetchBaseTaskDetail } = await import('@/data/base')
  const detail: BaseTaskDetail | null = await fetchBaseTaskDetail(props.taskId)
  settles.value = detail?.settles ?? []
  loading.value = false
}

watch(() => props.taskId, () => void reload(), { immediate: true })

defineExpose({ reload })

// ──── 点结/重结 (定稿核对弹窗; 点结月份 = 当月, 重结 = 所点行的月份) ────
const reconOpen = shallowRef(false)
const reconYm = shallowRef('')

function openSettle(): void {
  reconYm.value = monthText()
  reconOpen.value = true
}

function openResettle(row: BaseSettleRow): void {
  reconYm.value = row.ym
  reconOpen.value = true
}

async function onReconSaved(): Promise<void> {
  await reload()
  emit('changed')
}
</script>

<template>
  <div>
    <div
      v-if="canMember"
      class="mb-3 flex justify-end"
    >
      <button
        class="btn primary sm"
        @click="openSettle"
      >
        点结月份
      </button>
    </div>

    <section
      v-for="st in settles"
      :key="st.id"
      class="card mb-4"
    >
      <div class="flex items-center justify-between border-b border-line px-[14px] py-2.5">
        <div class="text-[13px] font-semibold text-ink">
          {{ st.ym }}
          <span class="ml-2 text-[12px] font-normal text-ink-3">
            {{ st.settledName }} 点结于 {{ st.settledAt }}
          </span>
        </div>
        <div class="flex items-center gap-3 text-[12.5px]">
          <span class="font-semibold text-ink">合计超量 {{ st.overTotal }}</span>
          <button
            v-if="canMember"
            class="btn xs"
            @click="openResettle(st)"
          >
            重结
          </button>
        </div>
      </div>
      <table class="tbl">
        <thead>
          <tr>
            <th>成员</th>
            <th class="w-[140px]">
              当月超量值
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="r in st.rows"
            :key="r.id"
          >
            <td class="font-semibold text-ink">
              {{ r.empName }}
            </td>
            <td class="text-ink-2">
              {{ r.overQty }}
            </td>
          </tr>
        </tbody>
      </table>
    </section>

    <div
      v-if="!settles.length && !loading"
      class="card py-10 text-center text-[13px] text-ink-3"
    >
      还没有点结记录; 由任务负责人按月点结, 点结后该月量定稿 (日报锁定)
    </div>

    <!-- 点结/重结 (定稿核对弹窗; 盲点结月份框随刀A-2 退役) -->
    <BaseSettleReconModal
      v-model:open="reconOpen"
      :task-id="taskId"
      :ym="reconYm"
      @saved="onReconSaved"
    />
  </div>
</template>
