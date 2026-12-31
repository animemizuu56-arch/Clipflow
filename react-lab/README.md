# ClipFlow React Lab

React + Vite workspace for selected editor modules. The Android editor remains native.

## Run locally
```sh
npm install
npm run dev
```

Create a production bundle with `npm run build`.

## Effect Studio bridge contract

When hosted inside an Android WebView that exposes `window.ClipFlowBridge.postMessage(string)`, React sends:

```json
{
  "version": 1,
  "type": "effectStackChanged",
  "payload": {
    "effects": [{
      "id": "stable-layer-id",
      "type": "glow",
      "enabled": true,
      "start": 0,
      "end": null,
      "parameters": { "intensity": 0.5, "radius": 18, "threshold": 0.65 },
      "keyframes": []
    }]
  }
}
```

The `effects` objects use the field names accepted by Android's `EffectLayer.fromJson`. The browser also emits a `clipflow:effect-stack` CustomEvent for local development. The native WebView host still needs to implement the bridge and apply received effects to the active clip; this React workspace does not itself render or export video.
