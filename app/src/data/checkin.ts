import { apiBaseUrl, apiGet, apiPost } from "@/api/http";

import type { ShiftAnchor } from "@/biz/attendance";
import type { CheckinFix, PointRef } from "@/biz/checkin";
import { EP } from "@/data/endpoints";

/**
 * 打卡域数据层：总览/检视/提交 + 现场信号采集。
 * 客户端只负责「我看到了什么」：定位、设备环境痕迹、拍照；是否算打卡成功由服务端判定。
 */

export type CheckinPoint = PointRef & { addressName: string };

export interface CheckinToday {
  id: number;
  punchType: number;
  punchTypeText: string;
  checkinTime: string;
  result: number;
  resultText: string;
  distanceM: number | null;
  pointName: string;
  faceSimilarity: number | null;
  facePass: boolean | null;
  livenessPass: boolean | null;
}

export type LocationProvider = "amap" | "system";

/** 自助选班候选项（服务端按排班制考勤组配置过滤后的工作班） */
export interface CheckinShiftChoice {
  id: string;
  name: string;
  span: string;
}

export interface CheckinSelf {
  serverTime: string;
  workDate: string;
  /** 今日班次锚（与日结判定同源；null = 未挂考勤组，圆钮折自由打卡态） */
  shift: ShiftAnchor | null;
  /** 当日已批假免卡段（V222 G3 / V281，值域同服务端 LEAVE_FREE_*：1 无假 / 2 整天假 / 3 免上午 / 4 免下午 / 5 班中假窗〔离岗+返岗〕） */
  leaveFreeSlot: number | null;
  /** 班中假窗起止时刻 HH:mm（仅 slot=5 非空，圆钮返岗卡推荐用） */
  leaveFreeFrom: string | null;
  leaveFreeTo: string | null;
  faceReady: boolean;
  /** 打卡需拍照开关 (2026-11-25 拍照配置化刀, sys_config 经 self 下发; 外勤必拍不受开关影响) */
  photoRequired: boolean;
  /** 打卡定位方式 (2026-12-24 定位方式切换刀, sys_config 经 self 下发): amap=高德 / system=手机 */
  locationProvider: LocationProvider;
  points: CheckinPoint[];
  today: CheckinToday[];
  /** 考勤组类型 (2=排班制; null=未挂组) */
  attendanceType: number | null;
  /** 当天是否可自助选班/改选/清空 (排班制空日或本人自选且当日暂无打卡流水、周期未封账) */
  selfShiftEditable: boolean;
  /** 当前是否本人自选班次 */
  selfShiftSelected: boolean;
  /** 当前本人自选班次 id (未自选=null) */
  selfShiftId: string | null;
  /** 当前排班制考勤组可自选的工作班（空 = 无可选; 服务端按组配置过滤） */
  selfShiftOptions: CheckinShiftChoice[];
}

export interface CheckinReason {
  code: string;
  text: string;
}

export interface CheckinVerdict {
  recordId: number | null;
  result: number;
  resultText: string;
  punchType: number;
  punchTypeText: string;
  reasons: CheckinReason[];
  distanceM: number | null;
  pointName: string | null;
  serverTime: string;
  faceSimilarity: number | null;
  facePass: boolean | null;
  livenessPass: boolean | null;
}

/** 上报给服务端的信号包（字段全可空，缺失由服务端折对应可疑项） */
export interface CheckinSignal {
  punchType: number;
  lat: number | null;
  lng: number | null;
  accuracy: number | null;
  coordType: string;
  locTime: string | null;
  clientTime: string;
  mock: boolean;
  devOptions: boolean;
  rootHint: boolean;
  emulator: boolean;
  deviceId: string;
  /** 所连 WiFi 名称（展示用，可空；V297 WiFi 打卡） */
  wifiSsid: string | null;
  /** 所连 WiFi BSSID（服务端精确匹配台账判在场，可空；V297 WiFi 打卡） */
  wifiBssid: string | null;
}

/** 带采集时刻的定位结果（locTime 就是「这个坐标是什么时候拿到的」） */
export interface Fix extends CheckinFix {
  at: string;
  /** 坐标口径 (由 provider 决定: amap→gcj02, system→wgs84) */
  coordType: "gcj02" | "wgs84";
}

const DEVICE_STORAGE_KEY = "oa_checkin_device_id";
const ROOT_PATHS = ["/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/sd/xbin/su"];

/** 打卡页总览: ReadGate 壳把数据收在 rows 里 (与 customers/messages 同口径), 键被砍 = rows 缺 → 空总览 */
export async function fetchSelf(): Promise<CheckinSelf> {
  const d = await apiGet<{ rows?: CheckinSelf | null }>(EP.checkin.self);
  const row = d.rows;
  if (row == null) {
    return {
      serverTime: "", workDate: "", shift: null, leaveFreeSlot: null, leaveFreeFrom: null,
      leaveFreeTo: null, faceReady: false, photoRequired: true, locationProvider: "amap",
      points: [], today: [], attendanceType: null, selfShiftEditable: false,
      selfShiftSelected: false, selfShiftId: null, selfShiftOptions: [],
    };
  }
  const selfShiftOptions: CheckinShiftChoice[] = Array.isArray(row.selfShiftOptions)
    ? row.selfShiftOptions
      .map((s) => ({
        id: String(s.id ?? ""),
        name: s.name == null ? "" : String(s.name),
        span: s.span == null ? "" : String(s.span),
      }))
      .filter((s) => s.id !== "")
    : [];
  return {
    ...row,
    locationProvider: row.locationProvider === "system" ? "system" : "amap",
    attendanceType: row.attendanceType ?? null,
    selfShiftEditable: row.selfShiftEditable === true,
    selfShiftSelected: row.selfShiftSelected === true,
    selfShiftId: row.selfShiftId == null ? null : String(row.selfShiftId),
    selfShiftOptions,
  };
}

/** 自助选班/清空当天班次 (排班制空日; shiftId=null 清空) 后回拉总览 */
export async function selectShift(shiftId: string | null): Promise<CheckinSelf> {
  await apiPost<null>(EP.checkin.shiftSelect, { shiftId: shiftId ?? "" });
  return fetchSelf();
}

/** 打卡前检视：同一套判定链只判不落表（不拍照、不比对） */
export function preview(signal: CheckinSignal): Promise<CheckinVerdict> {
  return apiPost<CheckinVerdict>(EP.checkin.preview, signal);
}

/** 提交打卡：有照 = multipart（signals JSON + photo 文件）；免拍配置无照 = form-urlencoded
 *  （2026-11-25 拍照配置化刀: 服务端 photo required=false, @RequestParam 同绑 form 轨） */
export function punch(signal: CheckinSignal, photoPath: string): Promise<CheckinVerdict> {
  const url = `${apiBaseUrl()}/api/checkin/punch`;
  const signals = JSON.stringify(signal);
  if (photoPath === "") {
    return new Promise((resolve, reject) => {
      uni.request({
        url,
        method: "POST",
        header: { "Content-Type": "application/x-www-form-urlencoded" },
        data: { signals },
        success: (res) => {
          const raw = typeof res.data === "string" ? res.data : JSON.stringify(res.data);
          settlePunchEnvelope(resolve, reject, res.statusCode, raw);
        },
        fail: (err) => {
          reject(new Error(err.errMsg !== "" ? err.errMsg : "打卡失败"));
        },
      });
    });
  }
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url,
      filePath: photoPath,
      name: "photo",
      formData: { signals },
      success: (res) => {
        settlePunchEnvelope(resolve, reject, res.statusCode, res.data);
      },
      fail: (err) => {
        reject(new Error(err.errMsg !== "" ? err.errMsg : "打卡失败"));
      },
    });
  });
}

/** 两轨共用信封判码 (HTTP 域 + code OK + data 非空) */
function settlePunchEnvelope(
  resolve: (v: CheckinVerdict) => void,
  reject: (e: Error) => void,
  statusCode: number,
  raw: string,
): void {
  if (statusCode < 200 || statusCode >= 300) {
    reject(new Error(`打卡失败（HTTP ${statusCode}）`));
    return;
  }
  try {
    const envelope = JSON.parse(raw) as {
      code?: string;
      message?: string;
      data?: CheckinVerdict;
    };
    if (envelope.code !== "OK" || envelope.data == null) {
      reject(new Error(envelope.message ?? "打卡失败"));
      return;
    }
    resolve(envelope.data);
  } catch {
    reject(new Error("打卡响应解析失败"));
  }
}

const AMAP_TIMEOUT_MS = 8000;
const SYSTEM_TIMEOUT_MS = 15000;

function errorText(e: unknown, fallback: string): string {
  return e instanceof Error && e.message !== "" ? e.message : fallback;
}

function locateOnce(type: "gcj02" | "wgs84", timeoutMs: number): Promise<Fix> {
  return new Promise((resolve, reject) => {
    let settled = false;
    const timer = setTimeout(() => {
      if (settled) return;
      settled = true;
      reject(new Error(`定位超时（${timeoutMs / 1000} 秒）`));
    }, timeoutMs);
    const finish = (fn: () => void): void => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      fn();
    };
    uni.getLocation({
      type,
      isHighAccuracy: true,
      highAccuracyExpireTime: timeoutMs,
      success: (res) => finish(() => resolve({
        lat: res.latitude,
        lng: res.longitude,
        accuracy: typeof res.accuracy === "number" && Number.isFinite(res.accuracy) ? res.accuracy : null,
        at: new Date().toISOString(),
        coordType: type,
      })),
      fail: (err) => finish(() => reject(new Error(err.errMsg !== "" ? err.errMsg : "定位失败"))),
    });
  });
}

/** 现场定位（amap=优先高德 gcj02，失败/超时 8s 自动回退手机系统 wgs84；system=仅手机定位） */
export async function locate(provider: LocationProvider = "amap"): Promise<Fix> {
  if (provider === "system") {
    return locateOnce("wgs84", SYSTEM_TIMEOUT_MS);
  }
  try {
    return await locateOnce("gcj02", AMAP_TIMEOUT_MS);
  } catch (amapErr) {
    try {
      return await locateOnce("wgs84", SYSTEM_TIMEOUT_MS);
    } catch (sysErr) {
      throw new Error(
        `高德和手机定位均失败（高德：${errorText(amapErr, "定位失败")}；手机：${errorText(sysErr, "定位失败")}）`,
        { cause: sysErr },
      );
    }
  }
}

/** 只开前置摄像头现场拍照（相册入口不给）；返回临时文件路径 */
export function takePhoto(): Promise<string> {
  return new Promise((resolve, reject) => {
    uni.chooseImage({
      count: 1,
      sourceType: ["camera"],
      camera: "front",
      sizeType: ["original"],
      success: (res) => {
        const path = res.tempFilePaths[0];
        if (path == null || path === "") {
          reject(new Error("未取到照片，请重试"));
          return;
        }
        resolve(path);
      },
      fail: (err) => {
        reject(new Error(err.errMsg !== "" ? err.errMsg : "拍照失败"));
      },
    });
  });
}

/** 一次带全信号包（定位缺失不影响提交：服务端按「定位缺失」拒绝并留证） */
export function collectSignals(
  punchType: number,
  fix: Fix | null,
  provider: LocationProvider = "amap",
): CheckinSignal {
  const env = appEnv();
  const wifi = connectedWifi();
  return {
    punchType,
    lat: fix?.lat ?? null,
    lng: fix?.lng ?? null,
    accuracy: fix?.accuracy ?? null,
    coordType: fix?.coordType ?? (provider === "system" ? "wgs84" : "gcj02"),
    locTime: fix?.at ?? null,
    clientTime: new Date().toISOString(),
    mock: env.mock || nativeMockFlag(),
    devOptions: env.devOptions,
    rootHint: env.rootHint,
    emulator: env.emulator,
    deviceId: deviceId(),
    wifiSsid: wifi.ssid,
    wifiBssid: wifi.bssid,
  };
}

interface EnvFlags {
  mock: boolean;
  devOptions: boolean;
  rootHint: boolean;
  emulator: boolean;
}

const NO_ENV: EnvFlags = { mock: false, devOptions: false, rootHint: false, emulator: false };

// plus.android 是运行时动态桥（无静态类型，仅 App 端存在），照 data/push 的豁免登记
// eslint-disable-next-line @typescript-eslint/no-explicit-any
function plusBridge(): any {
  return (globalThis as Record<string, unknown>).plus ?? null;
}

/**
 * 安卓设备环境痕迹（mock/devOptions/root/模拟器）。
 * 只做「提高造假成本」：root + hook 模块仍可绕过，非安卓/iOS 一律返回全 false（不伪造信号）。
 */
function appEnv(): EnvFlags {
  const p = plusBridge();
  if (p == null || p.os?.name !== "Android") return NO_ENV;
  try {
    const cr = p.android.runtimeMainActivity().getContentResolver();
    const secureCls = p.android.importClass("android.provider.Settings$Secure");
    const globalCls = p.android.importClass("android.provider.Settings$Global");
    const buildCls = p.android.importClass("android.os.Build");
    const fileCls = p.android.importClass("java.io.File");
    const fingerprint = String(buildCls.FINGERPRINT ?? "");
    const model = String(buildCls.MODEL ?? "");
    return {
      mock: String(secureCls.getString(cr, "mock_location") ?? "") === "1",
      devOptions: globalCls.getInt(cr, "development_settings_enabled", 0) === 1,
      rootHint: ROOT_PATHS.some((path) => new fileCls(path).exists()),
      emulator: /generic|sdk|emulator|goldfish|vbox/i.test(`${fingerprint} ${model}`),
    };
  } catch {
    return NO_ENV;
  }
}

/**
 * 安卓原生定位 mock 标记（isFromMockProvider/isMock）：直问定位结果本身是不是伪造。
 * 系统设置里的 mock_location 开关（appEnv.mock）是旧口径，现代虚拟定位软件多半不动它；
 * 这里按 provider 遍历最近已知定位逐个问，任一带标记即真。只做「提高造假成本」：
 * 非安卓/无缓存定位/桥异常一律 false（不伪造信号）。
 */
function nativeMockFlag(): boolean {
  const p = plusBridge();
  if (p == null || p.os?.name !== "Android") return false;
  try {
    const buildCls = p.android.importClass("android.os.Build");
    const sdk = Number(buildCls.VERSION?.SDK_INT ?? 0);
    const lm = p.android.runtimeMainActivity().getSystemService("location");
    if (lm == null) return false;
    p.android.importClass(lm); // 同 connectedWifi: 现成对象须导入类, 否则 getProviders 静默抛错致 mock 检测恒 false
    const providers = lm.getProviders(true);
    const size = Number(providers.size());
    for (let i = 0; i < size; i += 1) {
      const loc = lm.getLastKnownLocation(String(providers.get(i)));
      if (loc == null) continue;
      // API 31+ 用 isMock()，更早系统用 isFromMockProvider()（API 18+）
      if (sdk >= 31 ? loc.isMock() : loc.isFromMockProvider()) return true;
    }
    return false;
  } catch {
    return false;
  }
}

/**
 * 所连 WiFi（SSID 展示 + BSSID 判定，V297）：照 appEnv/nativeMockFlag 的 plus.android 动态桥。
 * Android 读 BSSID 需系统定位开启 + 定位权限（manifest 已声明 ACCESS_WIFI_STATE/ACCESS_FINE_LOCATION）；
 * 非安卓/未连/无权限/桥异常一律 null（不伪造信号，判定权在服务端）。SSID 去引号，未知折 null。
 */
function connectedWifi(): { ssid: string | null; bssid: string | null } {
  const p = plusBridge();
  if (p == null || p.os?.name !== "Android") return { ssid: null, bssid: null };
  try {
    const wm = p.android.runtimeMainActivity().getSystemService("wifi");
    if (wm == null) return { ssid: null, bssid: null };
    p.android.importClass(wm); // getSystemService 现成对象须导入类才有方法表 (照 data/push 范式, 否则 getConnectionInfo 静默抛错)
    const info = wm.getConnectionInfo();
    if (info == null) return { ssid: null, bssid: null };
    p.android.importClass(info);
    const ssid = String(info.getSSID() ?? "").replace(/^"|"$/g, "");
    const bssid = String(info.getBSSID() ?? "");
    return {
      ssid: ssid === "" || ssid === "<unknown ssid>" ? null : ssid,
      bssid: bssid === "" ? null : bssid,
    };
  } catch {
    return { ssid: null, bssid: null };
  }
}

/** 设备指纹：优先系统设备号（换设备即可比对出差异），拿不到用本机持久随机值 */
function deviceId(): string {
  const uuid = plusBridge()?.device?.uuid;
  if (typeof uuid === "string" && uuid !== "") return uuid;
  const cached: unknown = uni.getStorageSync(DEVICE_STORAGE_KEY);
  if (typeof cached === "string" && cached !== "") return cached;
  const created = `oa-${Date.now().toString(16)}-${Math.random().toString(16).slice(2, 10)}`;
  uni.setStorageSync(DEVICE_STORAGE_KEY, created);
  return created;
}
