<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { gsap } from 'gsap'
import * as THREE from 'three'

const props = defineProps<{ active: boolean; reducedMotion: boolean }>()
const host = ref<HTMLDivElement | null>(null)
const animation = { progress: 0 }
let context: gsap.Context | undefined
let renderer: THREE.WebGLRenderer | undefined
let frame = 0
let animate = () => {}
let cleanup = () => {}

onMounted(() => {
  if (!host.value) return
  const container = host.value
  try { renderer = new THREE.WebGLRenderer({ alpha: true, antialias: false, powerPreference: 'low-power' }) }
  catch { return }
  const gl = renderer
  gl.setPixelRatio(Math.min(window.devicePixelRatio, 1.5))
  gl.setClearColor(0, 0)
  container.appendChild(gl.domElement)
  const uniforms = { progress: { value: 0 }, clock: { value: 0 } }
  const material = new THREE.ShaderMaterial({
    uniforms, transparent: true, depthTest: false, depthWrite: false,
    vertexShader: 'varying vec2 mistUv;void main(){mistUv=uv;gl_Position=vec4(position.xy,0.,1.);}',
    fragmentShader: `
      uniform float progress,clock;
      varying vec2 mistUv;
      float hash(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);}
      float noise(vec2 p){
        vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);
        return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),mix(hash(i+vec2(0.,1.)),hash(i+vec2(1.,1.)),f.x),f.y);
      }
      float fbm(vec2 p){
        float value=0.,weight=.5;
        mat2 turn=mat2(.80,-.60,.60,.80);
        for(int i=0;i<5;i++){value+=weight*noise(p);p=turn*p*2.03+vec2(7.1,3.9);weight*=.5;}
        return value;
      }
      void main(){
        // 烟雾从视口右上向左下生长；多层流动噪声改变边界与内部密度，不使用固定圆形渐变。
        vec2 p=vec2(1.-mistUv.x,1.-mistUv.y);
        float t=clock*.13;
        vec2 drift=vec2(t*.7,-t*.5);
        vec2 curl=vec2(fbm(p*5.+drift),fbm(p*5.+vec2(4.8,1.7)-drift));
        vec2 warped=p+(curl-.5)*.19;
        vec2 plume=vec2(warped.x*1.12-warped.y*.22,warped.y*.88);
        float wisps=fbm(plume*13.+curl*2.8-drift*1.8);
        float contour=length(p*vec2(1.05,.94))+(wisps-.5)*.20+(curl.x-.5)*.10;
        float radius=progress*.84;
        float alpha=(1.-smoothstep(radius-.08,radius+.025,contour))*smoothstep(0.,.10,progress);
        float rim=smoothstep(radius-.56,radius+.025,contour);
        float cloud=fbm(plume*8.+curl*3.-drift);
        float shade=.015+rim*(.045+cloud*.28);
        gl_FragColor=vec4(vec3(shade),alpha);
      }
    `,
  })
  const geometry = new THREE.PlaneGeometry(2, 2)
  const scene = new THREE.Scene()
  scene.add(new THREE.Mesh(geometry, material))
  const camera = new THREE.Camera()
  function requestDraw() { if (!frame && !document.hidden) frame = requestAnimationFrame(draw) }
  function draw(now: number) {
    frame = 0
    uniforms.progress.value = animation.progress
    uniforms.clock.value = props.reducedMotion ? 0 : now * .001
    container.style.visibility = animation.progress > .001 ? 'visible' : 'hidden'
    gl.render(scene, camera)
    // 回退至零后停止逐帧绘制；隐藏页暂停，恢复后沿当前进度继续。
    if (animation.progress > .001 && !props.reducedMotion) requestDraw()
  }
  function resize() {
    const size = Math.round(Math.min(520, window.innerHeight * .56, window.innerWidth * .8))
    container.style.width = container.style.height = `${size}px`
    gl.setSize(size, size)
    requestDraw()
  }
  context = gsap.context(() => {}, container)
  animate = () => {
    context?.add(() => {
      gsap.to(animation, {
        progress: props.active ? 1 : 0,
        duration: props.reducedMotion ? 0 : props.active ? 1.6 : 1,
        ease: props.active ? 'power1.out' : 'power1.inOut', overwrite: true,
        onUpdate: requestDraw, onComplete: requestDraw,
      })
    })
  }
  const visibility = () => { if (document.hidden) { cancelAnimationFrame(frame); frame = 0 } else requestDraw() }
  window.addEventListener('resize', resize, { passive: true })
  document.addEventListener('visibilitychange', visibility)
  resize()
  animate()
  cleanup = () => {
    window.removeEventListener('resize', resize)
    document.removeEventListener('visibilitychange', visibility)
    geometry.dispose()
    material.dispose()
  }
})

watch(() => [props.active, props.reducedMotion], () => animate())
onBeforeUnmount(() => { context?.revert(); cancelAnimationFrame(frame); cleanup(); renderer?.dispose() })
</script>

<template><div ref="host" class="menu-hover-mist" aria-hidden="true" /></template>

<style scoped>
.menu-hover-mist { position: fixed; top: 0; right: 0; z-index: 3; visibility: hidden; pointer-events: none; }
.menu-hover-mist :deep(canvas) { display: block; }
</style>
