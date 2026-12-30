<script setup lang="ts">
// 供应商抽屉·多收款账户区 (ADR 0019): 1~20 个，恒有且仅有 1 个默认账户；
// 已被未付清在用结算单绑定的账户锁定核心四项与删除按钮并标注占用单号，仍允许切默认与改备注。
import { computed } from 'vue'
import { Lock, Plus, Star, Trash2 } from 'lucide-vue-next'
import DictQuickAdd from '@/components/DictQuickAdd.vue'
import OaSelect from '@/components/OaSelect.vue'
import { findDictRow } from '@/data/system'
import { dictLabels } from '@/biz/dict'
import { SUP_ACCOUNT_MAX, SUP_ACCOUNT_MAX_MSG, SUP_ACCOUNT_MIN_MSG } from '@/data/supChecks'
import { toast } from '@/stores/toast'
import type { SupplierAccount } from '@/data/suppliers'

const MAX_ACCOUNTS = SUP_ACCOUNT_MAX

const draftAccounts = defineModel<SupplierAccount[]>({ required: true })
defineProps<{ errMap: Record<string, string> }>()

/** 收款银行选项 (丙3): bankList 字典 label 表 (A1 红线: 只走 dictLabels 语义出口) */
const bankOptions = computed(() => dictLabels(findDictRow('bankList')))

function isBound(a: SupplierAccount): boolean {
  return !!a.boundBills?.length
}

function setDefault(idx: number): void {
  draftAccounts.value.forEach((a, i) => {
    a.def = i === idx
  })
}

function addAccount(): void {
  if (draftAccounts.value.length >= MAX_ACCOUNTS) {
    toast(SUP_ACCOUNT_MAX_MSG, 'err')
    return
  }
  draftAccounts.value.push({
    bank: '',
    bankNo: '',
    acct: '',
    holder: '',
    def: draftAccounts.value.length === 0,
    remark: '',
  })
}

function removeAccount(idx: number): void {
  const row = draftAccounts.value[idx]
  if (!row) return
  if (isBound(row)) {
    toast(`该账户已被未付清结算单绑定（${row.boundBills!.join('、')}），暂不可删除`, 'err')
    return
  }
  if (draftAccounts.value.length <= 1) {
    toast(SUP_ACCOUNT_MIN_MSG, 'err')
    return
  }
  const wasDef = !!row.def
  draftAccounts.value.splice(idx, 1)
  // 删除默认账户时自动顺延至第一条剩余账户
  if (wasDef && draftAccounts.value[0]) {
    draftAccounts.value[0].def = true
  }
}
</script>

<template>
  <div
    class="mt-6 border-t border-line pt-4"
    data-errkey="accounts"
  >
    <div class="flex items-center justify-between gap-2">
      <div class="text-[13.5px] font-bold">
        收款账户
        <span class="ml-1 text-[12px] font-normal text-ink-3">（{{ draftAccounts.length }}/{{ MAX_ACCOUNTS }}）</span>
      </div>
      <button
        type="button"
        class="btn sm"
        :disabled="draftAccounts.length >= MAX_ACCOUNTS"
        @click="addAccount"
      >
        <Plus class="h-3.5 w-3.5" /> 添加收款账户
      </button>
    </div>
    <!-- 段级红字 (空列表 / 超限 / 默认数异常) -->
    <div
      v-if="errMap['accounts']"
      class="mt-1 text-[11.5px] leading-[1.6] text-down"
    >
      {{ errMap['accounts'] }}
    </div>

    <div
      v-for="(a, i) in draftAccounts"
      :key="a.id ?? `new-${i}`"
      class="mt-2.5 rounded-[10px] border border-line px-3 py-2.5"
    >
      <div class="flex items-center gap-2">
        <b class="shrink-0 text-[12px]">账户 {{ i + 1 }}</b>
        <span
          v-if="a.def"
          class="badge ok shrink-0"
        >默认</span>
        <span class="flex-1" />
        <button
          v-if="!a.def"
          type="button"
          class="btn sm shrink-0"
          @click="setDefault(i)"
        >
          <Star class="h-3 w-3" /> 设为默认
        </button>
        <button
          type="button"
          class="btn sm danger shrink-0"
          :disabled="isBound(a)"
          :title="isBound(a) ? `已被未付清结算单 ${a.boundBills!.join('、')} 绑定` : '删除此收款账户'"
          @click="removeAccount(i)"
        >
          <Trash2 class="h-3 w-3" /> 移除
        </button>
      </div>

      <div
        v-if="isBound(a)"
        class="mt-1.5 flex flex-wrap items-center gap-x-2 gap-y-1 text-[11.5px] leading-[1.5] text-warn"
      >
        <span class="badge warn inline-flex items-center gap-1">
          <Lock class="h-3 w-3" /> 结算单占用：{{ a.boundBills!.join('、') }}
        </span>
        <span>核心四项（收款银行、行号、账号、开户名）与删除已锁定；仍可切换默认账户或修改备注。</span>
      </div>

      <div class="mt-2 grid gap-x-3 gap-y-2.5 sm:grid-cols-2">
        <div :data-errkey="`accounts.${i}.bank`">
          <label class="text-[12px] font-semibold text-ink-2">
            收款银行 <span class="text-down">*</span>
          </label>
          <OaSelect
            v-model="a.bank"
            class="mt-1"
            :options="bankOptions"
            :disabled="isBound(a)"
          />
          <DictQuickAdd
            v-if="!isBound(a)"
            code="bankList"
            @added="a.bank = $event"
          />
          <div
            v-if="errMap[`accounts.${i}.bank`]"
            class="mt-1 text-[11.5px] leading-[1.6] text-down"
          >
            {{ errMap[`accounts.${i}.bank`] }}
          </div>
        </div>

        <div :data-errkey="`accounts.${i}.bankNo`">
          <label class="text-[12px] font-semibold text-ink-2">
            银行行号 <span class="text-down">*</span>
          </label>
          <input
            v-model="a.bankNo"
            class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px] disabled:bg-panel-2 disabled:text-ink-3"
            :disabled="isBound(a)"
          >
          <div
            v-if="errMap[`accounts.${i}.bankNo`]"
            class="mt-1 text-[11.5px] leading-[1.6] text-down"
          >
            {{ errMap[`accounts.${i}.bankNo`] }}
          </div>
        </div>

        <div :data-errkey="`accounts.${i}.acct`">
          <label class="text-[12px] font-semibold text-ink-2">
            收款人账号 <span class="text-down">*</span>
          </label>
          <input
            v-model="a.acct"
            class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px] disabled:bg-panel-2 disabled:text-ink-3"
            :disabled="isBound(a)"
          >
          <div
            v-if="errMap[`accounts.${i}.acct`]"
            class="mt-1 text-[11.5px] leading-[1.6] text-down"
          >
            {{ errMap[`accounts.${i}.acct`] }}
          </div>
        </div>

        <div :data-errkey="`accounts.${i}.holder`">
          <label class="text-[12px] font-semibold text-ink-2">
            开户名 <span class="text-down">*</span>
          </label>
          <input
            v-model="a.holder"
            class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px] disabled:bg-panel-2 disabled:text-ink-3"
            :disabled="isBound(a)"
          >
          <div
            v-if="errMap[`accounts.${i}.holder`]"
            class="mt-1 text-[11.5px] leading-[1.6] text-down"
          >
            {{ errMap[`accounts.${i}.holder`] }}
          </div>
        </div>

        <div
          class="sm:col-span-2"
          :data-errkey="`accounts.${i}.remark`"
        >
          <label class="text-[12px] font-semibold text-ink-2">
            备注 / 用途（选填）
          </label>
          <input
            v-model="a.remark"
            maxlength="200"
            placeholder="如基本户、专户，便于发起结算时区分"
            class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px]"
          >
          <div
            v-if="errMap[`accounts.${i}.remark`]"
            class="mt-1 text-[11.5px] leading-[1.6] text-down"
          >
            {{ errMap[`accounts.${i}.remark`] }}
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
