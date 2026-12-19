package com.dera3.security;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int REQUEST_CONTACT = 21;
    private static final int REQUEST_LOCATION = 22;
    private static final int REQUEST_NOTIFICATIONS = 23;
    private static final int MAX_CONTACTS = 10;

    private final int navy = Color.rgb(16, 29, 53);
    private final int blue = Color.rgb(37, 99, 235);
    private final int green = Color.rgb(22, 163, 106);
    private final int red = Color.rgb(220, 53, 69);
    private final int lightBackground = Color.rgb(245, 248, 252);
    private final int gray = Color.rgb(232, 237, 244);
    private final int muted = Color.rgb(103, 116, 138);

    private SecureStore store;
    private JSONObject data;
    private Typeface appTypeface;
    private String lastPersistedData = "{}";
    private boolean storageAvailable = true;
    private FrameLayout root;
    private LinearLayout shell;
    private LinearLayout content;
    private String screen = "home";
    private String language = "ar";
    private boolean darkMode;
    private String pendingContactId;
    private boolean pendingShareIsEmergency;
    private boolean awaitingShareReturn;
    private ArrayList<JSONObject> emergencyQueue;
    private int emergencyIndex;
    private LocationListener locationListener;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        appTypeface = Typeface.createFromAsset(getAssets(), "fonts/Cairo-Variable.ttf");
        store = new SecureStore(this);
        language = store.preference("language", "ar");
        darkMode = "dark".equals(store.preference("appearance", "light"));
        try {
            String saved = store.read();
            data = saved.isEmpty() ? new JSONObject() : new JSONObject(saved);
            lastPersistedData = data.toString();
        } catch (Exception exception) {
            data = new JSONObject();
            storageAvailable = false;
            showStorageError(exception);
        }
        if (state != null) {
            screen = state.getString("screen", "home");
        }
        if (!store.onboardingComplete()) {
            showIntroduction();
        } else {
            showMain();
        }
        if (!storageAvailable) showStorageUnavailableDialog();
        createNotificationChannel();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putString("screen", screen);
        super.onSaveInstanceState(out);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (awaitingShareReturn) {
            awaitingShareReturn = false;
            recordEvent(tx("فتح مشاركة الموقع", "Location share opened"),
                    tx("الإرسال غير مؤكد", "Send not confirmed"));
            if (emergencyQueue != null) {
                promptNextEmergencyContact();
            }
        }
    }

    private void showIntroduction() {
        root = new FrameLayout(this);
        root.setLayoutDirection("ar".equals(language)
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setBackgroundColor(lightBackground);
        LinearLayout page = vertical();
        page.setPadding(dp(24), dp(28), dp(24), dp(24));
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));

        TextView mark = text("⬡", 46, blue, true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(round(navy, 26));
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(dp(82), dp(82));
        markParams.gravity = Gravity.CENTER_HORIZONTAL;
        markParams.topMargin = dp(26);
        page.addView(mark, markParams);

        TextView brand = text("DERA3  |  درع", 27, navy, true);
        brand.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams brandParams = matchWrap();
        brandParams.topMargin = dp(20);
        page.addView(brand, brandParams);

        TextView headline = text(tx("هاتفك. أمانك. حمايتك.", "Your Phone. Your Security. Your Protection."),
                21, blue, true);
        headline.setGravity(Gravity.CENTER);
        headline.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams headlineParams = matchWrap();
        headlineParams.topMargin = dp(12);
        page.addView(headline, headlineParams);

        TextView intro = text(tx(
                "درع يساعدك على مشاركة موقع هاتفك مع أشخاص تثق بهم عند الحاجة. بيانات جهات الاتصال والموقع محفوظة مشفّرة على هذا الجهاز.",
                "DERA3 helps you share your phone's location with people you trust when needed. Contacts and location are encrypted on this device."),
                15, muted, false);
        intro.setGravity(Gravity.CENTER);
        intro.setLineSpacing(dp(5), 1f);
        LinearLayout.LayoutParams introParams = matchWrap();
        introParams.topMargin = dp(20);
        page.addView(intro, introParams);

        LinearLayout explainer = card();
        explainer.setOrientation(LinearLayout.VERTICAL);
        explainer.setPadding(dp(18), dp(6), dp(18), dp(6));
        page.addView(explainer, params(-1, -2, 0, 0, 0, 18));
        addExplanationRow(explainer, "01", tx("أضف حتى 10 جهات موثوقة", "Add up to 10 trusted contacts"));
        addExplanationRow(explainer, "02", tx("حدّد الموقع عند الحاجة", "Get your location when needed"));
        addExplanationRow(explainer, "03", tx("راجع الرسالة وأرسلها بنفسك", "Review and send the message yourself"));

        TextView limit = text(tx(
                "تنبيه: لا يستطيع تطبيق عادي مراقبة رمز قفل الشاشة أو منع إطفاء الهاتف. مشاركة واتساب تتطلب تأكيدك ولا تُرسل بصمت.",
                "Note: Regular apps cannot monitor lock-screen attempts or block phone shutdown. WhatsApp sharing requires your confirmation and is never silent."),
                13, muted, false);
        limit.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams limitParams = matchWrap();
        limitParams.topMargin = dp(14);
        page.addView(limit, limitParams);

        View spacer = new View(this);
        page.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1));
        TextView continueButton = button(tx("متابعة", "Continue"), blue, Color.WHITE);
        page.addView(continueButton, params(-1, 54, 0, 18, 0, 0));
        continueButton.setOnClickListener(v -> {
            try {
                store.setOnboardingComplete();
                showMain();
                showPermissionPrimer();
            } catch (Exception exception) {
                showStorageError(exception);
            }
        });
        setContentView(root);
    }

    private void addExplanationRow(LinearLayout parent, String number, String title) {
        LinearLayout row = horizontal();
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge = text(number, 13, blue, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(round(Color.rgb(235, 242, 255), 12));
        row.addView(badge, params(38, 38, 0, 10, 0, 10));
        TextView label = text(title, 15, navy, true);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
        labelParams.setMargins(dp(12), dp(10), 0, dp(10));
        row.addView(label, labelParams);
        parent.addView(row, matchWrap());
    }

    private void showPermissionPrimer() {
        new AlertDialog.Builder(this)
                .setTitle(tx("قبل تفعيل الميزات", "Before enabling features"))
                .setMessage(tx(
                        "الموقع الدقيق: نطلبه فقط عند تحديث موقعك أو مشاركته. جهات الاتصال: تختار جهة واحدة عبر منتقي أندرويد دون قراءة دفتر العناوين كاملًا. الإشعارات اختيارية لتنبيهات التطبيق فقط؛ لا ترصد محاولات فتح الهاتف.",
                        "Precise location: requested only when updating or sharing your location. Contacts: choose one contact using Android's picker; the full address book is not read. Notifications are optional app alerts only and do not detect phone unlock attempts."))
                .setNegativeButton(tx("لاحقًا", "Later"), null)
                .setPositiveButton(tx("فهمت", "Understood"), (dialog, which) -> {
                    if (Build.VERSION.SDK_INT >= 33
                            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                                REQUEST_NOTIFICATIONS);
                    }
                })
                .show();
    }

    private void showMain() {
        root = new FrameLayout(this);
        root.setLayoutDirection("ar".equals(language)
                ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setBackgroundColor(background());
        shell = vertical();
        root.addView(shell, new FrameLayout.LayoutParams(-1, -1));
        content = vertical();
        shell.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        renderScreen();
        shell.addView(buildBottomNavigation(), new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 26) {
            getWindow().setNavigationBarColor(darkMode ? Color.rgb(14, 22, 37) : lightBackground);
        }
    }

    private void renderScreen() {
        if (content == null) return;
        content.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout page = vertical();
        page.setPadding(dp(18), dp(14), dp(18), dp(22));
        scroll.addView(page);
        if ("settings".equals(screen)) {
            renderSettings(page);
        } else {
            renderHome(page);
        }
    }

    private void renderHome(LinearLayout page) {
        LinearLayout top = horizontal();
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView shield = text("⬡", 23, Color.WHITE, true);
        shield.setGravity(Gravity.CENTER);
        shield.setBackground(round(navy, 15));
        top.addView(shield, params(48, 48, 0, 2, 0, 0));
        LinearLayout titleBlock = vertical();
        TextView title = text("DERA3  |  درع", 19, foreground(), true);
        TextView subtitle = text(tx("نظام حماية الهاتف", "Smartphone Protection System"),
                12, muted, false);
        titleBlock.addView(title);
        titleBlock.addView(subtitle);
        LinearLayout.LayoutParams titleBlockParams = new LinearLayout.LayoutParams(0, -2, 1);
        titleBlockParams.setMargins(dp(12), 0, 0, 0);
        top.addView(titleBlock, titleBlockParams);
        page.addView(top, matchWrap());

        LinearLayout status = card();
        status.setOrientation(LinearLayout.VERTICAL);
        status.setPadding(dp(16), dp(14), dp(16), dp(14));
        page.addView(status, params(-1, -2, 0, 16, 0, 0));
        TextView statusHeading = text("●  " + tx("المشاركة عند الطلب متاحة", "On-demand sharing ready"),
                14, green, true);
        status.addView(statusHeading);
        TextView statusNote = text(tx(
                "اكتشاف محاولات فتح الهاتف أو منع إطفائه غير متاح للتطبيقات العادية.",
                "Detecting unlock attempts or preventing shutdown is unavailable to regular apps."),
                12, muted, false);
        statusNote.setLineSpacing(dp(3), 1f);
        status.addView(statusNote, params(-1, -2, 0, 7, 0, 0));

        LinearLayout section = horizontal();
        section.setGravity(Gravity.CENTER_VERTICAL);
        TextView sectionTitle = text(tx("جهات الطوارئ الموثوقة", "Trusted Emergency Contacts"),
                17, foreground(), true);
        section.addView(sectionTitle, new LinearLayout.LayoutParams(0, -2, 1));
        TextView count = text(contactCount() + " / " + MAX_CONTACTS, 12, blue, true);
        count.setBackground(round(Color.rgb(235, 242, 255), 14));
        count.setPadding(dp(10), dp(6), dp(10), dp(6));
        section.addView(count);
        page.addView(section, params(-1, -2, 0, 20, 0, 9));

        JSONArray contacts = contacts();
        for (int i = 0; i < MAX_CONTACTS; i++) {
            JSONObject contact = i < contacts.length() ? contacts.optJSONObject(i) : null;
            if (contact == null) {
                renderEmptySlot(page, i);
            } else {
                renderContact(page, contact);
            }
        }

        TextView emergency = button(tx("إعداد تنبيه طارئ", "Prepare emergency alert"),
                red, Color.WHITE);
        page.addView(emergency, params(-1, 50, 0, 14, 0, 0));
        emergency.setOnClickListener(v -> beginEmergencySharing());

        renderLocationCard(page);

        LinearLayout links = horizontal();
        TextView history = button(tx("سجل النشاط", "Activity history"), background(),
                blue);
        history.setBackground(round(grayColor(), 14));
        history.setOnClickListener(v -> showActivityLog());
        links.addView(history, new LinearLayout.LayoutParams(0, dp(46), 1));
        TextView permission = button(tx("الأذونات", "Permissions"), background(), blue);
        permission.setBackground(round(grayColor(), 14));
        permission.setOnClickListener(v -> showPermissionPrimer());
        LinearLayout.LayoutParams permissionParams = new LinearLayout.LayoutParams(0, dp(46), 1);
        permissionParams.setMargins(dp(9), 0, 0, 0);
        links.addView(permission, permissionParams);
        page.addView(links, params(-1, -2, 0, 12, 0, 0));
    }

    private void renderEmptySlot(LinearLayout page, int number) {
        LinearLayout slot = card();
        slot.setGravity(Gravity.CENTER_VERTICAL);
        slot.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams slotParams = params(-1, 68, 0, 0, 0, 8);
        page.addView(slot, slotParams);
        TextView icon = text("＋", 21, blue, true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(round(Color.rgb(235, 242, 255), 15));
        slot.addView(icon, params(42, 42, 0, 0, 0, 0));
        TextView label = text(tx("جهة موثوقة ", "Trusted contact ") + (number + 1),
                14, muted, false);
        slot.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        TextView add = text(tx("إضافة", "Add"), 13, blue, true);
        slot.addView(add);
        slot.setOnClickListener(v -> showAddContactOptions());
    }

    private void renderContact(LinearLayout page, JSONObject contact) {
        LinearLayout card = card();
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(10));
        page.addView(card, params(-1, -2, 0, 0, 0, 8));

        LinearLayout row = horizontal();
        row.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(row, matchWrap());
        TextView avatar = text(initials(contact.optString("name", "?")), 17, blue, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(round(Color.rgb(235, 242, 255), 18));
        row.addView(avatar, params(44, 44, 0, 0, 0, 0));
        LinearLayout identity = vertical();
        identity.addView(text(contact.optString("name"), 15, foreground(), true));
        identity.addView(text(contact.optString("phone"), 12, muted, false));
        row.addView(identity, new LinearLayout.LayoutParams(0, -2, 1));
        TextView whatsapp = text(tx("رابط واتساب", "WhatsApp link"), 10, green, true);
        whatsapp.setGravity(Gravity.CENTER);
        whatsapp.setBackground(round(Color.rgb(232, 248, 240), 12));
        whatsapp.setPadding(dp(7), dp(6), dp(7), dp(6));
        row.addView(whatsapp);

        LinearLayout actions = horizontal();
        TextView share = button(tx("مشاركة الموقع", "Share location"), blue, Color.WHITE);
        actions.addView(share, new LinearLayout.LayoutParams(0, dp(40), 1));
        share.setOnClickListener(v -> shareWithContact(contact, false));
        TextView edit = button(tx("تعديل", "Edit"), background(), blue);
        edit.setBackground(round(grayColor(), 12));
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(dp(70), dp(40));
        editParams.setMargins(dp(8), 0, 0, 0);
        actions.addView(edit, editParams);
        edit.setOnClickListener(v -> showContactEditor(contact));
        TextView delete = button("×", background(), red);
        delete.setBackground(round(grayColor(), 12));
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(dp(42), dp(40));
        deleteParams.setMargins(dp(8), 0, 0, 0);
        actions.addView(delete, deleteParams);
        delete.setOnClickListener(v -> confirmDelete(contact));
        card.addView(actions, params(-1, -2, 0, 10, 0, 0));
    }

    private void renderLocationCard(LinearLayout page) {
        LinearLayout card = card();
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(15), dp(13), dp(15), dp(13));
        page.addView(card, params(-1, -2, 0, 16, 0, 0));
        JSONObject location = data.optJSONObject("location");
        card.addView(text(tx("آخر موقع محفوظ", "Last saved location"), 15, foreground(), true));
        String details;
        if (location == null) {
            details = tx("لم يُسجّل موقع بعد. لا يتم إنشاء إحداثيات افتراضية.",
                    "No location saved yet. Coordinates are never fabricated.");
        } else {
            details = tx("آخر موقع معروف — ", "Last known location — ")
                    + location.optString("latitude") + ", " + location.optString("longitude")
                    + "\n" + tx("الدقة: ", "Accuracy: ")
                    + (location.optInt("accuracy", -1) < 0 ? tx("غير معروفة", "Unknown")
                    : location.optInt("accuracy") + " m")
                    + "  ·  " + location.optString("timeLabel", "");
        }
        TextView body = text(details, 12, muted, false);
        body.setLineSpacing(dp(3), 1f);
        card.addView(body, params(-1, -2, 0, 6, 0, 0));
        TextView refresh = button(tx("تحديث الموقع الآن", "Update location now"), blue,
                Color.WHITE);
        card.addView(refresh, params(-1, 42, 0, 10, 0, 0));
        refresh.setOnClickListener(v -> requestLocation(null, false));
    }

    private void renderSettings(LinearLayout page) {
        page.addView(text(tx("الإعدادات", "Settings"), 25, foreground(), true));
        page.addView(text(tx("تحكّم واضح في الأذونات والخصوصية", "Clear control over permissions and privacy"),
                13, muted, false), params(-1, -2, 0, 4, 0, 16));

        addSettingsHeader(page, tx("الحماية", "Protection"));
        addSettingsCard(page, tx("حالة الحماية", "Protection status"),
                tx("مشاركة الموقع تعمل عند طلبك. رصد محاولات رمز القفل ومنع الإطفاء غير مدعومين.",
                        "Location sharing works on demand. Lock-attempt monitoring and shutdown blocking are not supported."),
                tx("غير متاح", "Not available"), red);
        addSettingsAction(page, tx("شرح إعداد الحماية", "Protection setup guide"),
                tx("عرض الأذونات والحدود التقنية", "Review permissions and technical limits"),
                this::showPermissionPrimer);

        addSettingsHeader(page, tx("الموقع", "Location"));
        boolean granted = hasLocationPermission();
        addSettingsCard(page, tx("إذن الموقع الدقيق", "Precise location permission"),
                granted ? tx("ممنوح أثناء استخدام التطبيق", "Granted while using the app")
                        : tx("غير ممنوح — يُطلب عند الاستخدام فقط", "Not granted — requested only when needed"),
                granted ? tx("مفعّل", "Granted") : tx("غير مفعّل", "Not granted"),
                granted ? green : muted);
        addSettingsAction(page, tx("إدارة إذن الموقع", "Manage location permission"),
                tx("لن يُطلب موقع الخلفية", "Background location is not requested"),
                this::explainAndRequestLocation);
        addSettingsAction(page, tx("حالة الاتصال و GPS", "Network and GPS status"),
                tx(isOnline() ? "الاتصال بالإنترنت متاح" : "لا يوجد اتصال بالإنترنت",
                        isOnline() ? "Internet connection available" : "No internet connection"),
                this::showNetworkStatus);

        addSettingsHeader(page, tx("الإشعارات", "Notifications"));
        addSettingsAction(page, tx("إشعارات التطبيق", "App notifications"),
                tx(notificationsEnabled() ? "مفعّلة لتأكيد تحديث الموقع" : "متوقفة",
                        notificationsEnabled() ? "Enabled for location update confirmations" : "Disabled"),
                this::requestNotifications);

        addSettingsHeader(page, tx("التطبيق", "Application"));
        addSettingsAction(page, tx("اللغة / Language", "Language"),
                tx("العربية", "English"), this::toggleLanguage);
        addSettingsAction(page, tx("المظهر", "Appearance"),
                tx(darkMode ? "داكن" : "فاتح", darkMode ? "Dark" : "Light"),
                this::toggleAppearance);
        addSettingsAction(page, tx("الخصوصية", "Privacy"),
                tx("تخزين مشفّر محليًا، ومشاركة بموافقتك", "Encrypted local storage; sharing only with consent"),
                this::showPrivacy);
        addSettingsAction(page, tx("حول التطبيق", "About DERA3"),
                "DERA3  ·  1.0.0", this::showAbout);
    }

    private void addSettingsHeader(LinearLayout page, String title) {
        page.addView(text(title, 16, blue, true), params(-1, -2, 0, 19, 0, 7));
    }

    private void addSettingsCard(LinearLayout page, String title, String detail,
                                 String badgeText, int badgeColor) {
        LinearLayout card = card();
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        page.addView(card, params(-1, -2, 0, 0, 0, 8));
        LinearLayout texts = vertical();
        texts.addView(text(title, 14, foreground(), true));
        TextView secondary = text(detail, 12, muted, false);
        secondary.setLineSpacing(dp(3), 1f);
        texts.addView(secondary, params(-1, -2, 0, 4, 0, 0));
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = text(badgeText, 11, badgeColor, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(round(lightBackground, 12));
        badge.setPadding(dp(8), dp(7), dp(8), dp(7));
        card.addView(badge, params(-2, -2, 8, 0, 0, 0));
    }

    private void addSettingsAction(LinearLayout page, String title, String detail,
                                   Runnable action) {
        LinearLayout card = card();
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        page.addView(card, params(-1, -2, 0, 0, 0, 8));
        LinearLayout texts = vertical();
        texts.addView(text(title, 14, foreground(), true));
        texts.addView(text(detail, 12, muted, false), params(-1, -2, 0, 4, 0, 0));
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(text("›", 24, blue, true));
        card.setOnClickListener(v -> action.run());
    }

    private View buildBottomNavigation() {
        LinearLayout bar = horizontal();
        bar.setGravity(Gravity.CENTER);
        bar.setBackgroundColor(surface());
        bar.setElevation(dp(9));
        addNavItem(bar, "⌂", tx("الرئيسية", "Home"), "home");
        addNavItem(bar, "⚙", tx("الإعدادات", "Settings"), "settings");
        return bar;
    }

    private void addNavItem(LinearLayout bar, String icon, String label, String destination) {
        LinearLayout item = vertical();
        item.setGravity(Gravity.CENTER);
        item.setPadding(0, dp(8), 0, dp(7));
        int color = screen.equals(destination) ? blue : muted;
        item.addView(text(icon, 22, color, true));
        item.addView(text(label, 11, color, true));
        bar.addView(item, new LinearLayout.LayoutParams(0, dp(58), 1));
        item.setOnClickListener(v -> {
            screen = destination;
            renderScreen();
            shell.removeViewAt(shell.getChildCount() - 1);
            shell.addView(buildBottomNavigation(), new LinearLayout.LayoutParams(-1, -2));
        });
    }

    private void showAddContactOptions() {
        new AlertDialog.Builder(this)
                .setTitle(tx("إضافة جهة موثوقة", "Add trusted contact"))
                .setItems(new String[]{tx("اختيار من جهات الاتصال", "Choose from contacts"),
                        tx("إدخال يدوي", "Enter manually")}, (dialog, which) -> {
                    if (which == 0) {
                        openContactPicker();
                    } else {
                        showContactEditor(null);
                    }
                }).show();
    }

    private void openContactPicker() {
        if (contactCount() >= MAX_CONTACTS) {
            toast(tx("وصلت إلى الحد الأقصى: 10 جهات.", "Maximum of 10 contacts reached."));
            return;
        }
        Intent pick = new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
        try {
            startActivityForResult(pick, REQUEST_CONTACT);
        } catch (Exception exception) {
            toast(tx("تعذّر فتح منتقي جهات الاتصال.", "Could not open the contact picker."));
        }
    }

    private void showContactEditor(JSONObject existing) {
        boolean editing = existing != null;
        if (!editing && contactCount() >= MAX_CONTACTS) {
            toast(tx("وصلت إلى الحد الأقصى: 10 جهات.", "Maximum of 10 contacts reached."));
            return;
        }
        LinearLayout fields = vertical();
        fields.setPadding(dp(20), dp(10), dp(20), 0);
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setTypeface(appTypeface);
        name.setHint(tx("الاسم", "Name"));
        name.setText(editing ? existing.optString("name") : "");
        fields.addView(name);
        EditText phone = new EditText(this);
        phone.setSingleLine(true);
        phone.setTypeface(appTypeface);
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        phone.setHint(tx("رقم الهاتف مع رمز الدولة", "Phone number with country code"));
        phone.setText(editing ? existing.optString("phone") : "");
        fields.addView(phone);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(editing ? tx("تعديل جهة الاتصال", "Edit contact")
                        : tx("إضافة جهة موثوقة", "Add trusted contact"))
                .setView(fields)
                .setNegativeButton(tx("إلغاء", "Cancel"), null)
                .setPositiveButton(tx("حفظ", "Save"), null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String contactName = name.getText().toString().trim();
                    String contactPhone = normalizePhone(phone.getText().toString());
                    if (contactName.isEmpty() || !validPhone(contactPhone)) {
                        toast(tx("أدخل اسمًا ورقمًا صحيحًا مع رمز الدولة.",
                                "Enter a name and a valid phone number with country code."));
                        return;
                    }
                    if (isDuplicate(contactPhone,
                            editing ? existing.optString("id") : null)) {
                        toast(tx("هذا الرقم مسجّل بالفعل.", "This number is already registered."));
                        return;
                    }
                    try {
                        if (editing) {
                            existing.put("name", contactName);
                            existing.put("phone", contactPhone);
                        } else {
                            JSONObject contact = new JSONObject();
                            contact.put("id", Long.toString(System.currentTimeMillis()));
                            contact.put("name", contactName);
                            contact.put("phone", contactPhone);
                            contacts().put(contact);
                        }
                    } catch (JSONException exception) {
                        showStorageError(exception);
                        return;
                    }
                    if (!saveData()) return;
                    dialog.dismiss();
                    renderScreen();
                }));
        dialog.show();
    }

    private void confirmDelete(JSONObject contact) {
        new AlertDialog.Builder(this)
                .setTitle(tx("حذف جهة الاتصال؟", "Delete contact?"))
                .setMessage(contact.optString("name"))
                .setNegativeButton(tx("إلغاء", "Cancel"), null)
                .setPositiveButton(tx("حذف", "Delete"), (dialog, which) -> {
                    JSONArray old = contacts();
                    JSONArray updated = new JSONArray();
                    for (int i = 0; i < old.length(); i++) {
                        JSONObject item = old.optJSONObject(i);
                        if (item != null && !item.optString("id").equals(contact.optString("id"))) {
                            updated.put(item);
                        }
                    }
                    try {
                        data.put("contacts", updated);
                    } catch (JSONException exception) {
                        showStorageError(exception);
                        return;
                    }
                    if (!saveData()) return;
                    renderScreen();
                }).show();
    }

    private void shareWithContact(JSONObject contact, boolean emergency) {
        pendingContactId = contact.optString("id");
        pendingShareIsEmergency = emergency;
        if (!hasLocationPermission()) {
            explainAndRequestLocation();
            return;
        }
        requestLocation(contact, emergency);
    }

    private void explainAndRequestLocation() {
        new AlertDialog.Builder(this)
                .setTitle(tx("إذن الموقع الدقيق", "Precise location permission"))
                .setMessage(tx(
                        "نحتاج الموقع فقط عندما تطلب تحديثه أو مشاركته. لا نجمع موقعًا في الخلفية، ويمكنك الرفض والمتابعة دون مشاركة.",
                        "Location is used only when you request an update or sharing. We do not collect it in the background. You may deny permission and continue without sharing."))
                .setNegativeButton(tx("ليس الآن", "Not now"), null)
                .setPositiveButton(tx("متابعة", "Continue"), (dialog, which) -> requestPermissions(
                        new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION}, REQUEST_LOCATION))
                .show();
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestLocation(JSONObject contact, boolean emergency) {
        if (!hasLocationPermission()) {
            explainAndRequestLocation();
            return;
        }
        handler.removeCallbacksAndMessages(null);
        LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (manager == null) {
            showLastKnownLocation(contact, emergency);
            return;
        }
        try {
            toast(tx("جارٍ تحديد الموقع…", "Getting your location…"));
            boolean provider = false;
            LocationListener listener = getLocationListener(contact, emergency);
            boolean fineLocation = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;
            if (fineLocation && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0, 0,
                        listener, Looper.getMainLooper());
                provider = true;
            }
            if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 0, 0,
                        listener, Looper.getMainLooper());
                provider = true;
            }
            if (!provider) {
                showLastKnownLocation(contact, emergency);
                return;
            }
            handler.postDelayed(() -> showLastKnownLocation(contact, emergency), 12_000L);
        } catch (SecurityException exception) {
            explainAndRequestLocation();
        } catch (Exception exception) {
            toast(tx("تعذّر تحديث الموقع. تحقق من إعدادات GPS.", "Could not update location. Check GPS settings."));
            if (contact != null) showLastKnownLocation(contact, emergency);
        }
    }

    private LocationListener getLocationListener(JSONObject contact, boolean emergency) {
        if (locationListener != null) {
            removeLocationUpdates();
        }
        locationListener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                removeLocationUpdates();
                handler.removeCallbacksAndMessages(null);
                boolean previousFix = System.currentTimeMillis() - location.getTime() > 15_000L;
                if (!saveLocation(location, previousFix)) return;
                if (contact != null) {
                    JSONObject fresh = findContact(contact.optString("id"));
                    if (fresh != null) launchWhatsApp(fresh, emergency, location, previousFix);
                } else {
                    renderScreen();
                    toast(previousFix
                            ? tx("حُفظ آخر موقع معروف، وليس موقعًا حاليًا.",
                            "Saved last known location, not a current fix.")
                            : tx("تم تحديث الموقع.", "Location updated."));
                }
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }
        };
        return locationListener;
    }

    private void showLastKnownLocation(JSONObject contact, boolean emergency) {
        removeLocationUpdates();
        LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
        Location last = null;
        try {
            if (manager != null && hasLocationPermission()) last = bestLastKnown(manager);
        } catch (SecurityException ignored) {
            explainAndRequestLocation();
            return;
        }
        if (last == null) {
            recordEvent(tx("تعذّر تحديد الموقع", "Location unavailable"),
                    tx("فشل: لا يوجد موقع حالي أو محفوظ", "Failed: no current or saved location"));
            if (contact != null) {
                toast(tx("لا يتوفر موقع حالي أو محفوظ. شغّل GPS ثم أعد المحاولة.",
                        "No current or saved location is available. Enable GPS and retry."));
            } else {
                toast(tx("لا يتوفر موقع حالي أو محفوظ.", "No current or saved location is available."));
            }
            return;
        }
        if (!saveLocation(last, true)) return;
        if (contact != null) {
            JSONObject fresh = findContact(contact.optString("id"));
            if (fresh != null) launchWhatsApp(fresh, emergency, last, true);
        } else {
            renderScreen();
            toast(tx("عُرض آخر موقع معروف، وليس موقعًا حاليًا.", "Showing last known location, not a current fix."));
        }
    }

    private Location bestLastKnown(LocationManager manager) {
        Location best = null;
        boolean fineLocation = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        String[] providers = fineLocation
                ? new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}
                : new String[]{LocationManager.NETWORK_PROVIDER};
        for (String provider : providers) {
            try {
                Location candidate = manager.getLastKnownLocation(provider);
                if (candidate != null && (best == null || candidate.getTime() > best.getTime())) {
                    best = candidate;
                }
            } catch (SecurityException ignored) {
                return best;
            } catch (IllegalArgumentException ignored) {
                // Provider is not available on this device.
            }
        }
        return best;
    }

    private void removeLocationUpdates() {
        if (locationListener != null) {
            try {
                LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
                if (manager != null) manager.removeUpdates(locationListener);
            } catch (SecurityException ignored) {
                // Permission may have been revoked while the request was active.
            }
            locationListener = null;
        }
    }

    private boolean saveLocation(Location location, boolean lastKnown) {
        try {
            JSONObject saved = new JSONObject();
            saved.put("latitude", location.getLatitude());
            saved.put("longitude", location.getLongitude());
            saved.put("accuracy", location.hasAccuracy() ? Math.round(location.getAccuracy()) : -1);
            saved.put("time", location.getTime());
            saved.put("timeLabel", DateFormat.getDateTimeInstance(
                    DateFormat.SHORT, DateFormat.SHORT).format(new Date(location.getTime())));
            saved.put("lastKnown", lastKnown);
            data.put("location", saved);
            if (!saveData()) return false;
            recordEvent(tx(lastKnown ? "استخدام آخر موقع معروف" : "تحديث الموقع",
                    lastKnown ? "Last known location used" : "Location updated"),
                    lastKnown ? tx("موقع سابق؛ لم يُؤكَّد أنه حالي", "Previous fix; not confirmed current")
                            : tx("تم الحصول على إحداثيات", "Coordinates obtained"));
            postLocationNotification();
            return true;
        } catch (Exception exception) {
            showStorageError(exception);
            return false;
        }
    }

    private void launchWhatsApp(JSONObject contact, boolean emergency,
                                Location location, boolean lastKnown) {
        JSONObject saved = data.optJSONObject("location");
        if (saved == null) {
            toast(tx("لا يوجد موقع صالح للمشاركة.", "No valid location to share."));
            return;
        }
        String maps = "https://www.google.com/maps?q="
                + saved.optString("latitude") + "," + saved.optString("longitude");
        String message;
        if (emergency) {
            message = tx("🚨 تنبيه أمني من DERA3\n\nمرحبًا "
                    + contact.optString("name") + "، يحتاج هاتفي المسجّل إلى انتباهك. "
                    + "هذا تنبيه أعددته بنفسك؛ لم يتم رصد محاولة سرقة بواسطة التطبيق.\n\n"
                    + "📍 " + (lastKnown ? "آخر موقع معروف (قد لا يكون حاليًا): " : "الموقع: ")
                    + maps + "\n\nافتح الرابط للتحقق من الموقع.",
                    "🚨 DERA3 SECURITY ALERT\n\nHello " + contact.optString("name")
                            + ", please check on my registered phone. "
                            + "This alert was prepared by you; DERA3 did not detect a theft attempt.\n\n"
                            + "📍 " + (lastKnown ? "Last known location (may be outdated): " : "Location: ")
                            + maps + "\n\nOpen the link to check the location.");
        } else {
            message = tx("مرحبًا " + contact.optString("name") + "، أشارك معك "
                            + (lastKnown ? "آخر موقع معروف لهاتفي (قد لا يكون حاليًا): " : "موقعي الحالي: ")
                            + maps,
                    "Hi " + contact.optString("name") + ", I'm sharing "
                            + (lastKnown ? "my last known phone location (may be outdated): " : "my current location: ")
                            + maps);
        }
        recordEvent(emergency ? tx("تجهيز تنبيه طوارئ", "Emergency alert prepared")
                        : tx("مشاركة موقع مع " + contact.optString("name"),
                        "Location share with " + contact.optString("name")),
                tx("بانتظار تأكيد المستخدم", "Awaiting user confirmation"));
        try {
            String phone = normalizePhone(contact.optString("phone")).replace("+", "");
            String url = "https://wa.me/" + phone + "?text="
                    + URLEncoder.encode(message, StandardCharsets.UTF_8.name());
            Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            awaitingShareReturn = true;
            startActivity(open);
        } catch (Exception exception) {
            awaitingShareReturn = false;
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_TEXT, message);
            try {
                awaitingShareReturn = true;
                startActivity(Intent.createChooser(share, tx("مشاركة الرسالة", "Share message")));
            } catch (Exception noHandler) {
                awaitingShareReturn = false;
                recordEvent(tx("تعذّرت المشاركة", "Share failed"),
                        tx("لا يوجد تطبيق مناسب", "No compatible app found"));
                toast(tx("لا يوجد تطبيق لمشاركة الرسالة.", "No app is available to share the message."));
            }
        }
    }

    private void beginEmergencySharing() {
        JSONArray saved = contacts();
        if (saved.length() == 0) {
            toast(tx("أضف جهة موثوقة أولًا.", "Add a trusted contact first."));
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(tx("تنبيه طارئ", "Emergency alert"))
                .setMessage(tx(
                        "سيتم تجهيز رسالة منفصلة لكل جهة. ستفتح واتساب لكل مستلم، ويمكنك مراجعة الرسالة وإرسالها يدويًا. لا يمكن إرسال الرسائل بصمت أو تأكيد وصولها.",
                        "A separate message will be prepared for each contact. WhatsApp opens for each recipient so you can review and send it manually. Messages cannot be sent silently or confirmed as delivered."))
                .setNegativeButton(tx("إلغاء", "Cancel"), null)
                .setPositiveButton(tx("متابعة", "Continue"), (dialog, which) -> {
                    emergencyQueue = new ArrayList<>();
                    for (int i = 0; i < saved.length(); i++) {
                        JSONObject item = saved.optJSONObject(i);
                        if (item != null) emergencyQueue.add(item);
                    }
                    emergencyIndex = 0;
                    startEmergencyRecipient();
                }).show();
    }

    private void startEmergencyRecipient() {
        if (emergencyQueue == null || emergencyIndex >= emergencyQueue.size()) {
            emergencyQueue = null;
            toast(tx("انتهت قائمة المستلمين. تحقّق من واتساب لكل رسالة.",
                    "Recipient list finished. Check WhatsApp for each message."));
            return;
        }
        JSONObject contact = emergencyQueue.get(emergencyIndex);
        if (!hasLocationPermission()) {
            pendingContactId = contact.optString("id");
            pendingShareIsEmergency = true;
            explainAndRequestLocation();
            return;
        }
        requestLocation(contact, true);
    }

    private void promptNextEmergencyContact() {
        emergencyIndex++;
        if (emergencyQueue == null || emergencyIndex >= emergencyQueue.size()) {
            emergencyQueue = null;
            new AlertDialog.Builder(this)
                    .setTitle(tx("انتهت قائمة المستلمين", "Recipient list complete"))
                    .setMessage(tx("تم فتح المحادثات المطلوبة، لكن لا يمكن للتطبيق التحقق من الإرسال أو التسليم.",
                            "The requested chats were opened, but the app cannot verify sending or delivery."))
                    .setPositiveButton(tx("حسنًا", "Done"), null).show();
            return;
        }
        JSONObject next = emergencyQueue.get(emergencyIndex);
        new AlertDialog.Builder(this)
                .setTitle(tx("المستلم التالي", "Next recipient"))
                .setMessage(tx("التالي: ", "Next: ") + next.optString("name")
                        + "\n" + tx("لم يتم تأكيد الإرسال السابق.", "The previous message was not confirmed as sent."))
                .setNegativeButton(tx("إنهاء", "Finish"), (dialog, which) -> emergencyQueue = null)
                .setPositiveButton(tx("فتح واتساب التالي", "Open next WhatsApp chat"),
                        (dialog, which) -> startEmergencyRecipient())
                .show();
    }

    private void showActivityLog() {
        JSONArray events = data.optJSONArray("history");
        LinearLayout list = vertical();
        list.setPadding(dp(18), dp(10), dp(18), dp(4));
        if (events == null || events.length() == 0) {
            list.addView(text(tx("لا توجد أحداث مسجلة بعد.", "No activity recorded yet."),
                    14, muted, false));
        } else {
            for (int i = events.length() - 1; i >= 0; i--) {
                JSONObject event = events.optJSONObject(i);
                if (event == null) continue;
                TextView item = text(event.optString("type") + "\n"
                                + event.optString("timeLabel") + "\n"
                                + tx("الحالة: ", "Status: ") + event.optString("status"),
                        13, foreground(), false);
                item.setLineSpacing(dp(3), 1f);
                item.setPadding(dp(12), dp(10), dp(12), dp(10));
                item.setBackground(round(grayColor(), 12));
                list.addView(item, params(-1, -2, 0, 0, 0, 8));
            }
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        new AlertDialog.Builder(this)
                .setTitle(tx("سجل النشاط الأمني", "Security activity log"))
                .setView(scroll)
                .setPositiveButton(tx("إغلاق", "Close"), null)
                .show();
    }

    private void toggleLanguage() {
        language = "ar".equals(language) ? "en" : "ar";
        store.setPreference("language", language);
        showMain();
    }

    private void toggleAppearance() {
        darkMode = !darkMode;
        store.setPreference("appearance", darkMode ? "dark" : "light");
        showMain();
    }

    private void showPrivacy() {
        new AlertDialog.Builder(this)
                .setTitle(tx("الخصوصية", "Privacy"))
                .setMessage(tx(
                        "تُحفظ الأسماء والأرقام وسجل النشاط وآخر موقع مشفّرة محليًا بمفتاح Android Keystore. لا تُرسل البيانات إلى خادم من هذا التطبيق. عند المشاركة، تنتقل الرسالة إلى التطبيق الذي تختاره.",
                        "Names, numbers, activity history, and the last location are encrypted locally with an Android Keystore key. This app does not upload data to a server. When sharing, the message is handed to the app you choose."))
                .setPositiveButton(tx("إغلاق", "Close"), null).show();
    }

    private void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle("DERA3 – درع")
                .setMessage(tx("رفيق بسيط لمشاركة الموقع عند الحاجة.\nالإصدار 1.0.0\nلا يرصد محاولات قفل الشاشة أو يمنع إطفاء الهاتف.",
                        "A simple companion for sharing location when needed.\nVersion 1.0.0\nDoes not monitor lock-screen attempts or block shutdown."))
                .setPositiveButton(tx("إغلاق", "Close"), null).show();
    }

    private void requestNotifications() {
        if (notificationsEnabled()) {
            try {
                store.setPreference("notifications", "false");
                toast(tx("تم إيقاف إشعارات تحديث الموقع.", "Location update notifications disabled."));
                renderScreen();
            } catch (Exception exception) {
                toast(tx("تعذّر حفظ إعداد الإشعارات.", "Could not save notification preference."));
            }
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            new AlertDialog.Builder(this)
                    .setTitle(tx("إذن الإشعارات", "Notification permission"))
                    .setMessage(tx("اختياري لتأكيد تحديث الموقع فقط. لا يُستخدم لاكتشاف محاولات فتح الهاتف أو إرسال تنبيه طوارئ تلقائي.",
                            "Optional; used only to confirm location updates. It does not detect unlock attempts or automatically send emergency alerts."))
                    .setNegativeButton(tx("إلغاء", "Cancel"), null)
                    .setPositiveButton(tx("السماح", "Allow"),
                            (dialog, which) -> requestPermissions(
                                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                                    REQUEST_NOTIFICATIONS)).show();
        } else {
            enableNotifications();
        }
    }

    private boolean notificationsEnabled() {
        return "true".equals(store.preference("notifications", "false"));
    }

    private void enableNotifications() {
        try {
            store.setPreference("notifications", "true");
            toast(tx("ستظهر إشعارات عند تحديث الموقع.", "Notifications will appear when location updates."));
            renderScreen();
        } catch (Exception exception) {
            toast(tx("تعذّر حفظ إعداد الإشعارات.", "Could not save notification preference."));
        }
    }

    private void postLocationNotification() {
        if (!notificationsEnabled()) return;
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;
        android.app.Notification notification = new android.app.Notification.Builder(
                this, "dera3_alerts")
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("DERA3")
                .setContentText(tx("تم تحديث الموقع على هذا الجهاز.",
                        "Location updated on this device."))
                .setAutoCancel(true)
                .build();
        android.app.NotificationManager manager =
                getSystemService(android.app.NotificationManager.class);
        if (manager != null) manager.notify(31, notification);
    }

    private void showNetworkStatus() {
        String gps;
        try {
            LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
            gps = manager != null && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    ? tx("GPS يعمل", "GPS is on") : tx("GPS متوقف", "GPS is off");
        } catch (Exception exception) {
            gps = tx("تعذّر التحقق من GPS", "Could not check GPS");
        }
        new AlertDialog.Builder(this)
                .setTitle(tx("الاتصال والموقع", "Connectivity and location"))
                .setMessage((isOnline() ? tx("الإنترنت متاح", "Internet available")
                        : tx("لا يوجد اتصال بالإنترنت", "No internet connection"))
                        + "\n" + gps + "\n\n"
                        + tx("عند غياب الاتصال، يبقى آخر موقع معروف محفوظًا. لا يفعّل التطبيق بيانات الهاتف تلقائيًا.",
                        "When offline, the last known location remains saved. The app cannot enable mobile data automatically."))
                .setPositiveButton(tx("إعدادات الموقع", "Location settings"),
                        (dialog, which) -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                .setNegativeButton(tx("إغلاق", "Close"), null).show();
    }

    private boolean isOnline() {
        try {
            ConnectivityManager manager = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (manager == null) return false;
            Network network = manager.getActiveNetwork();
            NetworkCapabilities capabilities = manager.getNetworkCapabilities(network);
            return capabilities != null && capabilities.hasCapability(
                    NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception exception) {
            return false;
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            android.app.NotificationChannel channel = new android.app.NotificationChannel(
                    "dera3_alerts", tx("تنبيهات درع", "DERA3 alerts"),
                    android.app.NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription(tx("تنبيهات التطبيق فقط", "App-only notifications"));
            android.app.NotificationManager manager =
                    getSystemService(android.app.NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_LOCATION) {
            boolean granted = hasLocationPermission();
            if (granted && pendingContactId != null) {
                JSONObject contact = findContact(pendingContactId);
                if (contact != null) requestLocation(contact, pendingShareIsEmergency);
                pendingContactId = null;
            } else if (granted) {
                requestLocation(null, false);
            } else {
                pendingContactId = null;
                toast(tx("لم يُمنح إذن الموقع. يمكنك المتابعة دون مشاركة الموقع.",
                        "Location permission denied. You can continue without sharing location."));
            }
        } else if (requestCode == REQUEST_NOTIFICATIONS) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                enableNotifications();
            } else {
                toast(tx("الإشعارات اختيارية.", "Notifications are optional."));
            }
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent result) {
        super.onActivityResult(requestCode, resultCode, result);
        if (requestCode != REQUEST_CONTACT || resultCode != Activity.RESULT_OK
                || result == null || result.getData() == null) return;
        Uri uri = result.getData();
        ContentResolver resolver = getContentResolver();
        try (Cursor cursor = resolver.query(uri,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                String phone = normalizePhone(cursor.getString(1));
                if (name == null || name.trim().isEmpty() || !validPhone(phone)) {
                    toast(tx("جهة الاتصال لا تحتوي على اسم أو رقم صالح.",
                            "The selected contact has no valid name or phone number."));
                    return;
                }
                if (isDuplicate(phone, null)) {
                    toast(tx("هذا الرقم مسجّل بالفعل.", "This number is already registered."));
                    return;
                }
                JSONObject contact = new JSONObject();
                contact.put("id", Long.toString(System.currentTimeMillis()));
                contact.put("name", name.trim());
                contact.put("phone", phone);
                contacts().put(contact);
                if (!saveData()) return;
                renderScreen();
            }
        } catch (Exception exception) {
            toast(tx("تعذّر قراءة جهة الاتصال المختارة.", "Could not read the selected contact."));
        }
    }

    private JSONArray contacts() {
        JSONArray array = data.optJSONArray("contacts");
        if (array == null) {
            array = new JSONArray();
            try {
                data.put("contacts", array);
            } catch (JSONException exception) {
                showStorageError(exception);
            }
        }
        return array;
    }

    private int contactCount() {
        return contacts().length();
    }

    private JSONObject findContact(String id) {
        JSONArray array = contacts();
        for (int i = 0; i < array.length(); i++) {
            JSONObject contact = array.optJSONObject(i);
            if (contact != null && contact.optString("id").equals(id)) return contact;
        }
        return null;
    }

    private boolean isDuplicate(String phone, String exceptId) {
        JSONArray array = contacts();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            if (exceptId != null && item.optString("id").equals(exceptId)) continue;
            if (normalizePhone(item.optString("phone")).equals(phone)) return true;
        }
        return false;
    }

    private void recordEvent(String type, String status) {
        try {
            JSONArray history = data.optJSONArray("history");
            if (history == null) {
                history = new JSONArray();
                data.put("history", history);
            }
            JSONObject event = new JSONObject();
            event.put("type", type);
            event.put("status", status);
            event.put("time", System.currentTimeMillis());
            event.put("timeLabel", DateFormat.getDateTimeInstance(
                    DateFormat.SHORT, DateFormat.SHORT).format(new Date()));
            JSONObject location = data.optJSONObject("location");
            if (location != null) {
                event.put("latitude", location.optDouble("latitude"));
                event.put("longitude", location.optDouble("longitude"));
            }
            history.put(event);
            while (history.length() > 100) history.remove(0);
            saveData();
        } catch (Exception exception) {
            showStorageError(exception);
        }
    }

    private boolean saveData() {
        if (!storageAvailable) {
            showStorageUnavailableDialog();
            return false;
        }
        try {
            store.write(data.toString());
            lastPersistedData = data.toString();
            return true;
        } catch (Exception exception) {
            try {
                data = new JSONObject(lastPersistedData);
            } catch (JSONException restoreFailure) {
                android.util.Log.e("DERA3", "Could not restore last saved data", restoreFailure);
            }
            showStorageError(exception);
            return false;
        }
    }

    private void showStorageError(Exception exception) {
        android.util.Log.e("DERA3", "Could not access encrypted app storage", exception);
        if (root != null) {
            toast(tx("تعذّر حفظ البيانات المشفّرة. لم يتم تأكيد الحفظ.",
                    "Could not save encrypted data. Save was not confirmed."));
        }
    }

    private void showStorageUnavailableDialog() {
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this)
                .setTitle(tx("تعذّر فتح التخزين الآمن", "Secure storage is unavailable"))
                .setMessage(tx(
                        "تعذّر فك تشفير البيانات المحفوظة. لن يستبدل التطبيق جهات الاتصال أو الموقع القديم ببيانات جديدة. أعد تشغيل التطبيق؛ وإذا استمرت المشكلة، احتفظ بنسخة من بياناتك قبل إعادة تثبيته.",
                        "Saved data could not be decrypted. The app will not overwrite the old contacts or location with new data. Restart the app; if this persists, preserve your data before reinstalling."))
                .setPositiveButton(tx("حسنًا", "OK"), null)
                .show();
    }

    private String normalizePhone(String value) {
        if (value == null) return "";
        String digits = value.trim().replaceAll("[^+0-9]", "");
        if (digits.startsWith("00")) digits = "+" + digits.substring(2);
        return digits;
    }

    private boolean validPhone(String phone) {
        String digits = phone.replaceAll("[^0-9]", "");
        return digits.length() >= 7 && digits.length() <= 15;
    }

    private String initials(String value) {
        if (value == null || value.trim().isEmpty()) return "•";
        return value.trim().substring(0, 1).toUpperCase(Locale.ROOT);
    }

    private String tx(String arabic, String english) {
        return "ar".equals(language) ? arabic : english;
    }

    private int background() {
        return darkMode ? Color.rgb(14, 22, 37) : lightBackground;
    }

    private int surface() {
        return darkMode ? Color.rgb(25, 37, 57) : Color.WHITE;
    }

    private int foreground() {
        return darkMode ? Color.rgb(239, 244, 251) : navy;
    }

    private int grayColor() {
        return darkMode ? Color.rgb(39, 53, 75) : gray;
    }

    private LinearLayout card() {
        LinearLayout view = vertical();
        view.setBackground(round(surface(), 19));
        view.setElevation(dp(2));
        return view;
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout horizontal() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        return layout;
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTypeface(Typeface.create(appTypeface, bold ? Typeface.BOLD : Typeface.NORMAL));
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private TextView button(String value, int backgroundColor, int textColor) {
        TextView view = text(value, 14, textColor, true);
        view.setGravity(Gravity.CENTER);
        view.setBackground(round(backgroundColor, 14));
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private int dp(float value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(-1, -2);
    }

    private LinearLayout.LayoutParams params(int width, int height,
                                              int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                width < 0 ? width : dp(width), height < 0 ? height : dp(height));
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        removeLocationUpdates();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
