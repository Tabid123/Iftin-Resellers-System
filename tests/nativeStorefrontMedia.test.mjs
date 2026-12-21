import {readFileSync} from 'node:fs';
import test from 'node:test';
import assert from 'node:assert/strict';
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
 assert.match(src,/category_image/);assert.match(src,/bundledCategoryPath\(catalog, item\)/);
 assert.match(src,/it\.optString\("native_source_key"\) == key/);
 assert.match(src,/decodeRemoteImage\(context, "https:\/\/iftinagents\.com" \+ it/);
 assert.match(main,/put\("bundledCategories"/);
 assert.match(prep,/public\/storage\/categories/);
 assert.match(boot,/category\.native_source_key/);
});

test('all four native bottom tabs have a clear selected state and semantic selection',()=>{
 const src=read('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt').toString();
 const nav=src.slice(src.indexOf('private data class StorefrontTab'),src.indexOf('private fun OfflinePurchaseDialog'));
 for(const name of ['Home','History','Notifications','Person']){
  assert.ok(nav.includes('Icons.Outlined.'+name+', Icons.Filled.'+name),name);
 }
 assert.match(nav,/selectable\(selected = active, role = Role.Tab/);
 assert.match(nav,/background\(if \(active\) capsule else Color.Transparent/);
 assert.match(nav,/if \(active\) item.selectedIcon else item.icon/);
 assert.match(nav,/fontWeight = if \(active\) FontWeight.Bold else FontWeight.Medium/);
 assert.match(nav,/tenantBarContentColor\(capsule\)/);
});
