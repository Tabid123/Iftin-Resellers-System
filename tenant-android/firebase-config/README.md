# Firebase Android configuration

Place the Firebase Android client configuration in app/google-services.json for a specific application ID during CI preparation. This file is client configuration, not a service-account key. Verify the Firebase project and package ID using scripts/validate-firebase-android-config.mjs before building. Never put a service account credential in Android assets, resources, the repository, or build artifacts.

The feature branch stages the FCM Android receiver and permission handling. Production workflow integration, secure device registration, delivery-event outbox, admin dispatch, and end-to-end tests remain separate gates. No production deploy from this branch until verified.
