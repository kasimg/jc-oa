import type { Tone } from "@/biz/states";

/** 打卡展示用纯规则：客户端算的距离只做「离得远不远」的提示，判定权始终在服务端。 */

/** 一次定位结果（十进制度；locate 返回系统定位 WGS84，禁止展示/算距离前先转 GCJ02） */
export interface CheckinFix {
  lat: number;
  lng: number;
  accuracy: number | null;
}

/** 打卡点台账行的展示子集（经纬度服务端出字符串） */
export interface PointRef {
  id: number;
  name: string;
  rangeM: number;
  latitude: string;
  longitude: string;
}

export interface NearestPoint {
  point: PointRef;
  metres: number;
  inRange: boolean;
}

const EARTH_RADIUS_M = 6371000;

/** WGS84 → GCJ02（系统定位坐标 → 打卡点台账坐标；境外原样返回）。
 *  与 server CheckinGeoUtils.wgs84ToGcj02 同式，客户端距离展示与服务端判定同坐标系。 */
export function wgs84ToGcj02(lat: number, lng: number): { lat: number; lng: number } {
  if (lat < 3.86 || lat > 53.55 || lng < 73.66 || lng > 135.05) return { lat, lng };
  const x = lng - 105;
  const y = lat - 35;
  const transformLat = (dx: number, dy: number): number => {
    let ret =
      -100 + 2 * dx + 3 * dy + 0.2 * dy * dy + 0.1 * dx * dy + 0.2 * Math.sqrt(Math.abs(dx));
    ret += ((20 * Math.sin(6 * dx * Math.PI) + 20 * Math.sin(2 * dx * Math.PI)) * 2) / 3;
    ret += ((20 * Math.sin(dy * Math.PI) + 40 * Math.sin((dy / 3) * Math.PI)) * 2) / 3;
    ret +=
      ((160 * Math.sin((dy / 12) * Math.PI) + 320 * Math.sin((dy * Math.PI) / 30)) * 2) / 3;
    return ret;
  };
  const transformLng = (dx: number, dy: number): number => {
    let ret =
      300 + dx + 2 * dy + 0.1 * dx * dx + 0.1 * dx * dy + 0.1 * Math.sqrt(Math.abs(dx));
    ret += ((20 * Math.sin(6 * dx * Math.PI) + 20 * Math.sin(2 * dx * Math.PI)) * 2) / 3;
    ret += ((20 * Math.sin(dx * Math.PI) + 40 * Math.sin((dx / 3) * Math.PI)) * 2) / 3;
    ret +=
      ((150 * Math.sin((dx / 12) * Math.PI) + 300 * Math.sin((dx / 30) * Math.PI)) * 2) / 3;
    return ret;
  };
  const radLat = (lat / 180) * Math.PI;
  const magic = Math.sin(radLat);
  const magicSq = 1 - 0.006693421622965943 * magic * magic;
  const sqrtMagic = Math.sqrt(magicSq);
  const dLat =
    (transformLat(x, y) * 180) /
    (((6378245 * (1 - 0.006693421622965943)) / (magicSq * sqrtMagic)) * Math.PI);
  const dLng = (transformLng(x, y) * 180) / ((6378245 / sqrtMagic) * Math.cos(radLat) * Math.PI);
  return { lat: lat + dLat, lng: lng + dLng };
}

/** 两点球面距离（米，四舍五入）；坐标非法给 Number.MAX_SAFE_INTEGER 让它排到最后。 */
export function distanceMeters(fix: CheckinFix, point: PointRef): number {
  const lat2 = Number(point.latitude);
  const lng2 = Number(point.longitude);
  if (!Number.isFinite(lat2) || !Number.isFinite(lng2)) return Number.MAX_SAFE_INTEGER;
  const rad = Math.PI / 180;
  const dLat = (lat2 - fix.lat) * rad;
  const dLng = (lng2 - fix.lng) * rad;
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(fix.lat * rad) * Math.cos(lat2 * rad) * Math.sin(dLng / 2) ** 2;
  return Math.round(2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(a))));
}

/** 最近点位（无定位/无点位给 null）；inRange 用点位半径判，服务端仍会复算一次。 */
export function nearestPoint(fix: CheckinFix | null, points: PointRef[]): NearestPoint | null {
  if (fix == null || points.length === 0) return null;
  let best: NearestPoint | null = null;
  for (const point of points) {
    const metres = distanceMeters(fix, point);
    if (best == null || metres < best.metres) {
      best = { point, metres, inRange: metres <= point.rangeM };
    }
  }
  return best;
}

/** 打卡点 → 目标位的米制偏移（等距圆柱近似，北向上：dx 东正 / dy 北正）。
 *  示意盘摆点用；距离判定仍走 distanceMeters 球面式。坐标非法给零偏移（摆中心）。 */
export function offsetMeters(fix: CheckinFix, point: PointRef): { dx: number; dy: number } {
  const lat2 = Number(point.latitude);
  const lng2 = Number(point.longitude);
  if (!Number.isFinite(lat2) || !Number.isFinite(lng2)) return { dx: 0, dy: 0 };
  const rad = Math.PI / 180;
  return {
    dx: (fix.lng - lng2) * Math.cos(lat2 * rad) * 111320,
    dy: (fix.lat - lat2) * 110540,
  };
}

/** 偏移夹到半径内（保方向缩长度）：范围外当前位置点贴盘边出方向指示。零偏移原样返回。 */
export function clampToRadius(
  dx: number,
  dy: number,
  radius: number,
): { dx: number; dy: number; clamped: boolean } {
  const len = Math.hypot(dx, dy);
  if (len === 0 || len <= radius) return { dx, dy, clamped: false };
  const k = radius / len;
  return { dx: dx * k, dy: dy * k, clamped: true };
}

/** 原生地图范围圈色：必须 #RRGGBBAA（view 层 V_ 解析只认 # 开头，7-9 位折 opacity；
 *  rgba() 字符串被原样透传原生解析失败 → 实心黑圈盖图盖蓝点，2026-11-24 真机实证）。
 *  hex 字面量进不了 pages/*.vue——arch-guard 全文件扫 hex，色常量收 biz。 */
export const MAP_RANGE_STROKE = "#1F9E77CC";
export const MAP_RANGE_FILL = "#1F9E7724";
/** marker 标注墨色（原生渲染吃不到 CSS var，JS 侧常量；与 --oa-color-text 同值） */
export const MAP_LABEL_INK = "#1c2b36";
/** 自身位置大蓝点：走 circles _overlay（iconPath 自定义 marker 原生不加载，2026-11-24 实证；
 *  circles 渲染路径已验证）。15 米半径蓝填充 + 白描边，scale 16 下约 50 物理像素。 */
export const MAP_SELF_RADIUS_M = 15;
export const MAP_SELF_FILL = "#1080C0E6";
export const MAP_SELF_STROKE = "#FFFFFFFF";

/** map circles 元素形状（App 原生 plus.maps.Circle 与 H5 MapCircle 同消费六键） */
export interface MapCircle {
  latitude: number;
  longitude: number;
  radius: number;
  color: string;
  fillColor: string;
  strokeWidth: number;
}

/** 打卡点 → map circles 形状（radius=rangeM 米，坐标转 number；非法坐标行跳过）。 */
export function circlesOf(points: PointRef[]): MapCircle[] {
  const out: MapCircle[] = [];
  for (const p of points) {
    const lat = Number(p.latitude);
    const lng = Number(p.longitude);
    if (!Number.isFinite(lat) || !Number.isFinite(lng)) continue;
    out.push({
      latitude: lat,
      longitude: lng,
      radius: p.rangeM > 0 ? p.rangeM : 200,
      color: MAP_RANGE_STROKE,
      fillColor: MAP_RANGE_FILL,
      strokeWidth: 2,
    });
  }
  return out;
}

/** 服务端时刻词面 "yyyy-MM-dd HH:mm:ss" → HH:mm:ss（不足长原样返回） */
export function timeOf(text: string): string {
  return text.length >= 19 ? text.slice(11, 19) : text;
}

/** 距离词面（null = 距离未知） */
export function distanceText(metres: number | null): string {
  return metres == null ? "距离未知" : `${metres} 米`;
}

/** 人脸比对词面三态（null = 未执行：首拍建底片或未配比对通道） */
export function faceText(similarity: number | null, pass: boolean | null): string {
  if (pass == null) return "人脸比对未执行";
  const pct = similarity == null ? "" : `（相似度 ${Math.round(similarity * 100)}%）`;
  return pass ? `人脸比对通过${pct}` : `人脸比对未通过${pct}`;
}

/** 打卡结论 → 语义色（1通过/2可疑/3拒绝，与服务端 CheckinResultEnum 同值） */
export function resultTone(result: number): Tone {
  if (result === 1) return "success";
  if (result === 2) return "warning";
  return "danger";
}

/** 预检结论 → 是否锁打卡键：只有服务端拒绝（业务死路：没定位/没点位/出范围）才锁，
 *  可疑与「预检失败/还没预检」不锁 —— 锁的是死路不是风险，服务端仍兜底落证。 */
export function punchBlocked(preview: { result: number } | null): boolean {
  return preview != null && preview.result === 3;
}

/** 活体结论三态文案（true 过 / false 不过 / null 未执行，与 facePass 口径同源） */
export function livenessText(pass: boolean | null): string {
  if (pass == null) return "活体检测未执行";
  return pass ? "活体检测通过" : "活体检测未通过";
}

/** 活体结论 → 语义色（未执行 = 中性，不挡视线） */
export function livenessTone(pass: boolean | null): Tone {
  if (pass == null) return "neutral";
  return pass ? "success" : "danger";
}

/** 预检/提交原因是否含 WiFi 命中（V297，码与服务端 CheckinReasonEnum.WIFI_MATCHED 同源）：
 *  命中视同在场，客户端据此出「WiFi 在场」药丸、免外勤必拍。判定权仍在服务端。 */
export function wifiMatched(reasons: { code: string }[]): boolean {
  return reasons.some((r) => r.code === "WIFI_MATCHED");
}
