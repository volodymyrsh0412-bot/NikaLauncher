package ua.nika.launcher;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;

import java.util.ArrayList;
import java.util.List;

/** Швидкі контакти: дзвінок (з вибором SIM-картки), SMS, Telegram, Viber, WhatsApp. */
final class Dial {
    static final String[] ACTIONS = {"call", "sms", "tg", "tg_call", "viber", "viber_call", "wa", "wa_call"};
    static final String[] ACTION_NAMES = {"Дзвінок", "SMS", "Telegram: чат", "Telegram: дзвінок", "Viber: чат",
            "Viber: дзвінок", "WhatsApp: чат", "WhatsApp: дзвінок"};

    private static final String TG = "org.telegram.messenger", VIBER = "com.viber.voip", WA = "com.whatsapp";

    private Dial() { }

    static String actionName(String a) {
        for (int k = 0; k < ACTIONS.length; k++) if (ACTIONS[k].equals(a)) return L.t(ACTION_NAMES[k]);
        return a;
    }

    static boolean needsContacts(String a) {
        return a.endsWith("_call") || "tg".equals(a) || "viber".equals(a) || "wa".equals(a);
    }

    /** Підпис швидкого контакту: «Володимир — дзвінок, SIM 1». */
    static String label(Activity a, Store.Contact c) {
        StringBuilder b = new StringBuilder(c.name).append(" — ").append(actionName(c.action));
        if ("call".equals(c.action) && !"ask".equals(c.sim)) b.append(", SIM ").append(Integer.parseInt(c.sim) + 1);
        return b.toString();
    }

    /** SIM-картки, з яких можна дзвонити (потрібен дозвіл на стан телефона). */
    static List<PhoneAccountHandle> sims(Activity a) {
        List<PhoneAccountHandle> out = new ArrayList<>();
        try {
            if (a.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return out;
            TelecomManager tm = a.getSystemService(TelecomManager.class);
            if (tm != null) out.addAll(tm.getCallCapablePhoneAccounts());
        } catch (Exception e) {
            Journal.add(a, "SIM-картки не отримано: " + e);
        }
        return out;
    }

    static String simName(Activity a, PhoneAccountHandle h, int index) {
        try {
            PhoneAccount pa = a.getSystemService(TelecomManager.class).getPhoneAccount(h);
            if (pa != null && pa.getLabel() != null) return "SIM " + (index + 1) + ": " + pa.getLabel();
        } catch (Exception ignored) { }
        return "SIM " + (index + 1);
    }

    static void run(Activity a, Store.Contact c, MainActivity.Say say) {
        Journal.add(a, "швидкий контакт: " + c.name + ", " + c.action);
        switch (c.action) {
            case "call": call(a, c, say); break;
            case "sms":
                start(a, new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(c.number))), say);
                break;
            default: messenger(a, c, say);
        }
    }

    private static void call(Activity a, Store.Contact c, MainActivity.Say say) {
        if (a.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE}, 21);
            say.say(L.t("Дозвольте дзвінки і натисніть ще раз."));
            return;
        }
        List<PhoneAccountHandle> sims = sims(a);
        if ("ask".equals(c.sim) && sims.size() > 1) {
            askSim(a, c, sims, say);
            return;
        }
        PhoneAccountHandle h = null;
        if (!"ask".equals(c.sim)) {
            int i = Integer.parseInt(c.sim);
            if (i < sims.size()) h = sims.get(i);
        }
        callWith(a, c.number, h, say);
    }

    /**
     * Версія 3: з якої SIM-картки дзвонити. Галочка «Завжди дзвонити з цієї SIM-картки» (увімкнена): тоді більше не
     * питає; змінити можна в налаштуваннях, «Швидкі контакти».
     */
    private static void askSim(Activity a, Store.Contact c, List<PhoneAccountHandle> sims, MainActivity.Say say) {
        android.widget.LinearLayout box = new android.widget.LinearLayout(a);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (16 * a.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        android.widget.CheckBox always = new android.widget.CheckBox(a);
        always.setText(L.t("Завжди дзвонити з цієї SIM-картки"));
        always.setChecked(true);
        AlertDialog[] dlg = new AlertDialog[1];
        for (int k = 0; k < sims.size(); k++) {
            final int idx = k;
            android.widget.Button b = new android.widget.Button(a);
            b.setAllCaps(false);
            b.setText(simName(a, sims.get(k), k));
            b.setOnClickListener(v -> {
                if (dlg[0] != null) dlg[0].dismiss();
                if (always.isChecked()) {
                    c.sim = String.valueOf(idx);
                    Store.updateContact(a, c);
                    Journal.add(a, "швидкий контакт " + c.name + ": завжди SIM " + (idx + 1));
                }
                callWith(a, c.number, sims.get(idx), say);
            });
            box.addView(b);
        }
        box.addView(always);
        dlg[0] = new AlertDialog.Builder(a)
                .setTitle(L.t("З якої SIM-картки дзвонити") + " " + c.name + "?")
                .setView(box)
                .setNegativeButton(L.t("Скасувати"), null)
                .show();
    }

    private static void callWith(Activity a, String number, PhoneAccountHandle h, MainActivity.Say say) {
        Intent i = new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null));
        if (h != null) i.putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, h);
        start(a, i, say);
    }

    private static void start(Activity a, Intent i, MainActivity.Say say) {
        try {
            a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Journal.add(a, "швидкий контакт: не вдалося " + e);
            say.say(L.t("Не вдалося відкрити."));
        }
    }

    private static String mime(String action) {
        switch (action) {
            case "tg": return "vnd.android.cursor.item/vnd.org.telegram.messenger.android.profile";
            case "tg_call": return "vnd.android.cursor.item/vnd.org.telegram.messenger.android.call";
            case "viber": return "vnd.android.cursor.item/vnd.com.viber.voip.viber_number_message";
            case "viber_call": return "vnd.android.cursor.item/vnd.com.viber.voip.viber_number_call";
            case "wa": return "vnd.android.cursor.item/vnd.com.whatsapp.profile";
            case "wa_call": return "vnd.android.cursor.item/vnd.com.whatsapp.voip.call";
            default: return "";
        }
    }

    private static String pkgOf(String action) {
        return action.startsWith("tg") ? TG : action.startsWith("viber") ? VIBER : WA;
    }

    /**
     * Месенджер: у контакті є рядок, який месенджер сам додав (дзвінок чи чат), — відкриваємо його.
     * Якщо такого рядка немає — чат за номером телефону.
     */
    private static void messenger(Activity a, Store.Contact c, MainActivity.Say say) {
        String pkg = pkgOf(c.action);
        if (!Apps.installed(a, pkg)) {
            say.say(L.t("Ця програма не встановлена."));
            return;
        }
        long dataId = -1;
        if (c.contactId > 0 && a.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            try (Cursor cur = a.getContentResolver().query(ContactsContract.Data.CONTENT_URI,
                    new String[]{ContactsContract.Data._ID},
                    ContactsContract.Data.CONTACT_ID + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                    new String[]{String.valueOf(c.contactId), mime(c.action)}, null)) {
                if (cur != null && cur.moveToFirst()) dataId = cur.getLong(0);
            } catch (Exception e) {
                Journal.add(a, "месенджер: контакт не прочитано " + e);
            }
        }
        if (dataId > 0) {
            Uri u = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataId);
            start(a, new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime(c.action)).setPackage(pkg), say);
            return;
        }
        String num = c.number.replaceAll("[^0-9+]", "");
        String digits = num.replace("+", "");
        if (c.action.endsWith("_call")) say.say(L.t("Дзвінок через месенджер недоступний для цього контакту, відкриваю чат."));
        Intent i;
        if (pkg.equals(WA)) i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + digits)).setPackage(WA);
        else if (pkg.equals(VIBER)) i = new Intent(Intent.ACTION_VIEW, Uri.parse("viber://chat?number=%2B" + digits));
        else i = new Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?phone=" + digits));
        start(a, i, say);
    }
}
