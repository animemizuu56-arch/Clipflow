export type ClipFlowEffectLayer = { id: string; type: string; enabled: boolean; params: Record<string, number> };
declare global { interface Window { ClipFlowBridge?: { postMessage: (message: string) => void } } }
/** Sends a versioned, JSON-safe effect stack to the native Android WebView bridge when it exists. */
export function sendEffectStack(layers: ClipFlowEffectLayer[]) {
 const message = { version: 1, type: "effectStackChanged", payload: { effects: layers } };
 const serialized = JSON.stringify(message);
 window.dispatchEvent(new CustomEvent("clipflow:effect-stack", { detail: message }));
 window.ClipFlowBridge?.postMessage(serialized);
}