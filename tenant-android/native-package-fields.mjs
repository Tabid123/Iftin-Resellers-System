// Preserve only the storefront-visible comparison price, never hidden cost data.
export function projectNativePackage(row) {
  const { id, package_name, data_amount, validity_days, selling_price,
    original_price_sh, category_id, connection_type_label } = row;
  const hide_cost_price = row.hide_cost_price !== false;
  const cost = row.cost_price;
  const cost_price = !hide_cost_price && cost !== null && cost !== undefined &&
    (typeof cost === 'number' || (typeof cost === 'string' && cost.trim() !== '')) &&
    Number.isFinite(Number(cost)) && Number(cost) >= 0 ? Number(cost) : null;
  return { id, package_name, data_amount, validity_days, selling_price, original_price_sh,
    category_id, connection_type_label, hide_cost_price, cost_price,
    is_discovery_root: row.is_discovery_root === true || String(row.ussd_code ?? row.package_code ?? "").startsWith("*212") };
}
