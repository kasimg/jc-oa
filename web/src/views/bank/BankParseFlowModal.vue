<script setup lang="ts">
// 支出流水解析流程大弹层 — 对照 docs/shots/sync/sync-ref-bank-parse-flow.png (原站 2026-09-24 实测)
// 支出侧归类前的清洗四段: ①公司账户互转(自动剔除) ②退款候选(财务确认后剔除) ③贷款流水拆分 ④存量待补认分类。
// 本仓流水无对方账号 / 无还款账户 / 无「其他」存量档, 故 ①③④ 恒空态 (与原站基准一致);
// ② 从 BANK_FLOWS 现算退款候选, 点「确认为退款并剔除」把较早那笔转「已剔除」
// —— L06 起该动作双轨: 开关开走 POST /api/bank/flow-exclude 由返回行现算 state, 失败经 submitWithToast 门面响。
import { computed } from 'vue'
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import { excludeRefund, refundCandidates } from '@/data/banks'
import { money } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const emit = defineEmits<{ close: [] }>()
const candidates = computed(() => refundCandidates())
async function exclude(flowId: string): Promise<void> {
  await submitWithToast(() => excludeRefund(flowId), '退款流水已剔除')
}
</script>

<template>
  <!-- K8: 自绘居中壳收编 Drawer (整组件=这一个弹层, 对外 emit close 原样消费方零感知; 880px 建议档 lg) -->
  <Drawer
    :open="true"
    title="支出流水解析流程"
    size="lg"
    module="finance"
    @close="emit('close')"
  >
    <template #subtitle>
      导入 → 剔除互转 → 剔除退款 → 贷款拆分 → 落「待核销」
    </template>

    <div class="space-y-6">
      <!-- ① 公司账户互转 -->
      <section>
        <div class="text-[13.5px] font-bold text-ink">
          ① 公司账户互转（自动剔除）
        </div>
        <div class="mt-3 rounded-lg bg-panel-2 px-4 py-5 text-center text-[12.5px] text-ink-3">
          没有识别到互转流水
        </div>
      </section>

      <!-- ② 退款候选 -->
      <section>
        <div class="text-[13.5px] font-bold text-ink">
          ② 退款候选（财务确认后剔除）
        </div>
        <div class="mt-3 space-y-2">
          <div
            v-for="c in candidates"
            :key="c.flowId"
            class="flex items-center gap-4 rounded-lg bg-panel-2 px-4 py-3"
          >
            <div class="min-w-0 flex-1">
              <div class="truncate text-[13px] font-semibold text-ink">
                {{ c.olderSummary }}
              </div>
              <div class="mt-0.5 text-[11.5px] text-ink-3">
                {{ c.olderDate }}
              </div>
            </div>
            <div class="min-w-0 flex-1">
              <div class="truncate text-[13px] font-semibold text-ink">
                {{ c.newerSummary }}
              </div>
              <div class="mt-0.5 text-[11.5px] text-ink-3">
                {{ c.newerDate }}
              </div>
            </div>
            <div class="num shrink-0 text-[13.5px] font-bold text-ink">
              {{ money(c.amount) }}
            </div>
            <button
              class="btn sm shrink-0"
              @click="exclude(c.flowId)"
            >
              确认为退款并剔除
            </button>
          </div>
          <div
            v-if="!candidates.length"
            class="rounded-lg bg-panel-2 px-4 py-5 text-center text-[12.5px] text-ink-3"
          >
            没有待确认的退款候选
          </div>
        </div>
      </section>

      <!-- ③ 贷款流水拆分 -->
      <section>
        <div class="text-[13.5px] font-bold text-ink">
          ③ 贷款流水拆分
        </div>
        <div class="mt-3 rounded-lg bg-panel-2 px-4 py-5 text-center text-[12.5px] text-ink-3">
          没有命中还款账户的流水
        </div>
      </section>

      <!-- ④ 存量待补认分类 -->
      <section>
        <div class="text-[13.5px] font-bold text-ink">
          ④ 存量待补认分类
        </div>
        <div class="mt-3 rounded-lg bg-panel-2 px-4 py-5 text-center text-[12.5px] text-ink-3">
          没有存量待补认的流水
        </div>
      </section>
    </div>

    <template #footer>
      <div class="flex justify-end">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-4 w-4" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
