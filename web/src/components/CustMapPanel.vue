<script setup lang="ts">
// 客户名称映射（PDF 购方全称 → 汇总名，跟客户主档 short）—— /invoices「客户名称映射」抽屉与 /ar 销项发票「客户名称映射」子页签复用同一份（F95，不产生第二套口径）
// 数据源 = invoices.ts CUST_MAP 单源；汇总名不手填、渲染时取主档 short；新增/编辑走 addCustMap/updateCustMap（双轨）
import { computed, ref, shallowRef } from 'vue'
import { X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { CUSTOMERS } from '@/data/customers'
import { CUST_MAP, addCustMap, updateCustMap, type CustMapRow } from '@/data/invoices'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { useFormDirty } from '@/composables/useFormDirty'
import { useDialogForm } from '@/composables/useDialogForm'
import { custOptionText } from '@/biz/customers'
import { custShortText } from '@/utils/format'
import { PT } from '@/permPoints'

// P2 按钮闸 (刀5-F3): 映射新增/编辑走 /ar/custmap-add|update = ar.entry (ar 页头「新增映射」同点已闸,
// 行内「编辑」在组件内闸 —— /ar 与 /invoices 两处共用同收)
const auth = useAuthStore()

const mapOpen = ref(false)
const mapIdx = ref(-1) // -1 = 新增
const mpPdf = ref('')
const mpCust = ref('')
const fErr = ref({ pdf: '', cust: '' })
const { isDirty } = useFormDirty(() => ({ pdf: mpPdf.value, cust: mpCust.value }), mapOpen)
/** 关联客户选项 (通用单选下拉 OaSelect): 空值槽 = （请选择）, 标签照原 select 词面 客户名（客户id） */
const custOptions = computed(() => [
  { v: '', t: '（请选择）' },
  ...CUSTOMERS.map((c) => ({ v: c.id, t: custOptionText(c) })),
])
const {
  err: mpErr, saving: mpSaving, run: doMap, reset: mpReset,
} = useDialogForm({
  validate: () => {
    fErr.value = { pdf: '', cust: '' }
    if (!mpPdf.value.trim()) { fErr.value.pdf = 'PDF 全称必填'; return 'PDF 全称必填' }
    if (!mpCust.value) { fErr.value.cust = '请选择关联客户'; return '请选择关联客户' }
    return ''
  },
  act: async () => {
    const idx = mapIdx.value // await 前先抓下标, 防止重注后错位
    const ok = idx < 0 ? await addCustMap(mpPdf.value.trim(), mpCust.value) : await updateCustMap(idx, mpPdf.value.trim(), mpCust.value)
    if (!ok) {
      toast('该 PDF 全称已有映射', 'err')
      throw new Error('该 PDF 全称已有映射')
    }
  },
  after: () => {
    toast(mapIdx.value < 0 ? '映射已添加' : '映射已更新')
    mapOpen.value = false
  },
})
function openMap(idx: number): void {
  mapIdx.value = idx
  const row = idx >= 0 ? CUST_MAP[idx] : undefined
  mpPdf.value = row?.pdf ?? ''
  mpCust.value = row?.cust ?? (CUSTOMERS[0]?.id ?? '')
  fErr.value = { pdf: '', cust: '' }
  mpReset()
  mapOpen.value = true
}

// 宿主（卡片头 / 抽屉脚）的「新增映射」钮通过 ref 调用，弹窗与表格保持单源
defineExpose({ openAdd: () => openMap(-1) })

// —— 映射表 (OaTable 刀3批3: 无分页小列表迁后带统一分页; 行内「编辑」收编 actions, 编辑按下标定位 ——
// pdf 唯一 (addCustMap 拒重), 行对象即 CUST_MAP 元素, indexOf 取回原下标与 openMap 原口径一致) ——
const mapPage = shallowRef(1)
const mapPageSize = shallowRef(20)

const mapCols: OaCol<CustMapRow>[] = [
  { key: 'pdf', title: 'PDF 全称', filterType: 'text' },
  { key: 'short', title: '汇总名', width: 'w-[160px]', filterType: 'enum', tdClass: 'whitespace-nowrap font-bold', text: (m) => custShortText(m.customerShort, m.cust) },
  { key: 'cust', title: '关联客户', width: 'w-[140px]', filterType: 'enum', tdClass: 'whitespace-nowrap text-ink-2' },
  { key: 'op', title: '操作', width: 'w-[90px]', type: 'actions', acts: () => (auth.hasPoint(PT['ar.entry']) ? [{ k: 'edit', t: '编辑', icon: 'pencil' }] : []) },
]

function onMapAct(m: CustMapRow, k: string): void {
  if (k === 'edit') openMap(CUST_MAP.indexOf(m))
}
</script>

<template>
  <div>
    <OaTable
      v-model:page="mapPage"
      v-model:page-size="mapPageSize"
      header-filter
      :cols="mapCols"
      :rows="CUST_MAP"
      :row-key="(m: CustMapRow) => m.pdf"
      empty-text="还没有映射：首次启用时系统基于历史发票明细自动生成骨架，需人工核对补全"
      @act="onMapAct"
    />

    <!-- 新增 / 编辑映射: 预设1无头细框白卡 -->
    <Drawer
      :open="mapOpen"
      size="sm"
      :title="mapIdx < 0 ? '新增映射' : '编辑映射'"
      module="finance"
      :dirty="isDirty"
      :busy="mpSaving"
      @close="mapOpen = false"
    >
      <OaModalCard>
        <div class="space-y-3">
          <OaFormField
            label="PDF 全称"
            required
            :error="fErr.pdf"
          >
            <input
              v-model="mpPdf"
              class="inp h-9 w-full text-[13px]"
              :readonly="mapIdx >= 0"
              placeholder="如 北京某某科技有限公司"
            >
          </OaFormField>
          <OaFormField
            label="关联客户"
            required
            :error="fErr.cust"
          >
            <OaSelect
              v-model="mpCust"
              class="w-full"
              size="md"
              :options="custOptions"
              placeholder="（请选择）"
            />
          </OaFormField>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="mapOpen = false"
          >
            <X class="h-3.5 w-3.5" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="mpSaving"
            @click="doMap"
          >
            {{ mapIdx < 0 ? '新增' : '保存' }}
          </button>
        </div>
      </template>
      <template
        v-if="mpErr"
        #footer-hint
      >
        <span class="text-down">{{ mpErr }}</span>
      </template>
    </Drawer>
  </div>
</template>
