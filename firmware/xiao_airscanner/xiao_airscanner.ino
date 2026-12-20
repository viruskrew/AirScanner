#include <BLEDevice.h>

const char* trackerFamily(BLEAdvertisedDevice& device, const String& manufacturer) {
  if (manufacturer.length() >= 29 && uint8_t(manufacturer[0]) == 0x4c &&
      uint8_t(manufacturer[1]) == 0x00 && uint8_t(manufacturer[2]) == 0x12 &&
      uint8_t(manufacturer[3]) == 0x19) {
    return "findmy";
  }
  const uint8_t* payload = device.getPayload();
  const size_t length = device.getPayloadLength();
  for (size_t index = 0; index < length;) {
    const size_t fieldLength = payload[index];
    if (fieldLength == 0 || index + fieldLength >= length) break;
    if (fieldLength >= 3 && payload[index + 1] == 0x16 &&
        payload[index + 2] == 0x5a && payload[index + 3] == 0xfd) {
      return "smartthings";
    }
    index += fieldLength + 1;
  }
  return "-";
}

class RadarReports : public BLEAdvertisedDeviceCallbacks {
  void onResult(BLEAdvertisedDevice device) override {
    const String name = device.haveName() ? device.getName() : "";
    char nameHex[65] = {};
    const char digits[] = "0123456789abcdef";
    const size_t count = min(size_t(name.length()), size_t(32));
    for (size_t i = 0; i < count; ++i) {
      const uint8_t byte = uint8_t(name[i]);
      nameHex[2 * i] = digits[byte >> 4];
      nameHex[2 * i + 1] = digits[byte & 0x0f];
    }
    const String manufacturer = device.getManufacturerData();
    const int company = manufacturer.length() >= 2
      ? (uint8_t(manufacturer[0]) | uint8_t(manufacturer[1]) << 8) : -1;
    Serial.printf("RADAR2\t%lu\t%s\t%d\t%s\t%s\t%d\t%u\t%u\n", millis(),
                  device.getAddress().toString().c_str(), device.getRSSI(),
                  nameHex, trackerFamily(device, manufacturer), company, unsigned(device.getAddressType()),
                  device.haveAppearance() ? unsigned(device.getAppearance()) : 0u);
  }
};

RadarReports reports;
BLEScan* scanner;

void setup() {
  Serial.begin(115200);
  BLEDevice::init("");
  scanner = BLEDevice::getScan();
  scanner->setAdvertisedDeviceCallbacks(&reports, true);
  scanner->setActiveScan(true);
  scanner->setInterval(100);
  scanner->setWindow(90);
}

void loop() {
  // Keep the old heartbeat for earlier Android clients.
  Serial.println("RADAR1_READY");
  Serial.printf("AIRSCANNER\t%s\t1.70.1\n", ARDUINO_BOARD);
  scanner->start(1, false);
  scanner->clearResults();
}
