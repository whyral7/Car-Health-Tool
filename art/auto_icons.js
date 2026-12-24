// Draws the Android Auto pictures from the app's own icons: a coloured tile for each state and a white icon for each tab.
//     npm install playwright && node auto_icons.js <app/src/main/res folder>
// They are PNG, not vector, because the car's screen loads them from outside the app.
const { chromium } = require('playwright')
const { readFileSync } = require('fs')

const res = process.argv[2]
const icon = name => {
  const path = readFileSync(`${res}/drawable/${name}.xml`, 'utf8').match(/pathData="([^"]+)"/)[1]
  return `<path d="${path}" fill="none" stroke="#fff" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>`
}
// The state colours of the light theme in Theme.kt, which stay clear on both light and dark car screens.
const tiles = { stop: ['ic_stop', '#BA2318'], soon: ['ic_warning', '#A35200'], plan: ['ic_wrench', '#2A5C9A'], good: ['ic_check', '#1F7048'], quiet: ['ic_info', '#5F6266'], off: ['ic_plug', '#5F6266'] }
const tabs = { health: 'ic_scan', live: 'ic_live', tyres: 'ic_tyre' }
const svg = (size, body) => `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 24 24">${body}</svg>`

;(async () => {
  const browser = await chromium.launch()
  const page = await browser.newPage({ viewport: { width: 192, height: 192 } })
  const save = async (name, size, body) => {
    await page.setContent(`<body style="margin:0;background:transparent">${svg(size, body)}</body>`)
    await page.screenshot({ path: `${res}/drawable-nodpi/${name}.png`, omitBackground: true, clip: { x: 0, y: 0, width: size, height: size } })
  }
  for (const [name, [glyph, colour]] of Object.entries(tiles))
    await save(`auto_${name}`, 192, `<rect width="24" height="24" fill="${colour}"/><g transform="translate(5 5) scale(.5833)">${icon(glyph)}</g>`)
  for (const [name, glyph] of Object.entries(tabs)) await save(`auto_tab_${name}`, 96, icon(glyph))
  await browser.close()
})()
