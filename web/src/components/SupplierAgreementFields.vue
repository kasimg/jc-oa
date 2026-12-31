<script setup lang="ts">
import { watch } from 'vue'
import OaDateField from '@/components/OaDateField.vue'
import { isAgreementComplete } from '@/data/supFields'
import type { SupplierAgreement } from '@/data/suppliers'

const props = defineProps<{ original: SupplierAgreement[], error?: string }>()
const rows = defineModel<SupplierAgreement[]>({ required: true })
const limit = 20

function locked(row: SupplierAgreement): SupplierAgreement | undefined {
  return row.id ? props.original.find((a) => a.id === row.id && a.boundBills?.length) : undefined
}

function complete(row: SupplierAgreement): boolean {
  return isAgreementComplete(row)
}

function selectDefault(selected?: SupplierAgreement): void {
  for (const row of rows.value) row.def = row === selected
}

watch(() => rows.value.map((row) => complete(row)), () => {
  selectDefault(rows.value.find((a) => a.def && complete(a)) ?? rows.value.find(complete))
}, { immediate: true })

function addAgreement(): void {
  if (rows.value.length < limit) rows.value.push({ agreementNo: '', signedOn: '', remark: '', def: false })
}
</script>

<template>
  <section
    class="mt-5"
    data-errkey="agreements"
  >
    <div class="flex items-center justify-between">
      <div class="text-[13.5px] font-bold">
        框架协议 <span class="text-[12px] font-normal text-ink-3">（{{ rows.length }}/{{ limit }}）</span>
      </div>
      <button
        type="button"
        class="btn sm"
        :disabled="rows.length >= limit"
        @click="addAgreement"
      >
        添加框架协议
      </button>
    </div>
    <p
      v-if="error"
      class="mt-1 text-[12px] text-down"
    >
      {{ error }}
    </p>
    <div
      v-for="(row, i) in rows"
      :key="row.id ?? i"
      class="mt-2.5 rounded-[10px] border border-line px-3 py-2.5 text-[12.5px]"
    >
      <div class="flex items-center gap-2">
        <b>协议 {{ i + 1 }}</b>
        <span
          v-if="row.def"
          class="badge ok"
        >默认</span>
        <span class="flex-1" />
        <button
          v-if="!row.def"
          type="button"
          class="btn sm"
          :disabled="!complete(row)"
          @click="selectDefault(row)"
        >
          设为默认
        </button>
        <button
          type="button"
          class="btn sm danger"
          :disabled="!!locked(row)"
          @click="rows.splice(i, 1)"
        >
          删除
        </button>
      </div>
      <p
        v-if="locked(row)"
        class="mt-2 text-ink-3"
      >
        未付清结算单占用 · {{ locked(row)?.boundBills?.join('、') }}
      </p>
      <div class="mt-2 grid gap-3 sm:grid-cols-2">
        <label>框架协议号 *
          <input
            v-model="row.agreementNo"
            class="inp mt-1 h-8 w-full disabled:bg-panel-2"
            maxlength="64"
            :disabled="!!locked(row)"
          >
        </label>
        <label>签署日期 *
          <OaDateField
            v-model="row.signedOn"
            class="mt-1 h-8 w-full"
            :disabled="!!locked(row)?.signedOn"
          />
        </label>
        <label class="sm:col-span-2">备注／用途
          <input
            v-model="row.remark"
            class="inp mt-1 h-8 w-full"
            maxlength="200"
            placeholder="选填"
          >
        </label>
      </div>
    </div>
  </section>
</template>
