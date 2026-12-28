// Draws the app icon and logo images from the Android app's vector drawables, so both apps share
// one artwork. Needs @resvg/resvg-js:
//   npm i --prefix build @resvg/resvg-js && node ios/scripts/make_images.mjs build
import { createRequire } from 'node:module'
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const { Resvg } = createRequire(path.resolve(process.argv[2], 'x.js'))('@resvg/resvg-js')
const ios = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const res = path.join(ios, '../app/src/main/res')
const assets = path.join(ios, 'App/Resources/Assets.xcassets')
let gradients = 0

/** Android's #AARRGGBB → SVG colour and opacity. */
const color = (c) => (c.length === 9 ? [`#${c.slice(3)}`, parseInt(c.slice(1, 3), 16) / 255] : [c, 1])

function layer(file) {
  const xml = readFileSync(path.join(res, file), 'utf8')
  const attr = (text, name) => text.match(new RegExp(`android:${name}="([^"]*)"`))?.[1]
  const head = xml.match(/<vector[^>]*>/)[0]
  const group = xml.match(/<group[^>]*>/)?.[0] ?? ''
  const n = (name, or) => Number(attr(group, name) ?? or)
  const [px, py] = [n('pivotX', 0), n('pivotY', 0)]
  const transform = `translate(${n('translateX', 0) + px} ${n('translateY', 0) + py}) scale(${n('scaleX', 1)} ${n('scaleY', 1)}) translate(${-px} ${-py})`
  let defs = ''
  let body = ''
  for (const [whole, self, inner] of xml.matchAll(/<path\b([^>]*?)(?:\/>|>([\s\S]*?)<\/path>)/g)) {
    const paint = (kind) => {
      const flat = attr(self, `${kind}Color`)
      if (flat) { const [c, o] = color(flat); return `${kind}="${c}" ${kind}-opacity="${o}"` }
      const gradient = inner?.match(new RegExp(`name="android:${kind}Color">\\s*(<gradient[^>]*>)`))?.[1]
      if (!gradient) return `${kind}="none"`
      const id = `g${gradients++}`
      const [a, b] = [color(attr(gradient, 'startColor')), color(attr(gradient, 'endColor'))]
      defs += `<linearGradient id="${id}" gradientUnits="userSpaceOnUse" x1="${attr(gradient, 'startX')}" y1="${attr(gradient, 'startY')}" x2="${attr(gradient, 'endX')}" y2="${attr(gradient, 'endY')}"><stop stop-color="${a[0]}" stop-opacity="${a[1]}"/><stop offset="1" stop-color="${b[0]}" stop-opacity="${b[1]}"/></linearGradient>`
      return `${kind}="url(#${id})"`
    }
    body += `<path d="${attr(self, 'pathData')}" ${paint('fill')} ${paint('stroke')} stroke-width="${attr(self, 'strokeWidth') ?? 0}" stroke-linecap="round" stroke-linejoin="round"/>`
  }
  return { width: Number(attr(head, 'viewportWidth')), height: Number(attr(head, 'viewportHeight')), svg: `<defs>${defs}</defs><g transform="${transform}">${body}</g>` }
}

function draw(layers, width, target, viewBox) {
  const box = viewBox ?? `0 0 ${layers[0].width} ${layers[0].height}`
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="${box}">${layers.map((l) => l.svg).join('')}</svg>`
  mkdirSync(path.dirname(target), { recursive: true })
  writeFileSync(target, new Resvg(svg, { fitTo: { mode: 'width', value: width } }).render().asPng())
}

const json = (folder, value) => {
  mkdirSync(path.join(assets, folder), { recursive: true })
  writeFileSync(path.join(assets, folder, 'Contents.json'), JSON.stringify({ ...value, info: { author: 'xcode', version: 1 } }, null, 2) + '\n')
}

json('', {})
// Android crops the outer 18 of the icon's 108 units away; iOS shows the whole square.
draw([layer('drawable/ic_launcher_background.xml'), layer('drawable/ic_launcher_foreground.xml')], 1024, path.join(assets, 'AppIcon.appiconset/icon.png'), '16 16 76 76')
json('AppIcon.appiconset', { images: [{ filename: 'icon.png', idiom: 'universal', platform: 'ios', size: '1024x1024' }] })
draw([layer('drawable/ic_logo_mark.xml')], 240, path.join(assets, 'LogoMark.imageset/mark.png'))
json('LogoMark.imageset', { images: [{ filename: 'mark.png', idiom: 'universal' }] })
draw([layer('drawable/ic_wordmark.xml')], 500, path.join(assets, 'Wordmark.imageset/light.png'))
draw([layer('drawable-night/ic_wordmark.xml')], 500, path.join(assets, 'Wordmark.imageset/dark.png'))
json('Wordmark.imageset', { images: [
  { filename: 'light.png', idiom: 'universal' },
  { filename: 'dark.png', idiom: 'universal', appearances: [{ appearance: 'luminosity', value: 'dark' }] },
] })
