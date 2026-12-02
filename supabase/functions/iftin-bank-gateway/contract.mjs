// Pure contract helpers; shared by the gateway and contract tests.
export function normalizeTransaction(input) {
  if (!input || typeof input !== 'object' || Array.isArray(input)) throw new Error('Invalid JSON');
  const required = (value, name) => {
    if (typeof value !== 'string' || !value.trim() || value.length > 120) throw new Error(name + ' required');
    return value.trim();
  };
  const AccNo = required(input.AccNo,'AccNo');
  if (!/^[0-9A-Za-z-]{1,80}$/.test(AccNo)) throw new Error('Invalid AccNo');
  const TranNo = required(input.TranNo,'TranNo');
  const amount = input.TranAmt;
  if ((typeof amount !== 'string' && typeof amount !== 'number') ||
      !/^[0-9]+(?:\.[0-9]{1,2})?$/.test(String(amount)) ||
      !Number.isSafeInteger(Math.round(Number(amount)*100)) || Number(amount) <= 0) throw new Error('Invalid TranAmt');
  const CurrencyCode = required(input.CurrencyCode,'CurrencyCode').toUpperCase();
  if (CurrencyCode !== 'USD') throw new Error('Unsupported currency');
  const DrCr = required(input.DrCr,'DrCr').toUpperCase();
  if (DrCr !== 'CR' && DrCr !== 'DR') throw new Error('Invalid DrCr');
  return {...input,AccNo,TranNo,TranAmt:Number(amount).toFixed(2),CurrencyCode,DrCr};
}
export function destinationFor(routes, bank, account) {
  return routes.find(r => r.bank_code===bank && r.account_no===account && r.enabled===true) || null;
}
