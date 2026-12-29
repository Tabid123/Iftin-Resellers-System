import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

const settings = readFileSync(new URL('../src/components/platform/ClassicDesignSettings.tsx', import.meta.url), 'utf8')
const detail = readFileSync(new URL('../src/components/pages/platform/ResellerDetailPage.tsx', import.meta.url), 'utf8')

assert.match(settings, /Design-ka App-ka/)
assert.match(settings, /classic_storefront_20261221/)
assert.match(settings, /tenant_native_app_features/)
assert.match(settings, /ON = Classic, OFF = Xirmo/)
assert.match(detail, /ClassicDesignSettings/)
console.log('classicDesignToggle: pass')
