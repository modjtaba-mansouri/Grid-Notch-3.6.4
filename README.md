# Grid Notch 3.6.1

Developed by Modjtaba M. Mansouri, December 2026. Built from the Easy Notch source by danny19862025
(https://github.com/danny19862025/easy-notch). That repository has no licence file,
so keep this one private unless the author gives permission.

## Get the .exe with GitHub (no tools needed on your PC)

1. On github.com create a new **private** repository.
2. "Add file" > "Upload files": drag in everything from this folder.
3. Drag-and-drop can skip the `.github` folder. If it is missing, use "Add file" >
   "Create new file", type `.github/workflows/build.yml` as the name, paste the
   contents of that file, and commit.
4. Open the **Actions** tab, open the latest "Build Grid Notch" run and download
   **GridNotch-3.6.1** from Artifacts. Unzip it and run `GridNotch.exe`.

A private repository uses your account's free Actions minutes.

To build on a PC with the .NET 10 SDK: `dotnet publish EasyNotch.csproj -c Release -o out`

## Using the new features

- **Hover area:** Settings > "Hidden notch: hover area". The area flashes red as you resize it.
- **Reminders:** the flag page. The editor opens inside the notch, with 16 built-in sounds. Reminders only ring while Grid Notch is running
  (leave "Start with Windows" on). One missed while the PC was off rings at the next start.
- **Calendar:** weeks start on Saturday; the small number is the Shamsi day.
- **Notes:** open a note to set its colour and group. Filter with the "All notes" button.
- **Video:** open Now Playing and click "Video". Paste a link, or click a window in the list.
  pick just the picture (click two corners), and drag it to move it. A mirrored browser
  video must stay the active tab, in a window that isn't minimized.

## Holidays

Iranian and international days are built in, from github.com/persian-calendar/events (CC0),
which follows the official 1405 calendar. Religious (lunar) dates cover mid-2024 to about
mid-2028; dates after Esfand 1405 are forecasts and can move by a day.
Add your own in `%LOCALAPPDATA%\GridNotch\holidays.json`:

    [ { "calendar": "shamsi", "month": 7, "day": 10, "title": "Family day", "dayOff": false } ]

## First-run checklist

- [ ] Hover area: browser tabs can be clicked with a maximized window
- [ ] Reminder in 2 minutes: sound, blinking, snooze, snooze again, done
- [ ] Note colour and group survive a restart
- [ ] Mirror a playing video, pick the area, try it behind another window
- [ ] Play a YouTube link

## Next phase

Android app, sync between devices with Google sign-in, Google Calendar, Gmail
notifications, emailed reminders, "continue playing on this device".

## Sync between PC, laptop and phone

Sync uses your own free Firebase project. Set it up once:

1. Open https://console.firebase.google.com and create a project (Analytics isn't needed).
2. Build > Authentication > Get started > Sign-in method: enable **Email/Password**.
3. Build > Firestore Database > Create database (production mode).
4. In Firestore > Rules, paste this and press **Publish**:

```
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /users/{uid}/{document=**} {
      allow read, write: if request.auth != null && request.auth.uid == uid;
    }
  }
}
```

5. Project settings (gear) > General: copy the **Project ID** and **Web API Key**.
6. In Grid Notch on each device, open Settings, enter both, your email and a password.
   Press **Create account** on the first device and **Sign in** on the others.

Synced: reminders (with snooze and done), notes, and text you send. Data is stored in your
Firebase project over HTTPS; it is not end-to-end encrypted, so don't send passwords.

## Android app

The source is in `android/` (plain Java, no libraries). `sh android/build.sh` builds the APK on
Ubuntu with the packages listed in that script. Keep `android/gridnotch.keystore`: updates must
be signed with the same key.

Not in the Android app yet: calendar page with holidays, weather, media, focus, custom alarm
sound files.

### Notch around the camera (Android)

1. Install the APK over the old one.
2. Grid Notch > Settings > "Open Accessibility settings" > Downloaded apps > Grid Notch > On.
   If Android says it is restricted: App info > three dots > "Allow restricted settings".
3. Allow notification access for song titles, cover art, notifications and messages.

Width, camera gap, height and position are under Settings > Notch around the camera.
