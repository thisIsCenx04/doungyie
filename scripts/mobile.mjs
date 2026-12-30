import { existsSync, mkdtempSync, cpSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { execSync } from 'node:child_process';
const root = fileURLToPath(new URL('../apps/mobile/', import.meta.url));
const tmp = mkdtempSync(join(tmpdir(),'doungyie-'));
try {
  if (['android','ios'].some(p => existsSync(join(root,p)))) {
    throw Error('Đã có thư mục nền tảng. Dừng để tránh ghi đè.');
  }
  execSync('flutter create --no-pub --project-name doungyie --org dev.doungyie --platforms=android,ios demo', {cwd:tmp,stdio:'inherit'});
  for (const p of ['android','ios']) cpSync(join(tmp,'demo',p),join(root,p),{recursive:true,errorOnExist:true,force:false});
} finally { rmSync(tmp,{recursive:true,force:true}); }
