import { ref } from 'vue'

// 首页只读已知的降级状态，不为装饰加载播放器渲染库或主动探测 WebGL。
export const lite = ref(false)
