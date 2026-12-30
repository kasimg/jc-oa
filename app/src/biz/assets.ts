import type { Tone } from "@/biz/states";
import { ASSET_KINDS, ASSET_STATES } from "@/biz/state-texts.gen";

/** 资产持有人推算纯函数：一件资产当前的状态与持有人完全由流转记录现算（台账不出状态键）。
 *  逐行移植自 oa-src app-unix/biz/empx.uts 的 assetState（连同原注释口径，老 app/web 同源），
 *  状态机词面对齐 server AssetKindEnum 中文动作（领用/归还/调拨/送修/修复/报废/丢失）。 */

export interface AssetLogLike {
  assetId: string;
  kind: string;
  who: string;
  at: string;
}

export interface AssetState {
  holder: string;
  state: string;
  since: string;
  logs: AssetLogLike[];
  last: AssetLogLike | null;
  dead: boolean;
}

interface AssetPrev {
  holder: string;
  state: string;
}

/** 一件资产的流转记录：过滤 + 按发生时间升序（老 logsOfAsset 同口径）。 */
export function logsOfAsset(logs: AssetLogLike[], id: string): AssetLogLike[] {
  const ls = logs.filter((l) => l.assetId === id);
  ls.sort((a, b) => (a.at < b.at ? -1 : a.at > b.at ? 1 : 0));
  return ls;
}

/** 一件资产当前的状态与持有人，完全由流转记录现算。 */
export function assetState(logs: AssetLogLike[], id: string): AssetState {
  const ls = logsOfAsset(logs, id);
  let holder = "";
  let state: string = ASSET_STATES.idle;
  let since = "";
  let prev: AssetPrev | null = null;
  for (const l of ls) {
    switch (l.kind) {
      case ASSET_KINDS.issue:
      case ASSET_KINDS.transfer:
        holder = l.who;
        state = ASSET_STATES.inUse;
        since = l.at;
        break;
      case ASSET_KINDS.return:
        holder = "";
        state = ASSET_STATES.idle;
        since = l.at;
        break;
      case ASSET_KINDS.repair:
        prev = { holder, state };
        state = ASSET_STATES.repair;
        since = l.at;
        break;
      case ASSET_KINDS.fixed:
        if (prev != null) {
          holder = prev.holder;
          state = prev.state;
          prev = null;
        } else {
          state = holder.length > 0 ? ASSET_STATES.inUse : ASSET_STATES.idle;
        }
        since = l.at;
        break;
      case ASSET_KINDS.scrap:
        holder = "";
        state = ASSET_STATES.scrapped;
        since = l.at;
        break;
      case ASSET_KINDS.lost:
        state = ASSET_STATES.lost;
        since = l.at;
        break;
      default:
        break;
    }
  }
  const last: AssetLogLike | null = ls.length > 0 ? ls[ls.length - 1]! : null;
  return { holder, state, since, logs: ls, last, dead: state === ASSET_STATES.scrapped || state === ASSET_STATES.lost };
}

/** 资产状态（assetState 词面）→ 语义色：维修中预警，报废/丢失终态，闲置中性。 */
const ASSET_STATE_TONES: Record<string, Tone> = {
  [ASSET_STATES.inUse]: "primary",
  [ASSET_STATES.idle]: "neutral",
  [ASSET_STATES.repair]: "warning",
  [ASSET_STATES.scrapped]: "danger",
  [ASSET_STATES.lost]: "danger",
};

export function assetStateTone(state: string): Tone {
  return ASSET_STATE_TONES[state] ?? "neutral";
}
