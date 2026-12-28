import { execFileSync } from 'node:child_process';
import { readdir, readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';

// Only optimize copied Android assets, not original repository/web artwork.
// Android BitmapFactory detects raster format by bytes; keeping the original
// paths also preserves the catalog's source-key matching and offline fallback.
export async function optimizeNativeAssets(root, bannerPaths = []) {
  const banners = new Set(bannerPaths.map(p => p.replace(/^\//, '')));
  let before = 0, after = 0, images = 0;
  async function walk(dir) {
    for (const entry of await readdir(dir, { withFileTypes: true })) {
      const file = path.join(dir, entry.name);
      if (entry.isDirectory()) { await walk(file); continue; }
      if (!entry.isFile()) continue;
      const bytes = await readFile(file);
      const isPng = bytes.subarray(0, 8).equals(Buffer.from([137,80,78,71,13,10,26,10]));
      const isJpg = bytes[0] === 255 && bytes[1] === 216;
      const isWebp = bytes.subarray(0, 4).toString() === 'RIFF' && bytes.subarray(8, 12).toString() === 'WEBP';
      if (!(isPng || isJpg || isWebp)) continue;
      const relative = path.relative(root, file).split(path.sep).join('/');
      // Logos/categories occupy small tiles; banners need more pixels.
      const limit = banners.has(relative) ? 1080 : 512;
      before += bytes.length;
      try {
        const reduced = execFileSync('convert', [file + '[0]', '-auto-orient', '-resize', limit + 'x' + limit + '>', '-strip',
          '-quality', '90', '-define', 'webp:alpha-quality=100', '-define', 'webp:method=6', 'webp:-'],
          { maxBuffer: 8 * 1024 * 1024, timeout: 30000 });
        if (reduced.length > 12 && reduced.length < bytes.length &&
            reduced.subarray(8, 12).toString() === 'WEBP') {
          await writeFile(file, reduced);
          after += reduced.length; images++;
        } else after += bytes.length;
      } catch {
        // Never drop an image if optimization fails; original remains intact.
        after += bytes.length;
      }
    }
  }
  await walk(root);
  return { before, after, images };
}
