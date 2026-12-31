export type ClipFlowEffectLayer = { id: string; type: string; enabled: boolean; start: number; end: number | null; params: Record<string, number>; keyframes: { time: number; values: Record<string,number> }[] };
declare global {
 interface Window {
  ClipFlowBridge?: { postMessage: (message: string) => void; seekTo: (time: number) => void };
  ClipFlowReact?: {
   setInitialEffects: (layers: any[], time: number, duration: number, projectName: string, clipLabel: string, nativeCatalog: any[]) => void;
   setPlayhead: (time: number) => void;
  };
 }
}
/** Versioned JSON bridge. Android validates every effect and parameter against its native catalog. */
export function sendEffectStack(layers: ClipFlowEffectLayer[]): boolean {
 const message = {
  version: 1,
  type: "effectStackChanged",
  payload: { effects: layers.map(layer => ({
   id: layer.id, type: layer.type, enabled: layer.enabled,
   start: layer.start, end: layer.end,
   parameters: layer.params, keyframes: layer.keyframes,
  })) },
 };
 window.dispatchEvent(new CustomEvent("clipflow:effect-stack", { detail: message }));
 if (!window.ClipFlowBridge) return false;
 window.ClipFlowBridge.postMessage(JSON.stringify(message));
 return true;
}
