# Recovery guide

| Situation | What to do | What you need |
|---|---|---|
| Forgot PIN or passphrase | On the lock screen tap **Forgot PIN?**, type the recovery key, set a new PIN | Recovery key |
| Fingerprints or face changed in Android settings | Niva turns fingerprint unlock off automatically. Unlock with your PIN, then switch it on again in Privacy | PIN |
| App updated | Nothing. Data and keys survive updates signed with the same key | — |
| Phone restarted | Nothing. Unlock with PIN | PIN |
| Android Keystore reset (rare) | Niva shows "secure key storage was reset" and asks for the recovery key, then a new PIN | Recovery key |
| Reinstalled Niva, or new phone | Install Niva, create a new vault, then Privacy › Encrypted backup › Restore and enter the **old** vault's recovery key | Backup file + recovery key |
| Lost the phone | Same as new phone | Backup file + recovery key |
| Lost recovery key but still know the PIN | Unlock, then Privacy › Recovery key › Create a new one. Make a fresh backup | PIN |
| Lost both PIN and recovery key | The vault cannot be opened. There is no back door | — |

## Why uninstalling destroys the vault
Android deletes an app's private storage and its Keystore keys when the app is uninstalled. The encrypted files and the
hardware key that binds your PIN disappear together. Only an encrypted backup plus its recovery key brings the content
back. Make a backup regularly and keep the recovery key on paper, away from the phone.

## Tested recovery paths
Covered by automated tests (see TESTING.md): PIN unlock, wrong PIN, passphrase, recovery key unlock and PIN reset,
Keystore key loss → recovery → re-binding, recovery key regeneration, biometric enrol/disable, backup → restore into a
different vault with the recovery key, re-restore idempotency, wrong recovery key rejection, tampered backup rejection.
