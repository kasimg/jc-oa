<script setup lang="ts">
// 经营台账来源追溯抽屉（仅展示薪酬考勤组/发放批汇总与经营微调快照，严禁含逐人工资字段）
import { ShieldCheck, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import type { BaseOperatingLedgerRecord } from '@/data/baseOperatingLedger'
import { moneyText } from '@/utils/format'

defineProps<{
  record: BaseOperatingLedgerRecord | null
}>()
const open = defineModel<boolean>('open', { default: false })
</script>

<template>
  <Drawer
    v-model:open="open"
    :title="record ? `来源追溯 · ${record.recordTypeText}` : '来源追溯'"
    size="sm"
  >
    <template
      v-if="record"
      #subtitle
    >
      {{ record.baseName }} · {{ record.attributionMonth }} · {{ record.code || record.title }}
    </template>
    <div
      v-if="record"
      class="space-y-4 text-[13px]"
    >
      <div class="rounded-[10px] border border-line bg-bg p-3.5">
        <div class="grid grid-cols-2 gap-y-2.5 gap-x-4">
          <div>
            <div class="text-[11.5px] text-ink-3">
              来源类型
            </div>
            <div class="mt-0.5 font-medium text-ink">
              {{ record.recordTypeText }}
            </div>
          </div>
          <div>
            <div class="text-[11.5px] text-ink-3">
              所属基地 / 归属月
            </div>
            <div class="mt-0.5 font-medium text-ink tabular-nums">
              {{ record.baseName }} · {{ record.attributionMonth }}
            </div>
          </div>
          <div>
            <div class="text-[11.5px] text-ink-3">
              单号 / 编号
            </div>
            <div class="mt-0.5 font-mono text-ink">
              {{ record.code || '—' }}
            </div>
          </div>
          <div>
            <div class="text-[11.5px] text-ink-3">
              当前状态
            </div>
            <div class="mt-0.5 font-medium text-ink">
              {{ record.statusText || '—' }}
            </div>
          </div>
        </div>
      </div>

      <template v-if="record.recordType === 'PAYROLL_SEALED' || record.recordType === 'PAYROLL_PAY_BATCH'">
        <div class="flex items-start gap-2 rounded-[9px] border border-line bg-accent-soft/40 px-3.5 py-2.5 text-[12px] text-ink-2">
          <ShieldCheck class="mt-0.5 h-4 w-4 shrink-0 text-accent" />
          <span>台账仅展示考勤组封账或工资发放批的汇总人数与批次总额，严守逐人工资数据隔离边界。</span>
        </div>
        <div class="rounded-[10px] border border-line bg-panel p-3.5 space-y-2.5">
          <div class="flex justify-between">
            <span class="text-ink-3">{{ record.recordType === 'PAYROLL_SEALED' ? '考勤组名称' : '发放批名称' }}</span>
            <span class="font-medium text-ink">{{ record.title || '—' }}</span>
          </div>
          <div class="flex justify-between">
            <span class="text-ink-3">汇总人数</span>
            <span class="font-semibold tabular-nums text-ink">{{ record.headcount ?? 0 }} 人</span>
          </div>
          <div class="flex justify-between">
            <span class="text-ink-3">应发合计</span>
            <span class="tabular-nums text-ink">{{ record.grossTotal ? `${moneyText(record.grossTotal)} 元` : '—' }}</span>
          </div>
          <div class="flex justify-between">
            <span class="text-ink-3">个税代扣合计</span>
            <span class="tabular-nums text-ink">{{ record.taxTotal ? `${moneyText(record.taxTotal)} 元` : '—' }}</span>
          </div>
          <div class="flex justify-between border-t border-line pt-2">
            <span class="font-medium text-ink">实发合计</span>
            <span class="font-bold tabular-nums text-ink">{{ moneyText(record.amount) }} 元</span>
          </div>
          <div
            v-if="record.sealVersion != null"
            class="flex justify-between"
          >
            <span class="text-ink-3">封账版本 / 封账时间</span>
            <span class="text-ink-2 tabular-nums">v{{ record.sealVersion }} · {{ record.occurredAt || '—' }}</span>
          </div>
          <div
            v-if="record.payDate"
            class="flex justify-between"
          >
            <span class="text-ink-3">实际发放日期</span>
            <span class="tabular-nums text-ink">{{ record.payDate }}</span>
          </div>
          <div
            v-if="record.remark"
            class="flex justify-between gap-4"
          >
            <span class="text-ink-3 shrink-0">批次备注</span>
            <span class="text-right text-ink-2">{{ record.remark }}</span>
          </div>
        </div>
      </template>

      <template v-else-if="record.recordType === 'ADJUSTMENT'">
        <div class="rounded-[10px] border border-line bg-panel p-3.5 space-y-2.5">
          <div class="flex justify-between">
            <span class="text-ink-3">支出分类快照</span>
            <span class="font-medium text-ink">{{ record.categoryName }}</span>
          </div>
          <div class="flex justify-between">
            <span class="text-ink-3">微调金额（有符号）</span>
            <span class="font-bold tabular-nums text-ink">{{ moneyText(record.amount) }} 元</span>
          </div>
          <div class="flex justify-between">
            <span class="text-ink-3">操作人 / 记录时间</span>
            <span class="text-ink-2 tabular-nums">{{ record.operatorName || '—' }} · {{ record.occurredAt || '—' }}</span>
          </div>
          <div class="border-t border-line pt-2">
            <div class="text-[12px] text-ink-3 mb-1">
              微调原因
            </div>
            <div class="whitespace-pre-wrap text-ink">
              {{ record.title }}
            </div>
          </div>
        </div>
      </template>
    </div>

    <template #footer>
      <button
        class="btn"
        @click="open = false"
      >
        <X class="mr-1 h-3.5 w-3.5" /> 关闭
      </button>
    </template>
  </Drawer>
</template>
