<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import faces from './catFaces.svg'
import { attachRipples } from './catRipple.js'

const layer = ref(null)
let dispose
onMounted(() => {
  const atlas = new Image()
  atlas.src = faces
  dispose = attachRipples(layer.value, atlas)
})
onUnmounted(() => dispose?.())
</script>

<template>
  <div ref="layer" class="cat-ripples" aria-hidden="true">
    <canvas v-for="i in 3" :key="i" hidden />
  </div>
</template>

<style scoped>
.cat-ripples {
  position: fixed;
  inset: 0;
  overflow: hidden;
  pointer-events: none;
  z-index: var(--n-z-ambient);
}

canvas {
  position: absolute;
  inset: 0 auto auto 0;
  width: 360px;
  height: 360px;
}
</style>
