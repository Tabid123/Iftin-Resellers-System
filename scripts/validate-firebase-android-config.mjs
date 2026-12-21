// Validate Firebase Android configuration before a production build.
import { readFileSync } from 'node:fs';

export function validateFirebaseConfig(config, packageId, expectedProjectId) {
  if (!/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$/.test(packageId || '')) {
    throw new Error('Invalid Android package ID');
  }
  if (!expectedProjectId || config?.project_info?.project_id !== expectedProjectId) {
    throw new Error('Firebase project ID mismatch');
  }
  const senderId = config.project_info.project_number;
  if (!/^\d+$/.test(String(senderId || ''))) throw new Error('Missing Firebase project number');
  const clients = (Array.isArray(config.client) ? config.client : []).filter(
    c => c?.client_info?.android_client_info?.package_name === packageId
  );
  if (clients.length !== 1) throw new Error('Expected exactly one Firebase client for this Android package');
  const client = clients[0];
  if (!String(client.client_info.mobilesdk_app_id || '').startsWith('1:' + senderId + ':android:')) {
    throw new Error('Firebase Android app ID does not match the project number');
  }
  if (!client.api_key?.some(k => typeof k.current_key === 'string' && k.current_key.trim())) {
    throw new Error('Missing Firebase client API key');
  }
  return { projectId: expectedProjectId, packageId, senderId: String(senderId) };
}

if (process.argv[1]?.endsWith('validate-firebase-android-config.mjs')) {
  try {
    const [file, packageId, projectId] = process.argv.slice(2);
    if (!file || !packageId || !projectId) throw new Error('Usage: node scripts/validate-firebase-android-config.mjs google-services.json PACKAGE_ID PROJECT_ID');
    const result = validateFirebaseConfig(JSON.parse(readFileSync(file, 'utf8')), packageId, projectId);
    console.log('Firebase Android config verified:', result.packageId, result.projectId);
  } catch (error) {
    console.error('Firebase configuration rejected:', error instanceof Error ? error.message : 'Invalid config');
    process.exitCode = 1;
  }
}
