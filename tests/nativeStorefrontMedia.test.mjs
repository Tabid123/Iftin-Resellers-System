import {readFileSync} from 'node:fs';
import test from 'node:test';
import assert from 'node:assert/strict';
import {projectNativePackage} from '../tenant-android/native-package-fields.mjs';
const read = path => readFileSync(new URL('../'+path, import.meta.url));
test('original voice prompts are non-silent mono PCM WAV files',()=>{
 for(const kind of ['phone','otp','offline']){
  const b=read('public/audio/'+kind+'.wav');
  assert.equal(b.toString('ascii',0,4),'RIFF');assert.equal(b.toString('ascii',8,12),'WAVE');
  let pos=12,fmt=false,nonSilent=false;
  while(pos+8<=b.length){
   const len=b.readUInt32LE(pos+4),start=pos+8; assert.ok(start+len<=b.length);
   const tag=b.toString('ascii',pos,pos+4);
   if(tag==='fmt '){assert.equal(b.readUInt16LE(start),1);assert.equal(b.readUInt16LE(start+2),1);assert.equal(b.readUInt16LE(start+14),16);fmt=true;}
   if(tag==='data') {for(let i=start;i+1<start+len;i+=2)if(Math.abs(b.readInt16LE(i))>100){nonSilent=true;break;}}
   pos=start+len+(len&1);
  }
  assert.ok(fmt&&nonSilent,kind);
 }
});
test('native artwork uses database category path and source-matched offline fallback',()=>{
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const main=read('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt').toString();
 const prep=read('tenant-android/prepare-pilot-assets.mjs').toString();
 const boot=read('scripts/generate-tenant-offline-bootstrap.mjs').toString();
 assert.match(src,/category_image/);assert.match(src,/bundledCategoryPaths\[item\.optString\(\"id\"\)\]/);
 assert.match(src,/it\.optString\("native_source_key"\) == key/);
 assert.match(src,/decodeRemoteImage\(context, "https:\/\/iftinagents\.com" \+ it/);
 assert.match(main,/put\("bundledCategories"/);
 assert.match(prep,/public\/storage\/categories/);
 assert.match(boot,/category\.native_source_key/);
});

test('all four native bottom tabs have a clear selected state and semantic selection',()=>{
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const nav=src.slice(src.indexOf('private data class StorefrontTab'),src.indexOf('private fun SheetRoute'));
 for(const name of ['Home','ReceiptLong','Notifications','Tune']){
  assert.ok(nav.includes('Icons.Outlined.'+name+', Icons.Outlined.'+name),name);
 }
 assert.match(nav,/selectable\(selected = active, role = Role.Tab/);
 assert.match(nav,/background\(if \(active\) primary else Color.Transparent\)/);
 assert.match(nav,/if \(active\) item.selectedIcon else item.icon/);
 assert.match(nav,/fontWeight = FontWeight.Bold/);
 assert.match(nav,/tenantBarContentColor\(primary\)/);
});

test('native package comparison cost obeys hide_cost_price without changing selling price', () => {
 const visible = projectNativePackage({id:'example',selling_price:0.17,cost_price:0.25,hide_cost_price:false});
 assert.equal(visible.cost_price,0.25);
 assert.equal(visible.selling_price,0.17);
 for (const flag of [true,undefined,null]) {
  const hidden = projectNativePackage({selling_price:0.17,cost_price:0.25,hide_cost_price:flag});
  assert.equal(hidden.cost_price,null); assert.equal(hidden.hide_cost_price,true);
  assert.equal(hidden.selling_price,0.17);
 }
 const sh = projectNativePackage({selling_price:3000,original_price_sh:4500,cost_price:0.25});
 assert.equal(sh.original_price_sh,4500);assert.equal(sh.selling_price,3000);assert.equal(sh.cost_price,null);
 for (const invalid of [null,undefined,'','invalid',-1]) assert.equal(projectNativePackage({cost_price:invalid,hide_cost_price:false}).cost_price,null);
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const activity=read('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt').toString();
 assert.match(src,/pack\.opt\("hide_cost_price"\) == false/);
 assert.match(src,/Text\(displayCost, color = Color\(0xFFB91C1C\)/);
 assert.match(activity,/pack\.opt\("hide_cost_price"\) != false/);
 assert.match(activity,/put\("cost_price", visibleCost \?: JSONObject.NULL\)/);
});


test('native tenant gate blocks suspended and expired tenants before storefront', () => {
 const activity=read('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt').toString();
 assert.match(activity,/tenantStatus == "suspended" \|\| tenantStatus == "cancelled"/);
 assert.match(activity,/"suspension_kind"/);
 assert.match(activity,/Subscription-ka app-ka wuu dhacay/);
 assert.match(activity,/else if \(maintenance \|\| \(minimumVersion > installedVersion\)\)/);
 assert.match(activity,/listOf\("name", "logo_url", "primary_color", "accent_color", "support_phone", "status"/);
});

test('native order history syncs server history and category images refresh on catalog revisions', () => {
 const orders=read('tenant-android/app/src/main/java/com/iftin/tenant/CustomerOrders.kt').toString();
 const storefront=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 assert.match(orders,/fetchCustomerOrderHistory\(context, tenant, sender\)/);
 assert.match(orders,/rpc\/get_customer_order_history/);
 assert.match(orders,/distinctBy \{ it\.optString\("id"\) \}/);
 assert.match(storefront,/imageRevision = catalogRevision/);
 assert.match(storefront,/networkAvailable = online,/);
});


test('offline checkout honors tenant live payment settings instead of stale APK defaults', () => {
 const activity=read('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt').toString();
 const storefront=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 assert.match(activity,/if \(!saved\.optBoolean\("paymentProvidersLive", false\)\) saved\.put\("paymentProviders", JSONArray\(\)\)/);
 assert.match(activity,/updated\.put\("paymentProvidersLive", true\)/);
 assert.match(storefront,/remember\(catalog\) \{ catalog\.optJSONArray\("paymentProviders"\)\.rows\(\) \}\.firstOrNull/);
 assert.match(storefront,/!it\.optBoolean\("is_waafipay"\)/);
 assert.match(storefront,/method == null -> tr\("Habka lacag-bixinta ee lambarka kaydsan lama helin/);
});


test('receiver must match the selected network in online and offline native checkout', () => {
 const storefront=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 assert.match(storefront,/val enforceReceiverRoutes = !isAdsl/);
 assert.match(storefront,/receiver\.take\(2\) !in allowedReceiverPrefixes/);
 assert.match(storefront,/receiver\.length == 9 && !wrongNetwork && allowedReceiverPrefixes\.isNotEmpty\(\)/);
 assert.match(storefront,/Shirkaddan hadda receiver uma furna/);
 assert.match(storefront,/Fadlan geli lambar ku bilaabma/);
});


test('rewards and ecommerce are dynamic server-controlled native add-ons', () => {
 const activity=read('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt').toString();
 const storefront=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 assert.match(activity,/rpcText\(apiSettings, tenant, "rewards_is_enabled", JSONObject\(\)\)\.trim\(\) == "true"/);
 assert.match(activity,/updated\.put\("rewardsEnabled", false\)/);
 assert.match(activity,/rpcText\(apiSettings, tenant, "shop_is_enabled", JSONObject\(\)\)\.trim\(\) == "true"/);
 assert.match(activity,/updated\.put\("shopEnabled", false\)/);
 assert.match(storefront,/catalog\.optBoolean\("rewardsEnabled", ?false\)/);
 assert.match(storefront,/catalog\.optBoolean\("shopEnabled",false\)/);
 assert.match(storefront,/"rewards" -> \{ RewardsScreen\(/);
 assert.match(storefront,/"shop" -> \{ ShopScreen\(/);
});


test('retired discovery cannot reappear in web, native or offline storefronts', () => {
 const projected = projectNativePackage({ selling_price:0.17, ussd_code:'*212*123#' });
 assert.equal(projected.selling_price,0.17);
 assert.equal(projected.ussd_code,undefined);
 assert.equal(projected.is_discovery_root,undefined);
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const main=read('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt').toString();
 const bootstrap=read('scripts/generate-tenant-offline-bootstrap.mjs').toString();
 const web=read('src/components/pages/DataPackages.tsx').toString();
 const delivery=read('android-app/app/src/main/kotlin/com/iftin/resellers/service/UssdDialerService.kt').toString();
 assert.ok(src.includes('category in activeCategories'));
 assert.ok(src.includes('pack.optBoolean("is_discovery_root") || price == null || price.signum() <= 0'));
 assert.ok(!main.includes('get_discovery_root_ids'));
 assert.ok(!bootstrap.includes('get_discovery_root_ids'));
 assert.ok(!web.includes('MaamuusFlow'));
 assert.ok(!web.includes('UssdDiscoveryDialog'));
 assert.ok(!delivery.includes('ensureDiscoveryPollingLoop'));
 assert.ok(!delivery.includes('put("table", "ussd_package_discoveries")'));
});


test('reward package badges use live tenant points only while rewards are enabled', () => {
 const activity=read('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt').toString();
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 assert.ok(activity.includes('tenant_reward_packages?select=package_id,points&tenant_id=eq.$tid&points=gt.0'));
 assert.ok(activity.includes('updated.put("rewardPackagePoints", JSONObject())'));
 assert.ok(src.includes('online && catalog.optBoolean("rewardsEnabled", false)'));
 assert.ok(src.includes('rewardPoints = rewardPoints(pack)'));
});

test('tenant primary colors and two-column offers are shared across markets',()=>{
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 assert.ok(src.includes('val grid = showPackages && purchase == null && tab == 0'));
 assert.ok(src.includes('packages.chunked(2)'));
 assert.ok(src.includes('val primary = themeColor(tenant.optString("primary_color")'));
 assert.ok(src.includes('TenantOffer(pack, brand, providerName'));
 assert.ok(src.includes('pack.opt("hide_cost_price") == false -> pack.optDouble("cost_price")'));
 assert.doesNotMatch(src,/kaafiye-market|0 Mins|0 SMS|whiteBar/);
});

test('custom package footer text survives snapshot projection and clearing',()=>{
 const row=projectNativePackage({card_left:'Hadal',card_right:'Habeen'});
 assert.equal(row.card_left,'Hadal'); assert.equal(row.card_right,'Habeen');
 assert.equal(projectNativePackage({}).card_left,null);
});

test('classic design is explicit, tenant-scoped and modern by default', async () => {
 const { CLASSIC_STOREFRONT_FLAG, projectNativeDesignFlags } = await import('../tenant-android/native-design-flags.mjs');
 assert.equal(projectNativeDesignFlags([])[CLASSIC_STOREFRONT_FLAG], false);
 assert.equal(projectNativeDesignFlags(undefined)[CLASSIC_STOREFRONT_FLAG], false);
 assert.equal(projectNativeDesignFlags([{feature_key:CLASSIC_STOREFRONT_FLAG,enabled:false}])[CLASSIC_STOREFRONT_FLAG], false);
 assert.equal(projectNativeDesignFlags([{feature_key:'offline_mode',enabled:true}])[CLASSIC_STOREFRONT_FLAG], false);
 assert.equal(projectNativeDesignFlags([{feature_key:CLASSIC_STOREFRONT_FLAG,enabled:'true'}])[CLASSIC_STOREFRONT_FLAG], false);
 assert.equal(projectNativeDesignFlags([{feature_key:CLASSIC_STOREFRONT_FLAG,enabled:true}])[CLASSIC_STOREFRONT_FLAG], true);
 const boot=read('scripts/generate-tenant-offline-bootstrap.mjs').toString();
 const prep=read('tenant-android/prepare-pilot-assets.mjs').toString();
 const activity=read('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt').toString();
 const storefront=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const migration=read('supabase/migrations/20261228191300_classic_native_storefront_design.sql').toString();
 assert.match(boot,/tenant_id=eq\.\$\{encodeURIComponent\(tenantId\)\}&feature_key=eq\.\$\{CLASSIC_STOREFRONT_FLAG\}/);
 assert.match(prep,/snapshot\.nativeFeatures\?\.\[CLASSIC_STOREFRONT_FLAG\] === true/);
 assert.match(activity,/if \(!savedFeatures\.has\(CLASSIC_STOREFRONT_FLAG\)\)/);
 assert.match(activity,/put\(CLASSIC_STOREFRONT_FLAG, false\)/);
 assert.match(storefront,/optBoolean\(CLASSIC_STOREFRONT_FLAG, false\) == true/);
 assert.match(storefront,/if \(classic\) ClassicOffer\(/);
 assert.match(storefront,/else TenantOffer\(pack, brand, providerName/);
 assert.match(migration,/Classic Design — 21 December', false/);
 assert.match(migration,/where slug = 'hurdaaye'/);
 assert.doesNotMatch(storefront,/slug.*hurdaaye/);
 // Both layouts still select through the same safe, current checkout.
 assert.match(storefront,/ClassicOffer\([^\n]+\{ choosePackage\(pack\) \}/);
 assert.match(storefront,/PurchasePreview\(catalog, purchase,[^\n]+classic = classic/);
});

test('classic has no voice and system bars follow the tenant color', () => {
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const activity=read('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt').toString();
 const header=src.slice(src.indexOf('private fun ClassicHeader'),src.indexOf('private fun ClassicNavigation'));
 assert.doesNotMatch(header,/VolumeUp|VolumeOff|onVoiceToggle/);
 assert.match(src,/if \(classic \|\| featureScreen != null\) \{ NativeVoicePrompts\.stop/);
 assert.match(src,/AppUiRoot\(systemBarColor = classicBar\)/);
 assert.match(activity,/if \(classicBars\) barColor/);
 assert.match(activity,/window.statusBarColor = systemBarColor.toArgb\(\)/);
 assert.match(activity,/window.navigationBarColor = systemBarColor.toArgb\(\)/);
 assert.match(activity,/background\(if \(classicBars\) barColor else P.header\)/);
});

test('native images are decoded asynchronously with bounded caches and limited prefetch',()=>{
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const image=src.slice(src.indexOf('internal fun StorefrontImage('),src.indexOf('private fun bannerSourceKey'));
 assert.match(image,/LaunchedEffect\(cacheKey, networkAvailable\)/);
 assert.ok(image.indexOf('withContext(Dispatchers.IO)') < image.indexOf('decodeAsset('));
 assert.match(src,/pinnedStorefrontImages = object : LruCache/);
 assert.match(src,/strippedLogoCache = object : LruCache/);
 assert.match(src,/providerId == null\) emptyList\(\) else allCategories.filter/);
 assert.match(src,/\.take\(12\)/);
 const prep=read('tenant-android/prepare-pilot-assets.mjs').toString();
 const opt=read('tenant-android/optimize-native-assets.mjs').toString();
 const workflow=read('.github/workflows/build-current-native-tenant-preview.yml').toString();
 assert.match(prep,/optimizeNativeAssets\(output,/);
 assert.match(opt,/reduced.length < bytes.length/);
 assert.match(opt,/banners.has\(relative\) \? 1080 : 512/);
 assert.match(workflow,/:app:assembleRelease/);
 assert.match(workflow,/app-release.apk/);
});

test('approved Classic popular shortcut resolves stable IDs and opens category, not checkout', () => {
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const shortcut=src.slice(src.indexOf('fun openClassicPopular('),src.indexOf('fun quickPay('));
 assert.match(shortcut,/visiblePackages\(entryProviderId\).firstOrNull/);
 assert.match(shortcut,/purchaseId = null/);
 assert.match(shortcut,/featuredId = packId/);
 assert.match(shortcut,/categoryId = pack.optString\("category_id"\)/);
 assert.match(shortcut,/selectProvider\(entryProviderId\)/);
 assert.doesNotMatch(shortcut,/purchaseId = packId/);
 assert.match(src,/Xirmooyinka ugu caansan/);
 assert.match(src,/openClassicPopular\(entry\)/);
 assert.match(src,/Icon\(Icons.Filled.Check, "Xirmada la doortay"/);
});

test('Classic points badge, marquee titles and fixed payment footer match the approved prototype', () => {
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const offer=src.slice(src.indexOf('private fun ClassicOffer('),src.indexOf('private fun ClassicPopularRow('));
 assert.match(offer,/rewardPoints > 0/);
 assert.match(offer,/Alignment.TopStart/);
 assert.match(offer,/basicMarquee\(\)/);
 assert.doesNotMatch(offer,/% OFF|— Mins|— SMS/);
 assert.match(offer,/classicPackageDetails\(pack.optString\("card_left"\), pack.optString\("card_right"\),\s*pack.optString\("data_amount"\), pack.optString\("connection_type_label"\)\)/);
 const pay=src.slice(src.indexOf('private fun PurchasePreview('),src.indexOf('if (offline && selected == null)',src.indexOf('private fun PurchasePreview(')));
 assert.match(pay,/if \(classic\) Modifier.weight\(1f\).fillMaxWidth\(\).verticalScroll/);
 assert.match(pay,/if \(!classic && selected != null\) Button/);
 assert.match(pay,/enabled = selected != null && !failed/);
 assert.match(pay,/heightIn\(min = 56.dp\)/);
 assert.match(src,/if \(classic && purchase != null\) \{/);
 assert.match(src,/LocalTenantSystemBar provides inheritedBar/);
 for(const label of ['Taageero','Dejinta','Account']) assert.ok(src.includes('ClassicSettingsGroup("'+label+'")'));
});


test('Classic home and categories share the live rotating banner and expanded vertical sizing', () => {
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const branch=src.slice(src.indexOf('} else if (!showPackages) {'),src.indexOf('val labels = if (provider == null)'));
 assert.match(branch,/item \{ Box\(Modifier.padding\(top = if \(classic \|\| provider == null\) 0.dp else 14.dp\)\) \{ StorefrontBanners/);
 assert.doesNotMatch(branch,/if \(!classic \|\| provider == null\) item/);
 assert.match(src,/if \(provider == null\) 99.dp else 114.dp/);
 assert.match(src,/heightIn\(min = 70.dp\)/);
 assert.match(src,/if \(classic\) 80.dp else 0.dp/);
 assert.match(src,/heightIn\(min = 62.dp\)/);
});

test('classic fixes: banner, preload, marquee details/promotion, no Arabic, Somnet voice',()=>{
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const voice=read('tenant-android/app/src/main/java/com/iftin/tenant/NativeVoicePrompts.kt').toString();
 assert.match(src,/height\(if \(classic\) 132\.dp/);
 assert.match(src,/warmStorefrontImages\(context,\s+providers\.map/);
 assert.match(src,/paymentLogoUrl\(it\)/);
 assert.doesNotMatch(src,/placeholderText = if \(provider == null\) label/);
 assert.match(src,/promotion, color = P\.ink[\s\S]{0,300}maxLines = 2, overflow = TextOverflow\.Ellipsis/);
 assert.match(src,/isSms\) 5\.dp/);
 assert.match(src,/العربية/); // Arabic Xirmo only
 assert.ok(voice.indexOf('"somnet" in provider') < voice.indexOf('"5g" in all'));
});

test('classic round2: visible banner shadow, no dark mode, raised Pay Now, logo first paint',()=>{
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 assert.match(src,/\.shadow\(if \(classic\) 20\.dp/);
 assert.match(src,/if \(classic\) \{ dark = false; return \}/);
 assert.doesNotMatch(src,/ClassicProfileOption\("Dark Mode"/);
 assert.match(src,/if \(!classic\) IconButton\(onClick = \{ AppUi\.setDark/);
 assert.match(src,/bottom = 30\.dp/);
 assert.match(src,/Warm-preload key/);
 assert.match(src,/Bundled provider\/payment logo FIRST/);
});

test('classic round3: payment dialog, static promotion, SIM card, no voice, provider colors, amber points',()=>{
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 assert.match(src,/Gali Lambarka aad lacagta ka direyso/);
 assert.match(src,/Gali Lambarka xirmada lagu shubaayo/);
 assert.match(src,/Text\("Cancel"/); assert.match(src,/Text\(if \(busy\) tr\("Sug…"\) else "Pay Now"/);
 assert.match(src,/classicDialog = classic && !review/);
 assert.match(src,/Xirmo voice prompts only; Classic stays silent/);
 assert.match(src,/ClassicSimCard\(providers, primary\)/);
 assert.match(src,/Iibso SIM Card VIP/); assert.match(src,/Dalbo SIM kaaga cusub hadda/);
 assert.match(src,/ClassicOffer\(pack, brand,/);
 assert.match(src,/0xFFF59E0B/);
});

test('classic package v3 + featured admin only max5 no fallback',()=>{
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const admin=read('src/components/admin/simple/ConfigViews.tsx').toString();
 assert.match(src,/fontWeight = FontWeight\.ExtraBold, fontSize = 20\.sp/);
 assert.match(src,/classicMoney\(price, usesShillings\)[\s\S]{0,120}color = Color\.Black/);
 assert.match(src,/Text\(detail\.text, color = P\.muted/);
 assert.match(src,/admin-selected only \(tenant admin, max 5\)/);
 assert.doesNotMatch(src,/classic && featured\.isEmpty\(\)/);
 assert.match(admin,/Maximum 5 featured packages/);
});

test('Xirmo keeps voice, dark mode and Arabic; Classic has none',()=>{
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const activity=read('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt').toString();
 assert.match(src,/fun applyDesign\(context: android\.content\.Context, classicDesign: Boolean\)/);
 assert.match(src,/if \(classicDesign\) \{[\s\S]{0,160}lang = "en"[\s\S]{0,80}dark = false[\s\S]{0,80}NativeVoicePrompts\.stop\(\)/);
 assert.match(src,/"ar" -> if \(AppUi\.classic\) EnStrings/);
 assert.match(src,/LayoutDirection\.Rtl/);
 assert.match(src,/if \(!classic\) IconButton\(onClick = \{ AppUi\.setDark/);
 assert.match(src,/IconButton\(onClick = ::toggleVoice/);
 assert.match(src,/if \(classic\) return@LaunchedEffect \/\/ Classic: no voice/);
 assert.match(activity,/AppUi\.applyDesign\(this@MainActivity, classicBars\)/);
 const classicSettings=src.slice(src.indexOf('if (classic) LazyColumn'),src.indexOf('} else LazyColumn'));
 assert.doesNotMatch(classicSettings,/العربية|Dark Mode|VolumeUp|pref_sound/);
});

test('Xirmo header bold, dark provider logos stripped, sheet raised',()=>{
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 assert.match(src,/fontWeight = FontWeight\.ExtraBold\)\n                \}\n                Spacer\(Modifier\.width\(10\.dp\)\)\n                IconButton\(onClick = ::toggleVoice/);
 assert.match(src,/stripBackground = !classic && provider == null/);
 assert.match(src,/Modifier\.padding\(bottom = 18\.dp\)/);
 assert.match(src,/padding\(bottom = if \(review \|\| classicDialog\) 16\.dp else 34\.dp\)/);
});

test('notification icon is tenant logo mask, never a solid square',()=>{
 const prep=read('tenant-android/prepare-pilot-assets.mjs').toString();
 // Trim transparent canvas padding before sampling the logo background corner.
 assert.match(prep,/tenant-notification-source\.png[\s\S]{0,200}'-trim', '\+repage'/);
 assert.match(prep,/coverage < 0\.025 \|\| coverage > 0\.8/);
 assert.match(prep,/'-alpha', 'copy'/);
 assert.match(prep,/tenant_notification_large\.png/);
 assert.match(prep,/tenant_notification_color/);
 const manifest=read('tenant-android/app/src/main/AndroidManifest.xml').toString();
 assert.match(manifest,/default_notification_icon" android:resource="@drawable\/ic_tenant_notification"/);
 assert.match(manifest,/default_notification_color" android:resource="@color\/tenant_notification_color"/);
 const push=read('tenant-android/app/src/main/java/com/iftin/tenant/TenantPushService.kt').toString();
 assert.match(push,/setSmallIcon\(R\.drawable\.ic_tenant_notification\)/);
 assert.match(push,/setLargeIcon\(BitmapFactory\.decodeResource\(resources, R\.drawable\.tenant_notification_large\)\)/);
 assert.match(push,/setColor\(ContextCompat\.getColor\(this, R\.color\.tenant_notification_color\)\)/);
});
