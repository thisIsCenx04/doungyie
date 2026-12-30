import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

test('Trang mẫu hiển thị 5 thư khóa và không thu thập câu trả lời', async () => {
  const html = await readFile(new URL('../../apps/web/.next/server/app/index.html', import.meta.url), 'utf8');
  assert.equal(html.match(/<details\b/g)?.length, 5);
  for (const name of 'BCDEF') assert.match(html, new RegExp('Gửi (?:<!-- -->)?' + name));
  assert.equal(html.match(/<span>Đã khóa<\/span>/g)?.length, 5);
  assert.doesNotMatch(html, /<(input|textarea|form)\b/);
});
