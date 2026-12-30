<script setup lang="ts">
// 供应商抽屉·收款账户区 — 自 SupplierChangeDrawer.vue 抽出 (巨页续拆 2026-11-01):
// 全局仅一条账户, 对象整体双向 (defineModel, 父页 draftAccount 原对象就地改属性, 免逐字段事件);
// errMap 由父页 sweepErr 整体替换对象引用, prop 响应正常; 段级 data-errkey="accounts" 挂本件根
// div, 红字清扫靠原生 DOM 冒泡跨组件边界仍达父页 sweepErr ([data-errkey] 最近命中), 不另接线。
import { computed } from 'vue'
import DictQuickAdd from '@/components/DictQuickAdd.vue'
import OaSelect from '@/components/OaSelect.vue'
import { findDictRow } from '@/data/system'
import { dictLabels } from '@/biz/dict'
import type { SupplierAccount } from '@/data/suppliers'

const draftAccount = defineModel<SupplierAccount>({ required: true })
defineProps<{ errMap: Record<string, string> }>()

/** 收款银行选项 (丙3): bankList 字典 label 表 (A1 红线: 只走 dictLabels 语义出口) */
const bankOptions = computed(() => dictLabels(findDictRow('bankList')))
</script>

<template>
  <div
    class="mt-6 border-t border-line pt-4"
    data-errkey="accounts"
  >
    <div class="text-[13.5px] font-bold">
      收款账户
    </div>
    <!-- 段级红字 (四项缺一): 落段标题下, 只定位不聚焦 -->
    <div
      v-if="errMap['accounts']"
      class="mt-1 text-[11.5px] leading-[1.6] text-down"
    >
      {{ errMap['accounts'] }}
    </div>
    <div class="mt-2.5 grid gap-x-3 gap-y-2.5 sm:grid-cols-2">
      <div>
        <label class="text-[12px] font-semibold text-ink-2">
          收款银行 <span class="text-down">*</span>
        </label>
        <!-- 丙3: bankList 字典可搜索单选 (dictEntries 消费, A1 红线), 存 label 与 coacct 同口径;
             存量非标值原串回显不动 (提交原值 = 不改组, 不被下拉抹掉) -->
        <OaSelect
          v-model="draftAccount.bank"
          class="mt-1"
          :options="bankOptions"
        />
        <!-- 回填新银行进当前选择 (CT4 先例): bankOptions reactive, 新值即时可搜可选 -->
        <DictQuickAdd
          code="bankList"
          @added="draftAccount.bank = $event"
        />
      </div>
      <div data-errkey="accounts.0.bankNo">
        <label class="text-[12px] font-semibold text-ink-2">
          银行行号 <span class="text-down">*</span>
        </label>
        <input
          v-model="draftAccount.bankNo"
          class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px]"
        >
        <div
          v-if="errMap['accounts.0.bankNo']"
          class="mt-1 text-[11.5px] leading-[1.6] text-down"
        >
          {{ errMap['accounts.0.bankNo'] }}
        </div>
      </div>
      <div data-errkey="accounts.0.acct">
        <label class="text-[12px] font-semibold text-ink-2">
          收款人账号 <span class="text-down">*</span>
        </label>
        <input
          v-model="draftAccount.acct"
          class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px]"
        >
        <div
          v-if="errMap['accounts.0.acct']"
          class="mt-1 text-[11.5px] leading-[1.6] text-down"
        >
          {{ errMap['accounts.0.acct'] }}
        </div>
      </div>
      <div>
        <label class="text-[12px] font-semibold text-ink-2">
          开户名 <span class="text-down">*</span>
        </label>
        <input
          v-model="draftAccount.holder"
          class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px]"
        >
      </div>
    </div>
  </div>
</template>
