# PulDaftar 2.0 — Test Report

## Executed Automated Tests
Command: `./gradlew :app:testDebugUnitTest`
Result: **BUILD SUCCESSFUL** (exit code `0`)

### Suites Executed
1. `PulDaftarFinancialRulesTest` (JVM unit tests)
   - `walletBalance_handlesOpeningIncomingOutgoingAndTransfers` — PASS
   - `budgetProgress_detectsWithinAndExceeded` — PASS
   - `savingsBalance_neverNegative` — PASS
   - `recurringIdempotencyKey_isDeterministicPerPeriod` — PASS
   - `fefoDeduction_allocatesInOrderAndRejectsInsufficientStock` — PASS
   - `debtRemaining_clampsOverpaymentAtZero` — PASS
   - `roles_customRoleDefaultsToLeastPrivilegeEmptySet` — PASS
   - `periodBounds_coverExpectedRanges` — PASS
   - `dataIsolation_separatesPersonalByUserAndBusinessById` — PASS
2. `PulDaftarDatabaseTest` (Robolectric SDK 36 in-memory Room v2)
   - `v2Tables_persistBudgetsSavingsAndServices` — PASS
3. Existing template tests (`ExampleUnitTest`, `ExampleRobolectricTest`) — PASS

## External Verification Still Required
- Live Go backend `go test ./...` with attached PostgreSQL instance (not provisioned inside Android build container).
- Real SMS/OTP provider delivery verification.
- Manual end-to-end streaming emulator UI walkthrough.
