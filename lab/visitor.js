const puppeteer = require('puppeteer');
(async () => {
  const b = await puppeteer.launch({ args: ['--no-sandbox', '--lang=ar'] });
  const p = await b.newPage();
  await p.emulate(puppeteer.KnownDevices['Pixel 5']);
  await p.setExtraHTTPHeaders({ 'Accept-Language': 'ar' });
  for (const u of ['https://www.instagram.com/p/DYmvmjzkSUL/', 'https://www.instagram.com/reel/Chunk8-jurw/']) {
    await p.goto(u, { waitUntil: 'networkidle2', timeout: 60000 }).catch(e => console.log('goto', e.message));
    await new Promise(r => setTimeout(r, 4000));
    const n = u.split('/').filter(Boolean).pop();
    await p.screenshot({ path: `/tmp/shots/${n}.png` });
    const t = await p.evaluate(() => document.body.innerText.slice(0, 600));
    console.log('PAGE', n, JSON.stringify(t));
  }
  await b.close();
})();
