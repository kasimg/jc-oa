<script setup lang="ts">
import { computed, reactive, ref, shallowRef, watch } from "vue";
import { onLoad } from "@dcloudio/uni-app";

import ApprovalAttachPicker from "@/components/ApprovalAttachPicker.vue";
import BizButton from "@/components/BizButton.vue";
import OaPicker from "@/components/OaPicker.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import ApprovalCtrlFields from "./ApprovalCtrlFields.vue";
import ApprovalOvertimeSection from "./ApprovalOvertimeSection.vue";
import ApprovalOutingSection from "./ApprovalOutingSection.vue";
import ApprovalPatchCardSection from "./ApprovalPatchCardSection.vue";
import ApprovalShiftSwapSection from "./ApprovalShiftSwapSection.vue";
import ApprovalLeaveQualSection from "./ApprovalLeaveQualSection.vue";
import { usePersonalLeaveHours } from "./usePersonalLeaveHours";
import type { Option } from "@/biz/options";
import { dateText } from "@/biz/format";
import {
  ASSET_ISSUE_FORM_TYPE,
  ASSET_LOAN_FORM_TYPE,
  ASSET_REPAIR_FORM_TYPE,
  ASSET_RETURN_FORM_TYPE,
  ASSET_SCRAP_FORM_TYPE,
  ATTACH_MAX,
  CC_MAX,
  CHAIN_MAX,
  CANCEL_LEAVE_FORM_TYPE,
  CUSTOM_CONTROL_AMOUNT,
  CUSTOM_CONTROL_ATTACH,
  LEAVE_CODE_PERSONAL,
  LEAVE_FORM_TYPE,
  LEAVE_TYPE_FALLBACKS,
  OUTING_FORM_TYPE,
  OVERTIME_FORM_TYPE,
  PATCH_CARD_FORM_TYPE, SHIFT_SWAP_FORM_TYPE,
  SLOT_OPTIONS,
  BUILTIN_CTRL_BLOCKED,
  TRIP_FORM_TYPE,
  applyFormTypeOptions,
  attachCtrlMetaOf,
  attachRoomPicks,
  blankBuiltinExtFields,
  buildAssetIssueExt,
  buildCustomCtrlsPayload,
  buildExtFor,
  ccCandidatesOf,
  ctrlInstanceName,
  ctrlLinesSum,
  ctrlTypeId,
  customAmountOnFor,
  customCtrlRenderList,
  isCustomFormType,
  outingDurationText,
  toApprovalAttach,
  type ApprovalAttachFile,
  type ApprovalCtrlMeta,
} from "@/biz/approval";
import { showFailure, showHint, submitWithToast } from "@/data/feedback";
import { pickApprovalImages, useApprovalStore } from "@/data/approval";
import { fetchLeaveEstimate, type LeaveEstimate } from "@/data/attendance";
import { useDictStore } from "@/data/dict";
import { previewFile, uploadApprovalFile } from "@/data/files";

/** 发起审批表单页（审批线刀2 切片2）—— 镜像 web ApprovalApplyModal 全型面：型选择（服务端
 *  customtype 行 launchable 清单，名/止日必填同源下发）
 *  → 内置型分型固定字段（请假假种/时段或事假日期+时刻、补卡、资产五型、出差公出地点、销假原单号；其余型公共字段）
 *  + 自定义型动态控件 → 事由（内置型必填）→ 附件（图片 ≤ 上限）→ 抄送 → 审批链（flowdef 启用 =
 *  配置物化不出手选，否则手选有序链）。校验/ext 拼装单源在 biz（buildExtFor/buildCustomCtrlsPayload/
 *  buildApprovalPayload），IO 只在 store。 */

const store = useApprovalStore();
const dict = useDictStore();

const minTs = new Date(2020, 0, 1).getTime();
const maxTs = new Date(2035, 0, 1).getTime();

/** 审批类型（OaPicker string 值域；空 = 未选，不预选 —— 发起什么类型是用户的决定） */
const formType = shallowRef("");
const formTypeNum = computed(() => (formType.value === "" ? null : Number(formType.value)));

/** 审批类型下拉（只显示流程名，无「内置 · / 自定义 ·」前缀 —— D7 文案全局统一） */
const typeOptions = computed<Option[]>(() =>
  applyFormTypeOptions(store.customTypeRows).map((t) =>
    ({ label: t.label, value: String(t.code) }),
  ),
);

// ──── 分型判定（镜像 web 同名 computed） ────

const isCustom = computed(() => isCustomFormType(formTypeNum.value));
const customRow = computed(() =>
  formTypeNum.value == null ? undefined : store.customTypeRows.find((t) => t.formType === formTypeNum.value),
);
const customControls = computed(() => {
  const list = customCtrlRenderList(customRow.value);
  // 内置型镜像 web: 剔控件库三件 (金额/假期类型/明细与顶层列双轨; 领用 40 明细走模板 lines 不剔)
  const controls = isCustom.value || isAssetIssue.value
    ? list
    : list.filter((k) => !BUILTIN_CTRL_BLOCKED.includes(ctrlTypeId(k)));
  // 金额只属自定义型: 内置/40 残留 amount 键不渲染 (照 web 同判)
  const out = isCustom.value ? controls : controls.filter((k) => ctrlTypeId(k) !== CUSTOM_CONTROL_AMOUNT);
  // 存量兜底: 类型启金额但清单缺该键时补一键 (照 web 同式)
  if (customAmountOn.value && !out.some((k) => ctrlTypeId(k) === CUSTOM_CONTROL_AMOUNT)) {
    out.push(CUSTOM_CONTROL_AMOUNT);
  }
  return out;
});
/** 控件区开: 自定义型/领用型恒开; 内置型模板配了控件才开 (2026-12-07 补内置型控件渲染, 解 APR-1099 无字段可填) */
const ctrlAreaOn = computed(() => isCustom.value || isAssetIssue.value || customControls.value.length > 0);
/** 控件区标题: 单控件取其名 (请假模板 = 请假事由), 多控件保持「表单」 */
const ctrlAreaTitle = computed(() => {
  if (customControls.value.length === 1) {
    return customMeta.value[customControls.value[0]]?.name || "表单";
  }
  return "表单";
});
/** 控件区位置：true = 通用控件区渲染在业务字段组之前（模板 ext controlsFirst；缺键折 false） */
const controlsFirst = computed(() => customRow.value?.controlsFirst === true);
const customMeta = computed<Record<string, ApprovalCtrlMeta>>(() => customRow.value?.meta ?? {});
const customAmountOn = computed(() => customAmountOnFor(formTypeNum.value, customRow.value));
/** 段 B 控件驱动：自定义型模板配了 attach 才出附件区（内置型恒出）；标签/必传/上限按配置 */
const attachOn = computed(() => !isCustom.value || customControls.value.some((k) => ctrlTypeId(k) === CUSTOM_CONTROL_ATTACH));
const attachMeta = computed(() => attachCtrlMetaOf(customControls.value, customMeta.value));
const attachMax = computed(() => attachMeta.value?.maxFiles ?? ATTACH_MAX);
const attachLabel = computed(() =>
  attachMeta.value
    ? `${attachMeta.value.name || "附件"}（${attachMeta.value.required ? "必传" : "可空"}，至多 ${attachMax.value} 个）`
    : "",
);
/** 必传附件前置闸（后端 ATTACH_INVALID 同句；文案镜像 web submit） */
const attachRequired = computed(() => attachMeta.value?.required ?? false);

const isLeave = computed(() => formTypeNum.value === LEAVE_FORM_TYPE);
const isPersonalLeave = computed(() => isLeave.value && ext.leaveType === LEAVE_CODE_PERSONAL);
const isPatchCard = computed(() => formTypeNum.value === PATCH_CARD_FORM_TYPE);
const isShiftSwap = computed(() => formTypeNum.value === SHIFT_SWAP_FORM_TYPE);
const isTripOrOuting = computed(() => formTypeNum.value === TRIP_FORM_TYPE || formTypeNum.value === OUTING_FORM_TYPE);
const isCancelLeave = computed(() => formTypeNum.value === CANCEL_LEAVE_FORM_TYPE);
const isAsset = computed(() =>
  [
    ASSET_ISSUE_FORM_TYPE,
    ASSET_LOAN_FORM_TYPE,
    ASSET_RETURN_FORM_TYPE,
    ASSET_REPAIR_FORM_TYPE,
    ASSET_SCRAP_FORM_TYPE,
  ].includes(formTypeNum.value ?? -1),
);
/** 领用型 40: 内置资产字段族退役, 表单 = 模板 lines 明细行 (asset+number) + 可追加自定义控件 (镜像 web) */
const isAssetIssue = computed(() => formTypeNum.value === ASSET_ISSUE_FORM_TYPE);
const isAssetLoan = computed(() => formTypeNum.value === ASSET_LOAN_FORM_TYPE);
const isAssetRepair = computed(() => formTypeNum.value === ASSET_REPAIR_FORM_TYPE);
const isAssetScrap = computed(() => formTypeNum.value === ASSET_SCRAP_FORM_TYPE);
/** 止日必填吃类型行服务端投影（缓存缺行 = 不强制，后端 ApprovalTypeEnum 同判据兜底） */
const endRequired = computed(() => customRow.value?.endRequired === true);
/** 自定义型全去预设：起止日期/申请事由不出（单上要什么由类型模板的控件决定；内置型照旧） */
const customNoPreset = computed(() => isCustom.value);

// ──── 表单字段 ────

/** 内置型分型字段（ext 拼装单源吃本形状；数值列 picker string 桥接） */
const ext = reactive(blankBuiltinExtFields());
const reason = shallowRef("");
const startTs = shallowRef(Date.now());
const endTs = shallowRef(Date.now());
const workTs = shallowRef(Date.now());
const assetDueTs = shallowRef(Date.now());
const assetSentTs = shallowRef(Date.now());
const assetScrapTs = shallowRef(Date.now());
const amount = shallowRef("");
/** 动态控件填写值（键 = 控件实例 id；切型清空） */
const ctrlValues = reactive<Record<string, string>>({});
/** 金额控件实例 id（值落单据顶层 amount 列；模板缺键兜底 "amount"） */
const amountCtrlKey = computed(
  () => customControls.value.find((k) => ctrlTypeId(k) === CUSTOM_CONTROL_AMOUNT) ?? "",
);
const amountMeta = computed(() => (amountCtrlKey.value ? customMeta.value[amountCtrlKey.value] : undefined));
const amountLabel = computed(
  () => amountMeta.value?.name || ctrlInstanceName(amountCtrlKey.value || CUSTOM_CONTROL_AMOUNT),
);
const amountRequired = computed(() => amountMeta.value?.required ?? false);
const amountHint = computed(() => amountMeta.value?.hint ?? "");
/** 控件载荷取值（金额键并入单据顶层 amount；渲染用不着，仅提交校验吃，镜像 web ctrlValuesForArea） */
const ctrlValuesForPayload = computed<Record<string, string>>(() =>
  amountCtrlKey.value ? { ...ctrlValues, [amountCtrlKey.value]: amount.value } : ctrlValues,
);

/** 内置型 ext = 业务键 + 模板控件值 (镜像 web withCtrls; 无控件值原样透传) */
function withBuiltinCtrls(base: string): string {
  const ctrls = buildCustomCtrlsPayload(customControls.value, customMeta.value, ctrlValues);
  if (!ctrls) return base;
  return JSON.stringify({ ...JSON.parse(base || "{}"), ...JSON.parse(ctrls) });
}
const attaches = shallowRef<ApprovalAttachFile[]>([]);
const uploading = shallowRef(false);
const saving = shallowRef(false);

const isOvertime = computed(() => formTypeNum.value === OVERTIME_FORM_TYPE);
/* OaPicker checkbox 出参 string | string[]，归一成 id 列表再消费 */
const ccIds = ref<string | string[]>([]);
const ccList = computed<string[]>(() => {
  const raw = ccIds.value;
  return (Array.isArray(raw) ? raw : [raw]).filter((x) => x !== "");
});

/** 审批链手选（有序链：逐级点选追加；flowdef 启用 = 配置物化不出；
 *  含申请人自选节点 = 出手选，候选按 choiceUserIds 范围过滤） */
const chain = shallowRef<string[]>([]);
const chainPick = shallowRef("");
/** 手选审批链允许集（flowdef choiceUserIds；null = 不限；范围过滤只在候选面，越界后端 APR-1149 兜底） */
const chainAllowed = shallowRef<string[] | null>(null);
/** 自选抄送允许集（flowdef ccUserIds；null = 不限） */
const ccAllowed = shallowRef<string[] | null>(null);

const candidateOptions = computed<Option[]>(() => store.candidates.map((c) => ({ label: c.name, value: c.id })));
const chainOptions = computed<Option[]>(() =>
  candidateOptions.value.filter((o) => !chain.value.includes(o.value)
    && (!chainAllowed.value || chainAllowed.value.includes(o.value))),
);
const ccOptions = computed<Option[]>(() =>
  ccCandidatesOf(store.candidates, ccAllowed.value).map((c) => ({ label: c.name, value: c.id })),
);
const projectOptions = computed<Option[]>(() => store.projectCandidates.map((c) => ({ label: c.name, value: c.id })));
const coAccountOptions = computed<Option[]>(() =>
  store.coAccountCandidates.map((c) => ({ label: c.name, value: c.id })),
);
const nameOf = (id: string): string => store.candidates.find((c) => c.id === id)?.name ?? `用户 #${id}`;

function onChainPick(v: string | string[]): void {
  const one = Array.isArray(v) ? v[0] ?? "" : v;
  chainPick.value = ""; // 复位占位（选中即入链，免两步交互 —— web ApprovalUserPickList 同构）
  if (one === "" || chain.value.length >= CHAIN_MAX || chain.value.includes(one)) return;
  chain.value = [...chain.value, one];
}

function removeChainAt(i: number): void {
  chain.value = chain.value.filter((_, idx) => idx !== i);
}

/** 数值列 picker string → number 桥接（❌ 清空落 null 与哨兵 0 区分 —— web numOrNull 同口径） */
function numOrNull(v: string | string[]): number | null {
  const one = Array.isArray(v) ? v[0] ?? "" : v;
  if (one === "") return null;
  const n = Number(one);
  return Number.isFinite(n) ? n : null;
}

function slotOf(v: number | null): string {
  return v === null ? "" : String(v);
}

const leaveTypeOpts: Option[] = [
  { label: "不归假种", value: "0" },
  ...LEAVE_TYPE_FALLBACKS.map((t) => ({ label: t.label, value: String(t.code) })),
];
const slotOpts: Option[] = SLOT_OPTIONS.map((s) => ({ label: s.label, value: String(s.code) }));
const startSlotOpts: Option[] = [{ label: "全天起", value: "0" }, ...slotOpts];
const endSlotOpts: Option[] = [{ label: "全天止", value: "0" }, ...slotOpts];

// ──── 请假时长（2026-11-16 四行收敛：时长只读禁手填；2026-11-19 切片5 事假 = 日期+时刻自动直差） ────

const SLOT_AM = 1;
const SLOT_PM = 2;
const ESTIMATE_DEBOUNCE_MS = 300;

const leaveEstimate = shallowRef<LeaveEstimate | null>(null);
const { personalLeaveHours, leaveTimeMissing, leaveTimeInvalid } = usePersonalLeaveHours(ext, isPersonalLeave, startTs, endTs);

/** 时长行展示（事假 = 自动直差 X.X 小时；非事假未算出来 = 「试算中…」，算出 → X 小时 / X 天） */
const leaveDurationText = computed(() => {
  if (isPersonalLeave.value) return outingDurationText(personalLeaveHours.value);
  const e = leaveEstimate.value;
  if (!e) return "试算中…";
  return e.days >= 1 ? `${e.days} 天（${e.hours} 小时）` : `${e.hours} 小时`;
});

const leaveRangeInverted = computed(() =>
  dateText(startTs.value) > dateText(endTs.value));
/** 同一天下午起 + 上午止（事假无时段不算；后端 APR-1071 同口径） */
const leaveSlotInverted = computed(() => !isPersonalLeave.value
  && dateText(startTs.value) === dateText(endTs.value)
  && ext.startSlot === SLOT_PM && ext.endSlot === SLOT_AM);

/** 拦截文案（空串 = 可提交；提交口与红字同源） */
const leaveBlockedText = computed(() => {
  if (!isLeave.value) return "";
  if (leaveRangeInverted.value) return "结束时间早于开始时间，不能提交";
  if (leaveTimeMissing.value) return "请选择事假的开始时刻和结束时刻，不能提交";
  if (leaveTimeInvalid.value) return "事假结束时间须晚于开始时间，不能提交";
  if (leaveSlotInverted.value) return "同一天不能下午开始、上午结束，不能提交";
  const e = leaveEstimate.value;
  if (e && !e.hasGroup) return "还没有加入考勤组，算不出请假时长，不能提交";
  if (e && e.minutes === 0) return "所选日期都不用上班（休息日、节假日或休息班），请假时长为 0，不能提交";
  return "";
});

let estimateTimer: ReturnType<typeof setTimeout> | undefined;
let estimateSeq = 0;

async function reloadLeaveEstimate(): Promise<void> {
  const seq = ++estimateSeq;
  if (leaveRangeInverted.value || leaveSlotInverted.value) {
    leaveEstimate.value = null;
    return;
  }
  try {
    const view = await fetchLeaveEstimate(
      dateText(startTs.value), dateText(endTs.value),
      isPersonalLeave.value ? 0 : ext.startSlot ?? 0,
      isPersonalLeave.value ? 0 : ext.endSlot ?? 0,
      isPersonalLeave.value ? ext.startTime : undefined,
      isPersonalLeave.value ? ext.endTime : undefined,
    );
    if (seq !== estimateSeq) return; // 竞态守卫：晚到响应丢弃
    leaveEstimate.value = view;
  } catch {
    if (seq === estimateSeq) leaveEstimate.value = null; // 试算失败留空，提交以后端为准
  }
}

watch(
  [() => startTs.value, () => endTs.value, () => ext.startSlot, () => ext.endSlot, () => ext.leaveType,
    () => ext.startTime, () => ext.endTime, isLeave],
  () => {
    if (!isLeave.value) return;
    clearTimeout(estimateTimer);
    estimateTimer = setTimeout(() => void reloadLeaveEstimate(), ESTIMATE_DEBOUNCE_MS);
  },
  { immediate: true },
);
// ──── 审批链二分（flowdef 启用 = 物化；未建/停用/读失败 = 手选 —— 保守出手选与 web 兜底同向） ────

const manualChain = shallowRef(true);

watch(formTypeNum, (t) => {
  // 切型清残留（镜像 web watch formType：动态控件值/已传附件全清 + 分型字段复位）
  Object.keys(ctrlValues).forEach((k) => delete ctrlValues[k]);
  attaches.value = [];
  Object.assign(ext, blankBuiltinExtFields());
  if (t == null) {
    manualChain.value = true;
    chainAllowed.value = null;
    ccAllowed.value = null;
    return;
  }
  manualChain.value = true; // 拉取前保守手选
  chainAllowed.value = null;
  ccAllowed.value = null;
  store
    .fetchFlowDefChains(t)
    .then((flow) => {
      manualChain.value = !flow.enabled || flow.needsChoice;
      chainAllowed.value = flow.choiceUserIds;
      ccAllowed.value = flow.ccUserIds;
    })
    .catch(() => {
      manualChain.value = true;
      chainAllowed.value = null;
      ccAllowed.value = null;
    });
});

// ──── 补卡无排班门禁（子件回传；读取失败不拦，后端 APR-1128 兜底） ────
const patchNoShift = shallowRef(false);

onLoad(() => {
  // 候选/字典每次进页即拉（数据链路定律②；失败留空名单不挡表单，提交前有校验兜底；
  // 字典喂 dictPick 控件选项）
  void store.loadCandidates().catch(() => {});
  void store.loadCustomTypes().catch(() => {});
  void store.loadEntityCandidates().catch(() => {});
  void dict.fetch().catch(() => {});
});

// ──── 动态控件值维护（lines 合计回填金额栏 —— 镜像 web onCtrlChange） ────

function onCtrlChange(key: string, value: string): void {
  ctrlValues[key] = value;
  if (ctrlTypeId(key) === "lines") amount.value = ctrlLinesSum(value);
}

// ──── 附件（chooseImage → uploadApprovalFile → 七键；超限截断提示） ────

function pickAttaches(): void {
  if (uploading.value || attaches.value.length >= attachMax.value) return;
  void (async () => {
    try {
      const paths = await pickApprovalImages(attachMax.value);
      const picked = attachRoomPicks(attaches.value.length, paths, attachMax.value);
      if (picked.length < paths.length) showHint(`附件至多 ${attachMax.value} 个，已按剩余额度截断`);
      uploading.value = true;
      for (const p of picked) {
        try {
          const meta = await uploadApprovalFile(p);
          attaches.value = [...attaches.value, toApprovalAttach(meta)];
        } catch (e) {
          showFailure(e, "上传失败");
        }
      }
    } catch {
      // 用户取消选择不提示
    } finally {
      uploading.value = false;
    }
  })();
}

// ──── 提交（payload 组装含 buildExt 必填 throw，落 submitWithToast 闭包内兜住） ────

function startDateOf(): string {
  // 补卡/调班日期即单据起始日（一处填写两处落账 —— web watch workDate 同义）；其余内置型吃起日列
  return dateText(isPatchCard.value || isShiftSwap.value ? workTs.value : startTs.value);
}

function endDateOf(): string {
  if (customNoPreset.value || isPatchCard.value || isShiftSwap.value) return "";
  return dateText(endTs.value);
}

async function submit(): Promise<void> {
  if (saving.value) return;
  const act = async (): Promise<void> => {
    // 资产/补卡/销假/出差公出的日期列随切型落进 ext 字段（提交口径与 web buildExt 同源）
    if (isAsset.value) {
      ext.assetDueOn = isAssetLoan.value ? dateText(assetDueTs.value) : "";
      ext.assetSentOn = isAssetRepair.value ? dateText(assetSentTs.value) : "";
      ext.assetScrapOn = isAssetScrap.value ? dateText(assetScrapTs.value) : "";
    }
    if (isPatchCard.value || isShiftSwap.value) ext.workDate = dateText(workTs.value);
    // 请假拦截（与红字同源：倒置/时段倒置/未挂组/零时长）
    if (leaveBlockedText.value) throw new Error(leaveBlockedText.value);
    // 必传附件前置闸（后端 ATTACH_INVALID 同句）
    if (attachRequired.value && attaches.value.length === 0) {
      throw new Error(`请上传「${attachMeta.value?.name || "附件"}」`);
    }
    await store.apply({
      formType: formTypeNum.value,
      approverIds: chain.value,
      reason: reason.value,
      startDate: startDateOf(),
      endDate: endDateOf(),
      leaveType: isLeave.value ? ext.leaveType : null,
      startSlot: isLeave.value ? ext.startSlot : null,
      endSlot: isLeave.value ? ext.endSlot : null,
      ccUserIds: ccList.value,
      ext: isCustom.value
        ? buildCustomCtrlsPayload(customControls.value, customMeta.value, ctrlValuesForPayload.value)
        : isAssetIssue.value
          ? buildAssetIssueExt(customControls.value, customMeta.value, ctrlValues)
          : withBuiltinCtrls(buildExtFor(formTypeNum.value ?? 0, ext)),
      amount: customAmountOn.value && amount.value.trim() !== "" ? Number(amount.value) : null,
      attachments: attaches.value,
    });
  };
  saving.value = true;
  try {
    await submitWithToast("审批单已提交，等待审批", act);
    setTimeout(() => uni.navigateBack(), 400);
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <view class="aaf">
    <SectionHeader title="审批类型" />
    <view class="aaf__panel">
      <OaPicker
        :model-value="formType"
        label="类型"
        required
        placeholder="选择审批类型（任一级驳回即终局）"
        :columns="typeOptions"
        @update:model-value="(v: string | string[]) => (formType = Array.isArray(v) ? v[0] ?? '' : v)"
      />
    </view>

    <!-- 动态控件区·前置（自定义型恒开；内置型模板配了控件才开；controlsFirst=true 在业务字段组之前） -->
    <template v-if="ctrlAreaOn && controlsFirst">
      <SectionHeader :title="ctrlAreaTitle" />
      <view class="aaf__panel aaf__ctrl">
        <ApprovalCtrlFields
          :controls="customControls"
          :meta="customMeta"
          :values="ctrlValues"
          :project-options="projectOptions"
          :co-account-options="coAccountOptions"
          @change="onCtrlChange"
        />
      </view>
    </template>

    <!-- 补卡/调班：日期手填 + 各自字段（起止日区不重复出；开始日期随 workDate 带出；调班断链修复刀） -->
    <template v-if="isPatchCard || isShiftSwap">
      <SectionHeader :title="isPatchCard ? '补卡信息' : '调班信息'" />
      <view class="aaf__panel">
        <ApprovalPatchCardSection v-if="isPatchCard" v-model="workTs" v-model:no-shift="patchNoShift" v-model:punched-at="ext.punchedAt" v-model:stage-no="ext.stageNo" :min-ts="minTs" :max-ts="maxTs" />
        <ApprovalShiftSwapSection v-else v-model="workTs" v-model:target-shift-id="ext.targetShiftId" :min-ts="minTs" :max-ts="maxTs" />
      </view>
    </template>

    <!-- 其余型：起止日期（止日必填二分照类型字典；自定义型不出 —— 全去预设；请假型日期并入时间行） -->
    <template v-else-if="!customNoPreset && !isLeave">
      <SectionHeader title="日期" />
      <view class="aaf__panel">
        <wd-datetime-picker v-model="startTs" type="date" label="开始日期" required :min-date="minTs" :max-date="maxTs" />
        <wd-datetime-picker v-model="endTs" type="date" label="结束日期" :required="endRequired" :min-date="minTs" :max-date="maxTs" />
      </view>
    </template>

    <!-- 请假（2026-11-16 四行收敛）：类型 / 开始时间（日期+时段）/ 结束时间（日期+时段）/ 时长自动算禁手填；
         底层半天时段模型与后端字段不动（时段并入时间行）；事假 = 日期+时:分，时长按两端完整直差写 ext.leaveHours（切片5） -->
    <template v-if="isLeave">
      <SectionHeader title="请假信息" />
      <view class="aaf__panel">
        <OaPicker
          :model-value="slotOf(ext.leaveType)"
          label="请假类型"
          :columns="leaveTypeOpts"
          @update:model-value="(v: string | string[]) => (ext.leaveType = numOrNull(v) ?? 0)"
        />
        <view class="aaf__time-row">
          <view class="aaf__time-cell">
            <wd-datetime-picker v-model="startTs" type="date" label="开始时间" required :min-date="minTs" :max-date="maxTs" />
          </view>
          <view v-if="isPersonalLeave" class="aaf__time-cell">
            <wd-datetime-picker v-model="ext.startTime" type="time" label="开始时刻" />
          </view>
          <view v-else class="aaf__time-cell">
            <OaPicker
              :model-value="slotOf(ext.startSlot)"
              label="时段"
              :columns="startSlotOpts"
              @update:model-value="(v: string | string[]) => (ext.startSlot = numOrNull(v) ?? 0)"
            />
          </view>
        </view>
        <view class="aaf__time-row">
          <view class="aaf__time-cell">
            <wd-datetime-picker v-model="endTs" type="date" label="结束时间" :min-date="minTs" :max-date="maxTs" />
          </view>
          <view v-if="isPersonalLeave" class="aaf__time-cell">
            <wd-datetime-picker v-model="ext.endTime" type="time" label="结束时刻" />
          </view>
          <view v-else class="aaf__time-cell">
            <OaPicker
              :model-value="slotOf(ext.endSlot)"
              label="时段"
              :columns="endSlotOpts"
              @update:model-value="(v: string | string[]) => (ext.endSlot = numOrNull(v) ?? 0)"
            />
          </view>
        </view>
        <!-- 时长：只读（事假 = 两端时刻完整直差；非事假字段一变 300ms 防抖重算；试算失败留空，提交以后端为准） -->
        <view class="aaf__static">
          <text class="aaf__static-label">请假时长</text>
          <text class="aaf__static-val">{{ leaveDurationText }}</text>
        </view>
        <ApprovalLeaveQualSection :leave-type="ext.leaveType" :min-ts="minTs" :max-ts="maxTs" v-model:marriage-date="ext.marriageDate" v-model:re-married="ext.reMarried" v-model:maternity-kind="ext.maternityKind" v-model:babies="ext.babies" v-model:relative-type="ext.relativeType" v-model:death-date="ext.deathDate" />
      </view>
      <view v-if="leaveBlockedText" class="aaf__leave-err">
        {{ leaveBlockedText }}
      </view>
    </template>

    <!-- 出差/公出：开始/结束时刻 + 时长（选填，日期下方地点上方） -->
    <view v-if="isTripOrOuting" class="aaf__panel aaf__gap">
      <ApprovalOutingSection v-model:start-time="ext.startTime" v-model:end-time="ext.endTime" :start-ts="startTs" :end-ts="endTs" :duration-label="formTypeNum === TRIP_FORM_TYPE ? '出差时长' : '外出时长'" />
    </view>

    <!-- 出差/公出：地点（可选） -->
    <view v-if="isTripOrOuting" class="aaf__panel aaf__gap">
      <wd-input v-model="ext.place" label="地点" placeholder="例如：杭州·客户现场（可留空）" :maxlength="100" />
    </view>

    <view v-if="isOvertime" class="aaf__panel aaf__gap">
      <ApprovalOvertimeSection v-model:start-time="ext.startTime" v-model:end-time="ext.endTime" />
    </view>

    <!-- 销假：原单号（可选，纯文本透传） -->
    <view v-if="isCancelLeave" class="aaf__panel aaf__gap">
      <wd-input v-model="ext.originFormId" label="原单号" placeholder="要销掉的请假单编号（可留空）" :maxlength="50" />
    </view>

    <!-- 资产四型（41–44；领用 40 内部字段族退役，走模板控件区 lines 明细）：编号手填 + 各型业务字段 -->
    <template v-if="isAsset && !isAssetIssue">
      <SectionHeader title="资产" />
      <view class="aaf__panel">
        <wd-input
          v-model="ext.assetCode"
          label="资产编号"
          required
          placeholder="手填台账编号（一物一码）"
          :maxlength="32"
        />
        <wd-datetime-picker
          v-if="isAssetLoan"
          v-model="assetDueTs"
          type="date"
          label="预计归还日期"
          required
          :min-date="minTs"
          :max-date="maxTs"
        />
        <wd-datetime-picker
          v-if="isAssetRepair"
          v-model="assetSentTs"
          type="date"
          label="送修日期"
          required
          :min-date="minTs"
          :max-date="maxTs"
        />
        <wd-input v-if="isAssetRepair" v-model="ext.assetVendor" label="送修厂商" placeholder="可留空" :maxlength="100" />
        <wd-input
          v-if="isAssetRepair"
          v-model="ext.assetFee"
          type="digit"
          label="费用预估（元）"
          placeholder="可留空，只登记不对账"
          :maxlength="20"
        />
        <wd-textarea
          v-if="isAssetRepair"
          v-model="ext.assetFault"
          label="故障描述"
          required
          placeholder="例如：键盘失灵"
          :maxlength="500"
        />
        <wd-textarea
          v-if="isAssetScrap"
          v-model="ext.assetScrapReason"
          label="报废原因"
          required
          placeholder="例如：主板损坏无法开机"
          :maxlength="500"
        />
        <wd-datetime-picker
          v-if="isAssetScrap"
          v-model="assetScrapTs"
          type="date"
          label="报废日期"
          required
          :min-date="minTs"
          :max-date="maxTs"
        />
        <wd-input
          v-if="formTypeNum === ASSET_RETURN_FORM_TYPE"
          v-model="ext.assetReturnNote"
          label="归还说明"
          placeholder="可留空——批完资产回「闲置」，在借随之清"
          :maxlength="200"
        />
      </view>
    </template>

    <!-- 自定义型：金额（明细合计自动回填；名称/必填/提示吃模板 meta，镜像 web 金额控件） -->
    <template v-if="customAmountOn">
      <SectionHeader :title="amountLabel" />
      <view class="aaf__panel">
        <wd-input
          v-model="amount"
          type="digit"
          :label="amountLabel"
          :required="amountRequired"
          :placeholder="amountHint || (amountRequired ? '必填' : '可留空')"
        />
      </view>
    </template>

    <!-- 动态控件区·后置（缺省 controlsFirst=false：控件区在业务字段组之后；说明文字/明细行都在件内） -->
    <template v-if="ctrlAreaOn && !controlsFirst">
      <SectionHeader :title="ctrlAreaTitle" />
      <view class="aaf__panel aaf__ctrl">
        <ApprovalCtrlFields
          :controls="customControls"
          :meta="customMeta"
          :values="ctrlValues"
          :project-options="projectOptions"
          :co-account-options="coAccountOptions"
          @change="onCtrlChange"
        />
      </view>
    </template>

    <!-- 申请事由（自定义型不出 —— 需要就在模板里加「多行输入」控件） -->
    <template v-if="!customNoPreset">
      <SectionHeader title="申请事由" />
      <view class="aaf__panel">
        <wd-textarea v-model="reason" required placeholder="例如：probe 冒烟请假两天" :maxlength="500" />
      </view>
    </template>

    <!-- 附件（自定义型模板配了 attach 控件才出，标签/必传/上限按配置） -->
    <template v-if="attachOn">
      <SectionHeader title="附件" />
      <view class="aaf__panel aaf__attach">
        <ApprovalAttachPicker
          v-model="attaches"
          :uploading="uploading"
          :max="attachMax"
          :label="attachLabel"
          @pick="pickAttaches"
          @preview="previewFile"
        />
      </view>
    </template>

    <!-- 抄送（恒出可空，至多 CC_MAX 人；候选按 flowdef ccUserIds 允许集收窄，null = 不限） -->
    <SectionHeader title="抄送" />
    <view class="aaf__panel">
      <OaPicker
        v-model="ccIds"
        type="checkbox"
        label="抄送人"
        :placeholder="`可空，至多 ${CC_MAX} 人`"
        :columns="ccOptions"
      />
      <view v-if="ccList.length > 0" class="aaf__picked">
        <text class="aaf__picked-text">已选：{{ ccList.map(nameOf).join("、") }}</text>
      </view>
    </view>

    <!-- 审批链：flowdef 启用 = 配置物化；否则手选有序链（选中即入链，至多 CHAIN_MAX 级） -->
    <SectionHeader :title="`审批链（至多 ${CHAIN_MAX} 级）`" />
    <view class="aaf__panel">
      <text v-if="!manualChain" class="aaf__flow">该类型已配审批流程，审批链由流程配置自动生成</text>
      <template v-else>
        <view v-for="(id, i) in chain" :key="`${id}-${i}`" class="aaf__chain-row">
          <text class="aaf__chain-name">{{ i + 1 }}. {{ nameOf(id) }}</text>
          <text class="aaf__chain-x" @click="removeChainAt(i)">移出</text>
        </view>
        <OaPicker
          v-if="chain.length < CHAIN_MAX"
          :model-value="chainPick"
          label="添加审批人"
          :placeholder="`第 ${chain.length + 1} 级（选中即入链）`"
          :columns="chainOptions"
          @update:model-value="onChainPick"
        />
        <text v-else class="aaf__flow">已达 {{ CHAIN_MAX }} 级上限</text>
        <text v-if="chain.length === 0" class="aaf__flow">未选时提交由后端按流程配置/拒因（APR-1072）裁决</text>
      </template>
    </view>

    <view class="aaf__bottom">
      <BizButton block class="aaf__bottom-btn" :loading="saving" :disabled="isPatchCard && patchNoShift" @click="submit">
        {{ saving ? "提交中…" : "提交审批单" }}
      </BizButton>
    </view>
    <view class="aaf__pad" />
  </view>
</template>

<style scoped>
.aaf {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  padding-bottom: 60rpx;
}

.aaf__panel {
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
  padding: 8rpx 28rpx;
}

.aaf__gap {
  margin-top: 20rpx;
}

.aaf__static {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 26rpx 0;
}

.aaf__static-label {
  font-size: 28rpx;
  color: var(--oa-color-text);
}

.aaf__static-val {
  font-size: 26rpx;
  color: var(--oa-color-text-secondary);
}

.aaf__ctrl {
  padding: 24rpx 28rpx;
}

/* 时间行（请假四行收敛）：日期 + 时段同排，窄屏各占一半 */
.aaf__time-row {
  display: flex;
  align-items: center;
  gap: 12rpx;
}

.aaf__time-cell {
  flex: 1;
  min-width: 0;
}

.aaf__leave-err {
  margin-top: 12rpx;
  font-size: 24rpx;
  color: var(--oa-color-danger);
}

.aaf__attach {
  padding: 24rpx 28rpx;
}

.aaf__picked {
  padding: 8rpx 0 16rpx;
}

.aaf__picked-text {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.aaf__flow {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
  padding: 12rpx 0;
}

.aaf__chain-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10rpx 0;
}

.aaf__chain-name {
  font-size: 26rpx;
  color: var(--oa-color-text);
}

.aaf__chain-x {
  font-size: 24rpx;
  color: var(--oa-color-danger);
}

.aaf__bottom {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 20rpx var(--oa-space-page) calc(20rpx + env(safe-area-inset-bottom));
  background-color: var(--oa-color-surface);
  border-top: 2rpx solid var(--oa-color-line);
}

.aaf__bottom-btn {
  width: 100%;
}

.aaf__pad {
  height: 200rpx;
}
</style>
