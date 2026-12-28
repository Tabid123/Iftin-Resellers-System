import assert from 'node:assert'
import { readFileSync } from 'node:fs'
const storefront = readFileSync('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt', 'utf8')
const main = readFileSync('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt', 'utf8')
const migration = readFileSync('supabase/migrations/20261228170000_native_design_template.sql', 'utf8')
// Default is Xirmo: only exact 'kaafiye' switches design.
assert.ok(storefront.includes('nativeConfig.optString("design_template") == "kaafiye"'))
assert.ok(main.includes('design_template&tenant_id'))
assert.ok(migration.includes("default 'xirmo'"))
assert.ok(migration.includes("check (design_template in ('xirmo', 'kaafiye'))"))
console.log('designTemplate: pass')
