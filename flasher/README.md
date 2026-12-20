# AirScanner Web Flasher

The [hosted installer](https://viruskrew.github.io/AirScanner/) uses Web Serial and a local bundle of Espressif's esptool-js. The site serves a single pinned, full-flash image. No board identifiers or scan results are sent to a server.

## Build the site

Use Node.js 20 or later. Download the [AirScanner firmware](https://github.com/viruskrew/AirScanner/releases/download/v1.66.9-r2/AirScanner-XIAO-ESP32C3-v1.66.9-r2.bin) into this directory. From this directory run

```sh
npm ci --ignore-scripts
node build.mjs AirScanner-XIAO-ESP32C3-v1.66.9-r2.bin
python -m http.server 8080 --bind 127.0.0.1 --directory dist
```

Open http://127.0.0.1:8080 in desktop Chrome or Edge. Web Serial requires a secure context, including localhost. Publish only the contents of `dist/` on the `gh-pages` branch. The build copies the required third-party licenses and fails if the firmware size or pinned SHA-256 differs.

## Release checklist

- Compile the tagged sketch using Arduino-ESP32 3.3.6 with the XIAO ESP32-C3 preset and USB CDC on boot enabled. Inspect the merged image for embedded local paths. Use compiler file-prefix mapping for C and C++ if needed.
- Verify the bootloader at 0x0000, partition table at 0x8000, OTA data at 0xe000 and application at 0x10000. Only the 4 MiB merged image belongs at offset zero.
- Update the pinned filename and SHA-256 in `app.mjs` and the release links in `index.html`. Publish an independent checksum alongside the image.
- Test port cancellation, board detection, firmware integrity failure, disconnect and successful verification. Use a backed-up XIAO ESP32-C3. Flashing replaces the entire flash. Check for `RADAR1_READY` at 115200 baud after reset and `RADAR2` records near advertising BLE devices.
- Test a narrow viewport and a browser without Web Serial support. The APK and firmware download links should remain available.
