# To Do Home Screen

An offline Android checklist. Tap the empty screen to start typing, then press Enter or Next on the keyboard to create an unchecked row below the current item. Tap below the list to add another task, or tap a task to edit it. Check an item to cross it out. Press Backspace on an empty row to remove its checkbox. Tasks and completion states are saved on the device. Rows shrink to fit on one screen as the list grows.

Tap the **To-do** title to cycle through left, center, and right alignment. Tap **APPLY**, then choose **Lock**, **Home**, or **Both** to set a snapshot of the current checklist as wallpaper. For **Lock** or **Both**, use the preview slider to adjust the vertical position before applying. The app remembers your position. Tap **APPLY** again after editing the list to refresh the wallpaper.

## Build and install

Use JDK 17, Android SDK Platform 35, Build Tools 35.0.0, and Platform Tools. Set `JAVA_HOME` and `ANDROID_HOME` to your installations. Enable USB debugging on your Pixel and approve its prompt when connected.

```sh
./gradlew assembleDebug
"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk
```
