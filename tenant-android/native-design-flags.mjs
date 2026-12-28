// Public, tenant-scoped presentation preference. Missing or malformed
// selections always fall back to the current (Xirmo) template.
export const CLASSIC_STOREFRONT_FLAG = 'classic_storefront_20261221';

export function projectNativeDesignFlags(rows) {
  const classic = Array.isArray(rows) && rows.some(
    row => row?.feature_key === CLASSIC_STOREFRONT_FLAG && row.enabled === true,
  );
  return { [CLASSIC_STOREFRONT_FLAG]: classic };
}
