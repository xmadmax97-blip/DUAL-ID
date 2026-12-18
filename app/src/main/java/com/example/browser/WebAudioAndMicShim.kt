package com.example.browser

import com.example.model.DeckId

/**
 * Generates the JavaScript bridge injected into each WebView deck to:
 * 1) Prevent browser audio ducking or pausing when both browsers play simultaneously.
 * 2) Amplify browser output volume up to 2x (200%) via Web Audio GainNode + DynamicsCompressor limiter.
 * 3) Route the single Android headphone microphone PCM feed into a live Web Audio
 *    MediaStream via navigator.mediaDevices.getUserMedia with zero mic contention.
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
              boostCtx = new OrigAudioContext();
            }
            if (boostCtx.state === 'suspended') {
              boostCtx.resume().catch(() => {});
            }
            return boostCtx;
          }

          // --- 1. Output Volume 2x Boost & Anti-Ducking Guard ---
          function applyMediaVolume(el) {
            try {
              const target = Math.max(0, Math.min(2, Number(window.__ddOutputVolume)));
              const base = el.__ddUserVol !== undefined ? el.__ddUserVol : 1;
              const combined = base * target;

              // Always clamp native HTMLMediaElement.volume to [0, 1]
              const nativeDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'volume');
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
                    limiter.attack.value = 0.003;
                    limiter.release.value = 0.15;
                    gainNode.gain.value = combined;
                    src.connect(gainNode);
                    gainNode.connect(limiter);
                    limiter.connect(ctx.destination);
                    window.__ddBoostedMedia.set(el, gainNode);
                    window.__ddMasterGains.push(gainNode);
                    nativeDesc.set.call(el, 1);
                    return;
                  } catch (err) {
                    // CORS-restricted element: keep native max volume without silencing it
                    window.__ddBoostedMedia.set(el, null);
                  }
                }
                const existingGain = window.__ddBoostedMedia.get(el);
                if (existingGain) {
                  existingGain.gain.value = combined;
                  nativeDesc.set.call(el, 1);
                } else {
                  nativeDesc.set.call(el, Math.min(1, combined));
                }
              } else {
                const existingGain = window.__ddBoostedMedia.get(el);
                if (existingGain) {
                  existingGain.gain.value = combined;
                  nativeDesc.set.call(el, 1);
                } else {
                  nativeDesc.set.call(el, Math.max(0, Math.min(1, combined)));
                }
              }
            } catch (e) {}
          }

          window.__ddSetOutputVolume = function(vol) {
            window.__ddOutputVolume = Math.max(0, Math.min(2, Number(vol)));
            document.querySelectorAll('audio,video').forEach(el => applyMediaVolume(el));
            window.__ddMasterGains.forEach(g => {
              try { g.gain.value = window.__ddOutputVolume; } catch(e){}
            });
          };

          try {
            const origVolDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'volume');
            if (origVolDesc && origVolDesc.set && origVolDesc.get) {
              Object.defineProperty(HTMLMediaElement.prototype, 'volume', {
                configurable: true,
                get: function() { return this.__ddUserVol !== undefined ? this.__ddUserVol : origVolDesc.get.call(this); },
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

          // --- 2. Single-Headphone-Mic Virtual MediaStream Bridge ---
          const ringCapacity = 48000 * 2;
          const ringBuffer = new Float32Array(ringCapacity);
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
                const lo = bin.charCodeAt(i * 2);
                const hi = bin.charCodeAt(i * 2 + 1);
                let val = (hi << 8) | lo;
                if (val >= 0x8000) val -= 0x10000;
                ringBuffer[writeIdx] = val / 32768.0;
                writeIdx = (writeIdx + 1) % ringCapacity;
                if (available < ringCapacity) {
                  available++;
                } else {
                  readIdx = (readIdx + 1) % ringCapacity;
                }
              }
            } catch (e) {}
          };

          function createVirtualAudioStream() {
            if (!OrigAudioContext) {
              throw new Error('Web Audio API unavailable');
            }
            if (!micCtx || micCtx.state === 'closed') {
              micCtx = new OrigAudioContext();
            }
            if (micCtx.state === 'suspended') {
              micCtx.resume().catch(() => {});
            }
            const bufferSize = 2048;
            const processor = micCtx.createScriptProcessor(bufferSize, 1, 1);
            const dest = micCtx.createMediaStreamDestination();
            const ratio = srcSampleRate / micCtx.sampleRate;
            let phase = 0;

            processor.onaudioprocess = function(ev) {
              const out = ev.outputBuffer.getChannelData(0);
              for (let i = 0; i < out.length; i++) {
                if (available > 1) {
                  out[i] = ringBuffer[readIdx];
                  phase += ratio;
                  while (phase >= 1 && available > 0) {
                    readIdx = (readIdx + 1) % ringCapacity;
                    available--;
                    phase -= 1;
                  }
                } else {
                  out[i] = 0;
                }
              }
            };

            // Connect processor -> dest (never to speakers to prevent feedback!)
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

          // Observe dynamically added media elements
          try {
            const obs = new MutationObserver(() => {
              document.querySelectorAll('audio,video').forEach(el => applyMediaVolume(el));
            });
            obs.observe(document.documentElement || document, { childList: true, subtree: true });
          } catch (e) {}
        })();
        """.trimIndent()
    }
}
