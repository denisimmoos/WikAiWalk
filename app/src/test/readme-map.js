// Draws one piece of the map for ReadmePictures with MapLibre GL JS, because the tests can't run its Android version.
// node readme-map.js style.json latitude longitude zoom turn width height density out.png
const fs = require('fs');
const { chromium } = require('playwright');

const [style, latitude, longitude, zoom, turn, width, height, density, out] = process.argv.slice(2);

(async () => {
  const folder = require('path').dirname(require.resolve('maplibre-gl/package.json')) + '/dist/';
  const browser = await chromium.launch({ args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'] });
  const page = await browser.newPage({ viewport: { width: +width, height: +height }, deviceScaleFactor: +density });
  page.on('pageerror', error => console.log(String(error)));
  // A page of its own, so that the library's files can lie next to it.
  await page.route('http://map.test/**', route => {
    const name = new URL(route.request().url()).pathname.slice(1);
    if (!name) return route.fulfill({ contentType: 'text/html', body: '<body style="margin:0"><div id="map" style="width:100vw;height:100vh"></div></body>' });
    return route.fulfill({ path: folder + name });
  });
  await page.goto('http://map.test/');
  await page.evaluate(async ([style, center, zoom, bearing]) => {
    const { Map } = await import('/maplibre-gl.mjs');
    const map = new Map({ container: 'map', style, center, zoom, bearing, interactive: false, attributionControl: false, fadeDuration: 0 });
    await new Promise(done => map.once('idle', done));
  }, [JSON.parse(fs.readFileSync(style, 'utf8')), [+longitude, +latitude], +zoom, +turn]);
  await page.screenshot({ path: out });
  await browser.close();
})().catch(error => { console.error(error); process.exit(1); });
