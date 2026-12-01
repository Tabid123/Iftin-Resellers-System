import { cp, mkdir, readFile, writeFile } from 'node:fs/promises';

const snapshot = JSON.parse(await readFile('public/tenant-bootstrap.json', 'utf8'));
if (snapshot.tenant.slug !== 'ayaan') throw new Error('Expected the Ayaan Data storefront');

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
const providers = snapshot.providers.map(({ id, provider_name, provider_logo, promotional_text }) => ({ id, provider_name, provider_logo, promotional_text }));
const packages = Object.fromEntries(Object.entries(snapshot.packages).map(([providerId, rows]) => [
  providerId,
  rows.map(({ id, package_name, data_amount, validity_days, selling_price, category_id, connection_type_label }) =>
    ({ id, package_name, data_amount, validity_days, selling_price, category_id, connection_type_label })),
]));
const output = 'tenant-android/app/build/storefront-assets';
await mkdir(output, { recursive: true });
await writeFile(output + '/catalog.json', JSON.stringify({ tenant: { id, name, support_phone: snapshot.tenant.support_phone, primary_color: snapshot.tenant.primary_color, accent_color: snapshot.tenant.accent_color }, providers, packages, paymentProviders: snapshot.paymentProviders.map(({ id, provider_name, provider_logo, is_waafipay, prefix_code, payment_number, ussd_code_template, ussd_prefix }) => ({ id, provider_name, provider_logo, is_waafipay, prefix_code, payment_number, ussd_code_template, ussd_prefix })), categories: snapshot.categories, banners: snapshot.banners.filter(banner => banner.media_type !== "video").map(({ banner_image }) => ({ banner_image })) }));
await writeFile(output + '/catalog-api.json', JSON.stringify({ url, publicKey }));

await cp('public/storage/logos', output + '/logos', { recursive: true });
await cp('public/offline-assets/tenant-bootstrap', output + '/offline-assets/tenant-bootstrap', { recursive: true });
await cp('public/storage/payment-logos', output + '/payment-logos', { recursive: true });
