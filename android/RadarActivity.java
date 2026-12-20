package local.airscanner.radar;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Switch;
import android.widget.Toast;
import android.text.InputFilter;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

public class RadarActivity extends Activity {
    private static final int[][] PALETTES = {
        {0xff091317, 0xff122127, 0xff2b4149, 0xff74efc2, 0xffedf6f6, 0xffa8bec5, 0xffffcc82, 0xff071014},
        {0xff050d08, 0xff0d1a10, 0xff21462b, 0xff86ff68, 0xffe0f5dc, 0xffa6c6a0, 0xffedc376, 0xff050b07},
        {0xfff0f4f7, 0xffffffff, 0xffc7d5dc, 0xff087456, 0xff15262e, 0xff445a63, 0xff8c4b05, 0xffe8f0f2}
    };
    private int background, panelColor, outline, accent, foreground, muted, amber, plotColor;
    private static final String[] THEMES = {"Dark", "Matrix", "Light", "Custom"};
    private static final String[] LAYOUTS = {"Radar first", "Devices first", "List only"};
    private static final String[] CARD_STYLES = {"Detailed", "ID + meter"};
    private static final String[] DISPLAY_STYLES = {"Meter + trace", "Meter only", "Trace only"};
    private static final String[] ORDER_STYLES = {"Strongest RSSI", "Most recent"};
    private static final String PROFILE = "https://github.com/viruskrew";
    private static final int MIN_HEIGHT = 88, MAX_HEIGHT = 328, HEIGHT_STEP = 24;
    private int theme, layout, cardStyle, displayStyle, orderStyle, signalHeight, customBase;
    private int customBackground, customPanel, customAccent, customText;
    private boolean autoSave, vibrateEnabled, freshOnly, customColorsConfigured;
    private final Map<String, String> aliases = new HashMap<>();
    private LinearLayout meterArea;
    private TextView resizeDown, resizeUp;
    private long holdRowsUntil;
    private boolean applyFilterNow;
    private static final int SWEEP_WIDTH = 44;
    private static final long FRESH_MS = 6000;
    private static final long DISPLAY_MS = 18000;
    private static final String PERMISSION = "local.airscanner.radar.en.USB_PERMISSION";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ConcurrentLinkedQueue<Report> reports = new ConcurrentLinkedQueue<>();
    private final Map<String, Device> devices = new HashMap<>();
    private final List<String> rowKeys = new ArrayList<>();
    private final Map<String, DeviceRow> rowCards = new HashMap<>();
    private final LiveDetector detector = new LiveDetector();
    private static final int[] SCANNER_INTERVALS = {250, 750, 1500, 3000};
    private static final String[] SCANNER_REFRESH = {"0.25 s", "0.75 s", "1.5 s", "3 s"};
    private static final int[] FILTER_LEVELS = {-105, -90, -65};
    private static final String[] FILTER_LABELS = {"Weak + strong", "Balanced", "Strong only"};
    private static final int[] WINDOWS = {120, 500, 1200};
    private static final String[] SPEEDS = {"Fast", "Balanced", "Smooth"};
    private static final int[] LOSS_MS = {0, 800, 1500, 2000, 3000, 5000};
    private static final String[] LOSS_LABELS = {"Auto", "0.8 s", "1.5 s", "2 s", "3 s", "5 s"};
    private static final int[] COMPARE_MS = {0, 2000, 4000, 6000, 8000};
    private static final String[] COMPARE_LABELS = {"Auto", "2 s", "4 s", "6 s", "8 s"};
    private static final int[] VOLUMES = {25, 45, 70};
    private static final String[] VOLUME_LABELS = {"Quiet", "Medium", "Loud"};
    private FocusRadar focusRadar;
    private UsbManager usb;
    private UsbDevice attached;
    private UsbDevice requested;
    private boolean usbPermissionDenied;
    private Thread reader, previousReader;
    private volatile long lastUsbMessage;
    private volatile String probeIdentity="";
    private TextView moduleLine;
    private LinearLayout scannerPanes;
    private LinearLayout radarColumn, devicesColumn;

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        arrangeScanner();
    }
    private void arrangeScanner() {
        if(scannerPanes==null) return;
        boolean wide=getResources().getConfiguration().screenWidthDp>=620 && layout!=2;
        scannerPanes.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        for(int i=0;i<scannerPanes.getChildCount();i++) {
            LinearLayout.LayoutParams params=wide?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2);
            if(wide && i==1) params.leftMargin=dp(14);
            scannerPanes.getChildAt(i).setLayoutParams(params);
        }
    }
    private long usbOpened;
    private String connectionStatus = "Connect XIAO via USB-C";
    private SharedPreferences saved;
    private TextView status, count, emptyResults, thresholdText, targetTitle, targetValue, targetHint, filterButton, audioButton;
    private LinearLayout list;
    private ScrollView scroll, focusScroll, settingsPane;
    private FrameLayout pages;
    private View informationPage;
    private Runnable informationBack;
    private int settingsPosition;
    private TextView paceButton, trendText, guidanceText, guideIcon, sweepButton, nearButton, displayButton, vibrationButton;
    private TextView leftStep, rightStep, comparisonResult;
    private LinearLayout sweepSteps;
    private SeekBar sensitivity;
    private final List<TextView> filterPresets = new ArrayList<>(FILTER_LEVELS.length);
    private ProgressBar targetMeter;
    private SignalScale signalScale;
    private int speed, lossMode, comparisonMode, trendThreshold, beepVolume;
    private boolean nearMode, beepEnabled, hasTargetSignal, lostBefore;
    private float nearReference;
    private long listRendered;
    private RadarView radar;
    private HistoryView history;
    private String selected;
    private static final String[] DEVICE_FILTERS = {"All BLE devices", "Unnamed devices", "Saved nicknames"};
    private int deviceFilter, scannerRefresh;

    private int threshold = -90;
    private ToneGenerator tone;
    private Vibrator vibrator;
    private long lastBeep;

    private static final class Report {
        final String address, name, family;
        final int rssi, company, addressType, appearance;
        final long seen;
        Report(String address, int rssi, String name, String family, int company, int addressType, int appearance) {
            this.address = address;
            this.rssi = rssi;
            this.name = name;
            this.family = family;
            this.company = company;
            this.addressType = addressType;
            this.appearance = appearance;
            this.seen = SystemClock.elapsedRealtime();
        }
    }

    private static final class Device {
        final String address;
        final ArrayDeque<Report> recent = new ArrayDeque<>();
        String name = "", family = "-";
        int company = -1, addressType = -1, appearance;
        float signal;
        long seen;
        float cadence;

        Device(String address) { this.address = address; }

        void update(Report report) {
            if (report.seen - seen >= FRESH_MS) {
                recent.clear();
            }
            long interval = report.seen - seen;
            if (seen != 0 && interval > 0 && interval <= 6500) {
                cadence = Math.max(interval, cadence * (interval > 250 ? 0.85f : 0.995f));
            }
            seen = report.seen;
            if (!report.name.isEmpty()) name = report.name;
            if (!report.family.equals("-")) family = report.family;
            if (report.company >= 0) company = report.company;
            if (report.addressType >= 0) addressType = report.addressType;
            if (report.appearance != 0) appearance = report.appearance;
            while (!recent.isEmpty() && (recent.size() >= 320 || seen - recent.getFirst().seen > 8000)) {
                recent.removeFirst();
            }
            recent.addLast(report);
            signal = median(550);
            if (recent.size() >= 3) {
                java.util.Iterator<Report> samples = recent.descendingIterator();
                int first = samples.next().rssi;
                int second = samples.next().rssi;
                int third = samples.next().rssi;
                int middle = first + second + third
                    - Math.min(first, Math.min(second, third)) - Math.max(first, Math.max(second, third));
                strongestConfirmed = Math.max(strongestConfirmed, middle);
            }
        }

        float median(int window) {
            List<Integer> values = new ArrayList<>();
            for (java.util.Iterator<Report> it = recent.descendingIterator(); it.hasNext();) {
                Report sample = it.next();
                if (seen - sample.seen > window) break;
                values.add(sample.rssi);
            }
            values.sort(Integer::compareTo);
            int middle = values.size() / 2;
            return values.size() % 2 == 0 ? (values.get(middle - 1) + values.get(middle)) / 2f
                : values.get(middle);
        }

        int timeout(int preset) {
            return preset != 0 ? preset : Math.max(1800, Math.min(4600, Math.round(cadence * 1.45f + 400)));
        }

        String label() {
            if (family.equals("findmy")) return "Apple Find My";
            if (family.equals("smartthings")) return "Samsung SmartThings Find";
            if (!name.isEmpty()) return name;
            String advertisedCompany = companyName();
            String kind = appearanceName();
            if (!kind.isEmpty()) return advertisedCompany.isEmpty() ? kind : kind + " · " + advertisedCompany;
            return advertisedCompany.isEmpty() ? "Unknown BLE device" : advertisedCompany + " · unnamed";
        }

        String appearanceName() {
            switch (appearance) {
                case 0x03c1: return "Keyboard";
                case 0x03c2: return "Mouse";
                case 0x03c4: return "Gamepad";
                case 0x0841: return "Speaker";
                case 0x0842: return "Soundbar";
                default: break;
            }
            switch (appearance >>> 6) {
                case 0x001: return "Phone";
                case 0x002: return "Computer";
                case 0x003: return "Watch";
                case 0x005: return "Display";
                case 0x006: return "Remote control";
                case 0x00a: return "Media player";
                case 0x00d: return "Heart rate sensor";
                case 0x00f: return "Input device";
                case 0x021: return "Audio device";
                case 0x025: return "Wearable audio";
                default: return "";
            }
        }

        String companyName() {
            switch (company) {
                case 0x0006: return "Microsoft";
                case 0x004c: return "Apple";
                case 0x0057: return "Harman";
                case 0x0075: return "Samsung";
                case 0x00e0: return "Google";
                default: return "";
            }
        }

        String advertisementHint() {
            ArrayList<String> hints = new ArrayList<>(3);
            String kind = appearanceName();
            if (!kind.isEmpty()) hints.add("Advertised type: " + kind);
            if (company >= 0) {
                String vendor = companyName();
                hints.add(vendor.isEmpty() ? String.format(Locale.ROOT, "BLE advertisement 0x%04X", company)
                    : "BLE advertisement: " + vendor);
            }
            if (addressType == 1) {
                int randomType = Integer.parseInt(address.substring(0, 2), 16) >>> 6;
                if (randomType == 0 || randomType == 1) hints.add("private address");
            }
            return String.join(" · ", hints);
        }

        String signalSummary(long now) {
            int count = 0, low = 20, high = -127;
            for (Report sample : recent) {
                if (now - sample.seen > 8000) continue;
                low = Math.min(low, sample.rssi);
                high = Math.max(high, sample.rssi);
                count++;
            }
            if (count == 0) return "No samples in the last 8 s.";
            if (count == 1) return "1 sample in the last 8 s.";
            return "8 s: " + count + " samples · " + low + " to " + high + " dBm";
        }

        float strongestConfirmed = Float.NEGATIVE_INFINITY;

        int strength() { return LiveDetector.percent(signal, strongestConfirmed); }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, selected == null ? 125 : 100);
        }
    };

    private final BroadcastReceiver events = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (PERMISSION.equals(action)) {
                UsbDevice device = requested;
                requested = null;
                if (device == null) return;
                if (usb.hasPermission(device)) connect(device);
                else {
                    usbPermissionDenied = true;
                    connectionStatus = "USB permission denied  ·  tap USB to retry";
                }
            } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)) {
                findUsb(false);
            } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) {
                usbPermissionDenied = false;
                if (attached != null && !usb.getDeviceList().containsKey(attached.getDeviceName())) {
                    disconnect();
                    connectionStatus = "XIAO disconnected";
                    probeMessage="";
                    boardControls();
                }
            }
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        usb = getSystemService(UsbManager.class);
        saved = getSharedPreferences("calibration", MODE_PRIVATE);
        speed = setting("trackingSpeed", 0, SPEEDS.length - 1);
        lossMode = setting("detectorLossPresetMs", -1, LOSS_MS.length - 1);
        if (!saved.contains("detectorLossPresetMs")) {
            int previous = setting("detectorLossMode", 0, 4);
            lossMode = previous >= 3 ? previous + 1 : previous;
        }
        comparisonMode = setting("comparisonMode", 0, COMPARE_MS.length - 1);
        trendThreshold = 2 + setting("trendThreshold", 1, 4);
        beepVolume = setting("beepVolume", 1, VOLUMES.length - 1);
        beepEnabled = saved.getBoolean("beepEnabled", false);
        threshold = -105 + setting("scanThreshold", 15, 55);
        int previousFilter = saved.getInt("deviceFilter", 0);
        deviceFilter = setting("scannerDeviceFilter", previousFilter == 1 ? 1 : 0, DEVICE_FILTERS.length - 1);
        scannerRefresh = setting("scannerRefresh", 1, SCANNER_INTERVALS.length - 1);
        autoSave = saved.getBoolean("autoSave", true);
        vibrateEnabled = saved.getBoolean("vibrateEnabled", false);
        freshOnly = saved.getBoolean("freshOnly", false);
        theme = setting("theme", 0, THEMES.length - 1);
        layout = setting("layout", 0, LAYOUTS.length - 1);
        cardStyle = setting("cardStyle", 0, CARD_STYLES.length - 1);
        displayStyle = setting("displayStyle", 0, DISPLAY_STYLES.length - 1);
        orderStyle = setting("orderStyle", 0, ORDER_STYLES.length - 1);
        signalHeight = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, saved.getInt("signalHeight", 136)));
        customColorsConfigured = saved.getBoolean("customColorsConfigured", false);
        customBase = setting("customBase", 0, PALETTES.length - 1);
        customBackground = saved.getInt("customBackground", PALETTES[0][0]);
        customPanel = saved.getInt("customPanel", PALETTES[0][1]);
        customAccent = saved.getInt("customAccent", PALETTES[0][3]);
        customText = saved.getInt("customText", PALETTES[0][4]);
        saved.getAll().forEach((key, value) -> {
            if (key.startsWith("alias:") && value instanceof String) aliases.put(key.substring(6), (String) value);
        });
        vibrator = getSystemService(Vibrator.class);
        applyPalette();
        IntentFilter eventsFilter = new IntentFilter(PERMISSION);
        eventsFilter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        eventsFilter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(events, eventsFilter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(events, eventsFilter);
        buildLayout();
        findUsb(false);
    }

    @Override public void onBackPressed() {
        if (informationBack != null) informationBack.run();
        else if (selected == null) super.onBackPressed();
        else closeTarget();
    }

    @Override protected void onResume() {
        super.onResume();
        foregroundActive=true;
        if(returnFromInstallerSettings) {
            returnFromInstallerSettings=false;
            if(getPackageManager().canRequestPackageInstalls()) downloadUpdate();
        } else checkRelease(false);
        findUsb(false);
        handler.post(tick);
    }

    @Override protected void onPause() {
        foregroundActive=false;
        handler.removeCallbacks(tick);
        if (tone != null) tone.stopTone();
        if (vibrator != null) vibrator.cancel();
        if (reader != null) disconnect();
        if(!programming) { probeMessage=""; boardControls(); }
        super.onPause();
    }

    @Override protected void onDestroy() {
        disconnect();
        if (tone != null) tone.release();
        unregisterReceiver(events);
        super.onDestroy();
    }

    private int dp(float number) {
        return Math.round(number * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, int border) {
        GradientDrawable style = new GradientDrawable();
        style.setColor(color);
        style.setCornerRadius(dp(12));
        if (border != 0) style.setStroke(dp(1), border);
        return style;
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private int tintPanel(int percent) {
        return Color.rgb((Color.red(panelColor)*(100-percent)+Color.red(accent)*percent)/100,
            (Color.green(panelColor)*(100-percent)+Color.green(accent)*percent)/100,
            (Color.blue(panelColor)*(100-percent)+Color.blue(accent)*percent)/100);
    }

    private RippleDrawable controlSurface(boolean active) {
        GradientDrawable shape=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            active?new int[]{accent,accent}:new int[]{tintPanel(9),tintPanel(3)});
        shape.setCornerRadius(dp(14));
        shape.setStroke(dp(1),active?accent:tintPanel(27));
        return new RippleDrawable(ColorStateList.valueOf(((active?background:accent)&0xffffff)|0x39000000),shape,null);
    }

    // Draw lightweight theme-aware badges without external fonts or image downloads.
    private View badgeFor(String label) {
        return new View(this) {
            final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                c.save();
                c.scale(getWidth()/32f,getHeight()/32f);
                pen.setStyle(Paint.Style.FILL);
                pen.setColor(tintPanel(14));
                c.drawCircle(16,16,16,pen);
                pen.setStyle(Paint.Style.STROKE);
                pen.setStrokeWidth(1.6f);
                pen.setStrokeCap(Paint.Cap.ROUND);
                pen.setColor(accent);
                if(label.contains("XIAO") || label.contains("USB")) {
                    c.drawRoundRect(10,10,22,22,2,2,pen);
                    c.drawRect(14,14,18,18,pen);
                    for(int j=12;j<=20;j+=4) {
                        c.drawLine(j,7,j,10,pen); c.drawLine(j,22,j,25,pen);
                        c.drawLine(7,j,10,j,pen); c.drawLine(22,j,25,j,pen);
                    }
                } else if(label.startsWith("Update") || label.contains("Flasher")) {
                    c.drawLine(16,7,16,19,pen);
                    c.drawLine(11,14,16,19,pen); c.drawLine(21,14,16,19,pen);
                    c.drawLine(9,23,23,23,pen);
                } else if(label.contains("layout") || label.contains("cards") || label.contains("display")) {
                    c.drawRoundRect(8,9,24,23,2,2,pen); c.drawLine(8,14,24,14,pen);
                    c.drawLine(14,14,14,23,pen);
                } else if(label.contains("colors") || label.contains("Theme")) {
                    c.drawCircle(13,18,5,pen); c.drawCircle(19,18,5,pen); c.drawCircle(16,13,5,pen);
                } else if(label.contains("About") || label.contains("Help")) {
                    c.drawCircle(16,16,8,pen); c.drawLine(16,15,16,20,pen); c.drawPoint(16,12,pen);
                } else {
                    for(int j=0;j<5;j++) {
                        int h=j==2?8:j%2==1?5:2;
                        c.drawLine(8+4*j,16-h,8+4*j,16+h,pen);
                    }
                }
                c.restore();
            }
        };
    }

    private TextView action(String value, Runnable callback) {
        TextView view = text(value, 14, accent);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setPadding(dp(12), dp(8), dp(12), dp(8));
        view.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        view.setBackground(controlSurface(false));
        view.setOnClickListener(ignored -> callback.run());
        return view;
    }

    private RippleDrawable touchSurface(int fill, int border) {
        return new RippleDrawable(ColorStateList.valueOf((accent & 0xffffff) | 0x27000000),
            rounded(fill, border), null);
    }

    private void activeButton(TextView button, boolean active) {
        button.setSelected(active);
        button.setTextColor(active ? background : accent);
        button.setBackground(controlSurface(active));
    }

    private void gap(LinearLayout parent, int height) {
        parent.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private void buildLayout() {
        scroll = new ScrollView(this) {
            @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
                switch (event.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        holdRowsUntil = Long.MAX_VALUE;
                        break;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        holdRowsUntil = SystemClock.elapsedRealtime() + 450;
                        break;
                    default:
                        break;
                }
                return super.dispatchTouchEvent(event);
            }
        };
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(background);
        LinearLayout root = column();
        root.setPadding(dp(18), dp(14), dp(18), dp(26));
        scroll.addView(root);
        rowKeys.clear();
        rowCards.clear();
        listRendered = holdRowsUntil = 0;
        applyFilterNow = true;
        pages = new FrameLayout(this);
        informationPage = null;
        informationBack = null;
        pages.setBackgroundColor(background);
        pages.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        focusScroll = new ScrollView(this);
        focusScroll.setFillViewport(true);
        pages.addView(focusScroll, new FrameLayout.LayoutParams(-1, -1));
        focusScroll.setVisibility(View.GONE);
        setContentView(pages);

        LinearLayout brand = column();
        TextView title = text("AirScanner", getResources().getConfiguration().smallestScreenWidthDp<360?17:21, foreground);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout wordmark=new LinearLayout(this);
        wordmark.setGravity(Gravity.CENTER_VERTICAL);
        title.setMaxLines(1);
        title.setAutoSizeTextTypeUniformWithConfiguration(13,21,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        wordmark.addView(title,new LinearLayout.LayoutParams(-2,-2));
        TextView version=text("v"+AirUpdates.VERSION,11,accent);
        version.setTypeface(Typeface.DEFAULT_BOLD);
        version.setPadding(dp(6),dp(3),dp(6),dp(3));
        version.setBackground(rounded(panelColor,outline));
        LinearLayout.LayoutParams badge=new LinearLayout.LayoutParams(-2,-2);
        badge.leftMargin=dp(6);
        wordmark.addView(version,badge);
        brand.addView(wordmark);
        brand.addView(text("Coded By AcidCookie", 13, accent));
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon=new ImageView(this);
        icon.setImageResource(getApplicationInfo().icon);
        LinearLayout.LayoutParams iconBox=new LinearLayout.LayoutParams(dp(40),dp(40));
        iconBox.rightMargin=dp(9);
        top.addView(icon,iconBox);
        top.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        TextView settings = action("⚙", this::openSettings);
        settings.setTextSize(23);
        settings.setContentDescription("Settings");
        TextView usbButton=action("USB",()->findUsb(true));
        usbButton.setPadding(0,0,0,0);
        usbButton.setTextSize(13);
        LinearLayout.LayoutParams usbBox=new LinearLayout.LayoutParams(dp(50),dp(48));
        usbBox.rightMargin=dp(6);
        top.addView(usbButton,usbBox);
        settings.setPadding(0,0,0,0);
        top.addView(settings,new LinearLayout.LayoutParams(dp(48),dp(48)));
        root.addView(top);
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        status = text("", 13, muted);
        LinearLayout telemetry=column();
        telemetry.addView(status);
        moduleLine=text("",12,muted);
        telemetry.addView(moduleLine);
        statusRow.addView(telemetry, new LinearLayout.LayoutParams(0, -2, 1));
        statusRow.setPadding(0,dp(8),0,dp(3));
        root.addView(statusRow);
        gap(root, 8);
        scannerPanes=new LinearLayout(this);
        root.addView(scannerPanes);
        radarColumn=column();
        devicesColumn=column();
        if(layout==0) scannerPanes.addView(radarColumn);
        scannerPanes.addView(devicesColumn);
        if(layout==1) scannerPanes.addView(radarColumn);
        arrangeScanner();

        radar = new RadarView(this);
        radarColumn.addView(radar, new LinearLayout.LayoutParams(-1, dp(205)));
        gap(radarColumn, 6);
        count = text("", 13, muted);
        if (layout == 2) devicesColumn.addView(count);
        else radarColumn.addView(count);

        LinearLayout filters = column();
        filters.setPadding(dp(12), dp(9), dp(12), dp(10));
        filters.setBackground(rounded(panelColor, outline));
        devicesColumn.addView(filters);
        thresholdText = text("", 15, foreground);
        thresholdText.setTypeface(Typeface.DEFAULT_BOLD);
        filters.addView(thresholdText);
        sensitivity = new SeekBar(this);
        sensitivity.setMax(55);
        sensitivity.setProgress(threshold + 105);
        sensitivity.setProgressTintList(ColorStateList.valueOf(accent));
        sensitivity.setThumbTintList(ColorStateList.valueOf(accent));
        sensitivity.setContentDescription("Minimum RSSI");
        sensitivity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                threshold = value - 105;
                if (user) updateScannerFilter();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        filters.addView(sensitivity, new LinearLayout.LayoutParams(-1, dp(42)));

        LinearLayout presets = new LinearLayout(this);
        filterPresets.clear();
        for (int i = 0; i < FILTER_LEVELS.length; i++) {
            int index = i;
            TextView preset = action(FILTER_LABELS[i], () -> {
                sensitivity.setProgress(FILTER_LEVELS[index] + 105);
                updateScannerFilter();
            });
            preset.setTextSize(12);
            preset.setPadding(dp(4), dp(6), dp(4), dp(6));
            filterPresets.add(preset);
            presets.addView(preset, focusControlParams(0, i == 0 ? 0 : 5));
        }
        filters.addView(presets);
        gap(filters, 7);
        filterButton = action(DEVICE_FILTERS[deviceFilter], this::showDeviceFilters);
        filters.addView(filterButton);
        updateScannerFilterLabels();
        gap(devicesColumn, 8);
        list = column();
        devicesColumn.addView(list);
        emptyResults = text("", 14, muted);
        emptyResults.setGravity(Gravity.CENTER);
        emptyResults.setPadding(dp(12), dp(18), dp(12), dp(18));
        emptyResults.setBackground(rounded(panelColor, outline));
        emptyResults.setVisibility(View.GONE);
        devicesColumn.addView(emptyResults);
        buildFocus();
    }

    private void showDeviceFilters() {
        showChoices("Device filter", DEVICE_FILTERS, deviceFilter, index -> {
            deviceFilter = index;
            updateScannerFilter();
        }, this::closeInformation);
    }

    private void updateScannerFilterLabels() {
        thresholdText.setText("Minimum signal  ·  " + threshold + " dBm");
        filterButton.setText(DEVICE_FILTERS[deviceFilter] + "  ›");
        for (int i = 0; i < filterPresets.size(); i++) {
            TextView preset = filterPresets.get(i);
            boolean active = threshold == FILTER_LEVELS[i];
            if (active != preset.isSelected()) activeButton(preset, active);
        }
    }

    private void updateScannerFilter() {
        updateScannerFilterLabels();
        persist();
        invalidateScannerList();
        refresh();
    }

    private void invalidateScannerList() {
        listRendered = 0;
        applyFilterNow = true;
    }

    private ProgressBar meter() {
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgressTintList(ColorStateList.valueOf(accent));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(outline));
        return bar;
    }

    private void buildFocus() {
        LinearLayout root = column();
        root.setPadding(dp(18), dp(10), dp(18), dp(16));
        focusScroll.addView(root);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(action("‹ Scanner", this::closeTarget));
        TextView mark = text("  Target tracking", 14, accent);
        header.addView(mark, new LinearLayout.LayoutParams(0, -2, 1));
        TextView settings = action("⚙", this::openSettings);
        settings.setContentDescription("Settings");
        header.addView(settings);
        root.addView(header);
        gap(root, 8);

        LinearLayout panes = new LinearLayout(this);
        panes.setOrientation(LinearLayout.VERTICAL);
        root.addView(panes);
        LinearLayout signalPanel = column();
        signalPanel.setBackground(rounded(panelColor, outline));
        signalPanel.setPadding(dp(14), dp(11), dp(14), dp(11));
        panes.addView(signalPanel, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout targetHeader = new LinearLayout(this);
        targetHeader.setGravity(Gravity.CENTER_VERTICAL);
        targetTitle = text("", 18, accent);
        targetTitle.setTypeface(Typeface.DEFAULT_BOLD);
        targetHeader.addView(targetTitle, new LinearLayout.LayoutParams(0, -2, 1));
        targetHeader.addView(action("Rename", this::renameTarget));
        signalPanel.addView(targetHeader);
        targetValue = text("", 42, foreground);
        targetValue.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout readout = new LinearLayout(this);
        readout.setGravity(Gravity.CENTER_VERTICAL);
        readout.addView(targetValue, new LinearLayout.LayoutParams(0, -2, 1));
        focusRadar = new FocusRadar(this);
        readout.addView(focusRadar, new LinearLayout.LayoutParams(dp(92), dp(92)));
        signalPanel.addView(readout);
        meterArea = column();
        meterArea.setGravity(Gravity.CENTER_VERTICAL);
        targetMeter = meter();
        meterArea.addView(targetMeter, new LinearLayout.LayoutParams(-1, dp(12)));
        signalScale = new SignalScale(this);
        meterArea.addView(signalScale, new LinearLayout.LayoutParams(-1, -1));
        signalPanel.addView(meterArea, new LinearLayout.LayoutParams(-1, -2));
        targetHint = text("", 13, muted);
        signalPanel.addView(targetHint);
        gap(signalPanel, 8);
        LinearLayout feedback = new LinearLayout(this);
        audioButton = action("Beep off", this::toggleBeep);
        vibrationButton = action("Vibration off", () -> {
            setTrackingVibration(!vibrateEnabled);
            persist();
            refresh();
        });
        feedback.addView(audioButton, focusControlParams(0, 0));
        feedback.addView(vibrationButton, focusControlParams(0, 5));
        signalPanel.addView(feedback);
        gap(signalPanel, 8);
        signalPanel.addView(buildGuidePanel());
        gap(signalPanel, 8);
        history = new HistoryView(this);
        history.setContentDescription("Received signal trace over the last eight seconds");
        signalPanel.addView(history, new LinearLayout.LayoutParams(-1, dp(signalHeight)));
        LinearLayout displayControls = new LinearLayout(this);
        displayButton = action(DISPLAY_STYLES[displayStyle], () -> {
            displayStyle = (displayStyle + 1) % DISPLAY_STYLES.length;
            updateSignalDisplay();
            persist();
        });
        displayControls.addView(displayButton, new LinearLayout.LayoutParams(0, -2, 1));
        resizeDown = action("−", () -> resizeSignal(-HEIGHT_STEP));
        resizeDown.setContentDescription("Reduce signal panel height");
        resizeUp = action("+", () -> resizeSignal(HEIGHT_STEP));
        resizeUp.setContentDescription("Increase signal panel height");
        displayControls.addView(resizeDown, focusControlParams(48, 5));
        displayControls.addView(resizeUp, focusControlParams(48, 5));
        signalPanel.addView(displayControls);
        updateSignalDisplay();
        gap(signalPanel, 6);

        LinearLayout measures = new LinearLayout(this);
        paceButton = action(SPEEDS[speed], () -> {
            speed = (speed + 1) % SPEEDS.length;
            persist();
            refresh();
        });
        paceButton.setContentDescription("Signal smoothing");
        measures.addView(paceButton, focusControlParams(0, 0));
        nearButton = action("Compare Δ", () -> {
            Device device = devices.get(selected);
            if (device == null || SystemClock.elapsedRealtime() - device.seen >= device.timeout(LOSS_MS[lossMode])) return;
            nearMode = !nearMode;
            nearReference = detector.level(WINDOWS[speed]);
            refresh();
        });
        measures.addView(nearButton, focusControlParams(0, 5));
        signalPanel.addView(measures);
    }

    private LinearLayout buildGuidePanel() {
        LinearLayout guide = column();
        guide.setPadding(dp(10), dp(9), dp(10), dp(9));
        guide.setBackground(rounded(plotColor, outline));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        guideIcon = text("", 24, accent);
        guideIcon.setGravity(Gravity.CENTER);
        guideIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        statusRow.addView(guideIcon, new LinearLayout.LayoutParams(dp(45), dp(45)));
        LinearLayout labels = column();
        labels.setPadding(dp(10), 0, 0, 0);
        trendText = text("", 17, foreground);
        trendText.setTypeface(Typeface.DEFAULT_BOLD);
        labels.addView(trendText);
        guidanceText = text("", 13, muted);
        guidanceText.setMinLines(2);
        labels.addView(guidanceText);
        statusRow.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        guide.addView(statusRow);

        sweepSteps = new LinearLayout(this);
        leftStep = guideStep("←  Left");
        rightStep = guideStep("Right  →");
        sweepSteps.addView(leftStep, focusControlParams(0, 0));
        sweepSteps.addView(rightStep, focusControlParams(0, 5));
        sweepSteps.setVisibility(View.GONE);
        guide.addView(sweepSteps);
        comparisonResult = text("", 13, accent);
        comparisonResult.setPadding(dp(4), dp(5), dp(4), 0);
        comparisonResult.setVisibility(View.GONE);
        guide.addView(comparisonResult);
        gap(guide, 6);
        sweepButton = action("Compare left / right", () -> {
            if (detector.sweeping()) detector.cancelSweep();
            else detector.startSweep(SystemClock.elapsedRealtime(), Math.round(devices.get(selected).cadence),
                COMPARE_MS[comparisonMode]);
            refresh();
        });
        guide.addView(sweepButton);
        return guide;
    }

    private TextView guideStep(String label) {
        TextView step = text(label, 13, muted);
        step.setGravity(Gravity.CENTER);
        step.setMinHeight(dp(34));
        step.setTypeface(Typeface.DEFAULT_BOLD);
        step.setBackground(rounded(panelColor, outline));
        return step;
    }

    private void renderGuideStep(TextView step, boolean active) {
        if (active == step.isSelected()) return;
        step.setSelected(active);
        step.setTextColor(active ? background : muted);
        step.setBackground(rounded(active ? accent : panelColor, active ? 0 : outline));
    }

    private void guide(String icon, String title, String instruction, int color) {
        if (!title.contentEquals(trendText.getText())) trendText.setText(title);
        if (!instruction.contentEquals(guidanceText.getText())) guidanceText.setText(instruction);
        if (!icon.contentEquals(guideIcon.getText()) || guideIcon.getCurrentTextColor() != color) {
            guideIcon.setText(icon);
            guideIcon.setTextColor(color);
            guideIcon.setBackground(rounded((color & 0xffffff) | 0x1f000000, color));
        }
    }

    private LinearLayout.LayoutParams focusControlParams(int width, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(width), -2, width == 0 ? 1 : 0);
        params.setMarginStart(dp(margin));
        return params;
    }

    private void openTarget(String address) {
        Device device = devices.get(address);
        if (device == null) return;
        selected = address;
        detector.reset();
        if (!device.recent.isEmpty() && SystemClock.elapsedRealtime() - device.seen < device.timeout(LOSS_MS[lossMode])) {
            long seedAt = device.seen - WINDOWS[speed];
            for (Report report : device.recent) {
                if (report.seen >= seedAt) detector.add(report.seen, report.rssi, WINDOWS[speed]);
            }
        }
        nearMode = hasTargetSignal = lostBefore = false;
        lastBeep = 0;
        refresh();
    }

    private void closeTarget() {
        selected = null;
        detector.reset();
        if (tone != null) tone.stopTone();
        if (vibrator != null) vibrator.cancel();
        listRendered = 0;
        refresh();
    }

    private void refresh() {
        if (radar == null) return;
        long now = SystemClock.elapsedRealtime();
        for (Report report; (report = reports.poll()) != null;) {
            Device device = devices.get(report.address);
            if (device == null) {
                device = new Device(report.address);
                devices.put(report.address, device);
            }
            device.update(report);
            if (report.address.equals(selected)) detector.add(report.seen, report.rssi, WINDOWS[speed]);
        }
        devices.values().removeIf(device -> now - device.seen > 120000 && !device.address.equals(selected));
        boolean live = reader != null && lastUsbMessage != 0 && now - lastUsbMessage < 9000;
        if(!programming && probeStatus!=null && probeStatus.isShown() && probeMessage.isEmpty()) {
            String state=boardStatus();
            if(!state.contentEquals(probeStatus.getText())) probeStatus.setText(state);
        }
        String identity=probeIdentity;
        String detail=attached==null?"":identity.isEmpty()?"USB probe  ·  Firmware not reported":identity;
        if(!detail.contentEquals(moduleLine.getText())) moduleLine.setText(detail);
        moduleLine.setVisibility(attached==null?View.GONE:View.VISIBLE);
        status.setText(live ? "●  LIVE  ·  USB"
            : reader != null && now - usbOpened > 9000 ? "USB connected  ·  no recent data" : connectionStatus);
        status.setTextColor(live ? accent : amber);
        scroll.setVisibility(informationPage == null && selected == null ? View.VISIBLE : View.GONE);
        focusScroll.setVisibility(informationPage == null && selected != null ? View.VISIBLE : View.GONE);
        if (selected != null) {
            refreshTarget(now, live);
            return;
        }
        if (now - listRendered < SCANNER_INTERVALS[scannerRefresh]) return;
        listRendered = now;
        ArrayList<Device> visible = new ArrayList<>();
        int recentCount = 0;
        for (Device device : devices.values()) {
            long maxAge = freshOnly ? device.timeout(LOSS_MS[lossMode]) : DISPLAY_MS;
            if (now - device.seen >= maxAge) continue;
            recentCount++;
            boolean named = aliases.containsKey(device.address);
            boolean matchesCategory = deviceFilter == 0
                || deviceFilter == 1 && !named && device.name.isEmpty() && device.family.equals("-")
                || deviceFilter == 2 && named;
            if (matchesCategory && device.signal >= threshold) visible.add(device);
        }
        Comparator<Device> rank = orderStyle == 0
            ? Comparator.comparingDouble((Device device) -> device.signal).reversed()
            : Comparator.comparingLong((Device device) -> device.seen).reversed();
        visible.sort(rank.thenComparing(device -> device.address));
        String summary = visible.size() == recentCount ? visible.size() + " BLE devices"
            : visible.size() + " of " + recentCount + " BLE devices";
        count.setText(summary + "  ·  " + ORDER_STYLES[orderStyle]);
        radar.update(visible, now, live);
        refreshRows(visible, now);
        applyFilterNow = false;
    }

    private void refreshRows(List<Device> visible, long now) {
        List<String> keys = new ArrayList<>(visible.size());
        for (Device device : visible) keys.add(device.address);
        boolean holdingRows = now < holdRowsUntil && devices.keySet().containsAll(rowKeys);
        if ((!holdingRows || applyFilterNow) && !rowKeys.equals(keys)) {
            rowKeys.clear();
            rowKeys.addAll(keys);
            rowCards.keySet().retainAll(keys);
            list.removeAllViews();
            for (String key : rowKeys) {
                DeviceRow row = rowCards.computeIfAbsent(key, DeviceRow::new);
                list.addView(row);
            }
        }
        for (String key : rowKeys) rowCards.get(key).update(devices.get(key), now);

        boolean empty = rowKeys.isEmpty();
        emptyResults.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) {
            String hint = deviceFilter == 2 ? "No visible devices with saved nicknames."
                : "No devices match this filter. Try a lower minimum signal.";
            if (!hint.contentEquals(emptyResults.getText())) emptyResults.setText(hint);
        }
    }

    private final class DeviceRow extends LinearLayout {
        private final TextView label;
        private final ProgressBar bar;

        DeviceRow(String address) {
            super(RadarActivity.this);
            setOrientation(VERTICAL);
            setBackground(touchSurface(panelColor, outline));
            setPadding(dp(12), dp(8), dp(12), dp(8));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            size.bottomMargin = dp(5);
            setLayoutParams(size);
            label = text("", 15, foreground);
            label.setGravity(Gravity.CENTER_VERTICAL);
            label.setMinHeight(dp(cardStyle == 0 ? 43 : 27));
            addView(label);
            bar = meter();
            addView(bar, new LinearLayout.LayoutParams(-1, dp(8)));
            setOnClickListener(view -> openTarget(address));
        }

        void update(Device device, long now) {
            long age = (now - device.seen) / 1000;
            String alias = aliases.get(device.address);
            String level = Math.round(device.signal) + " dBm";
            int strength = device.strength();
            String description = cardStyle == 0 ? displayName(device) + "   " + strength + "%\n"
                + device.address + "   ·   " + level + "   ·   " + age + " s ago"
                : (alias == null ? device.address : alias + " · …" + device.address.substring(9)) + "   " + level;
            if (!description.contentEquals(label.getText())) label.setText(description);
            int color = now - device.seen < device.timeout(LOSS_MS[lossMode]) ? foreground : muted;
            if (label.getCurrentTextColor() != color) label.setTextColor(color);
            bar.setProgress(strength);
        }
    }

    private void refreshTarget(long now, boolean live) {
        Device device = devices.get(selected);
        if (device == null) return;
        targetTitle.setText(displayName(device) + "  ·  …" + device.address.substring(9));
        paceButton.setText(SPEEDS[speed]);
        String soundLabel = beepEnabled ? "Beep on" : "Beep off";
        if (!soundLabel.contentEquals(audioButton.getText())) audioButton.setText(soundLabel);
        if (audioButton.isSelected() != beepEnabled) activeButton(audioButton, beepEnabled);
        String vibrationLabel = vibrateEnabled ? "Vibration on" : "Vibration off";
        if (!vibrationLabel.contentEquals(vibrationButton.getText())) vibrationButton.setText(vibrationLabel);
        if (vibrationButton.isSelected() != vibrateEnabled) activeButton(vibrationButton, vibrateEnabled);
        if (nearButton.isSelected() != nearMode) activeButton(nearButton, nearMode);
        int timeout = device.timeout(LOSS_MS[lossMode]);
        long elapsed = now - device.seen;
        boolean fresh = live && elapsed < timeout;
        int waitCue = Math.min(timeout * 3 / 4, Math.max(750, Math.round(device.cadence + 250)));
        boolean waiting = fresh && elapsed > waitCue;
        float signal = detector.level(WINDOWS[speed]);
        boolean hasReading = !Float.isNaN(signal);
        String side = detector.sweepMessage(now, trendThreshold);
        boolean comparing = detector.sweeping();
        String sweepLabel = comparing ? "Stop comparison" : "Compare left / right";
        if (!sweepLabel.contentEquals(sweepButton.getText())) sweepButton.setText(sweepLabel);
        sweepSteps.setVisibility(comparing ? View.VISIBLE : View.GONE);
        boolean hasComparison = !comparing && !side.isEmpty();
        comparisonResult.setVisibility(hasComparison ? View.VISIBLE : View.GONE);
        if (hasComparison) {
            String result = "Comparison  ·  " + side;
            if (!result.contentEquals(comparisonResult.getText())) comparisonResult.setText(result);
        }
        int sideHighlight = detector.sweepSide(now);
        renderGuideStep(leftStep, comparing && sideHighlight < 0);
        renderGuideStep(rightStep, comparing && sideHighlight > 0);
        setControl(sweepButton, live && (hasTargetSignal || fresh || detector.sweeping()));
        setControl(nearButton, fresh && hasReading);
        history.update(device.recent, now);
        String age = String.format(Locale.US, "%.1f s ago", elapsed / 1000.0);
        String observation = device.signalSummary(now);
        String metadata = device.advertisementHint();
        if (!metadata.isEmpty()) observation += "\n" + metadata;
        if (!fresh || !hasReading) {
            String missing = !live ? "XIAO offline" : hasTargetSignal ? "Signal lost" : "Acquiring signal";
            String hint = !live ? "Reconnect XIAO via USB."
                : hasTargetSignal ? "Wait for a packet. If none returns, go back to the last good position." : "Waiting for the locked device to advertise.";
            guide(!live || hasTargetSignal ? "!" : "…", missing, hint, amber);
            targetValue.setText("—");
            updateTargetStrength(0);
            focusRadar.update(live, -1, 0, sideHighlight);
            targetHint.setText((hasTargetSignal ? "Last sample " + age : "Target remains locked.")
                + "\n" + observation);
            if (informationPage == null && live && hasTargetSignal && !lostBefore) cue(ToneGenerator.TONE_PROP_NACK, 80, 65);
            lostBefore = hasTargetSignal;
            return;
        }

        lostBefore = false;
        hasTargetSignal = true;
        int strength = LiveDetector.percent(signal, device.strongestConfirmed);
        int closeDelta = nearMode ? Math.round(signal - nearReference) : 0;
        targetValue.setText(strength + "%");
        updateTargetStrength(strength);
        float change = waiting ? 0 : detector.change(WINDOWS[speed]);
        int trend = change >= trendThreshold ? 1 : change <= -trendThreshold ? -1 : 0;
        focusRadar.update(live, strength, trend, sideHighlight);
        if (comparing) {
            guide(sideHighlight < 0 ? "←" : "→", sideHighlight < 0 ? "Sweep left" : "Sweep right",
                "Hold the antenna briefly at this position.", accent);
        } else if (waiting) {
            guide("…", "Waiting for next packet", "Holding the last reading between packets.", amber);
        } else if (trend > 0) {
            guide("↑", "Rising +" + Math.round(change) + " dB", "Continue your last movement and check again.", accent);
        } else if (trend < 0) {
            guide("↓", "Falling " + Math.round(change) + " dB", "Reverse your last movement and compare.", amber);
        } else {
            guide("↔", "Signal steady", "Sweep the antenna a little at a time. Watch which move raises the signal.", accent);
        }
        String detail = Math.round(signal) + " dBm  ·  " + age;
        if (nearMode) {
            detail += String.format(Locale.US, "\n%+d dB from reference  ·  peak %d dBm", closeDelta, Math.round(detector.peak()));
        } else {
            String band = strength >= 88 ? "Very strong" : strength >= 66 ? "Strong"
                : strength >= 36 ? "Moderate" : "Weak";
            detail += "\n" + band + "  ·  peak " + Math.round(detector.peak()) + " dBm";
        }
        targetHint.setText(detail + "\n" + observation);
        if (informationPage == null && !waiting && (beepEnabled || vibrateEnabled)
                && now - lastBeep > 1050 - strength * 8) {
            cue(ToneGenerator.TONE_PROP_BEEP, 50, 22);
            lastBeep = now;
        }
    }

    private void toggleBeep() {
        beepEnabled = !beepEnabled;
        if (!beepEnabled && tone != null) tone.stopTone();
        persist();
        refresh();
    }

    private void setTrackingVibration(boolean checked) {
        vibrateEnabled = checked;
        if (!checked && vibrator != null) vibrator.cancel();
    }

    private boolean vibrate(int durationMs) {
        if (vibrator == null || !vibrator.hasVibrator()) return false;
        vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE));
        return true;
    }

    private void cue(int type, int milliseconds, int pulse) {
        sound(type, milliseconds);
        if (vibrateEnabled) vibrate(pulse);
    }

    private void sound(int type, int milliseconds) {
        if (!beepEnabled) return;
        try {
            if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_MUSIC, VOLUMES[beepVolume]);
            tone.startTone(type, milliseconds);
        } catch (RuntimeException ignored) {
            beepEnabled = false;
            persist();
        }
    }

    private int setting(String key, int defaultValue, int maximum) {
        return Math.max(0, Math.min(maximum, saved.getInt(key, defaultValue)));
    }

    private String displayName(Device device) {
        return aliases.getOrDefault(device.address, device.label());
    }

    private void renameTarget() {
        Device device = devices.get(selected);
        if (device == null) return;
        EditText name = field("Device nickname", aliases.getOrDefault(device.address, ""));
        name.setSingleLine(true);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        LinearLayout body = dialogBody();
        paragraph(body, "BLE address  " + device.address);
        body.addView(name);
        showDialog(new AlertDialog.Builder(dialogContext()).setTitle("Rename device").setView(body)
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Clear nickname", (dialog, which) -> setAlias(device.address, ""))
            .setPositiveButton("Done", (dialog, which) -> setAlias(device.address, name.getText().toString().trim())));
    }

    private void setAlias(String address, String name) {
        if (name.isEmpty()) aliases.remove(address);
        else aliases.put(address, name);
        persist();
        refresh();
    }

    private void resizeSignal(int change) {
        signalHeight = Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, signalHeight + change));
        updateSignalDisplay();
        persist();
    }

    private void updateTargetStrength(int strength) {
        targetMeter.setProgress(strength);
        signalScale.update(strength);
    }

    private void updateSignalDisplay() {
        displayButton.setText(DISPLAY_STYLES[displayStyle]);
        history.setVisibility(displayStyle == 1 ? View.GONE : View.VISIBLE);
        signalScale.setVisibility(displayStyle == 1 ? View.VISIBLE : View.GONE);
        targetMeter.setVisibility(displayStyle == 0 ? View.VISIBLE : View.GONE);
        meterArea.setVisibility(displayStyle == 2 ? View.GONE : View.VISIBLE);
        history.getLayoutParams().height = dp(signalHeight);
        history.requestLayout();
        meterArea.getLayoutParams().height = dp(displayStyle == 1 ? signalHeight : 18);
        meterArea.requestLayout();
        setControl(resizeDown, signalHeight > MIN_HEIGHT);
        setControl(resizeUp, signalHeight < MAX_HEIGHT);
    }

    private void persist() {
        if (autoSave) saveConfiguration();
    }

    private void saveConfiguration() {
        SharedPreferences.Editor editor = saved.edit().putBoolean("autoSave", autoSave)
            .putBoolean("beepEnabled", beepEnabled).putBoolean("vibrateEnabled", vibrateEnabled)
            .putBoolean("freshOnly", freshOnly).putInt("beepVolume", beepVolume)
            .putInt("trackingSpeed", speed).putInt("detectorLossPresetMs", lossMode)
            .putInt("comparisonMode", comparisonMode).putInt("trendThreshold", trendThreshold - 2)
            .putInt("scanThreshold", threshold + 105).putInt("scannerDeviceFilter", deviceFilter)
            .putInt("scannerRefresh", scannerRefresh)
            .putInt("theme", theme).putInt("layout", layout).putInt("cardStyle", cardStyle)
            .putInt("displayStyle", displayStyle).putInt("orderStyle", orderStyle)
            .putInt("signalHeight", signalHeight).putInt("customBase", customBase)
            .putBoolean("customColorsConfigured", customColorsConfigured)
            .putInt("customBackground", customBackground).putInt("customPanel", customPanel)
            .putInt("customAccent", customAccent).putInt("customText", customText);
        for (String key : saved.getAll().keySet()) {
            if (key.startsWith("alias:") && !aliases.containsKey(key.substring(6))) editor.remove(key);
        }
        aliases.forEach((address, name) -> editor.putString("alias:" + address, name));
        editor.apply();
    }

    private void applyPalette() {
        int[] palette = PALETTES[theme == 3 ? customBase : theme];
        background = theme == 3 ? customBackground : palette[0];
        panelColor = theme == 3 ? customPanel : palette[1];
        outline = palette[2];
        accent = theme == 3 ? customAccent : palette[3];
        foreground = theme == 3 ? customText : palette[4];
        muted = palette[5];
        amber = palette[6];
        plotColor = theme == 3 ? background : palette[7];
        getWindow().setStatusBarColor(background);
        getWindow().setNavigationBarColor(background);
        boolean light = isLightPalette();
        getWindow().getDecorView().setSystemUiVisibility(light
            ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
    }

    private boolean isLightPalette() {
        return Color.luminance(background) > 0.45f;
    }

    private Context dialogContext() {
        return new android.view.ContextThemeWrapper(this, isLightPalette()
            ? android.R.style.Theme_Material_Light_Dialog_Alert : android.R.style.Theme_Material_Dialog_Alert);
    }

    private AlertDialog showDialog(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.show();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(rounded(background, outline));
        if (dialog.getButton(AlertDialog.BUTTON_POSITIVE) != null) {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(accent);
        }
        return dialog;
    }

    private LinearLayout dialogBody() {
        LinearLayout body = column();
        body.setPadding(dp(20), dp(10), dp(20), dp(16));
        body.setBackgroundColor(background);
        return body;
    }

    private ScrollView scrollBody(LinearLayout body) {
        ScrollView pane = new ScrollView(this);
        pane.addView(body);
        return pane;
    }

    private void paragraph(LinearLayout body, String value) {
        TextView label = text(value, 14, foreground);
        label.setLineSpacing(dp(3), 1);
        body.addView(label);
        gap(body, 9);
    }

    private interface OptionChange { void accept(int index); }
    private interface ToggleChange { void accept(boolean checked); }

    private ScrollView showInformation(String title, LinearLayout body, Runnable back) {
        if (informationPage != null) pages.removeView(informationPage);
        LinearLayout page = column();
        page.setBackgroundColor(background);
        LinearLayout bar = new LinearLayout(this);
        bar.setPadding(dp(18), dp(10), dp(18), dp(10));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView backButton = action("‹", back);
        backButton.setTextSize(27);
        backButton.setContentDescription("Go back");
        bar.addView(backButton, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView label = text(title, 24, foreground);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setPadding(dp(15), 0, 0, 0);
        bar.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        page.addView(bar);
        View divider = new View(this);
        divider.setBackgroundColor(outline);
        page.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        ScrollView content = scrollBody(body);
        content.setFillViewport(true);
        page.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        informationPage = page;
        informationBack = back;
        pages.addView(page, new FrameLayout.LayoutParams(-1, -1));
        refresh();
        return content;
    }

    private static volatile boolean programming;
    private boolean foregroundActive, checking;
    private TextView probeStatus, checkStatus, checkButton, flashButton, testButton, releaseButton;
    private ProgressBar progress;
    private String probeMessage="";
    private String boardStatus() {
        if(attached==null) return probeMessage.startsWith("Stopped")?probeMessage:"Connect one XIAO via USB OTG and allow access.";
        if(!probeMessage.isEmpty()) return probeMessage;
        return lastUsbMessage>0 && SystemClock.elapsedRealtime()-lastUsbMessage<9000?"USB connected  ·  Receiving data":"USB connected  ·  Ready to check";
    }
    private String updateError;

    private void toolsCard(LinearLayout body) {
        LinearLayout updates=section(body,"Updates & firmware");
        settingsLink(updates,"Flash XIAO","USB OTG",this::showTools);
        settingsLink(updates,"Update AirScanner","v"+AirUpdates.VERSION,this::showUpdate);
    }

    private void boardControls() {
        if(flashButton==null) return;
        boolean enabled=!programming && attached!=null && usb.hasPermission(attached);
        for(TextView b:new TextView[]{flashButton,testButton}) {
            b.setEnabled(enabled);
            b.setAlpha(enabled?1f:0.4f);
        }
        if(!programming) probeStatus.setText(boardStatus());
    }
    private void showTools() {
        LinearLayout body=dialogBody();
        LinearLayout board=section(body,"XIAO ESP32-C3   /   USB OTG");
        probeStatus=text(boardStatus(),15,foreground);
        probeStatus.setPadding(dp(12),dp(12),dp(12),dp(10));
        board.addView(probeStatus);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(accent));
        progress.setVisibility(View.GONE);
        board.addView(progress,new LinearLayout.LayoutParams(-1,dp(12)));
        TextView note=text("AirScanner probe 1.70.1  ·  4 MB\nOffline install · Allow 1–2 minutes. Checking restarts the probe. Flashing replaces all board data.",14,muted);
        note.setPadding(dp(12),dp(10),dp(12),dp(14));
        board.addView(note);
        testButton=action("Check board",()->prepareFlash(false));
        board.addView(testButton);
        gap(board,6);
        flashButton=action("Flash firmware",()->prepareFlash(true));
        activeButton(flashButton,true);
        board.addView(flashButton);
        boardControls();
        settingsLink(body,"Reconnect USB","",()->{if(!programming) findUsb(true);});
        settingsLink(body,"Desktop Web Flasher","",()->openWeb("https://viruskrew.github.io/AirScanner/"));
        showInformation("Flash XIAO",body,()->{
            if(!programming) showSettings();
            else Toast.makeText(this,"Keep the XIAO connected until verification finishes",Toast.LENGTH_SHORT).show();
        });
    }

    private AirUpdates.Release latest,verified;
    private ProgressBar apkProgress;
    private boolean downloading,returnFromInstallerSettings;
    private int downloadPercent;

    private void showUpdate() {
        LinearLayout body=dialogBody();
        LinearLayout app=section(body,"AirScanner   /   Stable channel");
        LinearLayout header=new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12),dp(12),dp(10),dp(14));
        ImageView logo=new ImageView(this);
        logo.setImageResource(getApplicationInfo().icon);
        header.addView(logo,new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout info=column();
        info.setPadding(dp(12),0,0,0);
        TextView version=text("AirScanner "+AirUpdates.VERSION,19,foreground);
        version.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(version);
        info.addView(text("Installed on this phone",13,muted));
        header.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        app.addView(header);
        checkStatus=text("",15,accent);
        checkStatus.setPadding(dp(12),dp(6),dp(12),dp(14));
        app.addView(checkStatus);
        apkProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        apkProgress.setProgressTintList(ColorStateList.valueOf(accent));
        app.addView(apkProgress,new LinearLayout.LayoutParams(-1,dp(12)));
        releaseButton=action("Download update",this::downloadUpdate);
        activeButton(releaseButton,true);
        app.addView(releaseButton);
        gap(app,5);
        checkButton=action("Check for updates",()->checkRelease(true));
        app.addView(checkButton);
        LinearLayout options=section(body,"Preferences");
        toggle(options,"Auto-check for updates",saved.getBoolean("autoCheck",true),value->{
            saved.edit().putBoolean("autoCheck",value).apply();
            if(value) checkRelease(true);
        });
        settingsLink(options,"Release notes","GitHub",()->openWeb(AirUpdates.RELEASES));
        helpCard(body,"✓","Verified updates","Check at launch once a day or manually. AirScanner compares the APK with the release SHA-256, checks the app ID, version and signing certificate, then opens Android for confirmation. Firmware stays unchanged.");
        updateLabels();
        showInformation("Update AirScanner",body,()->{
            if(!downloading) showSettings();
            else Toast.makeText(this,"Finishing update verification…",Toast.LENGTH_SHORT).show();
        });
        if(latest==null && AirUpdates.newer(saved.getString("releaseTag",""))) checkRelease(true);
    }

    private void downloadUpdate() {
        if(programming || checking || downloading || latest==null || !AirUpdates.newer(latest.tag)) return;
        AirUpdates.Release release=latest;
        boolean cached=release==verified && UpdateFile.file(this).exists();
        downloading=true;
        downloadPercent=cached?100:0;
        updateError=null;
        updateLabels();
        new Thread(()->{
            String failure=null;
            try {
                if(!cached) AirUpdates.download(this,release,pct->handler.post(()->{
                    if(isDestroyed()) return;
                    downloadPercent=pct;
                    updateLabels();
                }));
                AirUpdates.verify(this,release,UpdateFile.file(this));
            } catch(SecurityException e) {
                failure="Update blocked. The checksum, version or signature does not match.";
            } catch(Exception e) {
                failure="Could not verify the download. Check your connection and retry.";
            }
            String message=failure;
            handler.post(()->{
                if(isDestroyed()) return;
                downloading=false;
                verified=message==null?release:null;
                updateError=message;
                updateLabels();
                if(verified!=null && foregroundActive) installUpdate();
            });
        },"verified-update").start();
    }

    private void installUpdate() {
        if(verified==null || programming) return;
        try {
            if(!getPackageManager().canRequestPackageInstalls()) {
                new AlertDialog.Builder(this).setTitle("Allow AirScanner updates")
                    .setMessage("Android needs permission to install updates from AirScanner. Allow this source, then return here to confirm the verified update.")
                    .setNegativeButton("Later",null)
                    .setPositiveButton("Open settings",(d,i)->{
                        try {
                            returnFromInstallerSettings=true;
                            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                android.net.Uri.parse("package:"+getPackageName())));
                        } catch(android.content.ActivityNotFoundException e) {
                            returnFromInstallerSettings=false;
                            Toast.makeText(this,"Installer settings unavailable",Toast.LENGTH_LONG).show();
                        }
                    }).show();
                return;
            }
            Intent intent=new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(UpdateFile.uri(this),"application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(intent);
        } catch(RuntimeException e) {
            updateError="Android could not open the package installer.";
            updateLabels();
        }
    }


    private void openWeb(String url) {
        if(programming) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url))); }
        catch(android.content.ActivityNotFoundException e) { Toast.makeText(this,"No browser found",Toast.LENGTH_SHORT).show(); }
    }
    private void updateLabels() {
        if(checkStatus==null) return;
        String tag=saved.getString("releaseTag","");
        boolean available=latest!=null && AirUpdates.newer(tag);
        String label=tag.isEmpty()?"Ready to check for updates":AirUpdates.newer(tag)?"New version available  ·  "+tag:"Up to date  ·  "+tag;
        if(verified!=null && verified==latest) label="SHA-256 and signature verified  ·  "+tag;
        if(updateError!=null) label=updateError;
        if(checking) label="Checking the official release…";
        if(downloading) label=downloadPercent<100?"Downloading  ·  "+downloadPercent+"%":"Verifying SHA-256 and signature…";
        checkStatus.setText(label);
        apkProgress.setVisibility(downloading?View.VISIBLE:View.GONE);
        apkProgress.setProgress(downloadPercent);
        checkButton.setEnabled(!checking && !programming && !downloading);
        releaseButton.setVisibility(available?View.VISIBLE:View.GONE);
        releaseButton.setEnabled(!checking && !programming && !downloading);
        releaseButton.setText(verified!=null && verified==latest?"Install verified update":"Update to "+tag);
    }
    private void checkRelease(boolean manual) {
        if(checking || programming || downloading) return;
        long age=System.currentTimeMillis()-saved.getLong("lastReleaseCheck",0);
        if(!manual && (!saved.getBoolean("autoCheck",true) || (age>=0 && age<86400000L))) return;
        checking=true;
        updateLabels();
        new Thread(()->{
            AirUpdates.Release result=null;
            try {result=AirUpdates.check();} catch(Exception ignored) {}
            final AirUpdates.Release release=result;
            final String tag=result==null?null:result.tag;
            handler.post(()->{
                if(isDestroyed()) return;
                checking=false;
                latest=release;
                verified=null;
                updateError=tag==null?"GitHub unavailable. Check your connection and retry.":null;
                if(tag!=null) {
                    saved.edit().putString("releaseTag",tag).putLong("lastReleaseCheck",System.currentTimeMillis()).apply();
                    if(!manual && saved.getBoolean("autoCheck",true) && AirUpdates.newer(tag) && foregroundActive && !programming && !isFinishing())
                        new AlertDialog.Builder(this).setTitle("AirScanner "+tag)
                            .setMessage("An official update is ready. Verify and install it from AirScanner.")
                            .setPositiveButton("View update",(d,i)->showUpdate())
                            .setNegativeButton("Later",null).show();
                }
                updateLabels();
            });
        },"release-check").start();
    }

    private void prepareFlash(boolean install) {
        if(programming) return;
        UsbDevice board=attached;
        if(board==null || !usb.hasPermission(board)) {
            findUsb(true);
            probeStatus.setText("Connect one XIAO and grant USB access, then try again.");
            return;
        }
        if(!install) {program(board,false);return;}
        new AlertDialog.Builder(this).setTitle("Flash this XIAO?")
            .setMessage("Confirm this is a Seeed Studio XIAO ESP32-C3 (4 MB). All existing firmware, settings and files on the board will be replaced. Keep the phone and cable connected until verification finishes.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Flash XIAO",(d,i)->program(board,true)).show();
    }

    private void program(UsbDevice board,boolean install) {
        if(programming) return;
        if(board!=attached || !usb.hasPermission(board) || usb.getDeviceList().values().stream()
                .filter(b->b.getVendorId()==0x303a && b.getProductId()==0x1001).count()!=1) {
            probeStatus.setText("Connect exactly one XIAO and retry.");
            return;
        }
        programming=true;
        disconnect();
        final Thread old=previousReader;
        testButton.setEnabled(false);
        flashButton.setEnabled(false);
        testButton.setAlpha(0.42f);
        flashButton.setAlpha(0.42f);
        progress.setProgress(0);
        progress.setVisibility(View.VISIBLE);
        probeStatus.setText("Checking bundled firmware…");
        connectionStatus="XIAO maintenance";
        lastUsbMessage=0;
        updateLabels();
        new Thread(()->{
            String result;
            try(java.io.InputStream image=getAssets().open("probe.bin")) {
                if(old!=null) old.join(3000);
                lastUsbMessage=0;
                if(old!=null && old.isAlive()) throw new java.io.IOException("Scanner is busy. Try again.");
                new XiaoFlash(usb,board,(phase,pct)->handler.post(()->{
                    progress.setProgress(pct);
                    probeStatus.setText(phase+"  ·  "+pct+"%");
                })).run(image,install);
                result=install?"Firmware verified  ·  100%":"ESP32-C3  ·  4 MB  ·  Ready";
            } catch(Exception ex) {
                result="Stopped · "+(ex instanceof java.io.IOException?ex.getMessage():"USB error. Reconnect in BOOT mode and retry.");
            }
            final String message=result;
            handler.post(()->{
                programming=false;
                if(isDestroyed()) return;
                probeMessage=message;
                probeStatus.setText(message);
                progress.setVisibility(View.GONE);
                testButton.setEnabled(true);
                flashButton.setEnabled(true);
                testButton.setAlpha(1f);
                flashButton.setAlpha(1f);
                updateLabels();
                if(foregroundActive) findUsb(false);
                boardControls();
                if(!message.startsWith("Stopped")) handler.postDelayed(()->{
                    if(!isDestroyed() && !programming && attached!=null && probeMessage.equals(message)) {
                        probeMessage=message+(lastUsbMessage>0?"\nProbe responding over USB.":"\nWaiting for data. Press RESET if needed.");
                        probeStatus.setText(probeMessage);
                    }
                },5500);
            });
        },"xiao-maintenance").start();
    }


    private void openSettings() {
        settingsPosition = 0;
        showSettings();
    }

    private void closeInformation() {
        pages.removeView(informationPage);
        informationPage = null;
        informationBack = null;
        settingsPane = null;
        listRendered = 0;
        refresh();
    }

    private void rememberSettingsPosition() {
        if (settingsPane != null) settingsPosition = settingsPane.getScrollY();
    }

    private LinearLayout section(LinearLayout body, String title) {
        TextView name = text(title, 14, accent);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setPadding(dp(3), dp(12), dp(3), dp(7));
        body.addView(name);
        LinearLayout card = column();
        card.setPadding(dp(4), dp(4), dp(4), dp(4));
        card.setBackground(rounded(panelColor, outline));
        body.addView(card);
        gap(body, 5);
        return card;
    }

    private void settingsLink(LinearLayout body, String label, String value, Runnable open) {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(dp(13), dp(8), dp(11), dp(8));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setBackground(touchSurface(panelColor, 0));
        LinearLayout.LayoutParams avatar=new LinearLayout.LayoutParams(dp(32),dp(32));
        avatar.rightMargin=dp(10);
        row.addView(badgeFor(label),avatar);
        TextView name = text(label, 15, foreground);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (!value.isEmpty()) {
            TextView current = text(value, 13, muted);
            current.setMaxWidth(dp(126));
            current.setPadding(dp(8), 0, dp(8), 0);
            row.addView(current);
        }
        row.addView(text("›", 24, accent));
        row.setContentDescription(value.isEmpty() ? label : label + ", " + value);
        row.setOnClickListener(view -> {
            rememberSettingsPosition();
            open.run();
        });
        body.addView(row);
    }

    private void option(LinearLayout body, String label, String[] choices, int selected, OptionChange change) {
        settingsLink(body, label, choices[selected], () -> showChoices(label, choices, selected, change, this::showSettings));
    }

    private void showChoices(String title, String[] choices, int selected, OptionChange change, Runnable back) {
        LinearLayout body = dialogBody();
        boolean choosingTheme = choices == THEMES;
        if (choices == DEVICE_FILTERS) paragraph(body,
            "Saved nicknames shows devices you renamed that are visible now and pass the minimum signal filter.");
        for (int i = 0; i < choices.length; i++) {
            final int index = i;
            boolean chosen = i == selected;
            LinearLayout card = new LinearLayout(this);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(16), dp(14), dp(16), dp(14));
            card.setMinimumHeight(dp(65));
            card.setBackground(touchSurface(panelColor, chosen ? accent : outline));
            TextView name = text(choices[i], 17, foreground);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            if (choosingTheme) {
                int[] swatches = i == 3
                    ? new int[]{customBackground, customPanel, customAccent, customText}
                    : new int[]{PALETTES[i][0], PALETTES[i][1], PALETTES[i][3], PALETTES[i][4]};
                for (int color : swatches) {
                    View swatch = new View(this);
                    swatch.setBackground(rounded(color, outline));
                    LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(17), dp(17));
                    size.rightMargin = dp(4);
                    card.addView(swatch, size);
                }
            }
            TextView mark = text(chosen ? "✓" : "", 19, accent);
            mark.setGravity(Gravity.END);
            card.addView(mark, new LinearLayout.LayoutParams(dp(24), -2));
            card.setSelected(chosen);
            card.setContentDescription(choices[i] + (chosen ? ", selected" : ""));
            card.setOnClickListener(view -> {
                change.accept(index);
                persist();
                if (choosingTheme && index == 3) editColors();
                else back.run();
            });
            body.addView(card);
            gap(body, 9);
        }
        showInformation(title, body, back);
    }

    private void toggle(LinearLayout body, String label, boolean enabled, ToggleChange change) {
        Switch control = new Switch(dialogContext());
        control.setText(label);
        control.setTextColor(foreground);
        control.setPadding(dp(13), dp(4), dp(12), dp(4));
        control.setMinHeight(dp(53));
        int[][] state = {{android.R.attr.state_checked}, {}};
        control.setThumbTintList(new ColorStateList(state, new int[]{accent, muted}));
        control.setTrackTintList(new ColorStateList(state, new int[]{
            (accent & 0xffffff) | 0x68000000, outline
        }));
        control.setChecked(enabled);
        control.setOnCheckedChangeListener((view, checked) -> {
            change.accept(checked);
            persist();
            refresh();
        });
        body.addView(control);
    }

    private void showSettings() {
        LinearLayout body = dialogBody();
        toolsCard(body);
        LinearLayout sound = section(body, "Sound & vibration");
        toggle(sound, "Tracking beeps", beepEnabled, checked -> {
            beepEnabled = checked;
            if (!checked && tone != null) tone.stopTone();
        });
        toggle(sound, "Tracking vibration", vibrateEnabled, this::setTrackingVibration);
        sound.addView(action("Test vibration", () -> {
            if (!vibrate(140)) Toast.makeText(this, "Vibration is unavailable on this phone", Toast.LENGTH_SHORT).show();
        }));
        option(sound, "Beep volume", VOLUME_LABELS, beepVolume, index -> {
            beepVolume = index;
            if (tone != null) {
                tone.release();
                tone = null;
            }
        });
        LinearLayout appearance = section(body, "Appearance");
        option(appearance, "Theme", THEMES, theme, index -> {
            if (index == 3 && theme != 3) applyCustomDefaults(theme);
            theme = index;
            rebuildAppearance();
        });
        settingsLink(appearance, "Edit custom colors", "", this::editColors);
        option(appearance, "Home layout", LAYOUTS, layout, index -> {
            layout = index;
            rebuildAppearance();
        });
        option(appearance, "Device cards", CARD_STYLES, cardStyle, index -> {
            cardStyle = index;
            rebuildAppearance();
        });
        option(appearance, "Target display", DISPLAY_STYLES, displayStyle, index -> {
            displayStyle = index;
            updateSignalDisplay();
        });
        LinearLayout tracking = section(body, "Scanning & tracking");
        option(tracking, "Scanner refresh", SCANNER_REFRESH, scannerRefresh, index -> {
            scannerRefresh = index;
            invalidateScannerList();
        });
        option(tracking, "Device order", ORDER_STYLES, orderStyle, index -> {
            orderStyle = index;
            invalidateScannerList();
        });
        toggle(tracking, "Hide stale signals", freshOnly, checked -> {
            freshOnly = checked;
            invalidateScannerList();
        });
        option(tracking, "Signal smoothing", SPEEDS, speed, index -> speed = index);
        option(tracking, "Mark signal lost after", LOSS_LABELS, lossMode, index -> lossMode = index);
        option(tracking, "Left / right comparison", COMPARE_LABELS, comparisonMode, index -> comparisonMode = index);
        option(tracking, "Trend threshold", new String[]{"2 dB", "3 dB", "4 dB", "5 dB", "6 dB"},
            trendThreshold - 2, index -> trendThreshold = index + 2);
        LinearLayout storage = section(body, "Storage");
        toggle(storage, "Autosave settings and nicknames", autoSave, checked -> {
            autoSave = checked;
            saved.edit().putBoolean("autoSave", checked).apply();
        });
        settingsLink(storage, "Save configuration now", "", () -> {
            saveConfiguration();
            Toast.makeText(this, "Configuration saved on this phone", Toast.LENGTH_SHORT).show();
        });
        LinearLayout details = section(body, "AirScanner");
        settingsLink(details, "Help", "", this::showHelp);
        settingsLink(details, "About AcidCookie", "", this::showAbout);
        settingsPane = showInformation("Settings", body, this::closeInformation);
        ScrollView pane = settingsPane;
        pane.post(() -> pane.scrollTo(0, settingsPosition));
    }

    private void rebuildAppearance() {
        applyPalette();
        buildLayout();
        refresh();
    }

    private void applyCustomDefaults(int base) {
        if (customColorsConfigured) return;
        customBase = base;
        int[] palette = PALETTES[base];
        customBackground = palette[0];
        customPanel = palette[1];
        customAccent = palette[3];
        customText = palette[4];
    }

    private EditText field(String hint, String value) {
        EditText input = new EditText(dialogContext());
        input.setTextColor(foreground);
        input.setHintTextColor(muted);
        input.setHint(hint);
        input.setText(value);
        return input;
    }

    private void editColors() {
        LinearLayout body = dialogBody();
        paragraph(body, "Enter six-digit colors such as #74EFC2.");
        LinearLayout editor = section(body, "Custom palette");
        String[] titles = {"Background", "Panels", "Accent", "Text"};
        int[] colors = {customBackground, customPanel, customAccent, customText};
        EditText[] inputs = new EditText[colors.length];
        for (int i = 0; i < colors.length; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), 0, dp(12), 0);
            row.addView(text(titles[i], 15, foreground), new LinearLayout.LayoutParams(0, -2, 1));
            inputs[i] = field(titles[i], String.format(Locale.ROOT, "#%06X", colors[i] & 0xffffff));
            inputs[i].setSingleLine(true);
            inputs[i].setContentDescription(titles[i] + " color");
            row.addView(inputs[i], new LinearLayout.LayoutParams(dp(110), -2));
            editor.addView(row);
        }
        gap(body, 10);
        TextView apply = action("Apply colors", () -> {
            for (int i = 0; i < inputs.length; i++) {
                String value = inputs[i].getText().toString().trim();
                if (!value.matches("#?[0-9a-fA-F]{6}")) {
                    inputs[i].setError("Use six hex digits");
                    inputs[i].requestFocus();
                    return;
                }
                colors[i] = Color.parseColor("#" + value.substring(value.length() - 6));
            }
            customBackground = colors[0];
            customPanel = colors[1];
            customAccent = colors[2];
            customText = colors[3];
            customBase = Color.luminance(customBackground) > 0.45f ? 2 : theme == 1 ? 1 : 0;
            customColorsConfigured = true;
            theme = 3;
            persist();
            getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(body.getWindowToken(), 0);
            rebuildAppearance();
            showSettings();
        });
        activeButton(apply, true);
        body.addView(apply);
        showInformation("Custom colors", body, this::showSettings);
    }

    private LinearLayout infoCard(LinearLayout body) {
        LinearLayout card = column();
        card.setPadding(dp(15), dp(13), dp(15), dp(13));
        card.setBackground(rounded(panelColor, outline));
        body.addView(card);
        gap(body, 9);
        return card;
    }

    private void helpCard(LinearLayout body, String icon, String title, String description) {
        LinearLayout card = infoCard(body);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView emblem = text(icon, 19, accent);
        emblem.setGravity(Gravity.CENTER);
        emblem.setBackground(rounded(plotColor, outline));
        emblem.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(emblem, new LinearLayout.LayoutParams(dp(36), dp(36)));
        TextView label = text(title, 16, foreground);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setPadding(dp(10), 0, 0, 0);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(row);
        gap(card, 7);
        TextView detail = text(description, 14, muted);
        detail.setLineSpacing(dp(3), 1);
        card.addView(detail);
    }

    private void showHelp() {
        LinearLayout body = dialogBody();
        LinearLayout intro = infoCard(body);
        TextView purpose = text("Find hidden BLE devices", 26, foreground);
        purpose.setTypeface(Typeface.DEFAULT_BOLD);
        intro.addView(purpose);
        gap(intro, 6);
        TextView description = text("Scan for Bluetooth Low Energy signals in a room or car, lock onto one device, "
            + "and follow changes as you move the XIAO antenna. A device must be advertising over BLE to appear.", 14, muted);
        description.setLineSpacing(dp(4), 1);
        intro.addView(description);

        helpCard(body, "⌁", "Connect & scan",
            "Connect a Seeed Studio XIAO ESP32-C3 running the AirScanner firmware over USB-C and allow USB access. "
            + "Scanner refresh controls how often the main list updates. XIAO keeps listening between updates.");
        helpCard(body, "↓", "Updates & firmware",
            "Settings → Update AirScanner checks GitHub on launch once a day when enabled. Tap Update to download and verify the APK, then confirm in Android. "
            + "Open Flash XIAO for a Seeed XIAO ESP32-C3 with 4 MB. Connect USB OTG and allow access. The scanner shows the firmware version when reported by the probe. Check board restarts the probe without erasing. "
            + "Flash firmware replaces all board data with the offline image. Keep the app open until verified. "
            + "If interrupted, hold BOOT while reconnecting, release it and retry. The desktop Web Flasher is also available.");
        helpCard(body, "≋", "Filter the list",
            "Weak + strong starts at −105 dBm, Balanced at −90 dBm and Strong only at −65 dBm. "
            + "Use the slider to pick any level between −105 and −50 dBm. −45 dBm is stronger than −75 dBm.");
        helpCard(body, "↔", "Lock a target & follow the guide",
            "Tap a device, then move the antenna in small steps. Rising suggests continuing your last move. "
            + "Falling suggests reversing it. If the signal is steady, try another angle or Compare left / right. A short loss timeout can mark slower devices as lost between packets.");
        helpCard(body, "▥", "Read the signal",
            "The percent shows relative strength. The trace shows the last eight seconds of received RSSI. "
            + "Use − and + to resize it. Compare Δ tracks changes from a reference reading. Walls, orientation "
            + "and reflections can shift RSSI. Radar dot angles are illustrative.");
        helpCard(body, "♪", "Use beeps & vibration",
            "Turn either cue on from a target screen or Settings. Stronger signals make the cues pulse faster. "
            + "The phone’s media volume controls beep loudness. Test vibration plays one pulse.");
        helpCard(body, "✎", "Save device nicknames",
            "Use Rename on a target. Saved nicknames shows the named devices currently visible to the scanner. "
            + "Some devices rotate private BLE addresses and can appear as new. Autosave keeps your settings and "
            + "nicknames on this phone. You can also save them manually in Settings.");
        showInformation("AirScanner Help", body, this::showSettings);
    }

    private TextView centeredText(String value, int size, int color) {
        TextView label = text(value, size, color);
        label.setGravity(Gravity.CENTER);
        return label;
    }

    private void showAbout() {
        LinearLayout body = dialogBody();
        LinearLayout profile = infoCard(body);
        profile.setPadding(dp(18), dp(22), dp(18), dp(19));
        ImageView avatar = new ImageView(this);
        avatar.setContentDescription("AcidCookie GitHub avatar");
        try (java.io.InputStream source = getAssets().open("acidcookie-avatar.png")) {
            avatar.setImageBitmap(BitmapFactory.decodeStream(source));
            avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
            avatar.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline shape) {
                    shape.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            avatar.setClipToOutline(true);
            FrameLayout portrait = new FrameLayout(this);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(plotColor);
            ring.setStroke(dp(2), accent);
            portrait.setBackground(ring);
            portrait.addView(avatar, new FrameLayout.LayoutParams(dp(108), dp(108), Gravity.CENTER));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(122), dp(122));
            size.gravity = Gravity.CENTER_HORIZONTAL;
            profile.addView(portrait, size);
        } catch (java.io.IOException ignored) {}

        String version;
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException impossible) {
            version = "";
        }
        gap(profile, 11);
        TextView name = centeredText("AirScanner", 30, foreground);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        profile.addView(name);
        profile.addView(centeredText(version, 14, muted));
        gap(profile, 7);
        profile.addView(centeredText("Coded By AcidCookie", 16, accent));

        LinearLayout quote = infoCard(body);
        TextView words = centeredText(
            "“Every night my shadow stops at the same door. There was no door in that wall until I gave it a name.”",
            16, foreground);
        words.setLineSpacing(dp(4), 1);
        quote.addView(words);
        body.addView(action("GitHub  ·  viruskrew   ↗", () -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PROFILE)));
            } catch (android.content.ActivityNotFoundException ignored) {
                Toast.makeText(this, PROFILE, Toast.LENGTH_LONG).show();
            }
        }));
        toolsCard(body);
        showInformation("About AcidCookie", body, this::showSettings);
    }

    private void setControl(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.45f);
    }

    private void findUsb(boolean interactive) {
        if (usb == null || programming || isDestroyed()) return;
        if (attached != null && usb.getDeviceList().containsKey(attached.getDeviceName())) return;
        if (attached != null) disconnect();
        for (UsbDevice device : usb.getDeviceList().values()) {
            if (device.getVendorId() != 0x303a || device.getProductId() != 0x1001) continue;
            if (usb.hasPermission(device)) {
                connect(device);
            } else if (requested == null && (interactive || !usbPermissionDenied)) {
                requested = device;
                connectionStatus = "Allow USB access";
                Intent permission = new Intent(PERMISSION).setPackage(getPackageName());
                usb.requestPermission(device, PendingIntent.getBroadcast(this, 0, permission,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            }
            refresh();
            return;
        }
        if (interactive) connectionStatus = "Connect XIAO via USB-C";
        if(!usb.getDeviceList().isEmpty()) connectionStatus="Unsupported USB device";
        boardControls();
    }

    private void disconnect() {
        if (reader != null) {
            reader.interrupt();
            previousReader = reader;
        }
        reader = null;
        attached = null;
        probeIdentity="";
        lastUsbMessage = 0;
        requested = null;
    }

    private void connect(UsbDevice device) {
        if (programming || reader != null || isDestroyed()) return;
        attached = device;
        probeIdentity="";
        boardControls();
        usbOpened = SystemClock.elapsedRealtime();
        connectionStatus = "USB connected  ·  awaiting BLE data";
        Thread previous = previousReader;
        reader = new Thread(() -> {
            try {
                if (previous != null) previous.join();
                if (!Thread.currentThread().isInterrupted()) readUsb(device);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }, "xiao-usb");
        reader.start();
    }

    private void readUsb(UsbDevice device) {
        Thread owner = Thread.currentThread();
        UsbDeviceConnection connection = null;
        UsbInterface data = null;
        UsbInterface control = null;
        boolean claimedData = false, claimedControl = false;
        try {
            UsbEndpoint input = null;
            for (int i = 0; i < device.getInterfaceCount(); i++) {
                UsbInterface candidate = device.getInterface(i);
                if (candidate.getInterfaceClass() == UsbConstants.USB_CLASS_COMM) control = candidate;
                if (candidate.getInterfaceClass() != UsbConstants.USB_CLASS_CDC_DATA) continue;
                for (int j = 0; j < candidate.getEndpointCount(); j++) {
                    UsbEndpoint endpoint = candidate.getEndpoint(j);
                    if (endpoint.getDirection() == UsbConstants.USB_DIR_IN &&
                        endpoint.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        data = candidate;
                        input = endpoint;
                    }
                }
            }
            if (data == null || input == null) throw new IllegalStateException("CDC unavailable");
            connection = usb.openDevice(device);
            if (connection == null) throw new IllegalStateException("USB unavailable");
            if (control != null) claimedControl = connection.claimInterface(control, true);
            claimedData = connection.claimInterface(data, true);
            if (!claimedData) throw new IllegalStateException("CDC unavailable");
            if (claimedControl) {
                byte[] lineCoding = {0, (byte) 0xc2, 1, 0, 0, 0, 8};
                connection.controlTransfer(0x21, 0x20, 0, control.getId(), lineCoding, 7, 500);
                connection.controlTransfer(0x21, 0x22, 3, control.getId(), null, 0, 500);
            }
            byte[] buffer = new byte[4096];
            ByteArrayOutputStream line = new ByteArrayOutputStream(128);
            boolean overflow = false;
            while (!owner.isInterrupted()) {
                int received = connection.bulkTransfer(input, buffer, buffer.length, 400);
                for (int i = 0; i < received; i++) {
                    if (buffer[i] == '\n') {
                        if (!overflow && !owner.isInterrupted()) acceptLine(line.toString(StandardCharsets.US_ASCII.name()).trim());
                        line.reset();
                        overflow = false;
                    } else if (line.size() < 256) line.write(buffer[i]);
                    else overflow = true;
                }
            }
        } catch (Exception error) {
            handler.post(() -> {
                if (reader != owner) return;
                disconnect();
                boardControls();
                connectionStatus = "USB connection failed  ·  tap USB to retry";
            });
        } finally {
            if (connection != null) {
                if (claimedData) connection.releaseInterface(data);
                if (claimedControl) connection.releaseInterface(control);
                connection.close();
            }
        }
    }

    private void acceptLine(String line) {
        if(line.startsWith("AIRSCANNER\t")) {
            String[] fields=line.split("\t",-1);
            if(fields.length==3 && fields[1].matches("[a-zA-Z0-9_.-]{1,40}") &&
                fields[2].matches("[0-9]{1,4}[.][0-9]{1,4}[.][0-9]{1,4}"))
                probeIdentity=fields[1].replace("XIAO_ESP32C3","XIAO ESP32-C3")+"  ·  FW "+fields[2];
            return;
        }
        if (line.equals("RADAR1_READY") || line.equals("RADAR2_READY") || line.equals("BLE_SCAN_START")) {
            lastUsbMessage = SystemClock.elapsedRealtime();
            return;
        }
        boolean metadata = line.startsWith("RADAR2\t");
        boolean current = metadata || line.startsWith("RADAR1\t");
        if (!current && !line.startsWith("BLE,")) return;
        String[] fields = line.split(current ? "\t" : ",", -1);
        if ((metadata ? fields.length != 8 && fields.length != 9 : fields.length != (current ? 6 : 4)) ||
            !fields[2].matches("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}")) return;
        try {
            int rssi = Integer.parseInt(fields[3]);
            if (rssi < -127 || rssi > 20) return;
            String name = current ? decodeName(fields[4]) : "";
            String family = current ? fields[5] : "-";
            if (!family.equals("findmy") && !family.equals("smartthings")) family = "-";
            lastUsbMessage = SystemClock.elapsedRealtime();
            int company = metadata ? Integer.parseInt(fields[6]) : -1;
            int addressType = metadata ? Integer.parseInt(fields[7]) : -1;
            int appearance = metadata && fields.length == 9 ? Integer.parseInt(fields[8]) : 0;
            if (company < -1 || company > 65535 || addressType < -1 || addressType > 255
                    || appearance < 0 || appearance > 65535) return;
            reports.add(new Report(fields[2].toLowerCase(Locale.ROOT), rssi, name, family, company, addressType, appearance));
        } catch (IllegalArgumentException ignored) {}
    }

    private String decodeName(String hex) {
        if (hex.length() > 64 || hex.length() % 2 != 0) return "";
        byte[] name = new byte[hex.length() / 2];
        for (int i = 0; i < name.length; i++) name[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
        return new String(name, StandardCharsets.UTF_8).replaceAll("\\p{C}", "").trim();
    }

    private void drawSweep(Canvas canvas, Paint paint, float x, float y, float size, float angle) {
        paint.setColor(accent);
        for (int step = 0; step < SWEEP_WIDTH; step += 4) {
            paint.setAlpha(5 + step * 2);
            canvas.drawArc(x - size, y - size, x + size, y + size, angle - SWEEP_WIDTH + step, 4.2f, true, paint);
        }
        paint.setAlpha(178);
        double radians = Math.toRadians(angle);
        canvas.drawLine(x, y, x + size * (float) Math.cos(radians), y + size * (float) Math.sin(radians), paint);
        paint.setAlpha(255);
    }

    private final class RadarView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private List<Device> points = new ArrayList<>();
        private long updated;
        private boolean live;

        RadarView(Context context) { super(context); }

        void update(List<Device> points, long now, boolean live) {
            this.points = points;
            this.updated = now;
            this.live = live;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float radius = Math.min(cx, cy) - dp(12);
            paint.setColor(panelColor);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), dp(15), dp(15), paint);
            paint.setColor(outline);
            paint.setStrokeWidth(dp(1));
            paint.setStyle(Paint.Style.STROKE);
            for (int ring = 1; ring <= 4; ring++) canvas.drawCircle(cx, cy, radius * ring / 4f, paint);
            canvas.drawLine(cx - radius, cy, cx + radius, cy, paint);
            canvas.drawLine(cx, cy - radius, cx, cy + radius, paint);
            paint.setStyle(Paint.Style.FILL);
            if (live) {
                float sweep = (SystemClock.elapsedRealtime() % 3600) / 10f;
                drawSweep(canvas, paint, cx, cy, radius, sweep);
                if (isShown()) postInvalidateDelayed(45);
            }
            for (Device device : points) {
                double angle = Math.floorMod(device.address.hashCode(), 360) * Math.PI / 180.0;
                float distance = radius * (1f - 0.85f * device.strength() / 100f);
                float x = cx + distance * (float)Math.cos(angle);
                float y = cy + distance * (float)Math.sin(angle);
                boolean pinned = device.address.equals(selected);
                paint.setColor(pinned ? amber : accent);
                paint.setAlpha(updated - device.seen < FRESH_MS ? 235 : 65);
                canvas.drawCircle(x, y, dp(pinned ? 7 : 4), paint);
                paint.setAlpha(255);
            }
            paint.setColor(muted);
            paint.setTextSize(dp(11));
            canvas.drawText("BLE  /  RSSI", dp(13), dp(21), paint);
            canvas.drawText(live ? "USB LIVE" : "USB", dp(13), getHeight() - dp(12), paint);
        }
    }

    private final class FocusRadar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean connected;
        private int signal = -1, trend, side;

        FocusRadar(Context context) {
            super(context);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void update(boolean connected, int signal, int trend, int side) {
            this.connected = connected;
            this.signal = signal;
            this.trend = trend;
            this.side = side;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float x = getWidth() / 2f, y = getHeight() / 2f;
            float r = Math.min(x, y) - dp(5);
            paint.setColor(outline);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            for (int ring = 1; ring <= 3; ring++) canvas.drawCircle(x, y, r * ring / 3, paint);
            paint.setStyle(Paint.Style.FILL);
            if (connected) {
                float angle = (SystemClock.elapsedRealtime() % 2200) * 360f / 2200;
                drawSweep(canvas, paint, x, y, r, angle);
                if (isShown()) postInvalidateDelayed(48);
            }
            if (side != 0) {
                paint.setColor(accent);
                paint.setAlpha(84);
                canvas.drawArc(x - r, y - r, x + r, y + r, side < 0 ? 139 : -41, 82, true, paint);
                paint.setAlpha(255);
            }
            if (signal >= 0) {
                paint.setColor(trend < 0 ? amber : accent);
                canvas.drawCircle(x, y - r * (0.9f - signal * 0.0075f), dp(3.5f), paint);
            }
        }
    }

    private final class SignalScale extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int strength;

        SignalScale(Context context) {
            super(context);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void update(int value) {
            if (strength == value) return;
            strength = value;
            if (isShown()) invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float width = getWidth();
            float height = getHeight();
            paint.setColor(plotColor);
            canvas.drawRoundRect(0, dp(4), width, height - dp(4), dp(10), dp(10), paint);
            paint.setTypeface(Typeface.MONOSPACE);
            paint.setTextSize(dp(10));
            paint.setColor(muted);
            canvas.drawText("SIGNAL STRENGTH", dp(12), dp(20), paint);
            float slot = (width - dp(24)) / 20f;
            float top = dp(27), bottom = height - dp(24);
            for (int step = 0; step < 20; step++) {
                float x = dp(12) + slot * step;
                float end = x + slot - dp(3);
                if (end <= x) continue;
                paint.setColor(outline);
                canvas.drawRoundRect(x, top, end, bottom, dp(2), dp(2), paint);
                float fill = Math.max(0, Math.min(1, (strength - step * 5) / 5f));
                if (fill <= 0) continue;
                paint.setColor(accent);
                canvas.drawRoundRect(x, top, x + (end - x) * fill, bottom, dp(2), dp(2), paint);
            }
            paint.setColor(muted);
            canvas.drawText("0%", dp(12), height - dp(10), paint);
            canvas.drawText("50%", width / 2f - paint.measureText("50%") / 2f, height - dp(10), paint);
            canvas.drawText("100%", width - dp(12) - paint.measureText("100%"), height - dp(10), paint);
        }
    }

    private final class HistoryView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path trace = new Path(), shade = new Path(), markers = new Path();
        private Iterable<Report> values = java.util.Collections.emptyList();
        private long now;

        HistoryView(Context context) { super(context); }

        void update(Iterable<Report> values, long now) {
            this.values = values;
            this.now = now;
            if (isShown()) invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float left = dp(35), top = dp(22), bottom = getHeight() - dp(19), right = getWidth() - dp(10);
            if (right <= left || bottom <= top) return;
            paint.setColor(plotColor);
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), dp(10), dp(10), paint);
            paint.setTypeface(Typeface.MONOSPACE);
            paint.setTextSize(dp(10));
            paint.setColor(muted);
            canvas.drawText("RSSI / dBm", dp(8), dp(14), paint);
            canvas.drawText("−8 s", left, getHeight() - dp(5), paint);
            canvas.drawText("now", right - dp(18), getHeight() - dp(5), paint);

            int low = -90, high = -45;
            for (Report report : values) {
                if (now - report.seen > 8000) continue;
                low = Math.min(low, Math.floorDiv(report.rssi - 4, 5) * 5);
                high = Math.max(high, -Math.floorDiv(-report.rssi - 4, 5) * 5);
            }
            paint.setStrokeWidth(dp(1));
            for (int i = 0; i <= 8; i++) {
                float x = left + (right - left) * i / 8f;
                paint.setColor(outline);
                canvas.drawLine(x, top, x, bottom, paint);
            }
            for (int i = 0; i <= 3; i++) {
                float y = top + (bottom - top) * i / 3f;
                paint.setColor(outline);
                canvas.drawLine(left, y, right, y, paint);
                paint.setColor(muted);
                canvas.drawText(Integer.toString(Math.round(high - (high - low) * i / 3f)), dp(8), y + dp(3), paint);
            }

            trace.rewind();
            shade.rewind();
            markers.rewind();
            long previousTime = 0;
            float endX = 0, endY = 0;
            for (Report report : values) {
                long age = now - report.seen;
                if (age > 8000) continue;
                float x = right - Math.max(0, age) * (right - left) / 8000f;
                float y = top + (high - report.rssi) * (bottom - top) / (high - low);
                if (previousTime == 0 || report.seen - previousTime >= 2400) {
                    if (previousTime != 0) {
                        shade.lineTo(endX, bottom);
                        shade.close();
                    }
                    trace.moveTo(x, y);
                    shade.moveTo(x, bottom);
                } else {
                    trace.lineTo(x, y);
                }
                shade.lineTo(x, y);
                markers.addCircle(x, y, dp(0.8f), Path.Direction.CW);
                previousTime = report.seen;
                endX = x;
                endY = y;
            }
            if (previousTime == 0) {
                paint.setColor(muted);
                canvas.drawText("Waiting for packets", left + dp(9), top + dp(19), paint);
                return;
            }
            shade.lineTo(endX, bottom);
            shade.close();
            paint.setShader(new LinearGradient(0, top, 0, bottom, (accent & 0xffffff) | 0x34000000,
                accent & 0xffffff, Shader.TileMode.CLAMP));
            canvas.drawPath(shade, paint);
            paint.setShader(null);
            paint.setColor(accent);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.4f));
            canvas.drawPath(trace, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawPath(markers, paint);
            paint.setAlpha(100);
            paint.setStrokeWidth(dp(1));
            canvas.drawLine(endX, top, endX, bottom, paint);
            paint.setAlpha(255);
            canvas.drawCircle(endX, endY, dp(2.5f), paint);
        }
    }
}
