# Backend review handoff

## Changes included in this package

- Added fail-fast startup validation for the identity-document encryption key.
- Kept identity documents encrypted with AES-256-GCM, added owner-only POSIX permissions where supported, bounded stored-file reads, and cleanup after transaction rollback.
- Added direct tests for identity-document storage and product-image storage.
- Corrected the product-image upload limit to 5 MB and made file creation collision-safe.
- Added database-compatible money precision validation for product prices and payment requests; normalized accepted amounts to two decimal places.
- Hardened order input handling for a null quantity.
- Added row locking when administrators approve or reject identity documents.
- Made the legacy platform-credit ledger read-only. New deposits are handled by currency-specific wallet payment approvals; the old admin credit-adjustment endpoint now returns HTTP 410.
- Updated default seeded website copy to describe multi-currency wallets.
- Added a production profile that validates the schema instead of automatically changing it.
- Restored Maven Wrapper configuration and added setup documentation.

## Verification performed for this package

- All main Java source files compiled successfully with Java 21 against the dependencies packaged in the uploaded build artifact.
- A direct identity-storage smoke test passed: startup key validation, encrypted file round-trip, and tamper rejection.
- The uploaded archive contained existing Surefire reports recording 454 tests with zero failures/errors. Those reports predate the changes in this package.
- A fresh Maven test run could not be performed in this environment because Maven was not installed and the Maven distribution download was unavailable. The updated test suite therefore still needs a fresh run on the development machine.

## Required before production deployment

- Create and review Flyway migrations against a schema snapshot of the actual PostgreSQL database. No live database was accessed or changed for this package.
- Migrate any legacy plaintext identity documents to encrypted storage and verify them before retiring the legacy read path.
- Replace any real secrets that were included in the uploaded archive, and keep the new values outside source control.
- Configure persistent private identity storage, public product-image storage, HTTPS, production CORS origins, and tested database/file backups.
- Activate the `prod` profile only after the production schema has been migrated to match the entities.

## Frontend compatibility note

The legacy credit-history endpoints remain available for reading, but the legacy admin credit-adjustment endpoint is disabled. The frontend's credit screens must be migrated to the multi-currency wallet and payment-request APIs during the frontend integration stage.
