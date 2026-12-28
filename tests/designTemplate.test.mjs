import assert from 'node:assert'
import { readFileSync } from 'node:fs'
const storefront = readFileSync('tenant-android/app/src/main/java/com/iftin/tenant/Storefront.kt', 'utf8')
const main = readFileSync('tenant-android/app/src/main/java/com/iftin/tenant/MainActivity.kt', 'utf8')
const migration = readFileSync('supabase/migrations/20261228170000_native_design_template.sql', 'utf8')
// Default is Xirmo for every tenant except Hurdaaye, which requested the
// Kaafiye design and defaults to it while design_template is missing/blank
// (pre-migration). An explicit 'xirmo' always wins.
assert.ok(storefront.includes('designTemplate == "kaafiye"'))
assert.ok(storefront.includes('designTemplate.isBlank() && tenant.optString("slug") == "hurdaaye"'))
assert.ok(main.includes('design_template&tenant_id'))
assert.ok(migration.includes("default 'xirmo'"))
assert.ok(migration.includes("check (design_template in ('xirmo', 'kaafiye'))"))
console.log('designTemplate: pass')
