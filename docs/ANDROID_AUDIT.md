# PulDaftar 2.0 — Android Audit

- **Stack**: Kotlin, Jetpack Compose, Material 3, Room v4 (migrations 1→2→3→4), Retrofit/OkHttp, WorkManager, Robolectric 4.16.1
- **Verification**: `./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon` → **BUILD SUCCESSFUL**, **36/36 PASS**, Debug APK `app/build/outputs/apk/debug/app-debug.apk` (**26.46 MB**)

## 1. Confirmed Defects & Fixes

| ID | Severity | File | Issue | Action |
| --- | --- | --- | --- | --- |
| AND-01 | P0 | `SecurityUtils.kt` | `PBKDF2WithHmacSHA256` throws `NoSuchAlgorithmException` on Android 7 (API 24/25) despite `minSdk = 24`. | Fixed: uses SHA-256 on API 26+ and SHA-1 (`v1sha1:`, 180k iterations) on API 24–25 while keeping existing SHA-256 hashes valid. |
| AND-02 | P0 | `TokenCrypto.kt` | Encryption failures silently stored plaintext tokens; `decrypt()` accepted unprefixed plaintext strings. | Fixed: fails closed on real Android devices; plaintext test fallback limited strictly to Robolectric with explicit `test-plain:` prefix. |
| AND-03 | P1 | `ReportsSettingsScreens.kt` | PIN/Biometric switches could mislead users into thinking app-lock gating is active. | Fixed: added clear Uzbek status notice under switches that app-lock enforcement is in preparation. |
| AND-04 | P1 | `PulDaftarSecurityTest.kt` | No automated test covered `SecurityUtils` API 24 fallback or `TokenCrypto` fail-closed behavior. | Added 3 Robolectric tests (all passing). |

## 2. Open Follow-Ups (Not Fixed in This Pass)

1. **User-scoped offline sync queue**: `PulDaftarDao.getPendingSyncItems(limit = 100)` does not filter `sync_queue` by `userId`. If User A logs out with unsent records and User B signs in on the same device, User A's queued operations could be pushed with User B's JWT (server rejects unauthorized business IDs, but `PERSONAL` scope could risk attribution error). Add `ownerUserId` column in Room migration 4→5 and filter outbox push strictly by active authenticated `userId`.
2. **Real PIN & Biometric App Lock Gate**: Wire `BiometricPrompt` + PBKDF2-verified PIN lock screen overlay gated on `state.prefs.pinEnabled`/`biometricEnabled`.
3. **Sync Coverage**: Personal budgets, savings goals, recurring transactions, and custom categories are stored in Room but not yet included in `SyncPayloadBuilder`/`SyncPullApplier`.
4. **Google Auth Config**: `app/google-services.json` is absent in the repository; real device Sign-In with Google cannot be verified until configured.
5. **Minor deprecation warnings**: Non-blocking Compose icon deprecation warnings remain in `ReportsSettingsScreens.kt` (`TrendingUp`, `CallReceived`, `CallMade`, `HelpOutline`, `Logout`).
6. **Release signing**: Only debug APK was built; release APK/AAB signing and R8/ProGuard verification remain open.
