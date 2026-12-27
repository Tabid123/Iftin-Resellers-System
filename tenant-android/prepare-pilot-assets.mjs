import { execFileSync } from 'node:child_process';
import { cp, mkdir, readFile, writeFile } from 'node:fs/promises';
import { projectNativePackage } from './native-package-fields.mjs';

const snapshot = JSON.parse(await readFile('public/tenant-bootstrap.json', 'utf8'));
const slug = process.env.TENANT_SLUG ?? 'ayaan';
if (!/^[a-z][a-z0-9]*(?:-[a-z0-9]+)*$/.test(slug) || snapshot.tenant.slug !== slug) {
  throw new Error('Invalid tenant slug or snapshot mismatch');
}
const production = process.env.NATIVE_PRODUCTION_SIGNING === 'true';
const appId = production ? String(process.env.NATIVE_APP_ID || '').trim() : 'com.iftin.tenant.' + slug.replaceAll('-', '_') + '.pilot';
if (!/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/.test(appId) || (production && appId.endsWith('.pilot'))) {
  throw new Error('Invalid native production app ID');
}
if (process.env.GITHUB_ENV) {
  const { appendFile } = await import('node:fs/promises');
  const label = String(process.env.NATIVE_APP_NAME || snapshot.tenant.name || slug).replace(/[\r\n]/g, ' ').trim();
  await appendFile(process.env.GITHUB_ENV, `PILOT_APP_ID=${appId}\nPILOT_APP_NAME=${label}\n`);
}

const storefrontEnv = Object.fromEntries(
  (await readFile('.env', 'utf8')).split(/\r?\n/).flatMap((line) => {
    const match = line.match(/^([A-Z_]+)=(.*)$/);
    return match ? [[match[1], match[2].trim().replace(/^["']|["']$/g, '')]] : [];
  }),
);
const url = process.env.SUPABASE_URL || storefrontEnv.VITE_SUPABASE_URL;
const publicKey = storefrontEnv.VITE_SUPABASE_PUBLISHABLE_KEY || storefrontEnv.VITE_SUPABASE_ANON_KEY;
if (!url || !publicKey) throw new Error('Missing public storefront API configuration');
if (!publicKey.startsWith('sb_publishable_')) {
  const claims = JSON.parse(Buffer.from(publicKey.split('.')[1], 'base64url').toString('utf8'));
  if (claims.role !== 'anon') throw new Error('Expected a public anon key');
}

const { id, name } = snapshot.tenant;
const playPackageId = (production ? appId : (process.env.PILOT_PLAY_PACKAGE_ID || (slug === 'ayaan' ? 'com.iftin.ayaan' : ''))).trim();
if (playPackageId && !/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/.test(playPackageId)) {
  throw new Error('Invalid Play Store Android package ID');
}
const providers = snapshot.providers.map(({ id, provider_name, provider_logo, promotional_text }) => ({ id, provider_name, provider_logo, promotional_text }));
const packages = Object.fromEntries(Object.entries(snapshot.packages).map(([providerId, rows]) => [
  providerId,
  rows.map(projectNativePackage),
]));
const output = 'tenant-android/app/build/storefront-assets';
await mkdir(output, { recursive: true });
await writeFile(output + '/catalog.json', JSON.stringify({ tenant: { id, name, slug, play_package_id: playPackageId, market: snapshot.tenant.market, delivery_mode: snapshot.tenant.delivery_mode, logo_url: snapshot.tenant.logo_url, support_phone: snapshot.tenant.support_phone, primary_color: snapshot.tenant.primary_color, accent_color: snapshot.tenant.accent_color, status: snapshot.tenant.status, plan_id: snapshot.tenant.plan_id, trial_ends_at: snapshot.tenant.trial_ends_at, current_period_end: snapshot.tenant.current_period_end, suspension_reason: snapshot.tenant.suspension_reason, suspended_at: snapshot.tenant.suspended_at, suspension_kind: snapshot.tenant.suspension_kind }, providers, packages, featuredPackages: snapshot.featuredPackages, paymentProviders: snapshot.paymentProviders.map(({ id, provider_name, provider_logo, is_waafipay, prefix_code, payment_number, ussd_code_template, ussd_prefix }) => ({ id, provider_name, provider_logo, is_waafipay, prefix_code, payment_number, ussd_code_template, ussd_prefix })), rewardsEnabled: snapshot.rewardsEnabled === true, shopEnabled: snapshot.shopEnabled === true, simEnabled: snapshot.simEnabled === true, simWaafiEnabled: snapshot.simWaafiEnabled === true, simWhatsapp: snapshot.simWhatsapp || '', categories: snapshot.categories, banners: snapshot.banners.filter(banner => banner.media_type !== "video").map(({ banner_image, native_source_key, rotation_interval }) => ({ banner_image, source_key: native_source_key, rotation_interval })) }));
await writeFile(output + '/catalog-api.json', JSON.stringify({ url, publicKey }));

await cp('public/storage/logos', output + '/logos', { recursive: true });
// Database category paths /storage/categories/... resolve to these exact APK files.
await cp('public/storage/categories', output + '/categories', { recursive: true });
await cp('public/offline-assets/tenant-bootstrap', output + '/offline-assets/tenant-bootstrap', { recursive: true });
await cp('public/storage/payment-logos', output + '/payment-logos', { recursive: true });

await cp('public/iftin-digital-solutions-logo.png', output + '/iftin-digital-solutions-logo.png');

// Use the exact original recordings bundled in the existing tenant apps.
await cp('public/audio', output + '/audio', { recursive: true });
for (const kind of ['phone', 'otp', 'offline']) {
  const wav = await readFile(output + '/audio/' + kind + '.wav');
  if (wav.length < 44 || wav.toString('ascii', 0, 4) !== 'RIFF' || wav.toString('ascii', 8, 12) !== 'WAVE') throw new Error('Invalid bundled voice prompt: ' + kind);
}

if (slug === 'ayaan') {
  const logo = snapshot.tenant.logo_url;
  const loginLogo = output + '/ayaan-login-logo.png';
  if (!logo?.startsWith('/offline-assets/tenant-bootstrap/')) {
    // The tenant record can omit a logo. Use the published logo for com.iftin.ayaan.
    const playIcon = 'https://play-lh.googleusercontent.com/pRGar7KZ8BX3b0kbZ_eMBnyT9qqrKXZ3u7SK5FR4RWfn0t5C2eBrH_pgGmu171n6yyVoq655_LM6t8NXhJTptUU=w384-h384';
    const response = await fetch(playIcon, { signal: AbortSignal.timeout(15000) });
    if (!response.ok || !response.headers.get('content-type')?.startsWith('image/')) {
      throw new Error('Unable to download the published Ayaan Data logo');
    }
    await writeFile(loginLogo, new Uint8Array(await response.arrayBuffer()));
  } else if (logo.toLowerCase().endsWith('.svg')) {
    execFileSync('rsvg-convert', ['--width', '384', '--height', '384', '--keep-aspect-ratio', '--output', loginLogo, 'public' + logo]);
  } else {
    await cp('public' + logo, loginLogo);
  }
}

await cp('src/assets/somalia-flag-hq.png', output + '/somalia-flag-hq.png');

await cp('tenant-android/assets/iftin-profile-logo.webp', output + '/iftin-profile-logo.webp');

const iconDir = 'tenant-android/app/build/storefront-res/drawable-xxxhdpi';
await mkdir(iconDir, { recursive: true });
const logo = snapshot.tenant.logo_url || '';
const dataLogo = /^data:image\/(?:png|jpe?g|webp);base64,(.+)$/i.exec(logo);
let iconSource = slug === 'ayaan' ? output + '/ayaan-login-logo.png' : 'public/iftin-resellers-favicon.png';
if (slug !== 'ayaan' && dataLogo) {
  iconSource = output + '/../tenant-launcher-image';
  await writeFile(iconSource, Buffer.from(dataLogo[1], 'base64'));
} else if (slug !== 'ayaan' && logo.startsWith('/offline-assets/tenant-bootstrap/')) {
  iconSource = 'public' + logo;
  if (logo.toLowerCase().endsWith('.svg')) {
    const rendered = output + '/../tenant-launcher-svg.png';
    execFileSync('rsvg-convert', ['--width', '384', '--height', '384', '--keep-aspect-ratio', '--output', rendered, iconSource]);
    iconSource = rendered;
  }
}
execFileSync('convert', [iconSource, '-resize', '384x384', '-background', 'none', '-gravity', 'center', '-extent', '384x384', output + '/tenant-login-logo.png']);
execFileSync('convert', [iconSource, '-resize', '192x192', '-background', 'none', '-gravity', 'center', '-extent', '192x192', iconDir + '/tenant_launcher.png']);

// Android notification small icons use only the alpha mask, not full-color artwork.
// Use the exact tenant launcher artwork. Remove an opaque, uniform corner background.
const notificationSource = output + '/tenant-login-logo.png';
const corner = execFileSync('convert', [notificationSource, '-format', '%[pixel:p{0,0}]', 'info:'], { encoding: 'utf8' }).trim();
const alpha = Number(execFileSync('convert', [notificationSource, '-format', '%[fx:p{0,0}.a]', 'info:'], { encoding: 'utf8' }));
const removeBackground = alpha > 0.95 ? ['-fuzz', '18%', '-transparent', corner] : [];
const notificationMask = iconDir + '/ic_tenant_notification.png';
execFileSync('convert', [notificationSource, '-alpha', 'on', ...removeBackground,
  '-channel', 'RGB', '-evaluate', 'set', '100%', '+channel', '-trim', '+repage',
  '-resize', '80x80', '-gravity', 'center', '-background', 'none', '-extent', '96x96', 'PNG32:' + notificationMask]);
const coverage = Number(execFileSync('convert', [notificationMask, '-alpha', 'extract', '-format', '%[fx:mean]', 'info:'], { encoding: 'utf8' }));
if (!Number.isFinite(coverage) || coverage < 0.025) {
  // A flat-color logo has no recoverable foreground; keep its original silhouette.
  execFileSync('convert', [notificationSource, '-alpha', 'on', '-channel', 'RGB', '-evaluate', 'set', '100%', '+channel',
    '-resize', '80x80', '-gravity', 'center', '-background', 'none', '-extent', '96x96', 'PNG32:' + notificationMask]);
}

const splashColor = (process.env.PILOT_SPLASH_COLOR || (/^#[0-9a-f]{6}$/i.test(snapshot.tenant.primary_color) ? snapshot.tenant.primary_color : '#FFFFFF')).trim();
if (!/^#[0-9a-f]{6}$/i.test(splashColor)) {
  throw new Error('splash_color must be a hex color such as #4A148C');
}
const resourceValues = 'tenant-android/app/build/storefront-res/values';
await mkdir(resourceValues, { recursive: true });
await writeFile(resourceValues + '/tenant_splash.xml',
  `<resources><color name="tenant_splash_background">${splashColor}</color></resources>\n`);
// Android 12 masks the system splash icon. Fit the logo inside its safe area.
const splashCircle = output + '/../tenant-splash-circle.png';
execFileSync('convert', [iconSource, '-resize', '384x384', '-background', 'none', '-gravity', 'center',
  '-extent', '384x384', '-alpha', 'set', '(', '-size', '384x384', 'xc:none', '-fill', 'white',
  '-draw', 'circle 192,192 192,1', ')', '-compose', 'DstIn', '-composite', splashCircle]);
execFileSync('convert', [splashCircle, '-background', 'none', '-gravity', 'center',
  '-extent', '640x640', iconDir + '/tenant_splash_logo.png']);

const edahab = snapshot.paymentProviders.find(p => /dahab/i.test(p.provider_name || ''));
if (edahab) {
  const dest = output + '/payment-logos/edahab-native.png';
  // Database eDahab logo first. Some tenants (Hurdaaye) have no payment
  // provider_logo in the DB, which left an empty tile: fall back to the
  // tenant's own Somtel provider logo from the database, never a blank.
  const somtel = snapshot.providers.find(p => /somtel/i.test(p.provider_name || ''));
  const src = String(edahab.provider_logo || somtel?.provider_logo || '').trim();
  if (src) {
    if (src.startsWith('/offline-assets/tenant-bootstrap/') && !src.includes('..')) {
      await cp('public' + src, dest);
    } else if (src.startsWith('data:image/')) {
      const base64 = src.slice(src.indexOf(',') + 1);
      await writeFile(dest, Buffer.from(base64, 'base64'));
    } else {
      // DB logo as stored: absolute URL, or same-origin /storage/... path.
      const remote = /^https?:\/\//i.test(src) ? new URL(src)
        : new URL(src.startsWith('/') ? src : '/' + src, 'https://iftinagents.com');
      const response = await fetch(remote);
      if (!response.ok) throw Error('Missing eDahab image');
      await writeFile(dest, new Uint8Array(await response.arrayBuffer()));
    }
    // SVG artwork stored under a .png name must become a real PNG, and
    // transparent padding must not shrink the logo inside its tile.
    const head = (await readFile(dest)).subarray(0, 512).toString('utf8');
    if (head.includes('<svg')) {
      execFileSync('rsvg-convert', ['--width', '384', '--keep-aspect-ratio', '--output', dest + '.png', dest]);
      await cp(dest + '.png', dest);
    }
    execFileSync('convert', [dest, '-trim', '+repage', dest + '.trim.png']);
    await cp(dest + '.trim.png', dest);
    // A white wordmark on transparency is invisible on the white payment
    // tile: flatten it onto Somtel yellow so the logo actually shows.
    const stats = execFileSync('identify', ['-format', '%[fx:mean.r],%[fx:mean.g],%[fx:mean.b],%[fx:mean.a]', dest], { encoding: 'utf8' })
      .split(',').map(Number);
    if (stats.length === 4 && stats.every(Number.isFinite) && stats[3] < 0.9 && stats[0] > 0.92 && stats[1] > 0.92 && stats[2] > 0.92) {
      execFileSync('convert', [dest, '-background', '#FFCC33', '-flatten', dest + '.flat.png']);
      await cp(dest + '.flat.png', dest);
    }
    execFileSync('identify', [dest]);
    console.log(`eDahab payment logo bundled from ${edahab.provider_logo ? 'payment provider DB logo' : 'Somtel provider DB logo (payment logo missing in DB)'}`);
  }
}
