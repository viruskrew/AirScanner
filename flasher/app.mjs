import {ESPLoader, Transport} from "esptool-js";
import {md5} from "js-md5";

const byId = id => document.getElementById(id);
const button = byId("main"), bar = byId("bar"), consent = byId("consent");
const imageName = "AirScanner-XIAO-ESP32C3-v1.66.9-r2.bin";
const digest = "91555b48618a44a2253f5f534649fcbf2bb529f537d015edd23e290e9204651e";
const filters = [{usbVendorId:0x303a, usbProductId:0x1001}];
let loader, transport, port, firmware, state = "idle";

function status(phase, note) {
  byId("phase").textContent = phase;
  byId("note").textContent = note;
}
function idle(){
  state = "idle";
  byId("approval").hidden = bar.hidden = true;
  button.textContent = "Connect XIAO";
  button.disabled = consent.checked = false;
}
async function restart(){
  await transport.setDTR(false);
  await transport.setRTS(true);
  await loader.after("hard_reset", false);
}
async function close(){
  try { if (transport && port?.readable) await transport.disconnect(); }
  catch { try { await port?.close(); } catch {} }
  loader = transport = port = firmware = null;
  idle();
}
async function loadImage(){
  const response = await fetch("./"+imageName, {cache:"no-store",redirect:"error"});
  if (!response.ok) throw Error("download");
  const bytes = new Uint8Array(await response.arrayBuffer());
  const hash = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes));
  if (bytes.length !== 4194304 || Array.from(hash,b=>b.toString(16).padStart(2,"0")).join("") !== digest)
    throw Error("integrity");
  return bytes;
}
async function connect(){
  state = "checking";
  button.disabled = true;
  status("Select your XIAO", "Choose the Espressif USB JTAG/serial port. No flash data will be written yet.");
  let hint = "Check your USB data cable and close other serial apps. Try BOOT mode below.";
  try {
    port = await navigator.serial.requestPort({filters});
    status("Checking firmware", "Downloading 4 MB and verifying SHA-256…");
    hint = "Could not verify the firmware download. Reload the page and check your connection.";
    firmware = await loadImage();
    hint = "Close other serial apps. Hold BOOT while reconnecting USB, release it and try again.";
    status("Checking board", "Keep the XIAO connected while the chip and flash are identified.");
    transport = new Transport(port, false);
    loader = new ESPLoader({transport, baudrate:115200, romBaudrate:115200,
      terminal:{clean(){},writeLine(){},write(){}}});
    await loader.detectChip("default_reset", 3);
    if (loader.chip?.CHIP_NAME !== "ESP32-C3") {
      hint = "Only ESP32-C3 is supported. Disconnect this board.";
      throw Error("target");
    }
    hint = "Security settings could not be verified. Use an unprotected stock XIAO ESP32-C3.";
    const security = await loader.getSecurityInfo();
    if (security.chipId !== 5 || security.flashCryptCnt !== 0 ||
        security.parsedFlags.SECURE_BOOT_EN || security.parsedFlags.SECURE_DOWNLOAD_ENABLE)
      throw Error("protected");
    hint = "Cannot start the flash utility. Reconnect in BOOT mode and try again.";
    await loader.runStub();
    hint = "A 4 MB flash chip is required. Check the board model and USB connection.";
    if (!loader.IS_STUB || await loader.detectFlashSize() !== "4MB") throw Error("size");
    state = "ready";
    byId("approval").hidden = false;
    button.textContent = "Install firmware";
    status("ESP32-C3  ·  4 MB", "Firmware verified. Confirm the board model and data loss below.");
  } catch (e) {
    const cancelled = !port && e.name === "NotFoundError";
    await close();
    status(cancelled ? "Connection cancelled" : "No firmware written", cancelled ? "Select Connect XIAO to try again." : hint);
  }
}
async function flash(){
  if (state !== "ready" || !consent.checked) return;
  state = "writing";
  button.disabled = true;
  button.textContent = "Installing…";
  byId("approval").hidden = true;
  bar.value = 0;
  bar.hidden = false;
  status("Preparing flash", "Keep USB connected and leave this tab open.");
  try {
    await loader.writeFlash({
      fileArray:[{address:0,data:firmware}],flashSize:"keep",flashMode:"keep",flashFreq:"keep",
      compress:true,eraseAll:false,calculateMD5Hash:bytes=>md5(bytes),
      reportProgress(_,sent,total){
        bar.value = Math.min(99, Math.floor(sent*100/total));
        status(sent>=total ? "Verifying flash" : "Writing  ·  "+bar.value+"%", "Do not unplug your XIAO.");
      }
    });
    bar.value = 100;
    let reset = true;
    try { await restart(); } catch { reset = false; }
    await close();
    status("Firmware written and verified", (reset ? "If needed, press RESET. " : "Press RESET. ")+"Connect the probe to Android and allow USB access.");
  } catch {
    await close();
    status("Installation incomplete", "The board may be partially written. Reconnect in BOOT mode and run the installer again.");
  }
}
byId("cancel").onclick = async ()=>{
  if(state!=="ready") return;
  state="closing";
  button.disabled=true;
  try { await restart(); } catch {}
  await close();
  status("Disconnected", "No firmware written. Press RESET to restart the board.");
};
consent.onchange = ()=>{button.disabled = state !== "ready" || !consent.checked;};
button.onclick = ()=>{ if (state==="idle") connect(); else if (state==="ready") flash(); };
window.addEventListener("beforeunload",e=>{
  if (state==="writing"){e.preventDefault();e.returnValue=true;}
});
if (!window.isSecureContext || !navigator.serial?.requestPort || !crypto.subtle) {
  status("Desktop browser required", "Open this HTTPS page on a computer in Chrome or Edge with Web Serial support.");
  button.textContent = "USB unavailable";
} else {
  navigator.serial.addEventListener("disconnect",async e=>{
    if (e.target===port && state==="ready") {
      state="closing";
      await close();
      status("XIAO disconnected", "Reconnect your board and select Connect XIAO.");
    }
  });
  idle();
  status("Ready to connect", "Check the board first. Installation requires a second confirmation.");
}

const mobile = navigator.userAgentData?.mobile || /Android|iPad|iPhone|iPod/i.test(navigator.userAgent)
  || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
if (mobile) {
  byId("mobile").hidden = false;
  document.body.classList.add("phone");
  if (!/Android/i.test(navigator.userAgent)) {
    byId("mobileNote").textContent = "The companion app requires an Android phone with USB host support.";
  }
  byId("copy").onclick = async () => {
    try {
      await navigator.clipboard.writeText(byId("address").value);
      byId("copy").textContent = "Link copied ✓";
    } catch {
      byId("address").hidden = false;
      byId("address").select();
      byId("copy").textContent = "Select and copy the link below";
    }
  };
}
