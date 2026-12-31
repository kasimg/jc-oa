<script setup lang="ts">
// 维护字典抽屉 (右侧 drawer) — 对照 SRC System.vue :531-592 与 biz/dict.js (F116, diff-R16 §7)
// 三态: 普通字典(标识+名称, 自由增删) / 只改叫法型(payWay: 编码在代码里认, 只读列) / keyed(assetOrg/assetCat:
// 英文标识嵌资产编号=生成时快照, 引用走行 id —— W1 起行结构与普通字典同构, 差异=新增标识必填+已存行不可删)
// 校验与文案单源在 biz/dict.ts; 写路径统一走 data/system 的 saveDictValues: mock 轨改内存 (含 keys), API 轨 /system/dictSave 后回灌
import { computed, ref, watch } from 'vue'
import { Plus, Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  codedDictNext,
  isCodeBound,
  isKeyedDict,
  keyedDictNext,
  hasStagePlus,
  plainDictNext,
  plainDictRows,
  STAGE_PLUS_MSG,
  usedDictIds,
  type DictEditRow,
} from '@/biz/dict'
import { renameDictType, saveDictValues, type DictRow } from '@/data/system'
import { ASSET_ITEMS } from '@/data/assets'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean; dict: DictRow | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const keyed = computed(() => !!props.dict && isKeyedDict(props.dict.code))
const coded = computed(() => !!props.dict && !keyed.value && isCodeBound(props.dict.code))

const items = ref<DictEditRow[]>([]) // 普通字典与 keyed 共用编辑行 (W1 并构): v=标识, t=名称, was=原名称, wasV=原标识
const vals = ref<string[]>([]) // 只改叫法型: 名称列 (编码只读, 不进编辑行)
/** 字典名称草稿 (改显示名, 编码冻结 —— 与枚举值同一次保存提交) */
const dictName = ref('')
const saving = ref(false)
const { isDirty } = useFormDirty(
  () => ({ dictName: dictName.value, items: items.value, vals: vals.value }),
  () => props.open,
)
/** acceptStage 执行环节值禁用 +/＋：红字提示并禁用保存 */
const plusErr = computed(() => {
  if (props.dict?.code !== 'acceptStage') return ''
  const names = keyed.value ? items.value.map((x) => x.t) : coded.value ? vals.value : items.value.map((x) => x.t)
  const bad = names.map((v) => String(v).trim()).filter(hasStagePlus)
  return bad.length ? `${STAGE_PLUS_MSG}（${bad.join('、')}）` : ''
})

/** 哪些行 id 已被资产档案对应列占住 —— 「已被资产引用」badge 判据 (W2 换 id 面: 资产列现值=行 id 文本,
 *  S3 V62 刷轨; 未命中存量中文名/空串自然不命中, usedDictIds 注释有账) */
const usedIds = computed(() => {
  if (!props.dict || !keyed.value) return new Set<string>()
  return usedDictIds(ASSET_ITEMS, props.dict.code === 'assetOrg' ? 'org' : 'cat')
})

// 编辑态写路径: plainDictRows 吃 values/原始平行数组是写助手输入 (T3 显式保持) ——
// keyed 轨标识列吃 idents (hydrate 回灌 c / 保存回行), mock 轨无 idents 回落 keys (种子 keys 即英文标识);
// keyed 行另附 id (S2b 行级 diff 行账, 保存原样透传; 新增行 id 空)
watch(() => [props.open, props.dict] as const, () => {
  if (!props.open || !props.dict) return
  dictName.value = props.dict.name
  if (coded.value) {
    vals.value = props.dict.values.map((v) => v)
    items.value = []
  } else {
    const idents = keyed.value ? (props.dict.idents ?? props.dict.keys ?? []) : (props.dict.keys ?? [])
    const ids = keyed.value ? (props.dict.ids ?? []) : []
    items.value = plainDictRows(props.dict.values, idents).map((r, i) => ({ ...r, id: ids[i] ?? '' }))
    vals.value = []
  }
})

function addValue(): void {
  items.value.push({ v: '', t: '', was: '', wasV: '', id: '' })
}
async function save(): Promise<void> {
  if (!props.dict || saving.value || plusErr.value) return
  // 行级动态文案 (含行号) 对不上单一字段, 校验与写失败统一走全局 toast
  let names: string[]
  let keys: string[] | undefined
  let ids: string[] | undefined
  if (coded.value) {
    const next = codedDictNext(props.dict.values.length, vals.value)
    if (typeof next === 'string') { toast(next, 'err'); return }
    names = next // keys 不回传: 编码只读, 保存保留原值
  } else if (keyed.value) {
    const next = keyedDictNext(items.value)
    if (typeof next === 'string') { toast(next, 'err'); return }
    names = next.names
    keys = next.keys // keyed 与 plain 同参数通道: codes=英文标识 (S2 并轨后后端来者不拒)
    ids = next.ids // S2b: 行 id 行账同批上送, 后端按行对账保 id
  } else {
    const next = plainDictNext(items.value)
    if (typeof next === 'string') { toast(next, 'err'); return }
    names = next.names
    keys = next.keys
  }
  saving.value = true
  try {
    await renameDictType(props.dict.code, dictName.value)
    await saveDictValues(props.dict.code, names, keys, ids)
    emit('saved')
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <!-- 壳收编通用 Drawer (Z2a): 宽 560 / z-50 缺省 / 内容区自滚 (max-h-full 内滚, header·footer 定住) -->
  <Drawer
    v-if="open && dict"
    :open="open"
    module="system"
    :title="`维护字典：${dict.name}`"
    size="sm"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <template #subtitle>
      编码 <span class="font-mono">{{ dict.code }}</span>
    </template>

    <OaModalCard>
      <!-- 字典名称: 改显示名, 编码冻结 (字典项/审批控件/业务单据全引编码); 与枚举值同一次保存提交 -->
      <OaFormField
        label="字典名称"
        span="full"
        :error="plusErr"
      >
        <input
          v-model="dictName"
          class="inp h-9 w-full text-[13px]"
          placeholder="字典名称"
          aria-label="字典名称"
        >
      </OaFormField>
    </OaModalCard>

    <OaModalCard title="枚举值">
      <!-- keyed 字典 (使用部门(原公司) / 资产类别): 英文标识参与资产编号拼接 (生成时快照), 行结构与普通字典同构 -->
      <template v-if="keyed">
        <div class="mb-1.5 flex items-center gap-2.5">
          <span class="w-[150px] shrink-0 text-[12.5px] font-semibold text-ink-2">英文标识</span>
          <span class="flex-1 text-[12.5px] font-semibold text-ink-2">名称</span>
          <span class="w-[52px] shrink-0" />
        </div>
        <div
          v-for="(it, i) in items"
          :key="i"
          class="mb-2.5 flex items-center gap-2.5"
        >
          <input
            v-model="it.v"
            class="inp h-9 iw-m shrink-0 font-mono text-[13px]"
            maxlength="32"
            :placeholder="it.wasV ? '英文标识' : '英文标识（必填），如 BJBDN'"
            :aria-label="`第 ${i + 1} 项的英文标识`"
          >
          <input
            v-model="it.t"
            class="inp h-9 flex-1 text-[13px]"
            placeholder="名称"
            :aria-label="`第 ${i + 1} 项的名称`"
          >
          <button
            v-if="!it.was"
            class="btn sm danger w-[52px] shrink-0"
            @click="items.splice(i, 1)"
          >
            移除
          </button>
          <span
            v-else-if="usedIds.has(it.id ?? '')"
            class="badge plain shrink-0"
          >已被资产引用</span>
          <span
            v-else
            class="shrink-0 text-[12px] text-ink-3"
          >不可删除</span>
        </div>
        <button
          class="btn sm mt-1"
          @click="addValue"
        >
          <Plus class="h-[14px] w-[14px]" /> 新增一项
        </button>
      </template>

      <!-- 带编码的字典要当场说清能改什么: 不说的话, 没有删除键会被当成页面坏了 -->
      <template v-else-if="coded">
        <div
          v-for="(_, i) in vals"
          :key="i"
          class="mb-2.5 flex items-center gap-2.5 last:mb-0"
        >
          <span class="flex h-7 w-7 shrink-0 items-center justify-center rounded-full border border-line text-[12px] text-ink-3">{{ i + 1 }}</span>
          <span class="w-[150px] shrink-0 font-mono text-[13px] text-ink-3">{{ dict.keys?.[i] }}</span>
          <input
            v-model="vals[i]"
            class="inp h-9 flex-1 text-[13px]"
            :aria-label="`第 ${i + 1} 项的名称`"
          >
        </div>
      </template>

      <!-- 普通字典: 标识 + 名称。新增时标识必填; 已存标识可改可补填 (CT2 锁解除), 唯不能清空; 名称随时能改 -->
      <template v-else>
        <div class="mb-1.5 flex items-center gap-2.5">
          <span class="w-7 shrink-0" />
          <span class="w-[150px] shrink-0 text-[12.5px] font-semibold text-ink-2">标识</span>
          <span class="flex-1 text-[12.5px] font-semibold text-ink-2">名称</span>
          <span class="w-[52px] shrink-0" />
        </div>
        <div
          v-for="(it, i) in items"
          :key="i"
          class="mb-2.5 flex items-center gap-2.5"
        >
          <span class="flex h-7 w-7 shrink-0 items-center justify-center rounded-full border border-line text-[12px] text-ink-3">{{ i + 1 }}</span>
          <input
            v-model="it.v"
            class="inp h-9 iw-m shrink-0 font-mono text-[13px]"
            maxlength="32"
            :placeholder="it.was ? '补填标识（可空）' : '标识（可空），如 EDU'"
            :aria-label="`第 ${i + 1} 项的标识`"
          >
          <input
            v-model="it.t"
            class="inp h-9 flex-1 text-[13px]"
            placeholder="名称"
            :aria-label="`第 ${i + 1} 项的名称`"
          >
          <button
            class="btn sm danger w-[52px] shrink-0"
            :disabled="items.length <= 1"
            @click="items.splice(i, 1)"
          >
            删除
          </button>
        </div>
        <button
          class="btn sm mt-1"
          @click="addValue"
        >
          <Plus class="h-[14px] w-[14px]" /> 新增枚举值
        </button>
      </template>
    </OaModalCard>

    <template #footer>
      <div class="flex items-center justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="saving || !!plusErr"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ saving ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
