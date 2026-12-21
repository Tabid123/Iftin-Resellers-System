// Only the public Android configuration of our existing Firebase project is accepted.
export const PROJECT_ID = 'iftin-resellers-system';
export const PROJECT_NUMBER = '1016394540857';
const PACKAGE = /^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/;
const KNOWN_PACKAGES = {
  'kaafiye-market': 'com.iftin.kaafiyemarket',
  ayaan: 'com.iftin.ayaan',
  faanoole: 'com.faanoole.app',
  sharfaan: 'com.sharfandata.app',
};

export function checkPackage(packageId, slug) {
  if (typeof packageId !== 'string' || packageId.length > 200 || !PACKAGE.test(packageId) || packageId.endsWith('.pilot')) {
    throw new Error('invalid_package_id');
  }
  const reserved = Object.entries(KNOWN_PACKAGES).find(([, id]) => id === packageId);
  if ((Object.hasOwn(KNOWN_PACKAGES, slug) && KNOWN_PACKAGES[slug] !== packageId) || (reserved && reserved[0] !== slug)) {
    throw new Error('package_tenant_mismatch');
  }
}

export function normalizeConfig(config, packageId, slug) {
  checkPackage(packageId, slug);
  if (!config || typeof config !== 'object' || Array.isArray(config) || config.type === 'service_account' || 'private_key' in config) {
    throw new Error('only_google_services_json');
  }
  if (config.project_info?.project_id !== PROJECT_ID || String(config.project_info?.project_number) !== PROJECT_NUMBER) {
    throw new Error('firebase_project_mismatch');
  }
  const clients = (Array.isArray(config.client) ? config.client : []).filter(
    client => client?.client_info?.android_client_info?.package_name === packageId,
  );
  if (clients.length !== 1) throw new Error('firebase_package_mismatch');
  const client = clients[0];
  const appId = client.client_info.mobilesdk_app_id;
  if (typeof appId !== 'string' || !new RegExp('^1:' + PROJECT_NUMBER + ':android:[a-fA-F0-9]+$').test(appId)) {
    throw new Error('invalid_firebase_app_id');
  }
  const key = Array.isArray(client.api_key) && client.api_key.find(k => typeof k?.current_key === 'string' && /^AIza[A-Za-z0-9_-]{35}$/.test(k.current_key));
  if (!key) throw new Error('missing_firebase_api_key');
  // Whitelist the Android FCM build inputs. Never persist other apps or credentials.
  return {
    project_info: { project_number: PROJECT_NUMBER, project_id: PROJECT_ID },
    client: [{
      client_info: { mobilesdk_app_id: appId, android_client_info: { package_name: packageId } },
      api_key: [{ current_key: key.current_key }],
    }],
    configuration_version: '1',
  };
}
