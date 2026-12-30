import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

test('Android and iOS use the DoungYie app ID', async () => {
  const mobile = new URL('../../apps/mobile/', import.meta.url);
  const android = await readFile(new URL('android/app/build.gradle.kts', mobile), 'utf8');
  const ios = await readFile(new URL('ios/Runner.xcodeproj/project.pbxproj', mobile), 'utf8');
  const id = 'dev.doungyie.doungyie';
  assert.equal(android.match(/^\s*applicationId\s*=\s*"([^"]+)"/m)?.[1], id);
  const bundles = [...ios.matchAll(/^\s*PRODUCT_BUNDLE_IDENTIFIER = ([^;]+);/gm)]
    .map(match => match[1])
    .filter(bundle => !bundle.endsWith('.RunnerTests'));
  assert.deepEqual(bundles, [id, id, id]);
});
