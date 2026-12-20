# Sleep2

A private, on-device Android sleep tracker inspired by the original SleepBot.
Sleep2 is an independent project and is not affiliated with SleepBot.
It records five-second accelerometer movement samples during a foreground sleep
session, graphs movement and optional sound levels, stores sleep duration
history, and saves a dated dream journal alongside that night's graphs. History
includes a calendar and day-by-day navigation; sessions are filed by start date.

## Open and run

Open this folder in Android Studio, let Gradle sync, then run the `app` target on
an Android device. The device needs an accelerometer. Allow notifications when
prompted so the ongoing tracking notification stays visible. Sound recording is
off by default; enable it before starting a session to grant microphone access,
record locally, inspect its level graph, and play it back. Start tracking before
bed and stop it in the morning.

Session data, dream entries, sound graphs, and audio files are stored locally;
the app does not enable Android backup. Audio recording uses extra battery and
storage.

Movement levels are relative sensor measurements, not validated sleep stages or
medical measurements. Overnight reliability depends on the device and Android
battery management and still needs real-device testing.

The app declares Android's `specialUse` foreground service for extended,
user-initiated overnight tracking. Distribution through Google Play requires
review and disclosure of this foreground-service use.
