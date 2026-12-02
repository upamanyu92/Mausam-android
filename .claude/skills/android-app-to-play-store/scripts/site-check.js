// Renders static pages in a real browser at desktop and phone widths and reports what a visual
// review would miss: sideways overflow, broken images, images without alt text, console errors.
// Saves a full-page screenshot per page and width, to look at.
// Usage: NODE_PATH=$(npm root -g) node site-check.js <out-dir> <file-or-url> [<file-or-url> ...]
// Needs the 'playwright' package with a browser installed. Exits 1 when a problem is found.
const { chromium } = require('playwright');
const path = require('path');
const fs = require('fs');

(async () => {
  const [out, ...pages] = process.argv.slice(2);
  if (!out || pages.length === 0) { console.error('usage: site-check.js <out-dir> <page>...'); process.exit(2); }
  fs.mkdirSync(out, { recursive: true });
  const browser = await chromium.launch();
  let problems = 0;
  for (const [label, width, height] of [['desktop', 1280, 900], ['phone', 390, 844]]) {
    const context = await browser.newContext({ viewport: { width, height } });
    for (const page of pages) {
      const url = /^https?:/.test(page) ? page : 'file://' + path.resolve(page);
      const tab = await context.newPage();
      const errors = [];
      tab.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()); });
      tab.on('pageerror', (e) => errors.push(String(e)));
      await tab.goto(url, { waitUntil: 'load' });
      await tab.waitForTimeout(300);
      const r = await tab.evaluate(() => {
        const imgs = [...document.images];
        return {
          scrollWidth: document.documentElement.scrollWidth, viewport: window.innerWidth, height: document.documentElement.scrollHeight,
          broken: imgs.filter((i) => i.complete && i.naturalWidth === 0).map((i) => i.getAttribute('src')),
          noAlt: imgs.filter((i) => !i.hasAttribute('alt')).map((i) => i.getAttribute('src')),
          hasTitle: !!document.title.trim(), hasLang: !!document.documentElement.lang, hasViewport: !!document.querySelector('meta[name=viewport]'),
        };
      });
      const name = path.basename(page).replace(/\W+/g, '_') || 'index';
      await tab.screenshot({ path: path.join(out, `${name}-${label}.png`), fullPage: true });
      const issues = [];
      if (r.scrollWidth > r.viewport) issues.push(`horizontal overflow (${r.scrollWidth}px in a ${r.viewport}px viewport)`);
      if (r.broken.length) issues.push('broken images: ' + r.broken.join(', '));
      if (r.noAlt.length) issues.push('images without alt: ' + r.noAlt.join(', '));
      if (errors.length) issues.push('console errors: ' + errors.join(' | '));
      if (!r.hasTitle) issues.push('no <title>');
      if (!r.hasLang) issues.push('no lang attribute on <html>');
      if (!r.hasViewport) issues.push('no viewport meta tag');
      problems += issues.length;
      console.log(`${label.padEnd(7)} ${path.basename(page).padEnd(16)} height ${r.height}px  ${issues.length ? 'PROBLEMS: ' + issues.join('; ') : 'ok'}`);
      await tab.close();
    }
    await context.close();
  }
  await browser.close();
  process.exit(problems ? 1 : 0);
})();
