# RootVault

**Archive. Clean. Restore. One tap.**

RootVault is an Android app for Meta Quest that vaults your root files into one AES-256 encrypted `.zip`, deletes the originals, removes root apps, disables root, and reboots. A second tap restores everything.

Made by **bonklabs** (with AI assistance).

- Discord: **@bonklabs**
- GitHub: https://github.com/Nebula-6/RootVault

---

## Features

- Auto-detects root apps (Tiramisu, SukiSU Nova, Singularity, Root Beer) and shows a **ROOTED via [App]** or **CLEAN** banner.
- Tracks root app data, modules, Frida files, Termux, and custom paths.
- **Manage** screen: add or remove tracked paths, browse the device with root, add custom root apps.
- **Vault & Clean**: protects the vault with a PIN (4 to 8 digits) or a password, saves it to a location you pick, removes originals, removes root apps, disables root, and reboots.
- **Restore & Reboot**: restores files with correct permissions, reinstalls saved root apps, deletes the old vault file, and reboots.
- Saves copies of your root app installers inside the vault, so Restore can bring them back.
- Welcome tour on first launch, with links to the creator and this repository.
- No internet permission. No background services.

## Security

- Encryption: AES-256-GCM, chunked (1 MB chunks) so large vaults do not run out of memory.
- Key derivation: PBKDF2-HMAC-SHA256 with 100,000 iterations.
- Your PIN or password is remembered on the device so Restore can use it again. It cannot be recovered if you uninstall RootVault.

## Compatibility

- Android 12 and newer (min SDK 29, target SDK 35). Tested on Meta Quest 3.
- Compatible with Tiramisu, Singularity, and Root Beer (Lantern).
- Root access is required to vault and to restore.

## How to use

1. Open your root app and grant RootVault superuser access.
2. On first launch, finish the welcome tour and choose what to track.
3. Tap **Vault & Clean**.
4. Choose a PIN or password, then choose where to save the vault `.zip` (for example, Download).
5. Confirm. RootVault archives, encrypts, removes the originals, removes root apps, disables root, and reboots.
6. To bring everything back, open RootVault and tap **Restore & Reboot**.
7. Pick your vault `.zip`, enter your PIN or password, and confirm.
8. After the restore reboot, run your root app again to get root back.

## Important notes

- RootVault does **not** re-root your device. After restoring, run your root app (Tiramisu, Singularity, or Root Beer) to get root again.
- Restore needs root. If root is gone, RootVault offers to install the saved root apps first. Get root, grant RootVault access, then tap Restore again with the same vault file.
- Keep your vault file and your PIN or password safe. The vault file is deleted after a completed restore.
- Use at your own risk.

## Build

```bash
cd RootVault
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`.

## Credits

Made by **bonklabs** — Discord: @bonklabs

Built with AI assistance.
