# Release CheckIn v1.2.1, then finish the open pull requests

Steps for a Claude Code session on the owner's Windows PC, which has the signing key.
Work through them in order. If a check fails, stop and tell the owner.

## Rules

- **Release this exact commit:** `b5df8e6ccbad27f4fd7f45cf870ea9e301f761a8`. Later commits on
  the branch only change this file.
- **Use the same signing key as v1.2. Never create a new one.** Android won't install an update
  signed with a different key over the app on the phone.
- **Never uninstall CheckIn from the phone.** That deletes the check-in history.
- The owner types passwords. Never ask for them in chat, print them, save them or commit them.
  The same goes for the key file and its location.
- Don't push to `main`. Merge a pull request only after the owner approves that merge.

## 1. Check the starting point

```powershell
git status
git fetch origin --tags
gh release list --repo puffer94/CheckIn
```

- Leave uncommitted work alone. The build below uses its own folder.
- If v1.2.1 is already released, don't publish it again. Do the checks in step 4 on its APK,
  then go to step 6.

## 2. Build

```powershell
git worktree add ..\CheckIn-v1.2.1 b5df8e6ccbad27f4fd7f45cf870ea9e301f761a8
cd ..\CheckIn-v1.2.1
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat testDebugUnitTest assembleRelease
```

All 26 unit tests should pass. The result is
`app\build\outputs\apk\release\app-release-unsigned.apk`.

## 3. Sign

Ask the owner to run this in their own PowerShell window, in the `CheckIn-v1.2.1` folder, with
the path of their existing key file. It asks for the password there.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$tools = (Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\build-tools" | Sort-Object { [version]($_.Name -replace '-.*') } | Select-Object -Last 1).FullName
& "$tools\apksigner.bat" sign --ks "PATH-TO-YOUR-KEY-FILE" --out CheckIn-v1.2.1.apk app\build\outputs\apk\release\app-release-unsigned.apk
```

## 4. Check the signed APK

```powershell
$tools = (Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\build-tools" | Sort-Object { [version]($_.Name -replace '-.*') } | Select-Object -Last 1).FullName
& "$tools\apksigner.bat" verify --print-certs CheckIn-v1.2.1.apk
& "$tools\aapt2.exe" dump badging CheckIn-v1.2.1.apk | Select-String "^package"
```

**Stop and don't publish unless all of these match:**

| Check | Expected |
|---|---|
| Certificate SHA-256 | `9f39ab92baeb82b25b6485fa9fd48040d6c53a3893e6a6fb17c5d0e63bcec49d` |
| Package | `com.example.check_in` |
| Version code | `4` |
| Version name | `1.2.1` |

## 5. Publish

The owner has already asked for this release. Save these notes as `notes.md`:

```markdown
A simpler screen while you're on shift.

- **One checkout button:** during your shift you only see **Check out early**. **Checked out at another time** still appears from about 30 minutes before your checkout time, in case you forget to tap.
- The clock now asks "When did you check out?" or "When did you check in?".
- **Fix:** picking a time before your check-in now says "Checkout must be after your check-in".

Download CheckIn-v1.2.1.apk below to install or update CheckIn on Android 8.0 or newer. Choose **Update** to keep your history.
```

```powershell
gh release create v1.2.1 CheckIn-v1.2.1.apk --repo puffer94/CheckIn --target b5df8e6ccbad27f4fd7f45cf870ea9e301f761a8 --title "CheckIn v1.2.1" --notes-file notes.md
```

Open the release page and check that the APK is attached. The owner then downloads it on the
phone and chooses **Update**.

## 6. Pull requests, in this order

Ask the owner before each merge.

1. **[PR 3](https://github.com/puffer94/CheckIn/pull/3), the v1.2.1 changes.** Merge it only after
   the release is published, because its README links to the new APK. Use **Create a merge
   commit**, so that the released commit is part of `main`.
2. **[PR 4](https://github.com/puffer94/CheckIn/pull/4), the battery and data page.** Documentation
   only. It merged cleanly with PR 3 when checked on 29 December 2026.
3. **[PR 1](https://github.com/puffer94/CheckIn/pull/1), the iPhone version.** On hold. Leave it open.

## 7. Clean up

From the original CheckIn folder, once the release is published. Keep a copy of the signed APK
first if you want one. If Git refuses, list what is in the folder and ask the owner before forcing.

```powershell
git worktree remove ..\CheckIn-v1.2.1
```
