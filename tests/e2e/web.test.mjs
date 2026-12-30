import test from 'node:test';
import { senderFlow } from './sender.mjs';
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { createRequire } from 'node:module';
import { randomUUID } from 'node:crypto';
import { setTimeout as wait } from 'node:timers/promises';

const require = createRequire(new URL('../../apps/web/package.json', import.meta.url));
const { chromium } = require('playwright-core');

async function listen(server) {
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  return server.address().port;
}

test('Khách mở đúng thư, đóng phiên và không khôi phục nội dung khi quay lại', async t => {
  const letters = [...'BCDEF'].map(name => ({ref: randomUUID(), label: 'Gửi ' + name, state: 'LOCKED'}));
  const live = !!process.env.DY_FIXTURE_API;
  const code = live ? process.env.DY_FIXTURE_CODE : randomUUID(), challenge = randomUUID();
  let active = false;
  const api = createServer(async (req, res) => {
    let raw = '';
    for await (const chunk of req) raw += chunk;
    const body = JSON.parse(raw || '{}');
    const send = (status, data) => {
      res.writeHead(status, {'content-type': 'application/json'});
      res.end(JSON.stringify(data));
    };
    if (req.url === '/api/v1/lookup' && body.code === code) return send(200, {displayName: 'A', letters});
    if (req.url === '/api/v1/challenges' && body.letterRef === letters[0].ref) return send(201, {id: challenge});
    if (req.url === '/api/v1/challenges/' + challenge + '/verify' && body.proof === 'sample-code')
      return send(200, {question: 'Tên mèo?'});
    if (req.url === '/api/v1/challenges/' + challenge + '/answer' && body.answer === 'Bông') {
      active = true;
      return send(200, {token: 'x'.repeat(43)});
    }
    if (req.url === '/api/v1/reading-session' && active && req.headers['x-reading-token'] === 'x'.repeat(43)) {
      if (req.method === 'DELETE') {
        active = false;
        return send(204);
      }
      return send(200, {label: 'Gửi B', content: '<b>Thư riêng</b>'});
    }
    send(400, {});
  });
  const apiOrigin = live ? process.env.DY_FIXTURE_API : 'http://127.0.0.1:' + await listen(api);
  if (!live) t.after(() => api.close());
  const probe = createServer();
  const port = await listen(probe);
  await new Promise(resolve => probe.close(resolve));
  const origin = 'http://127.0.0.1:' + port;
  const server = spawn(process.execPath, [require.resolve('next/dist/bin/next'), 'start', '-H', '127.0.0.1', '-p', String(port)], {
    cwd: new URL('../../apps/web/', import.meta.url), windowsHide: true,
    env: {PATH: process.env.PATH, SystemRoot: process.env.SystemRoot, TEMP: process.env.TEMP,
      DY_API_ORIGIN: apiOrigin, DY_WEB_ORIGIN: origin, NEXT_TELEMETRY_DISABLED: '1'},
    stdio: 'inherit'
  });
  t.after(() => server.kill());
  for (let i = 0; i < 100; i++) {
    if (await fetch(origin).then(r => r.ok).catch(() => false)) break;
    await wait(150);
  }
  const browser = await chromium.launch({channel: 'chrome'});
  t.after(() => browser.close());
  const page = await browser.newPage();
  page.setDefaultTimeout(8000);
  await page.goto(origin);
  const csrf = await fetch(origin + '/api/guest', {method: 'POST',
    headers: {'Content-Type':'application/json', Origin:'https://invalid.example'}, body:'{}'});
  assert.equal(csrf.status, 403);
  for (const width of [360, 390, 768, 1440]) {
    await page.setViewportSize({width, height: 850});
    await page.reload();
    await page.getByLabel('Mã hồ sơ').fill(code);
    await page.keyboard.press('Enter');
    await page.getByText('Gửi B', {exact:true}).waitFor();
    assert.equal(await page.getByText('Đã khóa').count(), 5);
    assert.equal(await page.getByText('Tên mèo?').count(), 0);
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  }
  await page.setViewportSize({width: 390, height: 844});
  async function openLetter() {
    await page.getByLabel('Mã xác thực').fill(live ? process.env.DY_FIXTURE_PROOF : 'sample-code');
    await page.keyboard.press('Enter');
    await page.getByLabel('Tên mèo?').fill('Bông');
    await page.keyboard.press('Enter');
    await page.getByText(live ? '<i>F</i>' : '<b>Thư riêng</b>', {exact:true}).waitFor();
  }
  await page.getByText(live ? 'Gửi F' : 'Gửi B', {exact:true}).click();
  await page.getByLabel('Mã xác thực').fill('wrong');
  await page.keyboard.press('Enter');
  await page.getByRole('alert').filter({hasText:'Thông tin chưa khớp'}).waitFor();
  await openLetter();
  const cookie = (await page.context().cookies()).find(c => c.name === '__Host-dy-read');
  assert.ok(cookie?.httpOnly && cookie.secure && cookie.sameSite === 'Strict');
  assert.equal(await page.locator('article b, article i').count(), 0);
  assert.equal(await page.evaluate(() => localStorage.length + sessionStorage.length), 0);
  if (live) {
    await page.getByText('Thư này không dành cho bạn?').click();
    await page.getByRole('button',{name:'Báo nhầm người nhận'}).click();
    await page.getByText('Đã gửi báo cáo cho bộ phận hỗ trợ.').waitFor();
  }
  await page.getByRole('button', {name:'Đóng thư'}).click();
  await page.getByLabel('Mã hồ sơ').waitFor();
  assert.equal(active, false);
  await page.goBack();
  assert.equal(await page.locator('article').count(), 0);
  assert.ok(!(await page.context().cookies()).some(c => c.name === '__Host-dy-read'));
  if (live) {
    await senderFlow(browser, origin, process.env.DY_FIXTURE_PASSWORD);
    return;
  }
  await page.goto(origin + '/#profile=' + code);
  await page.getByText('Gửi B', {exact:true}).waitFor();
  assert.equal(page.url(), origin + '/');
  await page.addStyleTag({content:'html {font-size: 200%}'});
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  await page.keyboard.press('Tab');
  assert.equal(await page.evaluate(() => document.activeElement.tagName), 'BUTTON');
  await page.goto(origin + '/#letter=' + letters[0].ref);
  await openLetter();
  assert.equal(page.url(), origin + '/');
  await page.goBack();
  await page.getByLabel('Mã hồ sơ').waitFor();
  assert.equal(active, false);
  await page.goForward();
  assert.equal(await page.locator('article').count(), 0);
  await page.context().setOffline(true);
  await page.getByLabel('Mã hồ sơ').fill(code);
  await page.keyboard.press('Enter');
  await page.getByText(/ngoại tuyến/).waitFor();
});
