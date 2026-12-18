package com.example.browser

import com.example.model.DeckId

/**
 * Generates the JavaScript bridge injected into each WebView deck to:
 * 1) Prevent browser audio ducking or pausing when both browsers play simultaneously.
 * 2) Amplify browser output volume up to 2x (200%) via Web Audio GainNode + DynamicsCompressor limiter.
 * 3) Route the single Android headphone microphone PCM feed into an ultra-low-latency (512-sample)
 *    Web Audio MediaStream with smart added-node-only MutationObserver for smooth SPA browsing.
 */
object WebAudioAndMicShim {

    fun buildShimScript(
        deckId: DeckId,
        outputVolume: Float,
        outputMuted: Boolean
    ): String {
        val busName = "DualDeck Bus ${deckId.shortLabel} (Headphone Mic)"
        val effectiveVol = if (outputMuted) 0f else outputVolume.coerceIn(0f, 2f)
        return """
        (function() {
          if (window.__ddBridgeInstalled) {
            if (typeof window.__ddSetOutputVolume === 'function') {
              window.__ddSetOutputVolume($effectiveVol);
            }
            return;
          }
          window.__ddBridgeInstalled = true;
          window.__ddDeck = '${deckId.shortLabel}';
          window.__ddOutputVolume = $effectiveVol;
          window.__ddMasterGains = [];
          window.__ddBoostedMedia = new WeakMap();
          const OrigAudioContext = window.AudioContext || window.webkitAudioContext;
          let boostCtx = null;

          // Keep page appearing active so websites never pause/mute simultaneous playback
          try {
            Object.defineProperty(document, 'hidden', { get: () => false, configurable: true });
            Object.defineProperty(document, 'visibilityState', { get: () => 'visible', configurable: true });
          } catch (e) {}

          function ensureBoostContext() {
            if (!OrigAudioContext) return null;
            if (!boostCtx || boostCtx.state === 'closed') {
              boostCtx = new OrigAudioContext({ latencyHint: 'interactive' });
            }
            if (boostCtx.state === 'suspended') {
              boostCtx.resume().catch(() => {});
            }
            return boostCtx;
          }

          const nativeVolDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'volume');

          // --- 1. Output Volume 2x Boost & Anti-Ducking Guard ---
          function applyMediaVolume(el) {
            try {
              const target = Math.max(0, Math.min(2, Number(window.__ddOutputVolume)));
              const base = el.__ddUserVol !== undefined ? el.__ddUserVol : 1;
              const combined = base * target;

              if (combined > 1.01) {
                const ctx = ensureBoostContext();
                if (ctx && !window.__ddBoostedMedia.has(el)) {
                  try {
                    el.crossOrigin = el.crossOrigin || 'anonymous';
                    const src = ctx.createMediaElementSource(el);
                    const gainNode = ctx.createGain();
                    const limiter = ctx.createDynamicsCompressor();
                    limiter.threshold.value = -3;
                    limiter.knee.value = 12;
                    limiter.ratio.value = 8;
                    limiter.attack.value = 0.002;
                    limiter.release.value = 0.12;
                    gainNode.gain.value = combined;
                    src.connect(gainNode);
                    gainNode.connect(limiter);
                    limiter.connect(ctx.destination);
                    window.__ddBoostedMedia.set(el, gainNode);
                    window.__ddMasterGains.push(gainNode);
                    nativeVolDesc.set.call(el, 1);
                    return;
                  } catch (err) {
                    window.__ddBoostedMedia.set(el, null);
                  }
                }
                const existingGain = window.__ddBoostedMedia.get(el);
                if (existingGain) {
                  existingGain.gain.value = combined;
                  nativeVolDesc.set.call(el, 1);
                } else {
                  nativeVolDesc.set.call(el, Math.min(1, combined));
                }
              } else {
                const existingGain = window.__ddBoostedMedia.get(el);
                if (existingGain) {
                  existingGain.gain.value = combined;
                  nativeVolDesc.set.call(el, 1);
                } else {
                  nativeVolDesc.set.call(el, Math.max(0, Math.min(1, combined)));
                }
              }
            } catch (e) {}
          }

          window.__ddSetOutputVolume = function(vol) {
            window.__ddOutputVolume = Math.max(0, Math.min(2, Number(vol)));
            const els = document.querySelectorAll('audio,video');
            for (let i = 0; i < els.length; i++) applyMediaVolume(els[i]);
            const gains = window.__ddMasterGains;
            for (let i = 0; i < gains.length; i++) {
              try { gains[i].gain.value = window.__ddOutputVolume; } catch(e){}
            }
          };

          try {
            if (nativeVolDesc && nativeVolDesc.set && nativeVolDesc.get) {
              Object.defineProperty(HTMLMediaElement.prototype, 'volume', {
                configurable: true,
                get: function() { return this.__ddUserVol !== undefined ? this.__ddUserVol : nativeVolDesc.get.call(this); },
                set: function(v) {
                  this.__ddUserVol = Math.max(0, Math.min(1, Number(v)));
                  applyMediaVolume(this);
                }
              });
            }
            const origPlay = HTMLMediaElement.prototype.play;
            HTMLMediaElement.prototype.play = function() {
              const ctx = ensureBoostContext();
              if (ctx && ctx.state === 'suspended') ctx.resume().catch(() => {});
              applyMediaVolume(this);
              return origPlay.apply(this, arguments);
            };
          } catch (e) {}

          // --- 2. Ultra-Low-Latency Single-Headphone-Mic Bridge ---
          const ringCap = 16384; // power-of-2 ring buffer for fast bitmask indexing (~340ms max)
          const ringMask = ringCap - 1;
          const ringBuffer = new Float32Array(ringCap);
          let writeIdx = 0;
          let readIdx = 0;
          let available = 0;
          let srcSampleRate = 48000;
          let micCtx = null;
          let activeStreams = 0;

          window.__ddPushPcm = function(base64Pcm, sampleRate) {
            if (!base64Pcm || activeStreams <= 0) return;
            try {
              srcSampleRate = sampleRate || 48000;
              const bin = atob(base64Pcm);
              const len = bin.length >> 1;
              for (let i = 0; i < len; i++) {
                const idx = i << 1;
                let val = (bin.charCodeAt(idx + 1) << 8) | bin.charCodeAt(idx);
                if (val >= 0x8000) val -= 0x10000;
                ringBuffer[writeIdx] = val * 0.000030517578125; // /32768.0
                writeIdx = (writeIdx + 1) & ringMask;
                if (available < ringCap) {
                  available++;
                } else {
                  readIdx = (readIdx + 1) & ringMask;
                }
              }
            } catch (e) {}
          };

          function createVirtualAudioStream() {
            if (!OrigAudioContext) {
              throw new Error('Web Audio API unavailable');
            }
            if (!micCtx || micCtx.state === 'closed') {
              micCtx = new OrigAudioContext({ latencyHint: 'interactive' });
            }
            if (micCtx.state === 'suspended') {
              micCtx.resume().catch(() => {});
            }
            // 512-sample buffer (~10ms) for instant voice transmission
            const processor = micCtx.createScriptProcessor(512, 1, 1);
            const dest = micCtx.createMediaStreamDestination();
            const ratio = srcSampleRate / micCtx.sampleRate;
            let phase = 0;

            processor.onaudioprocess = function(ev) {
              const out = ev.outputBuffer.getChannelData(0);
              const n = out.length;
              for (let i = 0; i < n; i++) {
                if (available > 1) {
                  out[i] = ringBuffer[readIdx];
                  phase += ratio;
                  while (phase >= 1 && available > 0) {
                    readIdx = (readIdx + 1) & ringMask;
                    available--;
                    phase -= 1;
                  }
                } else {
                  out[i] = 0;
                }
              }
            };

            processor.connect(dest);
            activeStreams++;
            if (window.DualDeckBridge && window.DualDeckBridge.onWebMicRequested) {
              window.DualDeckBridge.onWebMicRequested(true);
            }

            const stream = dest.stream;
            stream.getAudioTracks().forEach(track => {
              const origStop = track.stop.bind(track);
              track.stop = function() {
                try { processor.disconnect(); } catch(e) {}
                activeStreams = Math.max(0, activeStreams - 1);
                if (activeStreams === 0 && window.DualDeckBridge && window.DualDeckBridge.onWebMicRequested) {
                  window.DualDeckBridge.onWebMicRequested(false);
                }
                origStop();
              };
            });
            return stream;
          }

          if (!navigator.mediaDevices) {
            navigator.mediaDevices = {};
          }
          const origGetUserMedia = navigator.mediaDevices.getUserMedia
            ? navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices)
            : null;

          navigator.mediaDevices.getUserMedia = async function(constraints) {
            const wantsAudio = !!(constraints && constraints.audio);
            const wantsVideo = !!(constraints && constraints.video);
            if (!wantsAudio) {
              return origGetUserMedia ? origGetUserMedia(constraints) : Promise.reject(new Error('No media'));
            }
            const audioStream = createVirtualAudioStream();
            if (wantsVideo && origGetUserMedia) {
              try {
                const videoStream = await origGetUserMedia({ video: constraints.video, audio: false });
                videoStream.getVideoTracks().forEach(vt => audioStream.addTrack(vt));
              } catch (e) {}
            }
            return audioStream;
          };

          const origEnum = navigator.mediaDevices.enumerateDevices
            ? navigator.mediaDevices.enumerateDevices.bind(navigator.mediaDevices)
            : null;
          navigator.mediaDevices.enumerateDevices = async function() {
            let list = [];
            if (origEnum) {
              try { list = await origEnum(); } catch (e) {}
            }
            const filtered = list.filter(d => d.kind !== 'audioinput');
            filtered.unshift({
              deviceId: 'dualdeck-bus-${deckId.storageKey}',
              kind: 'audioinput',
              label: '$busName',
              groupId: 'dualdeck-single-mic'
            });
            return filtered;
          };

          // Fast MutationObserver: inspect only added media nodes instead of full querySelectorAll scans
          try {
            const obs = new MutationObserver((mutations) => {
              for (let m = 0; m < mutations.length; m++) {
                const added = mutations[m].addedNodes;
                for (let j = 0; j < added.length; j++) {
                  const node = added[j];
                  if (node.nodeType !== 1) continue;
                  const tag = node.tagName;
                  if (tag === 'AUDIO' || tag === 'VIDEO') {
                    applyMediaVolume(node);
                  } else if (node.querySelectorAll && node.firstElementChild) {
                    const nested = node.querySelectorAll('audio,video');
                    for (let k = 0; k < nested.length; k++) applyMediaVolume(nested[k]);
                  }
                }
              }
            });
            obs.observe(document.documentElement || document, { childList: true, subtree: true });
          } catch (e) {}
        })();
        """.trimIndent()
    }
}
