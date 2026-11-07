const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

(async () => {
  const FPS = 30, DUR = 20;
  const total = FPS * DUR;
  const out = path.join(__dirname, 'frames');
  fs.rmSync(out, { recursive: true, force: true });
  fs.mkdirSync(out, { recursive: true });

  const browser = await chromium.launch({ args: ['--no-sandbox', '--force-device-scale-factor=1'] });
  const page = await browser.newPage({ viewport: { width: 1920, height: 1080 } });
  await page.goto('file://' + path.join(__dirname, 'scene.html'));
  await page.waitForFunction(() => typeof window.renderFrame === 'function');

  const started = Date.now();
  for (let i = 0; i < total; i++) {
    const t = i / FPS;
    const data = await page.evaluate(tt => window.renderFrame(tt), t);
    fs.writeFileSync(
      path.join(out, String(i).padStart(4, '0') + '.jpg'),
      Buffer.from(data.split(',')[1], 'base64'),
    );
    if (i % 100 === 0) console.log(i + '/' + total, ((Date.now() - started) / 1000).toFixed(1) + 's');
  }
  console.log('done', total, 'frames in', ((Date.now() - started) / 1000).toFixed(1) + 's');
  await browser.close();
})();
