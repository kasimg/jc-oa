<script setup lang="ts">
import { computed, ref, shallowRef } from "vue";
import { onHide, onShow, onUnload } from "@dcloudio/uni-app";

import BizButton from "@/components/BizButton.vue";
import EmptyState from "@/components/EmptyState.vue";
import OaDialog from "@/components/OaDialog.vue";
import OaSheet from "@/components/OaSheet.vue";
import StatusPill from "@/components/StatusPill.vue";
import CheckinStatsPanel from "./CheckinStatsPanel.vue";
import {
  clampToRadius,
  distanceMeters,
  distanceText,
  faceText,
  nearestPoint,
  offsetMeters,
  punchBlocked,
  resultTone,
  timeOf,
  wgs84ToGcj02,
  wifiMatched,
  type CheckinFix,
} from "@/biz/checkin";
import { buttonState as dialState, type PunchedCard } from "@/biz/attendance";
import type { Tone } from "@/biz/states";
import {
  collectSignals,
  fetchSelf,
  locate,
  preview,
  punch,
  selectShift,
  takePhoto,
  type CheckinSelf,
  type CheckinShiftChoice,
  type CheckinVerdict,
  type Fix,
  type LocationProvider,
} from "@/data/checkin";
import { showHint, submitWithToast } from "@/data/feedback";
import { useSessionStore } from "@/data/session";

const session = useSessionStore();

const self = ref<CheckinSelf | null>(null);
const loading = shallowRef(true);
const loadError = shallowRef("");

const fix = ref<Fix | null>(null);
const locating = shallowRef(false);
const locateError = shallowRef("");

const saving = shallowRef(false);
const picking = shallowRef(false);
const shiftPickerOpen = shallowRef(false);
const previewResult = ref<CheckinVerdict | null>(null);
const previewError = shallowRef("");
const verdict = ref<CheckinVerdict | null>(null);
/** 全屏结果浮层开关（punch 返回即开，点「完成」关） */
const showVerdict = shallowRef(false);
/** 提前打下班卡确认弹窗（V222 G3：可打区间内服务端不拦，App 只弹窗提示） */
const showOffConfirm = shallowRef(false);

const canPunch = computed(() => session.hasPoint("checkin.punch.self"));
const points = computed(() => self.value?.points ?? []);
/** 定位方式 (Web 打卡参数下发; 缺键/未知回落 amap) */
const locationProvider = computed<LocationProvider>(() => self.value?.locationProvider ?? "amap");
/** 展示用定位：系统定位给 WGS84，打卡点台账是 GCJ02，距离/示意盘统一用换算后的坐标；高德已是 GCJ02 */
const displayFix = computed<CheckinFix | null>(() => {
  const f = fix.value;
  if (f == null) return null;
  if (f.coordType === "gcj02") return { lat: f.lat, lng: f.lng, accuracy: f.accuracy };
  const g = wgs84ToGcj02(f.lat, f.lng);
  return { lat: g.lat, lng: g.lng, accuracy: f.accuracy };
});
const nearest = computed(() => nearestPoint(displayFix.value, points.value));
const today = computed(() => self.value?.today ?? []);
const faceReady = computed(() => self.value?.faceReady === true);
const shift = computed(() => self.value?.shift ?? null);
/** 排班制组当天无排班行: 须先自选班次才可打卡 (显式休息班 shiftName 非空不在此列) */
const scheduledBlank = computed(() =>
  self.value?.attendanceType === 2 && shift.value != null && shift.value.shiftName == null,
);
const selfShiftEditable = computed(() => self.value?.selfShiftEditable === true);
const selfShiftSelected = computed(() => self.value?.selfShiftSelected === true);
const pickedShiftId = computed(() => self.value?.selfShiftId ?? "");
/** 可选工作班: 服务端按当前排班制考勤组配置过滤, 空配置 = 全部工作班 */
const shiftWorkOptions = computed<CheckinShiftChoice[]>(() => self.value?.selfShiftOptions ?? []);

/** 圆钮状态机输入卡（只喂 biz 需要的三列） */
const todayCards = computed<PunchedCard[]>(() =>
  today.value.map((row) => ({
    punchType: row.punchType,
    result: row.result,
    checkinTime: row.checkinTime,
  })),
);

const dial = computed(() =>
  dialState(shift.value, serverNow.value, todayCards.value,
    self.value?.leaveFreeSlot ?? null,
    self.value?.leaveFreeFrom ?? null, self.value?.leaveFreeTo ?? null),
);

/** 卡型全自动：状态机推荐即提交型（打齐不锁后续推更新下班卡；等下段灰态 punchType=null 兜底 1 不可达） */
const effectiveType = computed<1 | 2>(() => dial.value.punchType ?? 1);

/** 圆钮可点 = 有权限 + 非等下段灰态 + 预检未拒绝 + 已挂考勤组（G5 未分组服务端拒打）；
 *  2026-11-25 打齐不锁: 不再看 done, 只看有无推荐卡型 */
const dialReady = computed(() =>
  canPunch.value && shift.value != null && dial.value.punchType != null
    && !scheduledBlank.value && !punchBlocked(previewResult.value),
);

/** WiFi 命中（预检原因含 WIFI_MATCHED，V297）：视同在场，药丸/必拍/外勤词面据此让位 */
const wifiHit = computed(() => wifiMatched(previewResult.value?.reasons ?? []));

/** 需拍照 = 开关开 或 范围外外勤 (外勤必拍, 配置免拍绕不过; 服务端 FIELD_PHOTO_REQUIRED 兜底);
 *  WiFi 命中视同在场不算外勤 (V297) */
const needPhoto = computed(() =>
  (self.value?.photoRequired ?? true)
    || (nearest.value != null && !nearest.value.inRange && !wifiHit.value),
);

/** 圆钮词面: 范围外覆盖「外勤打卡」(卡型仍随状态机); WiFi 命中不算外勤; 等下段灰态保留原词面 */
const dialLabel = computed(() => {
  if (scheduledBlank.value) return "请选择班次";
  return nearest.value != null && !nearest.value.inRange && !wifiHit.value
    && dial.value.punchType != null ? "外勤打卡" : dial.value.label;
});

const dialHint = computed(() => (scheduledBlank.value ? "当日未排班，请先选择班次" : dial.value.hint));

/** 班次条词面：班次名 + 段窗口连写（09:00~18:00 / 09:00~12:00 13:00~18:00） */
const shiftSpan = computed(() => {
  if (scheduledBlank.value) return "请选择当天班次";
  const s = shift.value;
  if (s == null) return "未加入考勤组，请联系人事";
  if (s.stages.length === 0) return s.shiftName ?? "";
  return s.stages.map((w) => `${w.start}~${w.end}`).join(" ");
});

const shiftTitle = computed(() => {
  if (scheduledBlank.value) return "未排班";
  return shift.value?.shiftName ?? "自由打卡";
});

/** 休息日灰标 */
const restDay = computed(() => shift.value?.restDay === true);

/** 已通过卡的圆点（上班 ●○ / 下班 ●○，企微班次条的打勾位） */
const onDone = computed(() => todayCards.value.some((c) => c.punchType === 1 && c.result === 1));
const offDone = computed(() => todayCards.value.some((c) => c.punchType === 2 && c.result === 1));

/** 示意盘几何：主范围圈半径 = 盘面宽 26%，一切摆位换算成盘面百分比（北向上）。
 *  纯 view 自绘，不依赖地图 SDK key；无点位给 null 出空态。 */
const DISK_RING_PCT = 26;
const DISK_EDGE_PCT = 46;
const disk = computed(() => {
  const base = nearest.value?.point ?? points.value[0] ?? null;
  if (base == null) return null;
  const rangeM = base.rangeM > 0 ? base.rangeM : 200;
  const place = (target: CheckinFix) => {
    const o = offsetMeters(target, base);
    const c = clampToRadius(
      (o.dx / rangeM) * DISK_RING_PCT,
      (o.dy / rangeM) * DISK_RING_PCT,
      DISK_EDGE_PCT,
    );
    return { leftPct: 50 + c.dx, topPct: 50 - c.dy, clamped: c.clamped };
  };
  const others = points.value
    .filter((p) => p.id !== base.id)
    .map((p) => ({
      id: p.id,
      ...place({ lat: Number(p.latitude), lng: Number(p.longitude), accuracy: null }),
    }));
  const f = displayFix.value;
  const dot = f == null ? null : { ...place(f), metres: distanceMeters(f, base) };
  return { rangeM, name: base.name, others, dot };
});

/** 定位卡药丸：客户端只是「离得远不远」的提示，能不能打卡由服务端说了算（预检/提交同口径）。 */
const locatePill = computed<{ text: string; tone: Tone }>(() => {
  if (locating.value) return { text: "定位中", tone: "info" };
  if (wifiHit.value) return { text: "WiFi 在场", tone: "success" };
  if (locateError.value !== "") return { text: "定位失败", tone: "danger" };
  if (displayFix.value == null) return { text: "未定位", tone: "neutral" };
  const near = nearest.value;
  if (near == null) return { text: "未定位", tone: "neutral" };
  return near.inRange ? { text: "范围内", tone: "success" } : { text: "外勤", tone: "warning" };
});

/** 页签：0 打卡 / 1 统计（wd-tabs 数字签，照 project-detail 先例） */
const tab = shallowRef(0);

/** 服务端时刻锚：load 时记服务端墙钟 + 本地收到时刻，显示按锚每秒走时
 *  （保服务端口径不漂设备钟；间隔闸倒计时也吃这条走时） */
const clockTick = shallowRef(Date.now());
const anchorServerMs = shallowRef(0);
const anchorAtMs = shallowRef(0);
let clockTimer: ReturnType<typeof setInterval> | null = null;

function startClock(): void {
  if (clockTimer != null) return;
  clockTimer = setInterval(() => {
    const wasInterval = dial.value.hint.includes("打卡间隔过短");
    clockTick.value = Date.now();
    // 倒计时归零后自动重跑预检，消掉旧的「拒绝」残留
    if (wasInterval && !dial.value.hint.includes("打卡间隔过短")) void runPreview();
  }, 1000);
}

function stopClock(): void {
  if (clockTimer != null) {
    clearInterval(clockTimer);
    clockTimer = null;
  }
}

function parseServerMs(text: string): number {
  const ms = new Date(text.replace(" ", "T")).getTime();
  return Number.isNaN(ms) ? 0 : ms;
}

/** 当前服务端墙钟 "yyyy-MM-dd HH:mm:ss"（锚 + 流逝） */
const serverNow = computed(() => {
  if (anchorServerMs.value === 0) return self.value?.serverTime ?? "";
  const d = new Date(anchorServerMs.value + (clockTick.value - anchorAtMs.value));
  const p = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
});

/** 自助选班/清空 (success=true 后回拉总览并刷新预检) */
async function applyShift(shiftId: string | null, okText: string): Promise<void> {
  if (picking.value) return;
  picking.value = true;
  try {
    self.value = await submitWithToast(okText, () => selectShift(shiftId));
    previewResult.value = null;
    previewError.value = "";
    void runPreview();
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    picking.value = false;
  }
}

function openShiftPicker(): void {
  if (picking.value) return;
  shiftPickerOpen.value = true;
}

function chooseShift(s: CheckinShiftChoice): void {
  if (picking.value) return;
  shiftPickerOpen.value = false;
  if (s.id === pickedShiftId.value) return;
  void applyShift(s.id, "已选择班次");
}

function clearShift(): void {
  if (!selfShiftSelected.value) return;
  void applyShift(null, "已清空班次");
}

async function load(): Promise<void> {
  loadError.value = "";
  try {
    self.value = await fetchSelf();
    const ms = parseServerMs(self.value?.serverTime ?? "");
    if (ms !== 0) {
      anchorServerMs.value = ms;
      anchorAtMs.value = Date.now();
      clockTick.value = Date.now();
    }
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  } finally {
    loading.value = false;
  }
}

function retry(): void {
  loading.value = true;
  void refreshLocation();
}

/** 服务端预检：同一套判定链只判不落表，拍照前先把可疑项摊开 */
async function runPreview(): Promise<void> {
  if (!canPunch.value) return;
  if (scheduledBlank.value) {
    previewResult.value = null;
    previewError.value = "";
    return;
  }
  previewError.value = "";
  try {
    previewResult.value = await preview(collectSignals(effectiveType.value, fix.value, locationProvider.value));
  } catch (e) {
    previewResult.value = null;
    previewError.value = e instanceof Error ? e.message : "预检失败";
  }
}

/** 只做定位+预检；Web 配置或进入页面时先 load 再调本函数 */
async function locateNow(): Promise<void> {
  locating.value = true;
  locateError.value = "";
  try {
    fix.value = await locate(locationProvider.value);
  } catch (e) {
    fix.value = null;
    locateError.value = e instanceof Error ? e.message : "定位失败";
  } finally {
    locating.value = false;
  }
  await runPreview();
}

/** 刷新配置并重新定位（onShow / 重新定位 / 重试共用） */
async function refreshLocation(): Promise<void> {
  await load();
  if (self.value != null) await locateNow();
}

/** 手动切换打卡类型（切完重跑预检，让结论跟手） */

/** 点了圆钮：提前下班卡先弹确认（V222 G3 区间内放行只提示），其余直进拍照流程 */
async function punchNow(): Promise<void> {
  if (scheduledBlank.value) {
    showHint("当日未排班，请先选择班次");
    return;
  }
  if (!dialReady.value) return;
  if (effectiveType.value === 2 && dial.value.confirmOff) {
    showOffConfirm.value = true;
    return;
  }
  await doPunch();
}

/** 拍照 → 上传 → 全屏结果浮层（拒绝也落记录并回显原因） */
async function doPunch(): Promise<void> {
  saving.value = true;
  let photoPath = "";
  // 免拍配置且范围内 = 跳过相机 (2026-11-25 拍照配置化刀); 外勤/开关开照走必拍
  if (needPhoto.value) {
    try {
      photoPath = await takePhoto();
    } catch (e) {
      // 用户取消拍摄静默返回；相机权限被拒这类失败要说清楚（errMsg 里 cancel 是唯一可辨的取消标记）
      const message = e instanceof Error ? e.message : "";
      if (!message.includes("cancel") && message !== "") {
        showHint(`拍照失败：${message}`);
      }
      saving.value = false;
      return;
    }
  }
  try {
    const result = await submitWithToast("打卡已提交", () =>
      punch(collectSignals(effectiveType.value, fix.value, locationProvider.value), photoPath),
    );
    verdict.value = result;
    showVerdict.value = true;
    await load();
  } catch {
    // 提交失败原因已由写反馈出口提示
  } finally {
    saving.value = false;
  }
}

function closeVerdict(): void {
  showVerdict.value = false;
  void locateNow();
}

onShow(() => {
  startClock();
  void refreshLocation();
});

onHide(stopClock);
onUnload(stopClock);
</script>

<template>
  <view class="ck">
    <wd-loading v-if="loading" class="ck__loading" />
    <EmptyState
      v-else-if="self == null"
      text="打卡页加载失败"
      :hint="loadError"
      action-text="重试"
      @action="retry"
    />
    <template v-else>
      <!-- 页签纯导航条 + 外置 v-if 面板（照 project-detail 先例；wd-tab slot 内容态有激活 quirks） -->
      <wd-tabs v-model="tab" class="ck__tabs">
        <wd-tab title="打卡" />
        <wd-tab title="统计" />
      </wd-tabs>
      <template v-if="tab === 0">
      <!-- hero：公司大楼背景图 + 品牌蓝绿遮罩 + 自绘示意盘（不依赖地图 SDK / Maps 模块） -->
      <view class="ck__hero">
        <image class="ck__hero-bg" src="/static/checkin-hero-bg.jpg" mode="aspectFill" />
        <view class="ck__hero-shade"></view>
        <view v-if="disk != null" class="ck__disk">
          <view class="ck__plane">
            <view class="ck__ring ck__ring--outer"></view>
            <view class="ck__ring ck__ring--main"></view>
            <text class="ck__range-label">范围 {{ disk.rangeM }} 米</text>
            <view
              v-for="o in disk.others"
              :key="o.id"
              class="ck__pin-other"
              :style="{ left: o.leftPct + '%', top: o.topPct + '%' }"
            ></view>
            <view class="ck__pin-center">
              <view class="ck__pin-head"></view>
              <text class="ck__pin-name">{{ disk.name }}</text>
              <text v-if="disk.dot == null" class="ck__nofix">未定位</text>
            </view>
            <view
              v-if="disk.dot != null"
              class="ck__dot"
              :class="{ 'ck__dot--edge': disk.dot.clamped }"
              :style="{ left: disk.dot.leftPct + '%', top: disk.dot.topPct + '%' }"
            >
              <text class="ck__dot-label">{{ disk.dot.metres }} 米</text>
            </view>
          </view>
        </view>
        <view v-else class="ck__disk-empty">
          <text>暂无打卡点台账，请联系人事配置</text>
        </view>
      </view>

      <!-- 打卡面板：日期/状态丸 + 班次条 + 大圆钮状态机 + 软提示 -->
      <view class="ck__panel">
        <view class="ck__metarow">
          <view class="ck__heropill" :class="`ck__heropill--${locatePill.tone}`">
            {{ locatePill.text }}
          </view>
        </view>
        <view class="ck__shiftbar">
          <view class="ck__shiftline">
            <text class="ck__shiftname">{{ shiftTitle }}</text>
            <text v-if="restDay && !scheduledBlank" class="ck__resttag">休</text>
          </view>
          <text class="ck__shiftspan">{{ shiftSpan }}</text>
        </view>
        <view v-if="selfShiftEditable" class="ck__shiftactions">
          <view class="ck__pickbtn" @click="openShiftPicker">选择班次</view>
          <view v-if="selfShiftSelected" class="ck__clearbtn" @click="clearShift">清空班次</view>
        </view>
        <view class="ck__marks">
          <text class="ck__mark" :class="{ 'ck__mark--on': onDone }">上班 {{ onDone ? "✓" : "未打" }}</text>
          <text class="ck__mark-dot">·</text>
          <text class="ck__mark" :class="{ 'ck__mark--on': offDone }">下班 {{ offDone ? "✓" : "未打" }}</text>
        </view>

        <view
          class="ck__dial"
          :class="[`ck__dial--${dial.tone}`, { 'ck__dial--dead': !dialReady }]"
          @click="punchNow"
        >
          <wd-loading v-if="saving" color="rgba(255, 255, 255, 1)" />
          <template v-else>
            <!-- 企微式：走时 HH:mm 主位 + 卡型副位（年月日不入面板） -->
            <text class="ck__dial-time">{{ timeOf(serverNow).slice(0, 5) }}</text>
            <text class="ck__dial-label">{{ dialLabel }}</text>
          </template>
        </view>
        <text v-if="dialHint !== ''" class="ck__hint">{{ dialHint }}</text>
        <text v-else-if="nearest != null" class="ck__distance">
          {{ nearest.point.name }} · {{ distanceText(nearest.metres) }}
        </text>

        <text v-if="locateError !== ''" class="ck__warn">
          定位失败：{{ locateError }}。请打开系统定位、允许「嘉创OA」使用位置，下拉可重新定位
        </text>
        <template v-if="previewResult != null">
          <view class="ck__preview">
            <StatusPill
              :text="`预检：${previewResult.resultText}`"
              :tone="resultTone(previewResult.result)"
            />
            <text class="ck__muted">{{ previewResult.pointName ?? "未匹配打卡点" }}</text>
          </view>
          <text v-for="r in previewResult.reasons" :key="r.code" class="ck__reason">· {{ r.text }}</text>
        </template>
        <text v-if="previewError !== ''" class="ck__muted">预检失败：{{ previewError }}</text>
        <text v-if="!canPunch" class="ck__muted">没有「App 打卡」权限，当前只能查看</text>
        <text v-else-if="!faceReady" class="ck__muted">首次打卡会自动采集人脸底片，之后每次与底片比对</text>
        <text class="ck__link" @click="refreshLocation">重新定位</text>
      </view>

      </template>
      <CheckinStatsPanel v-else :today="today" />
    </template>

    <!-- 全屏结果浮层：结论 + 证据明细，点「完成」回落打卡页 -->
    <view v-if="showVerdict && verdict != null" class="ck__veil">
      <view class="ck__verdict" :class="`ck__verdict--${resultTone(verdict.result)}`">
        <text class="ck__verdict-icon">
          {{ verdict.result === 1 ? "✓" : verdict.result === 2 ? "!" : "✕" }}
        </text>
        <text class="ck__verdict-title">{{ verdict.resultText }}</text>
        <text class="ck__verdict-time">{{ verdict.punchTypeText }} {{ timeOf(verdict.serverTime) }}</text>
        <view class="ck__verdict-card">
          <text class="ck__line">
            {{ verdict.pointName ?? "未匹配打卡点" }} · {{ distanceText(verdict.distanceM) }}
          </text>
          <text class="ck__line">{{ faceText(verdict.faceSimilarity, verdict.facePass) }}</text>
          <text v-for="r in verdict.reasons" :key="r.code" class="ck__reason">· {{ r.text }}</text>
          <text v-if="verdict.reasons.length === 0" class="ck__muted">没有命中可疑项</text>
          <text v-if="verdict.result === 2" class="ck__warn">可疑打卡未计入考勤，请按原因处理后重打</text>
        </view>
        <view class="ck__verdict-btn" @click="closeVerdict">完成</view>
      </view>
    </view>

    <OaSheet v-model:show="shiftPickerOpen" title="选择班次">
      <view class="ck__picklist">
        <view
          v-for="s in shiftWorkOptions"
          :key="s.id"
          class="ck__pickitem"
          :class="{ 'ck__pickitem--on': s.id === pickedShiftId }"
          @click="chooseShift(s)"
        >
          <text class="ck__pickname">{{ s.name }}</text>
          <text class="ck__picktime">{{ s.span }}</text>
        </view>
        <text v-if="!shiftWorkOptions.length" class="ck__pickempty">暂无可选工作班次</text>
      </view>
      <template #footer>
        <BizButton variant="plain" block @click="shiftPickerOpen = false">取消</BizButton>
      </template>
    </OaSheet>

    <!-- 提前打下班卡确认（V222 G3：可打区间内不拦只提示；确认/取消都不动状态，确认再进拍照流程） -->
    <OaDialog
      :show="showOffConfirm"
      title="提前打下班卡"
      :content="dial.hint"
      confirm-text="继续打卡"
      @update:show="showOffConfirm = $event"
      @confirm="showOffConfirm = false; void doPunch()"
    />
  </view>
</template>

<style scoped>
.ck {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  background-color: var(--oa-color-bg);
  padding-bottom: calc(var(--oa-space-page) + env(safe-area-inset-bottom));
}

.ck__loading {
  margin-top: 30vh;
}

/* ==== 范围示意盘 hero ==== */
.ck__hero {
  position: relative;
  height: 46vh;
  overflow: hidden;
  background: var(--oa-grad-hero);
}

.ck__hero-bg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
}

.ck__hero-shade {
  position: absolute;
  inset: 0;
  background: var(--oa-grad-hero-shade);
}


/* 正方形盘面：宽 = hero 宽，aspect-ratio 保圆；纵向居中，溢出被 hero 裁 */
.ck__plane {
  position: absolute;
  left: 0;
  top: 50%;
  width: 100%;
  aspect-ratio: 1;
  transform: translateY(-50%);
}

.ck__ring {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  border-radius: 50%;
  aspect-ratio: 1;
}

.ck__ring--main {
  width: 52%;
  border: 2rpx solid rgba(255, 255, 255, 0.5);
  background-color: rgba(31, 158, 119, 0.14);
}

.ck__ring--outer {
  width: 104%;
  border: 2rpx dashed rgba(255, 255, 255, 0.18);
}

.ck__range-label {
  position: absolute;
  left: 50%;
  top: 24%;
  transform: translate(-50%, -100%);
  font-size: 22rpx;
  color: rgba(255, 255, 255, 0.72);
}

.ck__pin-center {
  position: absolute;
  left: 50%;
  top: 50%;
  transform: translate(-50%, -50%);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6rpx;
}

.ck__pin-head {
  width: 28rpx;
  height: 28rpx;
  border-radius: 50%;
  background-color: var(--oa-color-success);
  border: 4rpx solid var(--oa-color-on-primary);
}

.ck__pin-name {
  font-size: 24rpx;
  color: var(--oa-color-on-primary);
}

.ck__nofix {
  font-size: 22rpx;
  color: rgba(255, 255, 255, 0.6);
}

.ck__pin-other {
  position: absolute;
  width: 16rpx;
  height: 16rpx;
  border-radius: 50%;
  background-color: rgba(255, 255, 255, 0.55);
  transform: translate(-50%, -50%);
}

.ck__dot {
  position: absolute;
  width: 24rpx;
  height: 24rpx;
  border-radius: 50%;
  background-color: var(--oa-color-primary);
  border: 4rpx solid var(--oa-color-on-primary);
  transform: translate(-50%, -50%);
}

/* 范围外：夹到盘边，虚线环示意「方向在此、距离出圈」 */
.ck__dot--edge {
  border-style: dashed;
  opacity: 0.85;
}

.ck__dot-label {
  position: absolute;
  left: 50%;
  bottom: 100%;
  transform: translateX(-50%);
  margin-bottom: 6rpx;
  font-size: 22rpx;
  color: var(--oa-color-on-primary);
  white-space: nowrap;
}

.ck__disk-empty {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 26rpx;
  color: rgba(255, 255, 255, 0.6);
}

/* 面板首行：日期左 / 状态丸右（webview 层 flex 全支持） */
.ck__metarow {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  width: 100%;
}

.ck__heropill {
  font-size: 24rpx;
  padding: 6rpx 22rpx;
  border-radius: var(--oa-radius-pill);
  color: var(--oa-color-on-primary);
}

.ck__heropill--success {
  background-color: var(--oa-color-success);
}

.ck__heropill--danger {
  background-color: var(--oa-color-danger);
}

.ck__heropill--warning {
  background-color: var(--oa-color-warning);
}

.ck__heropill--info,
.ck__heropill--neutral {
  background-color: var(--oa-glass-ink);
}

/* ==== 打卡面板 ==== */
.ck__panel {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 14rpx;
  /* 示意盘是纯 view，z-index 生效，保留上叠设计 */
  margin: -60rpx 28rpx 0;
  padding: 30rpx 28rpx 34rpx;
  background-color: var(--oa-color-on-primary);
  border-radius: var(--oa-radius-card);
  box-shadow: var(--oa-shadow-card);
  position: relative;
  z-index: 1;
}

.ck__shiftbar {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4rpx;
}

.ck__shiftline {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12rpx;
}

.ck__shiftname {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.ck__resttag {
  font-size: 20rpx;
  color: var(--oa-color-text-secondary);
  background-color: var(--oa-tint-neutral);
  padding: 2rpx 12rpx;
  border-radius: var(--oa-radius-pill);
}

.ck__shiftspan {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
  text-align: center;
}

.ck__shiftactions {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 24rpx;
}

.ck__pickbtn,
.ck__clearbtn {
  padding: 8rpx 24rpx;
  border-radius: var(--oa-radius-pill);
  font-size: 24rpx;
  color: var(--oa-color-primary);
  background-color: var(--oa-tint-primary);
}

.ck__picklist {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
  padding: 8rpx 0 16rpx;
}

.ck__pickitem {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4rpx;
  padding: 20rpx 16rpx;
  border-radius: var(--oa-radius-tile);
  background-color: var(--oa-color-bg);
  border: 1rpx solid transparent;
}

.ck__pickitem--on {
  background-color: var(--oa-tint-primary);
  border-color: var(--oa-color-primary);
}

.ck__pickname {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  text-align: center;
}

.ck__picktime {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
  text-align: center;
}

.ck__pickempty {
  padding: 20rpx 0;
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
  text-align: center;
}

.ck__marks {
  display: flex;
  align-items: center;
  gap: 12rpx;
}

.ck__mark {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.ck__mark--on {
  color: var(--oa-color-success);
  font-weight: 600;
}

.ck__mark-dot {
  color: var(--oa-color-text-disabled);
}

/* ==== 大圆钮 ==== */
.ck__dial {
  width: 300rpx;
  height: 300rpx;
  border-radius: 50%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6rpx;
  margin-top: 8rpx;
}

.ck__dial--info {
  background: var(--oa-grad-primary);
  box-shadow: var(--oa-shadow-cta);
}

.ck__dial--success {
  background: var(--oa-grad-teal);
  box-shadow: var(--oa-shadow-teal);
}

.ck__dial--neutral {
  background: var(--oa-grad-neutral);
}

.ck__dial--dead {
  opacity: 0.55;
}

.ck__dial-time {
  font-size: 68rpx;
  font-weight: 700;
  letter-spacing: 2rpx;
  font-variant-numeric: tabular-nums;
  color: var(--oa-color-on-primary);
}

.ck__dial-label {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-on-primary);
}

.ck__hint {
  font-size: 24rpx;
  color: var(--oa-color-warning-deep);
  text-align: center;
  line-height: 1.6;
}

.ck__distance {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.ck__warn {
  font-size: 24rpx;
  color: var(--oa-color-danger);
  line-height: 1.6;
  text-align: center;
}

.ck__preview {
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.ck__muted {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  line-height: 1.6;
  text-align: center;
}

.ck__reason {
  font-size: 24rpx;
  color: var(--oa-color-warning-deep);
  line-height: 1.6;
}

.ck__link {
  font-size: 24rpx;
  color: var(--oa-color-primary);
  padding: 6rpx 20rpx;
}

.ck__line {
  font-size: 26rpx;
  color: var(--oa-color-text);
  line-height: 1.7;
}

/* ==== 全屏结果浮层 ==== */
.ck__veil {
  position: fixed;
  inset: 0;
  background-color: var(--oa-color-bg);
  z-index: 30;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48rpx;
}

.ck__verdict {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16rpx;
  width: 100%;
}

.ck__verdict-icon {
  width: 140rpx;
  height: 140rpx;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 72rpx;
  color: var(--oa-color-on-primary);
}

.ck__verdict--success .ck__verdict-icon {
  background-color: var(--oa-color-success);
}

.ck__verdict--warning .ck__verdict-icon {
  background-color: var(--oa-color-warning);
}

.ck__verdict--danger .ck__verdict-icon {
  background-color: var(--oa-color-danger);
}

.ck__verdict-title {
  font-size: 38rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  margin-top: 8rpx;
}

.ck__verdict-time {
  font-size: 26rpx;
  color: var(--oa-color-text-secondary);
}

.ck__verdict-card {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
  width: 100%;
  background-color: var(--oa-color-on-primary);
  border-radius: var(--oa-radius-tile);
  padding: 26rpx 28rpx;
  box-shadow: var(--oa-shadow-card);
  margin-top: 10rpx;
}

.ck__verdict-btn {
  width: 100%;
  padding: 22rpx 0;
  border-radius: var(--oa-radius-pill);
  background: var(--oa-grad-primary);
  color: var(--oa-color-on-primary);
  font-size: 30rpx;
  font-weight: 600;
  text-align: center;
  margin-top: 14rpx;
}
</style>
