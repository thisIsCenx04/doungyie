import test from 'node:test';
import assert from 'node:assert/strict';
import {trigger} from './index.mjs';

const env = {DY_API_ORIGIN:'https://api.example.test', DY_CRON_SECRET:'a'.repeat(64)};

test('sends only a fixed release check and never follows redirects', async () => {
  let calls = 0;
  await trigger(env, async (url, options) => {
    calls++;
    assert.equal(url.href, env.DY_API_ORIGIN + '/internal/release-due');
    assert.equal(options.method, 'POST');
    assert.equal(options.redirect, 'error');
    assert.equal(options.headers['X-DY-Cron'], env.DY_CRON_SECRET);
    assert.equal(options.body, undefined);
    return {status:204};
  });
  assert.equal(calls, 1);
});

test('fails closed on invalid settings or unexpected response', async () => {
  for (const bad of [{DY_API_ORIGIN:'http://api.example.test'}, {DY_API_ORIGIN:'https://x.test/path'},
                     {DY_CRON_SECRET:''}]) {
    await assert.rejects(trigger({...env,...bad}, assert.fail), /Invalid cron configuration/);
  }
  await assert.rejects(trigger(env,async () => ({status:403})), /403/);
});
