import { onBeforeUnmount, onMounted, watch, type Ref, type WatchSource } from 'vue'
import { gsap } from 'gsap'

// 只承接已经渲染的内容；筛选输入和请求状态仍由页面管理，动画不延迟业务交互。
export function useContentReveal(target: Ref<HTMLElement | null>, source: WatchSource, ready: () => boolean = () => true) {
  let context: gsap.Context | undefined
  const media = window.matchMedia('(prefers-reduced-motion: reduce)')
  function clear() { context?.revert(); context = undefined }
  function reveal() {
    clear()
    if (!target.value || !ready() || media.matches) return
    const element = target.value
    context = gsap.context(() => {
      gsap.fromTo(element, { autoAlpha: 0, y: 10 }, {
        autoAlpha: 1, y: 0, duration: .42, ease: 'power3.out',
        clearProps: 'opacity,visibility,transform',
      })
    }, element)
  }
  watch(source, reveal, { flush: 'post' })
  onMounted(() => media.addEventListener('change', clear))
  onBeforeUnmount(() => { clear(); media.removeEventListener('change', clear) })
}
