<script setup lang="ts">
// 供应商详情·概览页签 (2026-11-01 自 views/supplier/index.vue 抽出, 巨页续拆批次2; 样式统一刀3 改名「概览」):
// 基础信息/资质·税务两节 KvGrid V2 + 右栏基地展示; 纯只读渲染, 零事件。
// KpiStrip 归 SupplierOverviewTab (页面模板统一刀3 随概览签收编; 本件只吃 rec)。
import { computed } from 'vue'
import { Download, Eye } from 'lucide-vue-next'
import KvGrid from '@/components/KvGrid.vue'
import type { KvSectionData } from '@/components/KvGrid.vue'
import { fileSizeOfKb } from '@/utils/format'
import { downloadLink, previewLink } from '@/biz/preview'
import { BASE_KV_ROWS, QUAL_KV_ROWS, fieldShown, type Supplier } from '@/data/suppliers'

const props = defineProps<{ rec: Supplier }>()

function val(s: Supplier, k: keyof Supplier): string {
  const raw = s[k]
  if (typeof raw === 'boolean') return raw ? '是' : '否'
  if (k === 'capital' || k === 'lastRevenue') return raw ? `${String(raw)} 万` : '—'
  if (typeof raw === 'number') return raw ? String(raw) : '—'
  const str = String(raw ?? '')
  if (!str) return '—'
  return str
}

/** 只读页签的字段行 (2026-10-30 并轨): 与抽屉同一条 fieldShown —— 企业档不再渲染个人证件行
 *  (此前企业档连 person_id_no 镜像行都平铺出来), 个人档不渲染法人/执照那几行。
 *  V2 两节 = 原两张卡 (基础信息 / 资质 · 税务); 不按行数硬切成「续 N」, 业务语义优先。 */
const sections = computed<KvSectionData[]>(() => {
  const pick = (rows: typeof BASE_KV_ROWS): { k: string, v: string }[] =>
    rows.filter((f) => fieldShown(f, props.rec.type)).map((f) => ({ k: f.label, v: val(props.rec, f.k) }))
  return [
    { title: '基础信息', items: pick(BASE_KV_ROWS) },
    {
      title: '框架协议',
      items: props.rec.agreements?.length
        ? props.rec.agreements.map((a, i) => ({
            k: a.def ? '默认协议' : `框架协议 ${i + 1}`,
            v: [a.agreementNo || '编号待补', a.signedOn || '签署日期待补', a.remark].filter(Boolean).join(' · '),
          }))
        : [{ k: '框架协议号', v: '未维护' }],
    },
    { title: '资质 / 税务', items: pick(QUAL_KV_ROWS) },
  ]
})
</script>

<template>
  <div
    class="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_340px]"
  >
    <div class="card card-pad">
      <KvGrid :sections="sections" />
    </div>
    <div class="card card-pad">
      <div class="text-[15px] font-bold">
        基地展示
      </div>
      <div
        v-if="!rec.bases.length"
        class="mt-2 text-[12.5px] text-ink-3"
      >
        还没有上传基地照片（须包含 logo）
      </div>
      <div
        v-for="(file, i) in rec.bases"
        :key="i"
        class="mt-2 flex items-center gap-3 rounded-[9px] bg-panel-2 px-3 py-2.5 text-[12.5px]"
      >
        <span class="min-w-0 flex-1 truncate">{{ file.name }}</span>
        <span class="shrink-0 text-ink-3">{{ fileSizeOfKb(file.size) }}</span>
        <template v-if="downloadLink(file)">
          <a
            v-if="previewLink(file)"
            class="btn sm shrink-0"
            :href="previewLink(file)"
            target="_blank"
            rel="noopener"
          >
            <Eye class="h-[13px] w-[13px]" /> 预览
          </a>
          <a
            class="btn sm shrink-0"
            :href="downloadLink(file)"
            target="_blank"
            rel="noopener"
          >
            <Download class="h-[13px] w-[13px]" /> 下载
          </a>
        </template>
      </div>
    </div>
  </div>
</template>
