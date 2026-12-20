# AirScanner

**Follow a Bluetooth Low Energy signal with Android and an external antenna.**

Scan your car, room, or workspace with a Seeed Studio XIAO ESP32-C3. Move the USB-connected antenna where you need it and follow live signal strength on your phone.

![AirScanner concept illustration. A person holds a phone and a cable-connected XIAO antenna near a parked vehicle.](docs/images/airscanner-hero.jpg)

[Quick start](#quick-start) · [Screenshots](#screenshots) · [Build the probe](#build-the-handheld-probe) · [Flash the XIAO](#flash-the-xiao) · [Supported boards](#board-compatibility) · [ADB](#android-debug-bridge)

## Screenshots

**Scanner and live tracking** · Pick an advertising device in the scanner, then follow its signal on the meter and eight-second trace. Tap any screenshot for the full image.

<p align="center">
  <a href="docs/images/screenshots/01-scanner.png"><img src="docs/images/screenshots/01-scanner.png" alt="Scanner" width="320"></a>
  <a href="docs/images/screenshots/02-meter-and-trace.png"><img src="docs/images/screenshots/02-meter-and-trace.png" alt="Meter + trace" width="320"></a>
</p>

**Meter or trace** · Use the large meter for a quick reading or follow the trace to see how the signal changes as you move.

<p align="center">
  <a href="docs/images/screenshots/03-meter-only.png"><img src="docs/images/screenshots/03-meter-only.png" alt="Meter only" width="320"></a>
  <a href="docs/images/screenshots/04-trace-only.png"><img src="docs/images/screenshots/04-trace-only.png" alt="Trace only" width="320"></a>
</p>

## Why AirScanner exists

It started with a practical question. How do you follow a faint BLE signal under a seat or near a cluttered corner while keeping the display where you can read it?

A phone-only scanner puts the antenna inside the handset. AirScanner moves the antenna onto a small USB-connected board you can hold separately. You can bring the antenna close to a gap, change its angle, and keep the screen in view. The XIAO keeps scanning while the app sorts nearby devices or follows one selected signal.

In an early 30-second test per setup, the XIAO recorded **17 BLE addresses** and the Galaxy S24 Ultra recorded **10** from the same location in consecutive scans. That was one comparison of those setups. Reception varies with the antennas, orientation, surroundings, and how often nearby devices advertise.

## Quick start

> **[Open AirScanner Web Flasher →](https://viruskrew.github.io/AirScanner/)** · Seeed Studio XIAO ESP32-C3 (4 MB)
>
> Skip step 1 below. Connect the board by USB, open the link in desktop Chrome or Edge, choose **Connect XIAO**, select the port and confirm **Install firmware**. This replaces all data on the board. Once verified, continue with step 2. No Arduino IDE required.
>
> [Download firmware (.bin)](https://github.com/viruskrew/AirScanner/releases/download/v1.66.9-r2/AirScanner-XIAO-ESP32C3-v1.66.9-r2.bin) · [Android APK and checksums](https://github.com/viruskrew/AirScanner/releases/tag/v1.66.9-r2)

**You need** an Android 8.0+ phone with USB host / OTG support, a **XIAO ESP32-C3** with its 2.4 GHz antenna, and a USB data cable. The setup was tested with a Galaxy S24 Ultra.

1. **Flash the XIAO.** On a computer, open the AirScanner sketch in Arduino IDE and upload it using the **XIAO_ESP32C3** preset. [See the flashing guide below](#flash-the-xiao) for the board package and USB settings.
2. **Install the APK.** Download the AirScanner APK from the project's **Releases** page. Open it from Downloads on your phone and allow installation from that source if Android prompts you. Open **AirScanner EN**. [Android installation help](https://support.google.com/android/answer/9457058)
3. **Connect and scan.** Unplug XIAO from the computer, connect it to the phone with a data cable and allow the app to access the USB device. Wait for **LIVE · XIAO USB**, then tap a device to track its signal.

The XIAO supplies the BLE radio. Android's **USB debugging** is only needed for wired ADB, while normal scanning uses the app's USB access prompt. [Android USB host documentation](https://developer.android.com/develop/connectivity/usb/host)

## Build the handheld probe

![Illustrated card mount with the XIAO ESP32-C3, USB-C cable and external BLE antenna.](docs/images/card-mount.jpg)

1. With the XIAO unplugged, align the small coax connector and press it straight onto the board's antenna socket. The thin coax belongs to the antenna. The thicker USB data cable goes between the XIAO and the phone.
2. Use a stiff plastic card or cardboard. Fix the board at one end with removable tape or a thin foam pad, with its USB-C socket over the edge and its buttons accessible.
3. Peel the adhesive backing from the flat antenna and stick it near the other end. Leave a gentle curve in the coax and keep the antenna flat. Hold the card by the board end while scanning.

## Follow a signal

- **Scanner.** Sort by strongest RSSI or most recently seen. Use the minimum signal filter to reduce clutter. The **Scanner refresh** setting controls how often the list redraws.
- **Tracking.** Lock one BLE address and choose a segmented meter, an eight-second trace, or both. Use **Compare left / right** for two short sweeps or **Compare Δ** to measure change from a reference.
- **Hands-free cues.** Turn on beeps or vibration to feel changes while watching where the antenna goes.
- **Nicknames.** Save a name for an address you know, then filter the scanner to visible devices with saved nicknames.

A device must be emitting BLE advertising packets for the scanner to find it. RSSI in dBm describes received signal strength. Walls, body position, car metal, antenna orientation, and reflected signals can all change the reading. Treat the percentage as relative strength and compare several readings as you move. Radar dot angles are illustrative. A device with a rotating private address can reappear as a new entry.

## Flash the XIAO

This guide uses Arduino IDE and **esp32 by Espressif Systems 3.3.6**, the version used to compile the firmware in this draft. The sketch uses the BLE library supplied by the ESP32 core.

### Install the Arduino board package

1. Install and open [Arduino IDE 2](https://www.arduino.cc/en/software).
2. Open **File → Preferences**. Add this URL to **Additional Boards Manager URLs**.

   ```text
   https://espressif.github.io/arduino-esp32/package_esp32_index.json
   ```

3. Open **Tools → Board → Boards Manager**. Search for **esp32**, choose **esp32 by Espressif Systems**, select **3.3.6**, and install it. [Espressif installation guide](https://docs.espressif.com/projects/arduino-esp32/en/latest/installing.html)

### Upload the sketch

1. With the board unplugged, attach its 2.4 GHz antenna. Connect the XIAO to the computer with a USB data cable.
2. Open [xiao_airscanner.ino](firmware/xiao_airscanner/xiao_airscanner.ino). Keep it inside the folder named **xiao_airscanner**.
3. In **Tools → Board**, select **XIAO_ESP32C3** under the ESP32 boards. Select the port that appeared when the XIAO was connected. On Windows it usually starts with **COM**.
4. Set **Tools → USB CDC On Boot → Enabled**. With the tested core and XIAO board preset, the default is already Enabled.
5. Click **Verify**, then **Upload**. Wait for the IDE to report a successful upload. Uploading replaces the previous sketch on the board.
6. Open **Tools → Serial Monitor** at **115200 baud**. The firmware periodically prints `RADAR1_READY`. With BLE advertisers nearby, it also prints tab-delimited lines beginning with `RADAR2`.
7. Close the monitor, unplug the XIAO from the computer, and [connect it to the Android phone](#quick-start).

### Arduino CLI alternative

From the repository root, add the ESP32 index URL, install the core and compile. Use the actual serial port shown by `arduino-cli board list` in place of `YOUR_PORT`.

```sh
arduino-cli core update-index --additional-urls https://espressif.github.io/arduino-esp32/package_esp32_index.json
arduino-cli core install espressif:esp32@3.3.6 --additional-urls https://espressif.github.io/arduino-esp32/package_esp32_index.json
arduino-cli board list
arduino-cli compile --fqbn espressif:esp32:XIAO_ESP32C3:CDCOnBoot=default firmware/xiao_airscanner
arduino-cli compile --upload --fqbn espressif:esp32:XIAO_ESP32C3:CDCOnBoot=default --port YOUR_PORT firmware/xiao_airscanner
```

On this XIAO board preset, the CLI value `CDCOnBoot=default` corresponds to **Enabled** in Arduino IDE.

### If something goes wrong

**The board never appears under Port**

Try a USB data cable and a different USB port. Dev boards with two USB sockets may have a separate native USB socket. Select the connector specified by the board vendor.

**Upload stalls or the port disappears**

Close Serial Monitor and press **RESET**. If needed, unplug the XIAO, hold **BOOT**, reconnect USB, then release **BOOT**. Select the port again and repeat the upload. [Seeed setup and recovery guide](https://wiki.seeedstudio.com/XIAO_ESP32C3_Getting_Started/)

**Upload succeeds but Serial Monitor stays blank**

Confirm the XIAO board preset and **USB CDC On Boot**. Reopen the current serial port, choose 115200 and press **RESET**.

**Reports appear on the PC but the phone stays offline**

Unplug from the PC and use a USB data cable to a host-capable Android phone. Open AirScanner and tap **USB** to grant access. Close any other app using the XIAO.

**The app is live but the list is empty**

Try **All BLE devices** and **Weak + strong**, then test near a device that is actively advertising over BLE.

The firmware uses active BLE scanning to receive advertisements and scan responses. It streams reports to the phone over USB serial. Each report contains an advertised address, signal strength, and optional advertisement metadata. The phone uses its USB connection to read those reports.

## Board compatibility

**Start with the Seeed Studio XIAO ESP32-C3.** It is the board tested with the Android app and the external 2.4 GHz antenna shown in the [build guide](#build-the-handheld-probe).

The firmware uses Arduino-ESP32's BLE scanner. The Android app also expects **Espressif USB Serial/JTAG with VID/PID `303a:1001` and a CDC data interface**. A USB-C socket alone does not identify that interface. Some boards route a similar-looking socket through a separate CP210x or CH34x USB-to-UART bridge. [Espressif USB Serial/JTAG documentation](https://docs.espressif.com/projects/esp-iot-solution/en/latest/usb/usb_overview/usb_serial_jtag.html)

### Firmware targets

Build checks used **Arduino-ESP32 3.3.6** and the same AirScanner sketch. A compile check verifies the board target can build the sketch. Android operation also depends on the board exposing the expected USB interface and providing steady power.

#### Tested on Android

- **Seeed Studio XIAO ESP32-C3** · **Tested on Galaxy S24 Ultra.** Use the board's USB-C port and **USB CDC On Boot → Enabled**.

#### Compiled, pending Android verification

- ESP32-C3 boards with native USB · Check the exact board's wiring. The stock USB jacks on Espressif's [DevKitM-1](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32c3/esp32-c3-devkitm-1/user_guide.html) and [DevKitC-02](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32c3/esp32-c3-devkitc-02/user_guide.html) use a UART bridge.
- [Seeed Studio XIAO ESP32-C6](https://wiki.seeedstudio.com/xiao_esp32c6_getting_started/) · Keep **USB CDC On Boot** enabled and verify USB on the specific board.
- [Seeed Studio XIAO ESP32-C5](https://wiki.seeedstudio.com/xiao_esp32c5_getting_started/) · Keep **USB CDC On Boot** enabled and verify USB on the specific board. Scanning here still uses BLE, which runs in the 2.4 GHz band.
- [Seeed Studio XIAO ESP32-S3](https://wiki.seeedstudio.com/xiao_esp32s3_getting_started/) · Choose **Hardware CDC and JTAG** and enable CDC on boot. On other S3 boards, use the native USB port.
- Seeed Studio XIAO ESP32-S3 Plus · Use the same USB mode and CDC settings as the XIAO S3.
- ESP32-H2 Dev Module preset, e.g. [ESP32-H2-DevKitM-1](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32h2/esp32-h2-devkitm-1/user_guide.html) · Enable USB CDC on boot and use the native **ESP32-H2 USB** connector on the DevKitM-1.

#### Other targets

- Original ESP32 Dev Module, e.g. ESP32-WROOM-32 and ESP32-WROVER boards · Compiled. Firmware can use serial on the computer. The current Android app has no driver for the separate USB-to-UART bridge.
- ESP32-C2 / ESP8684 and ESP32-C61 · Outside this Arduino IDE build matrix. Espressif documents an ESP-IDF component or rebuilt-library setup.
- ESP32-S2, ESP32-P4, ESP8266 · Outside this build matrix. These chips lack a built-in BLE radio for this sketch.
- ESP32-S31, ESP32-H21, ESP32-H4 and other unlisted boards · Unverified with this sketch and toolchain.

Other examples with native USB include Espressif's [ESP32-C6-DevKitC-1](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32c6/esp32-c6-devkitc-1/user_guide.html) and [ESP32-C5-DevKitC-1](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32c5/esp-dev-kits-en-master-esp32c5.pdf#page=8). Check the native connector on these boards. The XIAO ESP32-S3 Sense uses an S3 board with an optional expansion board, so the S3 instructions are the relevant starting point for it. [Seeed XIAO ESP32-S3 series](https://wiki.seeedstudio.com/xiao_esp32s3_getting_started/)

An ESP32 module is the chip-and-radio assembly. A development board adds power, a USB connector and sometimes a serial bridge. For direct Android use, check the specific development board and connector rather than the radio module name alone. [Espressif chip comparison](https://docs.espressif.com/projects/esp-techpedia/en/latest/esp-friends/get-started/board-selection.html) · [Arduino-ESP32 SoC support](https://docs.espressif.com/projects/arduino-esp32/en/latest/getting_started.html)

### Verify a candidate board

1. Select the exact board preset and compile the sketch in Arduino IDE. If the vendor labels one socket **UART** and the other **USB**, use the native USB path for the phone.
2. Enable **USB CDC On Boot**. If the board offers more than one USB mode, select **Hardware CDC and JTAG**.
3. Check for `RADAR1_READY` and `RADAR2` at 115200 on the computer. Then connect the board directly to the Android phone.
4. Allow USB access in AirScanner and verify **LIVE · XIAO USB**, a populated device list, and changing dBm values for one selected device. For a USB-level check, use [wireless ADB](#wireless-debugging-with-the-xiao-plugged-in) and inspect the USB descriptor using `adb shell dumpsys usb`.

Only a successful physical end-to-end check establishes verified Android support for that board.

## Android Debug Bridge

ADB is optional for everyday AirScanner use. Use it when you want to install an APK from a computer, launch the app, or diagnose a connection. Android asks for separate USB access when AirScanner opens the XIAO.

### Install Platform-Tools

1. Download [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools) and extract the ZIP.
2. Open a terminal in the extracted **platform-tools** folder. On Windows PowerShell, use `.\adb.exe` wherever the examples say `adb` unless Platform-Tools is on your PATH. On macOS or Linux, use `./adb` if it is outside your PATH.
3. Run `adb version` to confirm that the command works.

### Enable Developer options and USB debugging

1. On a Samsung Galaxy, open **Settings → About phone → Software information**. On other Android phones, search Settings for **Build number**.
2. Tap **Build number** seven times and confirm the screen-lock PIN if prompted.
3. Return to **Settings → Developer options** and turn on **USB debugging**.
4. With the phone unlocked, connect the phone to the computer using a USB data cable. Confirm **Allow USB debugging?** for your computer.

[Android Developer options](https://developer.android.com/studio/debug/dev-options) · [Samsung Galaxy Developer options](https://developer.samsung.com/health/data/guide/phone-developer-options.html)

### Install and launch

Download the APK to the folder where you are running the commands, or use its path. Replace the filename when working with another release.

```sh
adb devices -l
adb install -r AirScanner-EN-1.66.9-r2.apk
adb shell am start -n local.airscanner.radar.en/local.airscanner.radar.RadarActivity
```

For example, with the APK copied into the Platform-Tools folder, these are the commands in Windows PowerShell.

```powershell
.\adb.exe devices -l
.\adb.exe install -r ".\AirScanner-EN-1.66.9-r2.apk"
```

An authorized phone appears as `device`. If it appears as `unauthorized`, unlock it and approve the prompt. If nothing appears, recheck the cable, USB debugging and the computer's Android USB driver. If more than one device is connected, use `adb -s DEVICE_SERIAL` in place of `adb` and copy the correct serial from `adb devices -l`.

The `-r` flag requests an update that keeps app data when the installed and incoming APKs use the same signing key. A locally built debug APK uses a different signing certificate from the review APK. Android can reject that update. Use a separate test phone or back up any settings you need before replacing an installation.

### Wireless debugging with the XIAO plugged in

On **Android 11 or newer**, Wireless debugging lets you check the app while the phone's USB port is occupied by the XIAO.

1. Connect the phone and computer to the same Wi-Fi network.
2. On the phone, open **Developer options → Wireless debugging** and turn it on.
3. Tap **Pair device with pairing code**. Replace the placeholder in the first command with the IP address and pairing port shown in that dialog. Enter the pairing code when your terminal asks.
4. Return to the main Wireless debugging screen. Use its **IP address & port** with the second command if the phone is not discovered automatically. The connection port can differ from the pairing port.

```sh
adb pair PHONE_IP:PAIRING_PORT
adb connect PHONE_IP:DEBUG_PORT
adb devices -l
```

After pairing, plug the XIAO into the phone and allow AirScanner to access it. Run the install or diagnostic commands against the wireless device. [Android ADB and wireless debugging reference](https://developer.android.com/tools/adb)

### Check the installation and USB connection

```sh
adb shell pm list packages airscanner
adb shell dumpsys usb
adb logcat -b crash -d
```

With a supported board attached, `dumpsys usb` can show Espressif's VID/PID, `303a:1001`, or their decimal equivalents `12346` and `4097`. Keep personal IP addresses, device serials, and raw BLE addresses out of any log excerpts you share.

### Build a debug APK on Windows

Install **PowerShell 7**, a **JDK 17** with `javac` on PATH, **Android SDK Platform 35**, and **Build-Tools 35.0.0**. From the repository root in PowerShell:

```powershell
pwsh -File android/build.ps1
```

The script creates `android/dist/AirScanner-debug.apk` and a local development signing key in your user profile. If your SDK is installed in a custom location, pass `-Sdk` with its directory. Keep your release signing key outside the repository.

**Coded By AcidCookie** · [viruskrew on GitHub](https://github.com/viruskrew)
