export type ClipFlowEffectLayer = { id: string; type: string; enabled: boolean; params: Record<string, number> };
declare global { interface Window { ClipFlowBridge?: { postMessage: (message: string) => void } } }
/** Sends a versioned, JSON-safe stack using the Android EffectLayer JSON field names. */
export function sendEffectStack(layers: ClipFlowEffectLayer[]) {
 const message = {
  version: 1,
  type: "effectStackChanged",
  payload: { effects: layers.map(layer => ({
   id: layer.id,
   type: layer.type,
   enabled: layer.enabled,
   start: 0,
   end: null,
   parameters: layer.params,
   keyframes: [],
  })) },
 };
 window.dispatchEvent(new CustomEvent("clipflow:effect-stack", { detail: message }));
 window.ClipFlowBridge?.postMessage(JSON.stringify(message));
}