<script setup lang="ts">
// 库存预警设置弹窗 (AS6, oa-src 2792ce9 ③): 一行一个当前字典里的资产类别。
// 这张表每次按「系统配置 → 字典管理」的资产类别现渲染 —— 字典里新加的一类自动出现、
// 删掉的一类那一行保存时一并清掉; 空着 = 这一类不预警 (不是「低于 0 才提醒」)。
// W2 换 id 面 (keyed 先行刀 2026-10-19): 提交 assetCat = 字典行 id (后端 saveWarn 归一落 id, S3);
// V62 前的 dict_code 提交由归一三认兼容。本轮只存配置、不做任何展示; 权限复用 asset.edit。
import { computed, ref, shallowRef, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaTable from '@/components/OaTable.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import type { OaCol } from '@/components/OaTable.vue'
import {
  ASSET_WARN,
  ASSET_ITEMS,
  assetDictRows,
  saveAssetWarn,
  statusOf,
  type AssetWarnRow,
} from '@/data/assets';
import { ASSET_STATES } from '@/biz/state-texts.gen';
import { toast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })

const rows = ref<AssetWarnRow[]>([])
const saving = ref(false)
const warnErr = ref('')
const { isDirty } = useFormDirty(() => ({ rows: rows.value }), open)

const cats = computed(() => assetDictRows('assetCat'))

/** 配置页上的行: 字典里每一类一行, 设过值的带值, 没设过的留空 (行键 = 字典行 id, 不是中文名) */
function openRows(): void {
  warnErr.value = ''
  const by = new Map(ASSET_WARN.map((x) => [x.assetCat, x]))
  rows.value = cats.value.map((c) => ({ assetCat: c.id, minQty: by.get(c.id)?.minQty ?? null }))
}

watch(open, (o) => {
  if (o) openRows()
  if (o) warnPage.value = 1
})

// ──── 预警设置表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳; 原无分页迁后带统一分页
// (批2 详情子表先例); 「最低值」格内编辑走 cell-minQty 槽整格接管 (批1 OrgJobPositionPanel 排序
// 输入框先例, 行对象即 rows 元素引用, v-model 直写); 字典空态走外置分支 (批3 customer 先例, OaTable 不触发) ────
const warnPage = shallowRef(1)
const warnPageSize = shallowRef(20)
const warnCols: OaCol<AssetWarnRow>[] = [
  { key: 'cat', title: '资产类别', tdClass: 'whitespace-nowrap text-[12.5px]', text: (r) => cats.value.find((c) => c.id === r.assetCat)?.name ?? r.assetCat },
  { key: 'inUse', title: '当前在用', width: 'w-[140px]', tdClass: 'text-[12.5px] text-ink-2', text: (r) => String(inUseCount(r.assetCat)) },
  { key: 'minQty', title: '最低值（件）', width: 'w-[160px]' },
]

/** 库存预警语义: 某一类的在用件数低于这个值就该补 —— 具体什么时候提示下一轮再做,
 *  这里把「各类别当前在用件数」算出来给个参照 (纯展示, 不构成阈值判定); 双边都是行 id */
function inUseCount(cat: string): number {
  return ASSET_ITEMS.filter((a) => a.cat === cat && statusOf(a) === ASSET_STATES.inUse).length
}

async function saveWarn(): Promise<void> {
  // number 输入框清空后 v-model.number 落 '' —— 统一归一: 空 = 不预警 (null), 其余取整数
  warnErr.value = ''
  const payload = rows.value.map((r) => ({
    assetCat: r.assetCat,
    minQty: r.minQty == null || String(r.minQty).trim() === '' ? null : Number(r.minQty),
  }))
  const bad = payload.find((r) => r.minQty != null && (!Number.isInteger(r.minQty) || r.minQty < 0))
  if (bad) {
    warnErr.value = `「${cats.value.find((c) => c.id === bad.assetCat)?.name ?? bad.assetCat}」的最低值要是不小于 0 的整数件数`
    return
  }
  saving.value = true
  try {
    await saveAssetWarn(payload)
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err') // 服务端 AST-0015 或写闸 403 原句
    saving.value = false
    return
  }
  saving.value = false
  open.value = false
  toast('库存预警设置已保存')
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="admin"
    title="库存预警设置"
    :dirty="isDirty"
    :busy="saving"
    @close="open = false"
  >
    <OaModalCard
      v-if="!rows.length"
      body-class="text-[12px] text-ink-3"
    >
      字典里还没有「资产类别」。
    </OaModalCard>
    <OaModalCard
      v-else
      tone="table"
      body-class="p-2"
    >
      <OaTable
        v-model:page="warnPage"
        v-model:page-size="warnPageSize"
        :cap="false"
        :cols="warnCols"
        :rows="rows"
        :row-key="(r: AssetWarnRow) => r.assetCat"
      >
        <template #cell-minQty="{ row }">
          <input
            v-model.number="row.minQty"
            type="number"
            min="0"
            placeholder="不设预警"
            class="inp h-9 w-full text-[13px]"
          >
        </template>
      </OaTable>
    </OaModalCard>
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
          :disabled="saving"
          @click="saveWarn"
        >
          <Save class="h-3.5 w-3.5" /> {{ saving ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
    <template
      v-if="warnErr"
      #footer-hint
    >
      <span class="text-down">{{ warnErr }}</span>
    </template>
  </Drawer>
</template>
