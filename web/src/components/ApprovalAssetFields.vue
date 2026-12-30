<!-- 发起审批弹窗·资产四型字段 (刀D4 自 ApprovalApplyModal 纯搬移: 资产选择 + 各型业务字段;
     刀5 表单改版: 领用型退役 —— 内置字段只剩 lines 明细行, 渲染移交 ApprovalCustomCtrlFields) -->
<script setup lang="ts">
import { computed } from 'vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { APPROVAL_TEMPLATES, ASSET_LOAN_FORM_TYPE, ASSET_RETURN_FORM_TYPE, ASSET_REPAIR_FORM_TYPE, ASSET_SCRAP_FORM_TYPE, componentFieldSetting } from '@/data/approval'
import { ASSET_ITEMS } from '@/data/assets'
import { statusOf } from '@/data/assetDerived'
import { ASSET_STATES } from '@/biz/state-texts.gen'

const props = defineProps<{
  /** 父弹窗的 reactive 表单本体 (嵌套键直改, buildExt 仍由父统一拼) */
  form: { formType: number | null; assetCode: string; assetUse: string; assetDueOn: string; assetFault: string; assetSentOn: string; assetVendor: string; assetFee: string; assetScrapReason: string; assetScrapOn: string; assetReturnNote: string }
  /** 台账读失败 (父开抽屉时 ensureAssetBoot 的 catch 落位; true = 资产下拉折手填 input 备胎) */
  loadFailed?: boolean
}>()

// 本地别名 = 父 reactive 本体 (同一对象引用): 嵌套键直改即父表单直改, prop 本体不换
const form = props.form

const isAssetLoan = computed(() => form.formType === ASSET_LOAN_FORM_TYPE)
const isAssetReturn = computed(() => form.formType === ASSET_RETURN_FORM_TYPE)
const isAssetRepair = computed(() => form.formType === ASSET_REPAIR_FORM_TYPE)
const isAssetScrap = computed(() => form.formType === ASSET_SCRAP_FORM_TYPE)

/** 资产候选 (台账 live 行按单据类型收紧, 刀 6: 谓词照服务端 AssetKindEnum allowedFrom
 *  同表——送修收「闲置/在用」, 其余三型全量不滤 (领用收「闲置」已随领用改版收进明细行
 *  ApprovalLinesField 的 asset 子格); 读失败折空 → 手填编号兜底) */
const assetOptions = computed(() =>
  ASSET_ITEMS
    .filter((a) => {
      const st = statusOf(a)
      if (isAssetRepair.value) return st === ASSET_STATES.idle || st === ASSET_STATES.inUse
      return true
    })
    .map((a) => ({ id: a.id, name: a.name })))
/** 资产下拉换装 OaSelect (值域 string): 空值槽词面照原, 词面 编号 · 名称 照原 select */
const assetSelectOpts = computed(() => [
  { v: '', t: '（选择资产编号）' },
  ...assetOptions.value.map((a) => ({ v: a.id, t: a.id + ' · ' + a.name })),
])

// v5 样式单源: 描述字段 (归还说明 note / 送修厂商 vendor / 费用预估 fee / 故障描述 fault / 报废原因 reason)
// 的名字/必填/提示按模板当前行; 缺行回退现标签与现提示。41 用途 (use) 不在本页渲染, 不进设置。
/** 字段设置 (formType 可能 null, componentFieldSetting 已容错 = 空名/选填/空提示) */
const settingOf = (key: string): { name: string, required: boolean, hint: string } =>
  componentFieldSetting(form.formType, key)
/** 模板行在本类型上已装载; 缺行 = 缓存未到/读失败 → 锁定必填字段的星按现标签兜底保留 */
const templateRowOn = computed(() => APPROVAL_TEMPLATES[String(form.formType)] !== undefined)
</script>

<template>
  <div>
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">资产<span class="text-down">*</span></label>
    <!-- 四型共用一处; 台账读失败/加载中折下方手填 input 备胎 (只换下拉分支) -->
    <OaSelect
      v-if="assetOptions.length"
      v-model="form.assetCode"
      class="w-full"
      size="md"
      :options="assetSelectOpts"
    />
    <input
      v-else
      v-model="form.assetCode"
      class="inp h-9 w-full font-mono text-[13px]"
      maxlength="32"
      :placeholder="loadFailed ? '资产台账读取失败——手填资产编号' : '资产候选加载中…'"
    >
  </div>
  <div
    v-if="isAssetLoan || isAssetRepair || isAssetScrap"
    class="grid grid-cols-2 gap-3"
  >
    <div v-if="isAssetLoan">
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">预计归还日期<span class="text-down">*</span></label>
      <OaDateField
        v-model="form.assetDueOn"
        class="h-9 w-full text-[13px]"
      />
    </div>
    <div v-if="isAssetRepair">
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">送修日期<span class="text-down">*</span></label>
      <OaDateField
        v-model="form.assetSentOn"
        class="h-9 w-full text-[13px]"
      />
    </div>
    <div v-if="isAssetScrap">
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">报废日期<span class="text-down">*</span></label>
      <OaDateField
        v-model="form.assetScrapOn"
        class="h-9 w-full text-[13px]"
      />
    </div>
    <div v-if="isAssetRepair">
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ settingOf('vendor').name || '送修厂商' }}<span
        v-if="settingOf('vendor').required"
        class="text-down"
      >*</span></label>
      <input
        v-model="form.assetVendor"
        class="inp h-9 w-full text-[13px]"
        maxlength="100"
        :placeholder="settingOf('vendor').hint || '可留空'"
      >
    </div>
    <div v-if="isAssetRepair">
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ settingOf('fee').name || '费用预估（元）' }}<span
        v-if="settingOf('fee').required"
        class="text-down"
      >*</span></label>
      <input
        v-model="form.assetFee"
        class="inp h-9 w-full text-[13px]"
        maxlength="20"
        :placeholder="settingOf('fee').hint || '可留空，只登记不对账'"
      >
    </div>
  </div>
  <div v-if="isAssetRepair">
    <!-- 故障描述: 名字可改而必填锁死 (字段表 requiredLocked=true) —— 模板行缺失时星按现标签兜底 -->
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ settingOf('fault').name || '故障描述' }}<span
      v-if="settingOf('fault').required || !templateRowOn"
      class="text-down"
    >*</span></label>
    <OaTextarea
      v-model="form.assetFault"
      maxlength="500"
      :placeholder="settingOf('fault').hint || '例如：键盘失灵'"
    />
  </div>
  <div v-if="isAssetScrap">
    <!-- 报废原因: 同上 (名字可改, 必填锁死, 缺行兜底星) -->
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ settingOf('reason').name || '报废原因' }}<span
      v-if="settingOf('reason').required || !templateRowOn"
      class="text-down"
    >*</span></label>
    <OaTextarea
      v-model="form.assetScrapReason"
      maxlength="500"
      :placeholder="settingOf('reason').hint || '例如：主板损坏无法开机'"
    />
  </div>
  <div v-if="isAssetReturn">
    <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ settingOf('note').name || '归还说明' }}<span
      v-if="settingOf('note').required"
      class="text-down"
    >*</span></label>
    <input
      v-model="form.assetReturnNote"
      class="inp h-9 w-full text-[13px]"
      maxlength="200"
      :placeholder="settingOf('note').hint || '可留空——批完资产回「闲置」，在借随之清'"
    >
  </div>
</template>
