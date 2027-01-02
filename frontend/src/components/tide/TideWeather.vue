<script setup>
import { computed, ref, watch } from 'vue'
import { useAudioAnalyser } from '@/composables/useAudioAnalyser'
import { smooth } from './tide'

const props = defineProps({ demo: Boolean, preview: Boolean, scene: String, active: Boolean, still: Boolean })
const layer = ref(null)
const rainy = computed(() => ['rain','storm'].includes(props.scene))
const mist = [[12,5,3],[47,9,5],[32,16,2],[59,26,4],[8,34,5],[40,38,3],[16,50,2],[52,59,6],[20,69,4],[41,77,3],[8,85,2],[56,90,5]]
const analyser = useAudioAnalyser()

// 只在全屏、真实播放、无其他主要画面时采样。原音频链由 GlobalPlayer 拥有。
watch(() => [props.active, props.still, analyser.ready.value, analyser.failed.value, layer.value], (_, __, cleanup) => {
  const el = layer.value
  if (!el || !props.active || props.still || !analyser.ready.value || analyser.failed.value) return
  const audio = document.querySelector('.global-player audio:not([aria-hidden])')
  if (!audio) return
  const drops = [...el.querySelectorAll('.run')]
  let last = performance.now(), low = 0, high = 0, frame
  function sample(now) {
    if (document.hidden) return
    frame = requestAnimationFrame(sample)
    const dt = now - last
    if (dt < 64) return
    last = now
    const silent = audio.paused || audio.muted || !audio.volume || audio.ended || audio.readyState < 2
    let bass = 0, treble = 0
    try {
      if (!silent) {
        bass = analyser.readBand(60, 150)
        treble = analyser.readBand(2000, 6000)
      }
    } catch {
      cancelAnimationFrame(frame)
      el.classList.remove('flow')
      return
    }
    low = smooth(low,bass,dt)
    high = smooth(high,treble,dt)
    el.classList.toggle('flow', !silent && low + high > .01)
    el.style.setProperty('--glint', (.35 + .46 * high).toFixed(2))
    for (const drop of drops) {
      const rate = .9 + .2 * low
      for (const anim of drop.getAnimations?.({ subtree: true }) || []) {
        if (Math.abs(rate - anim.playbackRate) > .015) anim.updatePlaybackRate?.(rate)
      }
    }
  }
  frame = requestAnimationFrame(sample)
  cleanup(() => {
    cancelAnimationFrame(frame)
    el.classList.remove('flow')
    el.style.removeProperty('--glint')
  })
}, { flush:'post', immediate:true })
</script>

<template>
  <div ref="layer" class="weather" :class="[scene,{ still, preview, demo }]" aria-hidden="true">
    <div class="reflection" />
    <div v-if="rainy && !still" class="window">
      <i v-for="([x,y,d],i) in mist" :key="i" class="mist"
         :style="{left:x+'%',top:y+'%',width:d+'px'}" />
      <div v-for="i in scene === 'storm' ? 2 : 1" :key="'flow'+i" class="run">
        <i class="wake" /><i class="pearl" /><i class="seed" />
      </div>
    </div>
  </div>
</template>

<style scoped>
.weather {
  pointer-events:none;
  position:absolute;
  inset:0;
  z-index:1;
  overflow:hidden;
}
/* 仅独立预览使用底色，播放页只叠加局部反光。 */
.weather.preview {
  background:radial-gradient(ellipse at -8% 40%,color-mix(in srgb,var(--tide-light) 45%,transparent),transparent 60%),
    linear-gradient(115deg,color-mix(in srgb,var(--tide-deep) 55%,transparent),transparent 78%);
}
.reflection {
  position:absolute;
  inset:15% 45% 24% -16%;
  background:radial-gradient(ellipse,color-mix(in srgb,var(--tide-light) 45%,transparent),transparent 68%);
  opacity:var(--glint,.32);
  transition:opacity 320ms ease;
}
.sun .reflection,.lake .reflection,.dusk .reflection {
  background:radial-gradient(ellipse 48% 6% at 58% 42%,var(--tide-light),transparent),
    radial-gradient(ellipse 30% 2% at 35% 51%,var(--tide-light),transparent),
    radial-gradient(ellipse 46% 3% at 56% 56%,var(--tide-light),transparent);
  animation:reach 14s ease-in-out infinite alternate;
}
.sun .reflection { rotate:-22deg; animation-duration:6s; }
.dusk .reflection { rotate:12deg; top:42%; animation-duration:19s; }
.window { position:absolute; left:0; width:min(7vw,104px); top:18%; bottom:30%; overflow:hidden; }
.mist,.pearl,.seed {
  position:absolute;
  aspect-ratio:1;
  background:var(--drop-skin);
  border-radius:50%;
  box-shadow:var(--drop-shadow);
}
.mist:nth-child(3n) { opacity:.46; filter:blur(.6px); }
.run {
  --period:8s;
  position:absolute;
  left:23%;
  top:14%;
  width:16px;
  height:18px;
  animation:fall var(--period) infinite;
}
.storm .run { --period:5.4s; }
.run:last-child:nth-of-type(2) { left:53%; top:48%; --period:6.8s; animation-delay:-1.6s; scale:.78; }
.pearl { inset:0; width:100%; border-radius:48% 52% 56% 44% / 62% 58% 42% 38%; backdrop-filter:contrast(140%) saturate(145%); }
.seed { width:8px; left:11px; top:-12px; animation:feed var(--period) infinite; }
.wake {
  position:absolute;
  bottom:35%;
  left:4px;
  width:8px;
  height:58px;
  border-radius:64% 26% 36% 52%;
  transform-origin:bottom;
  background:linear-gradient(90deg,#060f1a6b,transparent 65%,#d7f4ff36);
  backdrop-filter:contrast(155%) saturate(175%);
  animation:wipe var(--period) infinite;
}
.run .seed,.run .wake { animation-delay:inherit; }
.weather:not(.flow) *, .weather.still * { animation-play-state:paused; }
@keyframes reach { from { transform:translate(-2%,0) scale(.94); } to { transform:translate(3%,2%) scale(1.04); } }
@keyframes feed { 0%,15% { transform:translate(2px,-4px); } 28%,100% { transform:translate(-5px,15px); opacity:0; } }
@keyframes fall {
  0% { opacity:0; }
  10%,28% { opacity:1; transform:translate(0,0); }
  32% { transform:translate(-2px,6px) scale(.95,1.1); }
  40% { transform:translate(3px,48px); }
  52%,72% { transform:translate(4px,58px); opacity:1; }
  86%,100% { transform:translate(4px,61px); opacity:0; }
}
@keyframes wipe { 0%,28% { transform:scaleY(0); opacity:0; } 42% { transform:scaleY(1); opacity:.9; } 72%,100% { opacity:0; } }
@media (max-width:900px), (max-height:530px), (prefers-reduced-motion:reduce) {
  .weather:not(.preview) .window { display:none; }
  .weather:not(.preview) * { animation:none; }
}
@media (forced-colors:active) { .weather { display:none; } }

/* 仅离线试片使用独立天气演示，选曲后交还给频谱驱动。 */
.preview .window { width:clamp(54px,12vw,142px); top:6%; bottom:10%; }
.preview .mist { scale:1.8; }
.preview .run { scale:1.38; animation-delay:-1.3s; }
.preview.storm .run:last-child { scale:1.1; left:70%; animation-delay:-3s; }
.preview .reflection { opacity:.64; }
@media (max-width:740px) {
  .preview .window { bottom:auto; height:44%; }
  .preview .reflection { inset:2% -5% 48%; }
}
@media (prefers-reduced-motion:no-preference) {
  .weather.preview.demo:not(.still):not(.flow) * { animation-play-state:running; }
}
</style>
