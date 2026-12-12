# To Do Home Screen

An offline Android checklist. Tap the empty screen to start typing, then press Enter or Next on the keyboard to create an unchecked row below the current item. Tap below the list to add another task, or tap a task to edit it. Check an item to cross it out. Touch and hold a checkbox, then drag its row up or down to change the order. Press Backspace on an empty row to remove its checkbox. Tasks and completion states are saved on the device. Rows shrink to fit on one screen as the list grows.

Tap the **To-do** title to cycle through left, center, and right alignment. Touch and hold the title for three seconds to clear completed tasks. Tap **APPLY** to preview the current checklist as your lock-screen wallpaper. Use the slider to adjust the vertical position, then tap **APPLY** to confirm. The app remembers your position. Tap **APPLY** again after editing the list to refresh the wallpaper.

## Build and install

Use JDK 17, Android SDK Platform 35, Build Tools 35.0.0, and Platform Tools. Set `JAVA_HOME` and `ANDROID_HOME` to your installations. Enable USB debugging on your Pixel and approve its prompt when connected.

```sh
./gradlew assembleDebug
"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk
```
